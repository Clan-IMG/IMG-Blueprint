package net.clanimg.blueprint.timer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Duration;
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
 * Stempeluhr der Mod (Prompt §5) – steuert dieselbe Session wie die Stempelkarte im Web.
 *
 * <ul>
 *   <li>Modi (§5.1): {@code auto} (Standard, nur opsucht.net) startet beim ersten Block am Auftragsplot und
 *       stoppt nach 5 min ohne Aktivität oder ohne Anwesenheit am Auftragsplot; {@code start} läuft immer
 *       (z. B. Vorbau), Inaktivität stoppt trotzdem; {@code stop} = aus bis zum nächsten Betreten.</li>
 *   <li>{@code /img timer start|stop}; Ausstempeln mit Pflicht-Grund und optional Ticket.</li>
 *   <li>Heartbeat alle 60 s – bleibt er 5 min aus, schließt der Server selbst.</li>
 *   <li>Auto-Stopp nach 5 min ohne Bau-Aktivität (Blöcke setzen/abbauen) und beim Verlassen des Servers;
 *       die Leerlaufzeit wird nicht bezahlt.</li>
 *   <li>Im Web gestartete Schichten werden angezeigt, aber nie automatisch von der Mod beendet.</li>
 * </ul>
 */
public final class TimerManager {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

