package net.clanimg.blueprint.tracking;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.clanimg.blueprint.plot.Cell;
import net.clanimg.blueprint.plot.PlotGrid;
import net.clanimg.blueprint.plot.PlotId;

/** Plots der eigenen Tickets + Raster je Bereich – aus {@code GET /mod/plots}. */
public final class TicketPlots {
	/** Ein Ticket mit eingetragenem Plot und seiner (gelernten) Plot-Gruppe. */
	public record Ticket(String orderId, String area, PlotId plotId, Set<Cell> cells) {
		public Cell baseCell() {
			return new Cell(Cell.PLOT, plotId.x(), plotId.z());
		}
	}

	public static final TicketPlots EMPTY = new TicketPlots("plotwelt", Map.of("plotwelt", PlotGrid.PLOTWELT), List.of());

	private final String defaultArea;
	private final Map<String, PlotGrid> grids;
	private final List<Ticket> tickets;

	private TicketPlots(String defaultArea, Map<String, PlotGrid> grids, List<Ticket> tickets) {
		this.defaultArea = defaultArea;
		this.grids = grids;
		this.tickets = tickets;
	}

	public static TicketPlots parse(JsonObject json) {
		String defaultArea = json.has("defaultArea") ? json.get("defaultArea").getAsString() : "plotwelt";
		Map<String, PlotGrid> grids = new HashMap<>();
		JsonObject areas = json.getAsJsonObject("areas");
		if (areas != null) {
			for (Map.Entry<String, JsonElement> e : areas.entrySet()) {
				JsonObject g = e.getValue().getAsJsonObject();
				grids.put(e.getKey(), new PlotGrid(g.get("plotSize").getAsInt(), g.get("roadWidth").getAsInt(),
					g.get("offsetX").getAsInt(), g.get("offsetZ").getAsInt()));
			}
		}
		grids.putIfAbsent("plotwelt", PlotGrid.PLOTWELT);
		List<Ticket> tickets = new ArrayList<>();
		for (JsonElement t : json.getAsJsonArray("tickets")) {
			JsonObject obj = t.getAsJsonObject();
			PlotId id = PlotId.parse(obj.get("plotId").getAsString());
			if (id == null) {
				continue;
			}
			Set<Cell> cells = ConcurrentHashMap.newKeySet();
			cells.add(new Cell(Cell.PLOT, id.x(), id.z()));
			for (JsonElement c : obj.getAsJsonArray("cells")) {
				JsonObject cell = c.getAsJsonObject();
				cells.add(new Cell(cell.get("kind").getAsString(), cell.get("i").getAsInt(), cell.get("j").getAsInt()));
			}
			tickets.add(new Ticket(obj.get("orderId").getAsString(), obj.get("area").getAsString(), id, cells));
		}
		return new TicketPlots(defaultArea, Map.copyOf(grids), List.copyOf(tickets));
	}

	public String defaultArea() {
		return defaultArea;
	}

	public PlotGrid grid(String area) {
		return grids.getOrDefault(area, PlotGrid.PLOTWELT);
	}

	public boolean isEmpty() {
		return tickets.isEmpty();
	}

	public List<Ticket> tickets() {
		return tickets;
	}

	/** Ticket, zu dessen Plot-Gruppe (x, z) gehört. */
	public Optional<Ticket> ticketAt(String area, int x, int z) {
		PlotGrid grid = grid(area);
		for (Ticket t : tickets) {
			if (t.area().equals(area) && grid.inGroup(x, z, t.cells())) {
				return Optional.of(t);
			}
		}
		return Optional.empty();
	}

	public Optional<Ticket> byPlotId(String area, PlotId id) {
		return tickets.stream().filter(t -> t.area().equals(area) && t.plotId().equals(id)).findFirst();
	}
}
