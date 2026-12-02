package net.clanimg.blueprint.tracking;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.plot.Cell;
import net.clanimg.blueprint.plot.PlotGrid;
import net.clanimg.blueprint.plot.PlotId;
import net.clanimg.blueprint.plot.PlotInfoParser.PlotInfo;
import net.clanimg.blueprint.timer.TimerManager;
import net.clanimg.blueprint.util.Chat;
import net.clanimg.blueprint.util.Servers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Block-Tracking auf opsucht.net (Prompt §4.1/§4.2).
 *
 * <ol>
 *   <li>Eigene Aktion (Block setzen/abbauen) wird vorgemerkt – erfasst wird erst, wenn der Server den
 *       Block bestätigt (Block-Update, siehe ClientLevelMixin), nie die reine Client-Vorhersage.</li>
 *   <li>Liegt die Stelle auf dem Plot eines eigenen Tickets (inkl. gelernter Teile zusammengelegter
 *       Plots) → zählen. Unbekannte Stelle → Ereignis zwischenspeichern, einmal {@code /plot info};
 *       gleicher Plot (ID oder Besitzer + Erstellungsdatum) → Teil der Gruppe lernen + melden, sonst „fremd“.</li>
 *   <li>Der eigene Auftragsplot wird pro Sitzung einmal per {@code /plot info} bestätigt (Kalibrierung des
 *       Rasters). Weicht die ID ab, wird dort nicht getrackt.</li>
 * </ol>
 * Getrackt wird nur bei laufender Stempeluhr; im Modus „auto“ startet sie beim ersten Block am Auftragsplot.
 */
public final class BlockTracker {
	private static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");
	private static final long PENDING_MILLIS = 3_000;
	private static final int MAX_CACHED_PER_CELL = 200;

	private enum Status { FOREIGN, NONE, CALIBRATION_FAILED }

	private record Pending(String action, BlockState previous, long at) {
	}

