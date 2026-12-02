package net.clanimg.blueprint.plot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Gleiche Fälle wie tests/test_mod_plots.py in der API – Mod und Server müssen identisch rechnen. */
class PlotGridTest {
	private final PlotGrid g = PlotGrid.PLOTWELT;

	@Test
	void constants() {
		assertEquals(43, g.size());
		assertEquals(5, g.pathLower());
		assertEquals(37, g.pathEnd());
	}

	@Test
	void aroundZero() {
		assertNull(g.plotId(0, 10));
		assertNull(g.plotId(5, 10));
		assertEquals(new PlotId(1, 1), g.plotId(6, 6));
		assertEquals(new PlotId(1, 1), g.plotId(37, 37));
		assertNull(g.plotId(38, 10));
		assertEquals(new PlotId(2, 1), g.plotId(49, 6));
	}

	@Test
	void negativeCoordinates() {
		assertNull(g.plotId(-1, 10));
		assertNull(g.plotId(-5, 10));
		assertEquals(new PlotId(0, 1), g.plotId(-6, 6));
		assertEquals(new PlotId(0, 1), g.plotId(-37, 6));
		assertNull(g.plotId(-38, 6));
		assertNull(g.plotId(-43, 6));
		assertEquals(new PlotId(-1, -1), g.plotId(-49, -49));
		assertEquals(new PlotId(-1, -1), g.plotId(-80, -80));
		assertNull(g.plotId(-81, -80));
	}

	@Test
	void roadMiddle() {
		assertNull(g.plotId(43, 20));
		assertNull(g.plotId(20, 43));
	}

	@Test
	void boundsMatchIds() {
		for (PlotId id : new PlotId[] {new PlotId(1, 1), new PlotId(0, 0), new PlotId(-1, -1), new PlotId(356, 252), new PlotId(-12, 7)}) {
			int minX = g.minX(id);
			int minZ = g.minZ(id);
			assertEquals(id, g.plotId(minX, minZ));
			assertEquals(id, g.plotId(minX + 31, minZ + 31));
			assertNull(g.plotId(minX - 1, minZ));
			assertTrue(g.contains(id, minX + 31, minZ));
			assertFalse(g.contains(id, minX + 32, minZ));
		}
	}

	@Test
	void cellsAndRoadSegmentsMatchApi() {
		assertEquals(new Cell(Cell.ROAD_X, 1, 1), g.cell(40, 20));
		assertEquals(new Cell(Cell.ROAD_X, 0, 1), g.cell(2, 20));
		assertEquals(new Cell(Cell.ROAD_X, 0, 1), g.cell(-3, 20));
		assertEquals(new Cell(Cell.ROAD_X, -1, 1), g.cell(-43, 20));
		assertEquals(new Cell(Cell.ROAD_Z, 1, 1), g.cell(20, 40));
		assertEquals(new Cell(Cell.CROSSING, 1, 1), g.cell(40, 40));
		assertEquals(new Cell(Cell.PLOT, 1, 1), g.cell(20, 20));
	}

	@Test
	void mergedGroup() {
		java.util.Set<Cell> cells = java.util.Set.of(new Cell(Cell.PLOT, 1, 1), new Cell(Cell.PLOT, 2, 1));
		assertTrue(g.inGroup(20, 20, cells));
		assertTrue(g.inGroup(40, 20, cells));   // Weg zwischen zwei Gruppen-Plots
		assertFalse(g.inGroup(20, 40, cells));
		assertFalse(g.inGroup(40, 40, cells));  // Kreuzung braucht alle vier
		java.util.Set<Cell> withRoad = new java.util.HashSet<>(cells);
		withRoad.add(new Cell(Cell.ROAD_Z, 1, 1));
		assertTrue(g.inGroup(20, 40, withRoad));
	}

	@Test
	void parseId() {
		assertEquals(new PlotId(356, 252), PlotId.parse("356;252"));
		assertEquals(new PlotId(-1, -1), PlotId.parse(" -1;-1 "));
		assertNull(PlotId.parse("1,2"));
		assertEquals("-1;5", new PlotId(-1, 5).toString());
	}
}