	private final AuthManager auth;
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "IMG Blueprint Timer");
		t.setDaemon(true);
		return t;
	});
	private final AtomicBoolean busy = new AtomicBoolean(false);

	/** Modus nach §5.1. */
	public enum Mode { AUTO, MANUAL, OFF }

	private volatile Mode mode = Mode.AUTO;
	private volatile long lastOnOrderPlotMillis = System.currentTimeMillis();
	private volatile long autoStartBlockedUntil;

	private volatile boolean running;
	private volatile long sessionId;
	private volatile String source;
	private volatile Instant startedAt;
	private volatile String orderId;
	private volatile long lastActivityMillis = System.currentTimeMillis();
	private volatile int heartbeatSeconds = 60;
	private volatile int idleStopSeconds = 300;
	private volatile List<String> tickets = List.of();
	private ScheduledFuture<?> heartbeat;

	public TimerManager(AuthManager auth) {
		this.auth = auth;
		scheduler.scheduleAtFixedRate(this::checkIdle, 10, 10, TimeUnit.SECONDS);
	}

	public boolean isRunning() {
		return running;
	}

	/** Bau-Aktivität (Block gesetzt/abgebaut) – hält den Timer am Laufen. */
	public void onActivity() {
		lastActivityMillis = System.currentTimeMillis();
	}

	public Mode mode() {
		return mode;
	}

	/** Spieler steht auf dem Auftragsplot (alle 1 s vom BlockTracker). */
	public void onOrderPlotPresence() {
		lastOnOrderPlotMillis = System.currentTimeMillis();
	}

	/** Bestätigter Block am Auftragsplot. */
	public void onOrderPlotActivity() {
		onActivity();
		onOrderPlotPresence();
	}

	/** Server betreten: nach „stop“ wieder automatisch (§5.1). */
	public void onJoin() {
		if (mode == Mode.OFF) {
			mode = Mode.AUTO;
		}
	}

	/** {@code /img timer auto}. */
	public void setAuto() {
		mode = Mode.AUTO;
		Chat.info(Component.literal("Stempeluhr auf ").append(Chat.highlight("auto"))
			.append(" – startet beim ersten Block an deinem Auftragsplot (nur opsucht.net)."));
	}

	/**
	 * Modus „auto“: beim ersten bestätigten Block am Auftragsplot einstempeln (mit Ticket).
	 * @return true, wenn die Schicht läuft oder gerade startet – dann darf getrackt werden
	 */
	public boolean autoStart(String orderId) {
		if (running) {
			return true;
		}
		if (mode != Mode.AUTO || !Servers.OPSUCHT.equals(Servers.current())
			|| System.currentTimeMillis() < autoStartBlockedUntil || !busy.compareAndSet(false, true)) {
			return busy.get(); // Start läuft bereits → Ereignisse dürfen in die Warteschlange
		}
		onOrderPlotActivity();
		JsonObject body = new JsonObject();
		body.addProperty("eventId", UUID.randomUUID().toString());
		body.addProperty("server", Servers.OPSUCHT);
		body.addProperty("orderId", orderId);
		auth.authorized("POST", "/mod/time/start", body)
			.thenAccept(state -> {
				apply(state);
				Chat.info(Component.literal("Automatisch eingestempelt · Ticket ").append(Chat.highlight(orderId)).append("."));
			})
			.exceptionally(error -> {
				autoStartBlockedUntil = System.currentTimeMillis() + 60_000; // nicht bei jedem Block erneut versuchen
				return report(error);
			})
			.whenComplete((ok, error) -> busy.set(false));
		return true;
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

	private synchronized void apply(JsonObject state) {
		boolean wasRunning = running;
		running = state.has("running") && state.get("running").getAsBoolean();
		if (running) {
			sessionId = state.get("sessionId").getAsLong();
			source = optString(state, "source");
			orderId = optString(state, "orderId");
			String started = optString(state, "startedAt");
			startedAt = started == null ? Instant.now() : Instant.parse(started);
		} else {
			sessionId = 0;
			source = null;
			orderId = null;
			startedAt = null;
		}
		if (state.has("limits")) {
			JsonObject limits = state.getAsJsonObject("limits");
			heartbeatSeconds = Math.max(15, limits.get("heartbeatSeconds").getAsInt());
			idleStopSeconds = Math.max(60, limits.get("idleStopSeconds").getAsInt());
		}
		if (state.has("tickets")) {
			List<String> ids = new ArrayList<>();
			JsonArray array = state.getAsJsonArray("tickets");
			for (JsonElement t : array) {
				ids.add(t.getAsJsonObject().get("orderId").getAsString());
			}
			tickets = List.copyOf(ids);
		}
		if (ownedByMod()) {
			if (!wasRunning) {
				onActivity();
			}
			scheduleHeartbeat();
		} else {
			cancelHeartbeat();
		}
	}

	private static String optString(JsonObject obj, String key) {
		JsonElement value = obj.get(key);
		return value == null || value.isJsonNull() ? null : value.getAsString();
	}

	// ── Starten / Stoppen ───────────────────────────────────────────────────

	public void start() {
		if (!requireLogin()) {
			return;
		}
		String server = Servers.current();
		if (server == null) {
			Chat.error("Die Stempeluhr läuft nur auf opsucht.net oder dem Clan-Server.");
			return;
		}
		if (!busy.compareAndSet(false, true)) {
			return;
		}
		mode = Mode.MANUAL;
		JsonObject body = new JsonObject();
		body.addProperty("eventId", UUID.randomUUID().toString());
		body.addProperty("server", server);
		auth.authorized("POST", "/mod/time/start", body)
			.thenAccept(state -> {
				apply(state);
				if (state.has("changed") && !state.get("changed").getAsBoolean()) {
					Chat.info(Component.literal("Du bist schon eingestempelt – seit ").append(Chat.highlight(since())).append("."));
				} else {
					Chat.info(Component.literal("Eingestempelt um ").append(Chat.highlight(since())).append("."));
				}
			})
			.exceptionally(this::report)
			.whenComplete((ok, error) -> busy.set(false));
	}

	/** {@code /img timer stop}: Fenster mit Grund + Ticket (vorausgewählt: aktuelles Ticket). */
	public void requestStop() {
		if (!requireLogin()) {
			return;
		}
		refresh().thenRun(() -> {
			if (!running) {
				Chat.info("Du bist nicht eingestempelt.");
				return;
			}
			ScreenQueue.open(new StopScreen(this, tickets, orderId));
		}).exceptionally(this::report);
	}

	/** Aus dem Stopp-Fenster. „stop“ = aus bis zum nächsten Betreten des Servers (§5.1). */
	void stop(String reason, String ticket) {
		mode = Mode.OFF;
		JsonObject body = new JsonObject();
		body.addProperty("eventId", UUID.randomUUID().toString());
		body.addProperty("reason", reason);
		if (ticket != null) {
			body.addProperty("orderId", ticket);
		}
		sendStop(body, null);
	}

	private void autoStop(String kind) {
		long idle = Math.max(0, (System.currentTimeMillis() - lastActivityMillis) / 1000);
		JsonObject body = new JsonObject();
		body.addProperty("eventId", UUID.randomUUID().toString());
		body.addProperty("auto", kind);
		body.addProperty("idleSeconds", idle);
		if (orderId != null) {
			body.addProperty("orderId", orderId);
		}
		sendStop(body, kind).join();
	}

	private CompletableFuture<Void> sendStop(JsonObject body, String autoKind) {
		if (!busy.compareAndSet(false, true)) {
			return CompletableFuture.completedFuture(null);
		}
		return auth.authorized("POST", "/mod/time/stop", body)
			.thenAccept(result -> {
				boolean changed = result.has("changed") && result.get("changed").getAsBoolean();
				String duration = changed && result.has("durationSeconds")
					? formatDuration(result.get("durationSeconds").getAsLong())
					: null;
				clearLocal();
				if (!changed) {
					return;
				}
				if ("idle".equals(autoKind)) {
					String message = "Keine Aktivität am Auftrag" + (duration != null ? " · " + duration : "");
					Chat.info(Component.literal("Stempeluhr gestoppt – keine Aktivität. ")
						.append(Chat.suggest("/img timer start", "/img timer start")));
					Minecraft mc = Minecraft.getInstance();
					mc.execute(() -> SystemToast.add(mc.getToastManager(), new SystemToast.SystemToastId(5000L),
						Component.literal("Stempeluhr gestoppt"), Component.literal(message)));
				} else if (autoKind == null) {
					Chat.info(Component.literal("Ausgestempelt").append(duration != null ? " · " + duration : "").append("."));
				}
			})
			.exceptionally(this::report)
			.whenComplete((ok, error) -> busy.set(false));
	}

	private synchronized void clearLocal() {
		running = false;
		sessionId = 0;
		source = null;
		orderId = null;
		startedAt = null;
		cancelHeartbeat();
	}

	// ── Automatik ───────────────────────────────────────────────────────────

	private void checkIdle() {
		if (!ownedByMod()) {
			return;
		}
		long now = System.currentTimeMillis();
		long idleMillis = now - lastActivityMillis;
		boolean awayFromPlot = mode == Mode.AUTO && now - lastOnOrderPlotMillis >= idleStopSeconds * 1000L;
		if (idleMillis >= idleStopSeconds * 1000L || awayFromPlot) {
			autoStop("idle");
		}
	}

	/** Server verlassen: eigene Mod-Schicht sofort beenden (§5.1). */
	public void onDisconnect() {
		if (ownedByMod()) {
			scheduler.execute(() -> autoStop("left"));
		}
	}

	/** Spiel wird geschlossen: kurz versuchen auszustempeln, sonst greift der Heartbeat-Timeout. */
	public void onClientStopping() {
		if (!ownedByMod()) {
			return;
		}
		try {
			CompletableFuture.runAsync(() -> autoStop("left"), scheduler).get(3, TimeUnit.SECONDS);
		} catch (Exception ignored) {
			// Server schließt die Schicht nach 5 min ohne Heartbeat selbst
		}
	}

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
			.thenAccept(state -> {
				boolean stillRunning = state.has("running") && state.get("running").getAsBoolean();
				if (!stillRunning) {
					clearLocal();
					Chat.info("Deine Schicht wurde beendet (im Web ausgestempelt oder Verbindung zu lange weg).");
				}
			})
			.exceptionally(error -> null); // einzelne verpasste Heartbeats sind egal
	}

	// ── Anzeige ─────────────────────────────────────────────────────────────

	public void status() {
		if (!requireLogin()) {
			return;
		}
		refresh().thenRun(() -> {
			if (!running) {
				Chat.info(Component.literal("Nicht eingestempelt · Modus ").append(Chat.highlight(mode.name().toLowerCase()))
					.append(". ").append(Chat.suggest("/img timer start", "/img timer start")));
				return;
			}
			Component line = Component.literal("Eingestempelt seit ").append(Chat.highlight(since()))
				.append(" (" + formatDuration(Duration.between(startedAt, Instant.now()).getSeconds()) + ")")
				.append(orderId != null ? " · Ticket " + orderId : "")
				.append("mod".equals(source) ? "" : " · im Web gestartet");
			Chat.info(line);
		}).exceptionally(this::report);
	}

	private String since() {
		return startedAt == null ? "–" : TIME.format(startedAt);
	}

	static String formatDuration(long seconds) {
		long h = seconds / 3600;
		long m = (seconds % 3600) / 60;
		return h > 0 ? h + " h " + m + " min" : m + " min";
	}

	private boolean requireLogin() {
		if (auth.isLoggedIn()) {
			return true;
		}
		Chat.info(Component.literal("Bitte zuerst ").append(Chat.suggest("/img login", "/img login")).append("."));
		return false;
	}

	private Void report(Throwable error) {
		Chat.error(AuthManager.describe(error));
		return null;
	}
}
