package net.clanimg.blueprint.plot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.clanimg.blueprint.plot.PlotInfoParser.PlotInfo;
import org.junit.jupiter.api.Test;

/** Beide Varianten aus Prompt §4.1 (echte Ausgaben von opsucht.net). */
class PlotInfoParserTest {
	static final List<String> VARIANT_A = List.of(
		"———————— INFO ————————",
		"ID: 356;252",
		"Erstellungsdatum: 08.09.2026 03:49",
		"Alias: Keine",
		"Besitzer: Ghost_Skelett",
		"Biom: minecraft:forest",
		"Vertraut: lpLars, .qxezen, Nerox27",
		"Mitglieder: Keine",
		"Verboten: Keine",
		"Flags: leaf-decay: false, iwredstonelimit: 200, mob-cap: 10, use: #signs, entity-cap: 50, iwhopper: 40",
		"Beschreibung: Keine Beschreibung gesetzt.",
		"———————— INFO ————————");

	static final List<String> VARIANT_B = List.of(
		"------------ INFO ------------",
		"ID: -1;-1",
		"Erstellt: 2026-09-20 20:47:08 GMT",
		"Bereich: plotwelt",
		"Besitzer: Server",
		"Biom: minecraft:forest",
		"Darf bauen: true",
		"Bewertung: Keine",
		"Zuletzt gesehen: Nie",
		"Vertraut: Keine",
		"Mitglieder: Keine",
		"Gesperrt: Keine",
		"Flags: weather: CLEAR, leaf-decay: false, block-burn: false, time: 18000, server-plot: true",
		"Beschreibung: Keine Beschreibung gesetzt.",
		"------------ INFO ------------");

	private static List<String> body(List<String> block) {
		assertTrue(PlotInfoParser.isDelimiter(block.get(0)));
		assertTrue(PlotInfoParser.isDelimiter(block.get(block.size() - 1)));
		return block.subList(1, block.size() - 1);
	}

	@Test
	void variantA() {
		PlotInfo info = PlotInfoParser.parse(body(VARIANT_A)).orElseThrow();
		assertEquals(new PlotId(356, 252), info.id());
		assertNull(info.area()); // fehlt → Standardbereich
		assertEquals("Ghost_Skelett", info.owner());
		assertEquals("08.09.2026 03:49", info.created());
		assertEquals(List.of("lpLars", ".qxezen", "Nerox27"), info.trusted());
		assertEquals(List.of(), info.members());
		assertTrue(info.canBuild("lplars"));        // vertraut, Groß-/Kleinschreibung egal
		assertTrue(info.canBuild(".qxezen"));       // Bedrock-Name mit Punkt
		assertTrue(info.canBuild("Ghost_Skelett")); // Besitzer
		assertFalse(info.canBuild("Fremder"));
	}

	@Test
	void variantB() {
		PlotInfo info = PlotInfoParser.parse(body(VARIANT_B)).orElseThrow();
		assertEquals(new PlotId(-1, -1), info.id());
		assertEquals("plotwelt", info.area());
		assertEquals("Server", info.owner());
		assertTrue(info.canBuild("irgendwer")); // „Darf bauen: true“ hat Vorrang
	}

	@Test
	void canBuildFalseWins() {
		PlotInfo info = PlotInfoParser.parse(List.of("ID: 1;1", "Besitzer: Ich", "Darf bauen: false")).orElseThrow();
		assertFalse(info.canBuild("Ich"));
	}

	@Test
	void formattingCodesAndUnknownFormat() {
		assertTrue(PlotInfoParser.parse(List.of("§7ID: §e3;4")).isPresent());
		assertTrue(PlotInfoParser.parse(List.of("Besitzer: X")).isEmpty()); // ID fehlt → kein Tracking
		assertFalse(PlotInfoParser.isDelimiter("Das ist keine INFO-Zeile"));
	}

	@Test
	void mergedPlotsMatchByOwnerAndCreation() {
		PlotInfo a = PlotInfoParser.parse(body(VARIANT_A)).orElseThrow();
		PlotInfo neighbour = new PlotInfo(new PlotId(357, 252), null, a.created(), "ghost_skelett", List.of(), List.of(), null);
		PlotInfo other = new PlotInfo(new PlotId(358, 252), null, "01.01.2026 00:00", "Ghost_Skelett", List.of(), List.of(), null);
		assertTrue(a.samePlotAs(neighbour));
		assertFalse(a.samePlotAs(other));
	}
}
