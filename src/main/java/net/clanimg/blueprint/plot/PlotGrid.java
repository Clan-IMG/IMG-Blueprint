package net.clanimg.blueprint.plot;

/**
 * Plot-Raster von PlotSquared ({@code SquarePlotManager.getPlotId}) – identisch zur API
 * ({@code src/app/mod/plots.py}). Rastermaß = Plotgröße + Wegbreite, Weg-Anteil „unten“ =
 * floor(Weg/2) (bei gerader Breite Weg/2 − 1). Java schneidet bei der Division zur Null ab,
 * deshalb gibt es auf der negativen Seite eine Plot-ID 0.
 */
public record PlotGrid(int plotSize, int roadWidth, int offsetX, int offsetZ) {
	public static final PlotGrid PLOTWELT = new PlotGrid(32, 11, 0, 0);

	public int size() {
		return plotSize + roadWidth;
	}

	public int pathLower() {
		if (roadWidth == 0) {
			return -1;
		}
		return roadWidth % 2 == 0 ? roadWidth / 2 - 1 : roadWidth / 2;
	}

	public int pathEnd() {
		return roadWidth == 0 ? plotSize : pathLower() + plotSize;
	}

	/** Plot-ID an Block-Koordinaten oder {@code null} auf dem Weg. */
	public PlotId plotId(int x, int z) {
		int size = size();
		int rx = x - offsetX;
		int rz = z - offsetZ;
		int idx;
		int idz;
		if (rx < 0) {
			idx = rx / size;
			rx = size + rx % size;
		} else {
			idx = rx / size + 1;
			rx = rx % size;
		}
		if (rz < 0) {
			idz = rz / size;
			rz = size + rz % size;
		} else {
			idz = rz / size + 1;
			rz = rz % size;
		}
		int lower = pathLower();
		int end = pathEnd();
		boolean road = rx <= lower || rx > end || rz <= lower || rz > end;
		return road ? null : new PlotId(idx, idz);
	}

	/** Index der Rasterzelle und Position darin (wie {@code _axis} in der API). */
	private int[] axis(int value) {
		int size = size();
		if (value < 0) {
			return new int[] {value / size, size + value % size};
		}
		return new int[] {value / size + 1, value % size};
	}

	/** Auf dem Weg dieser Achse: {unterer, oberer} Nachbar-Plotindex, sonst {@code null}. */
	private int[] roadNeighbours(int value) {
		int[] a = axis(value);
		if (a[1] <= pathLower()) {
			return new int[] {a[0] - 1, a[0]};
		}
		if (a[1] > pathEnd()) {
			return new int[] {a[0], a[0] + 1};
		}
		return null;
	}

	/**
	 * Zelle an (x, z): {@code plot i;j} auf einer Plotfläche, sonst das Wegstück –
	 * {@code x} zwischen i;j und i+1;j, {@code z} zwischen i;j und i;j+1, {@code xz} Kreuzung.
	 */
	public Cell cell(int x, int z) {
		PlotId id = plotId(x, z);
		if (id != null) {
			return new Cell(Cell.PLOT, id.x(), id.z());
		}
		int[] nx = roadNeighbours(x - offsetX);
		int[] nz = roadNeighbours(z - offsetZ);
		if (nx != null && nz != null) {
			return new Cell(Cell.CROSSING, nx[0], nz[0]);
		}
		if (nx != null) {
			return new Cell(Cell.ROAD_X, nx[0], axis(z - offsetZ)[0]);
		}
		return new Cell(Cell.ROAD_Z, axis(x - offsetX)[0], nz[0]);
	}

	/** Gehört (x, z) zur Plot-Gruppe? Ein Wegstück auch dann, wenn alle angrenzenden Plots dazugehören. */
	public boolean inGroup(int x, int z, java.util.Set<Cell> cells) {
		Cell cell = cell(x, z);
		if (cells.contains(cell)) {
			return true;
		}
		if (cell.kind().equals(Cell.PLOT)) {
			return false;
		}
		for (Cell neighbour : cell.neighbourPlots()) {
			if (!cells.contains(neighbour)) {
				return false;
			}
		}
		return true;
	}

	/** Kleinste X/Z-Koordinate der Plotfläche (ohne Weg). */
	public int minX(PlotId id) {
		return (id.x() - 1) * size() + pathLower() + 1 + offsetX;
	}

	public int minZ(PlotId id) {
		return (id.z() - 1) * size() + pathLower() + 1 + offsetZ;
	}

	/** Liegt (x, z) auf der Plotfläche dieser ID? */
	public boolean contains(PlotId id, int x, int z) {
		int minX = minX(id);
		int minZ = minZ(id);
		return x >= minX && x < minX + plotSize && z >= minZ && z < minZ + plotSize;
	}
}
