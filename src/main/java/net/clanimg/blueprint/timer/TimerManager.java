package net.clanimg.blueprint.timer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.util.Chat;
import net.clanimg.blueprint.util.Servers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/**
 * Stempeluhr der Mod (Prompt §5.0) – dieselbe Schicht wie die Stempelkarte im Web.
 *
 * <ul>
 *   <li>{@code /img timer start}: Ticket wählen (nur eigene, zugewiesene), dann läuft die Uhr für dieses Ticket.</li>
 *   <li>Keine Aktivität (Bewegung, Blöcke setzen/abbauen) für 5 min → <b>Pause</b>: die Schicht wird ohne die
 *       Leerlaufzeit beendet. Sobald man wieder aktiv ist, beginnt automatisch eine neue Schicht für dasselbe Ticket.</li>
 *   <li>{@code /img timer stop}: sofort aus (Grund automatisch „Gebaut an AXXX (Mod)“), keine automatische Fortsetzung mehr.</li>
 *   <li>Server verlassen / Spiel schließen → aus. Heartbeat alle 60 s – bleibt er 5 min aus, schließt der Server selbst.</li>
 *   <li>Im Web gestartete Schichten werden angezeigt und können gestoppt, aber nie automatisch pausiert werden.</li>
 * </ul>
 */
public final class TimerManager {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
	private static final long RESUME_RETRY_MILLIS = 60_000;

	/** Zustand aus Sicht der Mod. */
	public enum State { OFF, RUNNING, PAUSED }

