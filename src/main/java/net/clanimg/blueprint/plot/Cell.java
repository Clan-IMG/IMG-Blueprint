package net.clanimg.blueprint.plot;

import java.util.List;

/**
 * Teil einer Plot-Gruppe (Prompt §4.1, zusammengelegte Plots): eine Plotfläche oder ein Wegstück.
 * Gleiche Schlüssel wie in der API ({@code order_plot_cells.kind/ci/cj}).
 */
public record Cell(String kind, int i, int j) {
	public static final String PLOT = "plot";
	public static final String ROAD_X = "x";
	public static final String ROAD_Z = "z";
	public static final String CROSSING = "xz";

	/** Plots, zwischen denen dieses Wegstück liegt. */
	public List<Cell> neighbourPlots() {
		return switch (kind) {
			case ROAD_X -> List.of(new Cell(PLOT, i, j), new Cell(PLOT, i + 1, j));
			case ROAD_Z -> List.of(new Cell(PLOT, i, j), new Cell(PLOT, i, j + 1));
			case CROSSING -> List.of(new Cell(PLOT, i, j), new Cell(PLOT, i + 1, j), new Cell(PLOT, i, j + 1), new Cell(PLOT, i + 1, j + 1));
			default -> List.of();
		};
	}

	@Override
	public String toString() {
		return kind + " " + i + ";" + j;
	}
}
