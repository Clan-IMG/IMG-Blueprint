package net.clanimg.blueprint.auth;

import com.google.gson.JsonObject;
import com.mojang.authlib.exceptions.AuthenticationException;
import java.net.URI;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.clanimg.blueprint.api.ApiClient;
import net.clanimg.blueprint.api.ApiException;
import net.clanimg.blueprint.util.Chat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Anmeldung der Mod am IMG-Konto (Prompt §3.2/§3.3).
 *
 * <ul>
 *   <li>Geräte-Login: {@code link/start} → Mojang-{@code joinServer} als Besitznachweis
 *       (das MC-Token verlässt nie den Client) → {@code link/verify} → Browser „Autorisieren“ →
 *       {@code link/poll} liefert einmalig Access- + Refresh-Token.</li>
 *   <li>Access-Token (15 min) wird rechtzeitig erneuert; nie zwei Refreshs gleichzeitig, weil ein
 *       doppelt benutztes Refresh-Token serverseitig das Gerät sperrt.</li>
 * </ul>
 */
public final class AuthManager {
	private static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");
	private static final long REFRESH_MARGIN_MILLIS = 60_000;
	private static final String SITE_HOST = "clan-img.net";

	private final ApiClient api;
	private volatile CredentialStore store;
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "IMG Blueprint Auth");
		t.setDaemon(true);
		return t;
	});
	private final AtomicBoolean loginRunning = new AtomicBoolean(false);

	private volatile Credentials credentials;
	private CompletableFuture<Credentials> refreshing;
	private final java.util.List<Runnable> loginListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
	/** Bekommen jede erfolgreiche {@code /mod/me}-Antwort; {@code null} = abgemeldet. */
	private final java.util.List<java.util.function.Consumer<JsonObject>> meListeners =
		new java.util.concurrent.CopyOnWriteArrayList<>();

	public AuthManager(ApiClient api, CredentialStore store) {
		this.api = api;
		this.store = store;
		this.credentials = store.load().orElse(null);
		// im Web getrennt/entknüpft? → spätestens nach 5 min lokal abmelden (bis Echtzeit-Events kommen)
		scheduler.scheduleAtFixedRate(() -> {
			if (credentials != null && Minecraft.getInstance().getConnection() != null) {
				verify();
			}
		}, 5, 5, TimeUnit.MINUTES);
	}

	/**
	 * Fragt den Server, ob die Anmeldung noch gilt. {@code false} = getrennt/abgelaufen (lokal schon abgemeldet).
	 * Bei Netzwerkproblemen bleibt die Anmeldung bestehen ({@code true}).
	 */
	public CompletableFuture<Boolean> verify() {
		if (credentials == null) {
			return CompletableFuture.completedFuture(false);
		}
		return authorized("GET", "/mod/me", null)
			.handle((ok, error) -> {
				if (error == null) {
					return true;
				}
				ApiException api = unwrap(error);
				return api == null || !(api.status() == 401 || api.status() == 403) ? credentials != null : false;
			});
	}

	public boolean isLoggedIn() {
		return credentials != null;
	}

	public Optional<Credentials> credentials() {
		return Optional.ofNullable(credentials);
	}

	public ApiClient api() {
		return api;
	}

	/** Wird nach erfolgreichem der Anmeldung aufgerufen (z. B. Stempeluhr-Zustand laden). */
	public void onLogin(Runnable listener) {
		loginListeners.add(listener);
	}

	/**
	 * Wird mit jeder erfolgreichen {@code /mod/me}-Antwort aufgerufen (Rollen, Tickets) und mit
	 * {@code null}, sobald die Mod lokal abgemeldet wird.
	 */
	public void onMe(java.util.function.Consumer<JsonObject> listener) {
		meListeners.add(listener);
	}

	// ── Geräte-Login ────────────────────────────────────────────────────────

	public void login() {
		if (!loginRunning.compareAndSet(false, true)) {
			Chat.info("Anmeldung läuft bereits – bitte im Browser bestätigen.");
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		User user = mc.getUser();
		String uuid = user.getProfileId().toString().replace("-", "");
		String name = user.getName();

		JsonObject body = new JsonObject();
		body.addProperty("minecraftUuid", uuid);
		body.addProperty("minecraftName", name);
		body.addProperty("deviceName", deviceName());

		Chat.info("Anmeldung wird gestartet …");
		api.send("POST", "/mod/link/start", body, Map.of())
			.thenCompose(start -> proveOwnership(mc, user, start).thenApply(ignored -> start))
			.thenAccept(start -> {
				String code = start.get("userCode").getAsString();
				Optional<URI> url = safeSiteUrl(start.get("verificationUrl").getAsString());
				Chat.info(Component.literal("Code: ").append(Chat.highlight(code)));
				url.ifPresent(uri -> {
					Chat.info(Component.literal("Im Browser bestätigen: ").append(Chat.link("clan-img.net öffnen", uri)));
					mc.execute(() -> Util.getPlatform().openUri(uri));
				});
				pollLink(start.get("linkId").getAsString(), uuid,
					Math.max(2, start.get("pollInterval").getAsInt()),
					System.currentTimeMillis() + start.get("expiresIn").getAsLong() * 1000L);
			})
			.exceptionally(error -> {
				loginRunning.set(false);
				Chat.error(describe(error));
				return null;
			});
	}

	/** Mojang bestätigt der API, dass dieser Client den Minecraft-Account besitzt. */
	private CompletableFuture<Void> proveOwnership(Minecraft mc, User user, JsonObject start) {
		String serverId = start.get("serverId").getAsString();
		return CompletableFuture.runAsync(() -> {
			try {
				mc.services().sessionService().joinServer(user.getProfileId(), user.getAccessToken(), serverId);
			} catch (AuthenticationException e) {
				throw new ApiException(0, "mojang_join_failed",
					"Minecraft-Account konnte nicht bestätigt werden (nur mit echtem Microsoft-Login möglich).");
			}
		}, scheduler).thenCompose(ignored -> {
			JsonObject body = new JsonObject();
			body.addProperty("linkId", start.get("linkId").getAsString());
			return api.send("POST", "/mod/link/verify", body, Map.of()).thenAccept(r -> { });
		});
	}

	private void pollLink(String linkId, String uuid, int intervalSeconds, long deadlineMillis) {
		if (System.currentTimeMillis() > deadlineMillis) {
			loginRunning.set(false);
			Chat.error("Anmeldung abgelaufen. Bitte /img timer start erneut.");
			return;
		}
		scheduler.schedule(() -> {
			JsonObject body = new JsonObject();
			body.addProperty("linkId", linkId);
			api.send("POST", "/mod/link/poll", body, Map.of())
				.thenAccept(result -> {
					String status = result.get("status").getAsString();
					switch (status) {
						case "approved" -> finishLogin(result, uuid);
						case "pending" -> pollLink(linkId, uuid, intervalSeconds, deadlineMillis);
						default -> {
							loginRunning.set(false);
							Chat.error("Anmeldung abgelaufen. Bitte /img timer start erneut.");
						}
					}
				})
				.exceptionally(error -> {
					ApiException api = unwrap(error);
					if (api != null && (api.code().equals("rate_limited") || api.status() >= 500 || api.status() == 0)) {
						pollLink(linkId, uuid, intervalSeconds * 2, deadlineMillis); // kurz zurückhalten, nicht aufgeben
					} else {
						loginRunning.set(false);
						Chat.error(describe(error));
					}
					return null;
				});
		}, intervalSeconds, TimeUnit.SECONDS);
	}

	private void finishLogin(JsonObject tokens, String uuid) {
		Minecraft mc = Minecraft.getInstance();
		Credentials creds = new Credentials(
			tokens.get("accessToken").getAsString(),
			tokens.get("refreshToken").getAsString(),
			System.currentTimeMillis() + tokens.get("expiresIn").getAsLong() * 1000L,
			tokens.get("deviceId").getAsLong(),
			uuid,
			mc.getUser().getName());
		credentials = creds;
		store.save(creds);
		loginRunning.set(false);
		loginListeners.forEach(Runnable::run);
		authorized("GET", "/mod/me", null)
			.thenAccept(me -> Chat.info(Component.literal("Angemeldet als ")
				.append(Chat.highlight(me.getAsJsonObject("user").get("displayName").getAsString()))
				.append(" · " + me.getAsJsonArray("tickets").size() + " offene Tickets.")))
			.exceptionally(error -> {
				Chat.error(describe(error));
				return null;
			});
	}

	// ── Geschützte Requests ─────────────────────────────────────────────────

	/** Request mit Mod-Token; erneuert das Access-Token automatisch und meldet bei Sperre lokal ab. */
	public CompletableFuture<JsonObject> authorized(String method, String path, JsonObject body) {
		Credentials current = credentials;
		if (current == null) {
			return CompletableFuture.failedFuture(new ApiException(401, "token_missing", "Bitte zuerst /img timer start."));
		}
		CompletableFuture<Credentials> fresh = current.accessExpiresWithin(REFRESH_MARGIN_MILLIS)
			? refresh(current)
			: CompletableFuture.completedFuture(current);
		return fresh
			.thenCompose(creds -> api.send(method, path, body, authHeaders(creds)))
			.exceptionallyCompose(error -> {
				ApiException api = unwrap(error);
				if (api != null && api.status() == 401 && !api.isFatalAuth() && credentials != null) {
					// abgelaufen/ungültig → einmal erneuern und wiederholen
					return refresh(credentials).thenCompose(creds -> this.api.send(method, path, body, authHeaders(creds)));
				}
				return CompletableFuture.failedFuture(error);
			})
			.whenComplete((result, error) -> {
				ApiException api = unwrap(error);
				if (api != null && api.isFatalAuth()) {
					forgetLocally();
					Chat.error(api.getMessage());
				} else if (error == null && result != null && "GET".equals(method) && "/mod/me".equals(path)) {
					meListeners.forEach(listener -> listener.accept(result));
				}
			});
	}

	private synchronized CompletableFuture<Credentials> refresh(Credentials stale) {
		if (refreshing != null && !refreshing.isDone()) {
			return refreshing; // nie zwei Refreshs parallel
		}
		Credentials latest = credentials;
		if (latest != null && latest != stale && !latest.accessExpiresWithin(REFRESH_MARGIN_MILLIS)) {
			return CompletableFuture.completedFuture(latest); // ein anderer Request hat schon erneuert
		}
		JsonObject body = new JsonObject();
		body.addProperty("refreshToken", stale.refreshToken());
		refreshing = api.send("POST", "/mod/token/refresh", body, Map.of("X-Minecraft-UUID", stale.minecraftUuid()))
			.thenApply(tokens -> {
				Credentials next = stale.withTokens(
					tokens.get("accessToken").getAsString(),
					tokens.get("refreshToken").getAsString(),
					System.currentTimeMillis() + tokens.get("expiresIn").getAsLong() * 1000L);
				credentials = next;
				store.save(next);
				return next;
			})
			.whenComplete((ok, error) -> {
				ApiException api = unwrap(error);
				if (api != null && (api.status() == 401 || api.status() == 403)) {
					forgetLocally();
					Chat.error(api.getMessage());
				}
			});
		return refreshing;
	}

	private static Map<String, String> authHeaders(Credentials creds) {
		Map<String, String> headers = new HashMap<>();
		headers.put("Authorization", "Bearer " + creds.accessToken());
		headers.put("X-Minecraft-UUID", creds.minecraftUuid());
		return headers;
	}

	// ── Abmelden ────────────────────────────────────────────────────────────

	public void logout() {
		if (credentials == null) {
			Chat.info("Nicht angemeldet.");
			return;
		}
		authorized("POST", "/mod/logout", new JsonObject())
			.whenComplete((ok, error) -> {
				forgetLocally();
				Chat.info("Abgemeldet. Dieses Gerät ist vom IMG-Konto getrennt.");
			});
	}

	private void forgetLocally() {
		credentials = null;
		store.clear();
		meListeners.forEach(listener -> listener.accept(null));
	}

	// ── Hilfen ──────────────────────────────────────────────────────────────

	/** Nur Links auf clan-img.net per HTTPS öffnen – nie eine beliebige URL aus einer Antwort. */
	static Optional<URI> safeSiteUrl(String raw) {
		try {
			URI uri = URI.create(raw);
			String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
			boolean ours = host.equals(SITE_HOST) || host.endsWith("." + SITE_HOST);
			return "https".equals(uri.getScheme()) && ours ? Optional.of(uri) : Optional.empty();
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	private static String deviceName() {
		String os = System.getProperty("os.name", "").trim();
		return os.isEmpty() ? "Minecraft" : "Minecraft · " + os;
	}

	private static ApiException unwrap(Throwable error) {
		Throwable t = error;
		while (t instanceof CompletionException && t.getCause() != null) {
			t = t.getCause();
		}
		return t instanceof ApiException api ? api : null;
	}

	public static String describe(Throwable error) {
		ApiException api = unwrap(error);
		if (api != null) {
			return api.getMessage();
		}
		Throwable cause = error;
		while ((cause instanceof CompletionException || cause instanceof java.util.concurrent.ExecutionException)
			&& cause.getCause() != null) {
			cause = cause.getCause();
		}
		if (cause instanceof java.io.IOException) { // Netz: Timeout, DNS, Verbindung abgelehnt …
			LOG.warn("IMG-API nicht erreichbar: {}", cause.toString());
			return "IMG-Server nicht erreichbar. Bitte später erneut versuchen.";
		}
		// Fehler in der Mod selbst – nicht als „Server nicht erreichbar“ tarnen
		LOG.error("Fehler in IMG Blueprint", cause);
		return "Fehler in der Mod (" + cause.getClass().getSimpleName() + "). Details in logs/latest.log.";
	}
}