	private final AuthManager auth;
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "IMG Blueprint Timer");
		t.setDaemon(true);
		return t;
	});
	private final AtomicBoolean busy = new AtomicBoolean(false);

	private volatile State state = State.OFF;
	/** Ticket der Uhr (läuft oder pausiert). */
	private volatile String orderId;
	private volatile String lastOrderId;
	private volatile String server;
	private volatile long lastActivityMillis = System.currentTimeMillis();
	private volatile long resumeBlockedUntil;
	private volatile boolean startAfterLogin;

	// Schicht auf dem Server (auch im Web gestartete)
	private volatile boolean running;
	private volatile long sessionId;
	private volatile String source;
	private volatile Instant startedAt;
	private volatile int heartbeatSeconds = 60;
	private volatile int idleStopSeconds = 300;
	private volatile List<String> tickets = List.of();
	private ScheduledFuture<?> heartbeat;
	private Runnable beforeStop = () -> { };

	public TimerManager(AuthManager auth) {
		this.auth = auth;
		scheduler.scheduleAtFixedRate(this::checkIdle, 10, 10, TimeUnit.SECONDS);
	}

	public State state() {
		return state;
	}

	/** Ticket, für das gerade gezählt wird (läuft oder pausiert, wird beim Aktivwerden fortgesetzt). */
	public String orderId() {
		return state == State.OFF ? null : orderId;
	}

	/** Wird vor jedem Stopp/jeder Pause ausgeführt (gesammelte Blöcke abschicken). */
	public void beforeStop(Runnable action) {
		beforeStop = action;
	}

	/** Aktivität (Bewegung, Block gesetzt/abgebaut): hält die Uhr am Laufen bzw. setzt eine Pause fort. */
	public void onActivity() {
		lastActivityMillis = System.currentTimeMillis();
		if (state == State.PAUSED && System.currentTimeMillis() >= resumeBlockedUntil) {
			resume();
		}
	}

	private boolean ownedByMod() {
		return running && "mod".equals(source);
	}

	// ── Zustand ─────────────────────────────────────────────────────────────

	/** Zustand vom Server holen (nach Login, beim Betreten eines Servers). */
	public CompletableFuture<Void> refresh() {
		if (!auth.isLoggedIn()) {
			return CompletableFuture.completedFuture(null);
		}
		return auth.authorized("GET", "/mod/time", null).thenAccept(this::apply);
	}

	private synchronized void apply(JsonObject json) {
		boolean wasRunning = running;
		running = json.has("running") && json.get("running").getAsBoolean();
		if (running) {
			sessionId = json.get("sessionId").getAsLong();
			source = optString(json, "source");
			String started = optString(json, "startedAt");
			startedAt = started == null ? Instant.now() : Instant.parse(started);
			String serverOrder = optString(json, "orderId");
			if (serverOrder != null) {
				orderId = serverOrder;
			}
			if ("mod".equals(source) && state != State.RUNNING) {
				state = State.RUNNING; // z. B. nach einem Absturz: offene Mod-Schicht übernehmen
				onActivityQuiet();
			}
		} else {
			sessionId = 0;
			source = null;
			startedAt = null;
			if (state == State.RUNNING) {
				state = State.OFF; // im Web ausgestempelt oder vom Server geschlossen
			}
		}
		if (json.has("limits")) {
			JsonObject limits = json.getAsJsonObject("limits");
			heartbeatSeconds = Math.max(15, limits.get("heartbeatSeconds").getAsInt());
			idleStopSeconds = Math.max(60, limits.get("idleStopSeconds").getAsInt());
		}
		if (json.has("tickets")) {
			List<String> ids = new ArrayList<>();
			JsonArray array = json.getAsJsonArray("tickets");
			for (JsonElement t : array) {
				ids.add(t.getAsJsonObject().get("orderId").getAsString());
			}
			tickets = List.copyOf(ids);
		}
		if (ownedByMod()) {
			if (!wasRunning) {
				onActivityQuiet();
			}
			scheduleHeartbeat();
		} else {
			cancelHeartbeat();
		}
	}

	private void onActivityQuiet() {
		lastActivityMillis = System.currentTimeMillis();
	}

	private static String optString(JsonObject obj, String key) {
		JsonElement value = obj.get(key);
		return value == null || value.isJsonNull() ? null : value.getAsString();
	}

	/** Nach erfolgreicher Anmeldung (auch über {@code /img timer start} ausgelöst). */
	public void onLogin() {
		if (startAfterLogin) {
			startAfterLogin = false;
			start();
		} else {
			refresh().exceptionally(error -> null);
		}
	}

	// ── /img timer start ────────────────────────────────────────────────────

	/** Ohne Login: Anmeldung starten und danach direkt das Ticket-Fenster öffnen. */
	public void start() {
		if (!auth.isLoggedIn()) {
			startAfterLogin = true;
			auth.login();
			return;
		}
		if (Servers.current() == null) {
			Chat.error("Die Stempeluhr läuft nur auf opsucht.net oder dem Clan-Server.");
			return;
		}
		// Fenster sofort öffnen – die Tickets lädt es selbst (loadChoices)
		ScreenQueue.open(new StartScreen(this));
	}

	/** Auswahl fürs Start-Fenster. {@code null} = Fenster schließen (schon eingestempelt, keine Tickets, Fehler – mit Chat-Hinweis). */
	record Choices(List<String> tickets, String preselect) {
	}

	CompletableFuture<Choices> loadChoices() {
		return refresh().thenApply(ignored -> {
			if (running) {
				Chat.info(Component.literal("Du bist schon eingestempelt – seit ").append(Chat.highlight(since()))
					.append(orderId != null ? " · " + orderId : "").append(". ")
					.append(Chat.suggest("/img timer stop", "/img timer stop")));
				return null;
			}
			if (tickets.isEmpty()) {
				Chat.error("Du bist keinem offenen Ticket zugewiesen.");
				return null;
			}
			return new Choices(tickets, tickets.contains(lastOrderId) ? lastOrderId : tickets.get(0));
		}).exceptionally(error -> {
			report(error);
			return null;
		});
	}

	/** Aus dem Start-Fenster. */
	void begin(String ticket) {
		String current = Servers.current();
		if (current == null || !busy.compareAndSet(false, true)) {
			return;
		}
		sendStart(ticket, current)
			.thenAccept(json -> {
				lastOrderId = ticket;
				if (json.has("changed") && !json.get("changed").getAsBoolean()) {
					Chat.info(Component.literal("Du bist schon eingestempelt – seit ").append(Chat.highlight(since())).append("."));
				} else {
					Chat.info(Component.literal("Eingestempelt für ").append(Chat.highlight(ticket))
						.append(" · pausiert automatisch, wenn du nichts tust."));
				}
			})
			.exceptionally(this::report)
			.whenComplete((ok, error) -> busy.set(false));
	}

	private CompletableFuture<JsonObject> sendStart(String ticket, String currentServer) {
		JsonObject body = new JsonObject();
		body.addProperty("eventId", UUID.randomUUID().toString());
		body.addProperty("server", currentServer);
		body.addProperty("orderId", ticket);
		return auth.authorized("POST", "/mod/time/start", body).thenApply(json -> {
			orderId = ticket;
			server = currentServer;
			apply(json);
			if (running) {
				state = State.RUNNING;
			}
			onActivityQuiet();
			return json;
		});
	}

	// ── Pause / Fortsetzen ──────────────────────────────────────────────────

	private void checkIdle() {
		if (state != State.RUNNING || !ownedByMod()) {
			return;
		}
		if (shouldPause(System.currentTimeMillis() - lastActivityMillis, idleStopSeconds)) {
			pause();
		}
	}

	/** Pause, sobald so lange keine Aktivität war wie der Server vorgibt (Standard 5 min). */
	static boolean shouldPause(long idleMillis, int idleStopSeconds) {
		return idleMillis >= idleStopSeconds * 1000L;
	}

	private void pause() {
		long idle = Math.max(0, (System.currentTimeMillis() - lastActivityMillis) / 1000);
		beforeStop.run();
		JsonObject body = stopBody(null);
		body.addProperty("auto", "idle");
		body.addProperty("idleSeconds", idle);
		sendStop(body).thenAccept(changed -> {
			if (state != State.RUNNING || running) {
				return; // inzwischen gestoppt – oder der Server war nicht erreichbar: beim nächsten Check erneut
			}
			state = State.PAUSED;
			// erst nach echter neuer Aktivität fortsetzen (nicht durch die letzte Bewegung vor der Pause)
			resumeBlockedUntil = System.currentTimeMillis() + 2_000;
			Chat.info(Component.literal("Stempeluhr pausiert – keine Aktivität. Läuft weiter, sobald du dich bewegst."));
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> SystemToast.add(mc.getToastManager(), new SystemToast.SystemToastId(5000L),
				Component.literal("Stempeluhr pausiert"), Component.literal("Keine Aktivität · " + orderId)));
		}).join();
	}

	private void resume() {
		String ticket = orderId;
		String current = Servers.current();
		if (ticket == null || current == null || !busy.compareAndSet(false, true)) {
			return;
		}
		sendStart(ticket, current)
			.thenAccept(json -> Chat.info(Component.literal("Stempeluhr läuft weiter · ").append(Chat.highlight(ticket)).append(".")))
			.exceptionally(error -> {
				resumeBlockedUntil = System.currentTimeMillis() + RESUME_RETRY_MILLIS; // nicht bei jedem Schritt erneut
				return report(error);
			})
			.whenComplete((ok, error) -> busy.set(false));
	}

	// ── /img timer stop ─────────────────────────────────────────────────────

	/** Sofort ausstempeln (ohne Fenster; Grund automatisch mit Ticket). Ist die Uhr pausiert: einfach aus. */
	public void requestStop() {
		if (!auth.isLoggedIn()) {
			Chat.info("Du bist nicht eingestempelt.");
			return;
		}
		refresh().thenRun(() -> {
			if (running) {
				stop(orderId != null ? "Gebaut an " + orderId + " (Mod)" : "Ausgestempelt in der Mod");
			} else if (state == State.PAUSED) {
				state = State.OFF;
				Chat.info(Component.literal("Stempeluhr aus (war pausiert)."));
			} else {
				Chat.info("Du bist nicht eingestempelt.");
			}
		}).exceptionally(this::report);
	}

	private void stop(String reason) {
		beforeStop.run();
		JsonObject body = stopBody(reason);
		state = State.OFF;
		sendStop(body).thenAccept(result -> {
			if (result != null) {
				Chat.info(Component.literal("Ausgestempelt").append(result).append("."));
			}
		});
	}

	private JsonObject stopBody(String reason) {
		JsonObject body = new JsonObject();
		body.addProperty("eventId", UUID.randomUUID().toString());
		if (reason != null) {
			body.addProperty("reason", reason);
		}
		if (orderId != null) {
			body.addProperty("orderId", orderId);
		}
		return body;
	}

	/** @return „ · 1 h 5 min“ bei einer echten Änderung, {@code null} sonst bzw. bei Fehlern */
	private CompletableFuture<String> sendStop(JsonObject body) {
		if (!busy.compareAndSet(false, true)) {
			return CompletableFuture.completedFuture(null);
		}
		return auth.authorized("POST", "/mod/time/stop", body)
			.thenApply(result -> {
				boolean changed = result.has("changed") && result.get("changed").getAsBoolean();
				clearLocal();
				if (!changed) {
					return null;
				}
				return result.has("durationSeconds") ? " · " + formatDuration(result.get("durationSeconds").getAsLong()) : "";
			})
			.exceptionally(error -> {
				report(error);
				return null;
			})
			.whenComplete((ok, error) -> busy.set(false));
	}

	private synchronized void clearLocal() {
		running = false;
		sessionId = 0;
		source = null;
		startedAt = null;
		cancelHeartbeat();
	}

	// ── Verlassen ───────────────────────────────────────────────────────────

	/** Server verlassen: eigene Schicht sofort beenden, keine automatische Fortsetzung. */
	public void onDisconnect() {
		boolean owned = state == State.RUNNING && ownedByMod();
		state = State.OFF;
		if (owned) {
			scheduler.execute(this::stopLeft);
		}
	}

	/** Spiel wird geschlossen: kurz versuchen auszustempeln, sonst greift der Heartbeat-Timeout. */
	public void onClientStopping() {
		boolean owned = state == State.RUNNING && ownedByMod();
		state = State.OFF;
		if (!owned) {
			return;
		}
		try {
			CompletableFuture.runAsync(this::stopLeft, scheduler).get(3, TimeUnit.SECONDS);
		} catch (Exception ignored) {
			// Server schließt die Schicht nach 5 min ohne Heartbeat selbst
		}
	}

	private void stopLeft() {
		beforeStop.run();
		JsonObject body = stopBody(null);
		body.addProperty("auto", "left");
		body.addProperty("idleSeconds", 0);
		sendStop(body).join();
	}

	// ── Heartbeat ───────────────────────────────────────────────────────────

	private synchronized void scheduleHeartbeat() {
		if (heartbeat != null && !heartbeat.isDone()) {
			return;
		}
		heartbeat = scheduler.scheduleAtFixedRate(this::sendHeartbeat, heartbeatSeconds, heartbeatSeconds, TimeUnit.SECONDS);
	}

	private synchronized void cancelHeartbeat() {
		if (heartbeat != null) {
			heartbeat.cancel(false);
			heartbeat = null;
		}
	}

	private void sendHeartbeat() {
		if (!ownedByMod() || !auth.isLoggedIn()) {
			return;
		}
		JsonObject body = new JsonObject();
		body.addProperty("sessionId", sessionId);
		auth.authorized("POST", "/mod/time/heartbeat", body)
			.thenAccept(json -> {
				boolean stillRunning = json.has("running") && json.get("running").getAsBoolean();
				if (!stillRunning) {
					clearLocal();
					state = State.OFF;
					Chat.info("Deine Schicht wurde beendet (im Web ausgestempelt oder Verbindung zu lange weg).");
				}
			})
			.exceptionally(error -> null); // einzelne verpasste Heartbeats sind egal
	}

	// ── Anzeige ─────────────────────────────────────────────────────────────

	private String since() {
		return startedAt == null ? "–" : TIME.format(startedAt);
	}

	static String formatDuration(long seconds) {
		long h = seconds / 3600;
		long m = (seconds % 3600) / 60;
		return h > 0 ? h + " h " + m + " min" : m + " min";
	}

	private Void report(Throwable error) {
		Chat.error(AuthManager.describe(error));
		return null;
	}
}
