package net.clanimg.blueprint.tracking;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.clanimg.blueprint.plot.PlotInfoParser;
import net.clanimg.blueprint.plot.PlotInfoParser.PlotInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Führt {@code /plot info} aus und liest die Antwort mit (Prompt §4.1).
 *
 * <ul>
 *   <li>höchstens 1 Anfrage alle 10 s und nie zwei gleichzeitig (Regeln von opsucht.net),</li>
 *   <li>nur aktiv, wenn die Mod selbst gefragt hat (3 s Fenster),</li>
 *   <li>die Antwortzeilen werden aus dem Chat gefiltert (kein Spam).</li>
 * </ul>
 * Keine Antwort im Fenster = kein Plot (z. B. normaler Weg).
 */
public final class PlotInfoRequester {
	private static final long MIN_INTERVAL_MILLIS = 10_000;
	private static final long WINDOW_MILLIS = 3_000;

	private CompletableFuture<Optional<PlotInfo>> pending;
	private long windowEnd;
	private long lastRequest;
	private boolean inBlock;
	private boolean sawBlock;
	private final List<String> lines = new ArrayList<>();

	/** Darf gerade gefragt werden? */
	public synchronized boolean ready() {
		return pending == null && System.currentTimeMillis() - lastRequest >= MIN_INTERVAL_MILLIS;
	}

	/** Sendet {@code /plot info}; leer, wenn gerade nicht erlaubt (Rate-Limit). */
	public synchronized Optional<CompletableFuture<Optional<PlotInfo>>> request() {
		Minecraft mc = Minecraft.getInstance();
		if (!ready() || mc.getConnection() == null) {
			return Optional.empty();
		}
		long now = System.currentTimeMillis();
		lastRequest = now;
		windowEnd = now + WINDOW_MILLIS;
		inBlock = false;
		sawBlock = false;
		lines.clear();
		pending = new CompletableFuture<>();
		CompletableFuture<Optional<PlotInfo>> result = pending;
		mc.execute(() -> {
			var connection = mc.getConnection();
			if (connection != null) {
				connection.sendCommand("plot info");
			}
		});
		return Optional.of(result);
	}

	/**
	 * Aus {@code ClientReceiveMessageEvents.ALLOW_GAME}: {@code false} = Zeile nicht im Chat anzeigen.
	 * Der Server kann den Block als eine mehrzeilige oder als mehrere Nachrichten senden.
	 */
	public synchronized boolean allowMessage(Component message) {
		if (pending == null) {
			return true;
		}
		boolean hide = false;
		for (String line : message.getString().split("\n")) {
			if (PlotInfoParser.isDelimiter(line)) {
				hide = true;
				if (!inBlock && !sawBlock) {
					inBlock = true;
				} else if (inBlock) {
					inBlock = false;
					sawBlock = true;
					finish(PlotInfoParser.parse(lines));
					return false;
				}
			} else if (inBlock) {
				lines.add(line);
				hide = true;
			}
		}
		return !hide;
	}

	/** Regelmäßig aufrufen: Fenster abgelaufen → keine (oder unvollständige) Antwort. */
	public synchronized void tick() {
		if (pending != null && System.currentTimeMillis() > windowEnd) {
			finish(inBlock ? PlotInfoParser.parse(lines) : Optional.empty());
		}
	}

	private void finish(Optional<PlotInfo> info) {
		CompletableFuture<Optional<PlotInfo>> done = pending;
		pending = null;
		inBlock = false;
		lines.clear();
		if (done != null) {
			// außerhalb dieses Locks weiterreichen – der Empfänger sperrt den BlockTracker
			CompletableFuture.runAsync(() -> done.complete(info));
		}
	}
}