	private final AuthManager auth;
	private final TimerManager timer;
	private final PlotInfoRequester plotInfo = new PlotInfoRequester();
	private final BlockUploader uploader;
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "IMG Blueprint Tracking");
		t.setDaemon(true);
		return t;
	});

	private volatile TicketPlots plots = TicketPlots.EMPTY;
	private final Map<BlockPos, Pending> pending = new HashMap<>();
	private final Map<Cell, Status> cellStatus = new HashMap<>();
	private final Map<Cell, String> confirmedBase = new HashMap<>();      // Basis-Zelle → Ticket (bestätigt)
	private final Map<String, PlotInfo> reference = new HashMap<>();      // Ticket → /plot info des Auftragsplots
	private final Map<Cell, List<JsonObject>> waiting = new HashMap<>();  // Ereignisse bis /plot info antwortet
	private Cell asking;
	private boolean warnedCalibration;

	public BlockTracker(AuthManager auth, TimerManager timer, Path queueFile) {
		this.auth = auth;
		this.timer = timer;
		this.uploader = new BlockUploader(auth, queueFile);
		scheduler.scheduleAtFixedRate(uploader::flush, 5, 5, TimeUnit.SECONDS);
		scheduler.scheduleAtFixedRate(this::housekeeping, 1, 1, TimeUnit.SECONDS);
	}

	public PlotInfoRequester plotInfo() {
		return plotInfo;
	}

	// ── Daten ───────────────────────────────────────────────────────────────

	/** Plots der eigenen Tickets laden (nach Login, beim Betreten von opsucht.net). */
	public void refresh() {
		if (!auth.isLoggedIn()) {
			return;
		}
		auth.authorized("GET", "/mod/plots", null)
			.thenAccept(json -> {
				TicketPlots loaded = TicketPlots.parse(json);
				synchronized (this) {
					plots = loaded;
					cellStatus.clear();
					confirmedBase.clear();
					waiting.clear();
				}
			})
			.exceptionally(error -> {
				LOG.warn("Plots konnten nicht geladen werden: {}", AuthManager.describe(error));
				return null;
			});
	}

	// ── Aktionen des Spielers ───────────────────────────────────────────────

	/** Rechtsklick mit Block in der Hand: beide möglichen Zielpositionen vormerken. */
	public synchronized void onPlaceAttempt(ClientLevel level, BlockHitResult hit) {
		if (!active()) {
			return;
		}
		long now = System.currentTimeMillis();
		BlockPos clicked = hit.getBlockPos();
		if (level.getBlockState(clicked).canBeReplaced()) {
			pending.put(clicked.immutable(), new Pending("place", null, now));
		}
		pending.put(clicked.relative(hit.getDirection()).immutable(), new Pending("place", null, now));
	}

	/** Abgebaut (Client-Vorhersage) – Bestätigung kommt mit dem Block-Update des Servers. */
	public synchronized void onBreak(BlockPos pos, BlockState previous) {
		if (!active()) {
			return;
		}
		pending.put(pos.immutable(), new Pending("break", previous, System.currentTimeMillis()));
	}

	/** Block-Update vom Server (aus dem Mixin, Render-Thread). */
	public synchronized void onServerBlockState(ClientLevel level, BlockPos pos, BlockState state) {
		if (pending.isEmpty()) {
			return;
		}
		Pending action = pending.get(pos);
		if (action == null || System.currentTimeMillis() - action.at() > PENDING_MILLIS) {
			return;
		}
		boolean placed = action.action().equals("place") && !state.isAir();
		boolean broken = action.action().equals("break") && (state.isAir() || !state.getFluidState().isEmpty());
		if (!placed && !broken) {
			return;
		}
		pending.remove(pos);
		BlockState recorded = placed ? state : action.previous();
		if (recorded == null || recorded.isAir()) {
			return;
		}
		JsonObject event = new JsonObject();
		event.addProperty("action", placed ? "place" : "break");
		event.addProperty("state", BlockStateParser.serialize(recorded));
		event.addProperty("x", pos.getX());
		event.addProperty("y", pos.getY());
		event.addProperty("z", pos.getZ());
		event.addProperty("world", level.dimension().identifier().toString());
		event.addProperty("ts", System.currentTimeMillis());
		classify(pos.getX(), pos.getZ(), event);
	}

	private boolean active() {
		return auth.isLoggedIn() && Servers.OPSUCHT.equals(Servers.current()) && !plots.isEmpty();
	}

	// ── Zuordnung ───────────────────────────────────────────────────────────

	private void classify(int x, int z, JsonObject event) {
		String area = plots.defaultArea();
		PlotGrid grid = plots.grid(area);
		Cell cell = grid.cell(x, z);
		Optional<TicketPlots.Ticket> ticket = plots.ticketAt(area, x, z);
		if (ticket.isPresent()) {
			TicketPlots.Ticket t = ticket.get();
			boolean baseCell = cell.equals(t.baseCell());
			if (!baseCell || confirmedBase.containsKey(cell)) {
				count(t, event);
				return;
			}
			if (cellStatus.get(cell) == Status.CALIBRATION_FAILED) {
				return;
			}
		} else {
			Status status = cellStatus.get(cell);
			if (status != null) {
				return; // fremd / kein Plot
			}
		}
		// unbekannt oder Auftragsplot noch unbestätigt → zwischenspeichern und einmal /plot info fragen
		List<JsonObject> list = waiting.computeIfAbsent(cell, c -> new ArrayList<>());
		if (list.size() < MAX_CACHED_PER_CELL) {
			list.add(event);
		}
		ask(cell);
	}

	private void ask(Cell cell) {
		if (asking != null) {
			return;
		}
		plotInfo.request().ifPresent(future -> {
			asking = cell;
			future.thenAccept(info -> {
				synchronized (this) {
					asking = null;
					resolve(cell, info);
				}
			});
		});
	}

	/** Antwort von /plot info für die Zelle, auf der gerade gebaut wurde. */
	private void resolve(Cell cell, Optional<PlotInfo> answer) {
		List<JsonObject> cached = waiting.remove(cell);
		if (answer.isEmpty()) {
			cellStatus.put(cell, Status.NONE); // normaler Weg / kein Plot / Format unbekannt
			return;
		}
		PlotInfo info = answer.get();
		String area = info.area() != null ? info.area() : plots.defaultArea();
		String myName = Minecraft.getInstance().getUser().getName();
		TicketPlots.Ticket match = null;
		for (TicketPlots.Ticket t : plots.tickets()) {
			if (!t.area().equals(area)) {
				continue;
			}
			PlotInfo ref = reference.get(t.orderId());
			if (info.id().equals(t.plotId()) || (ref != null && info.samePlotAs(ref))) {
				match = t;
				break;
			}
		}
		// Kalibrierung: auf einer Plotfläche muss die gemeldete ID zur berechneten passen
		// (Ausnahme: zusammengelegter Teil, der die ID des Auftragsplots meldet)
		boolean onPlot = cell.kind().equals(Cell.PLOT);
		PlotId computed = onPlot ? new PlotId(cell.i(), cell.j()) : null;
		if (onPlot && !info.id().equals(computed) && (match == null || !info.id().equals(match.plotId()))) {
			cellStatus.put(cell, Status.CALIBRATION_FAILED);
			if (!warnedCalibration) {
				warnedCalibration = true;
				Chat.error("Plot-Raster passt nicht (berechnet " + computed + ", Server " + info.id() + ") – hier wird nicht getrackt.");
			}
			return;
		}
		if (match == null || !info.canBuild(myName)) {
			cellStatus.put(cell, Status.FOREIGN);
			return;
		}
		if (cell.equals(match.baseCell()) || info.id().equals(computed)) {
			reference.putIfAbsent(match.orderId(), info);
		}
		if (cell.equals(match.baseCell())) {
			confirmedBase.put(cell, match.orderId());
		} else if (match.cells().add(cell)) {
			reportGroupCell(match, cell);
		}
		if (cached != null) {
			for (JsonObject event : cached) {
				count(match, event);
			}
		}
	}

	private void reportGroupCell(TicketPlots.Ticket ticket, Cell cell) {
		JsonObject body = new JsonObject();
		body.addProperty("orderId", ticket.orderId());
		body.addProperty("area", ticket.area());
		body.addProperty("kind", cell.kind());
		body.addProperty("i", cell.i());
		body.addProperty("j", cell.j());
		auth.authorized("POST", "/mod/plot-group", body).exceptionally(error -> {
			LOG.warn("Plot-Teil {} nicht übernommen: {}", cell, AuthManager.describe(error));
			return null;
		});
	}

	/** Ereignis am Auftragsplot: nur mit laufender Stempeluhr (im Modus „auto“ startet sie jetzt). */
	private void count(TicketPlots.Ticket ticket, JsonObject event) {
		if (!timer.isRunning() && !timer.autoStart(ticket.orderId())) {
			return;
		}
		timer.onOrderPlotActivity();
		uploader.add(ticket.orderId(), ticket.area(), event);
	}

	// ── Laufend ─────────────────────────────────────────────────────────────

	private void housekeeping() {
		plotInfo.tick();
		synchronized (this) {
			long now = System.currentTimeMillis();
			Iterator<Map.Entry<BlockPos, Pending>> it = pending.entrySet().iterator();
			while (it.hasNext()) {
				if (now - it.next().getValue().at() > PENDING_MILLIS) {
					it.remove();
				}
			}
		}
		// Anwesenheit am Auftragsplot für den Auto-Stopp (§5.3)
		Minecraft mc = Minecraft.getInstance();
		var player = mc.player;
		if (player != null && active()) {
			BlockPos at = player.blockPosition();
			if (plots.ticketAt(plots.defaultArea(), at.getX(), at.getZ()).isPresent()) {
				timer.onOrderPlotPresence();
			}
		}
	}

	/** Beim Verlassen des Servers: Sitzungswissen verwerfen (Plot-Bestätigung gilt pro Sitzung). */
	public synchronized void onDisconnect() {
		pending.clear();
		cellStatus.clear();
		confirmedBase.clear();
		waiting.clear();
		asking = null;
		uploader.flush();
	}

	public int queued() {
		return uploader.pending();
	}
}
