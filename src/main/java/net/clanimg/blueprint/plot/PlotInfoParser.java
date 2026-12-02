package net.clanimg.blueprint.plot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liest die Antwort von {@code /plot info} auf opsucht.net (PlotSquared, deutsch) – Prompt §4.1.
 *
 * <p>Feldbasiert, Reihenfolge egal; Pflicht ist nur {@code ID}. Erkennt den Block zwischen den beiden
 * „INFO“-Trennlinien – egal ob als eine mehrzeilige oder als mehrere Nachrichten.
 */
public final class PlotInfoParser {
	/** Trennlinie: Striche/Gedankenstriche um „INFO“. */
	private static final Pattern DELIMITER = Pattern.compile("^[\\s\\-—–_=─━]*INFO[\\s\\-—–_=─━]*$");
	private static final Pattern ID = Pattern.compile("^(-?\\d+)\\s*;\\s*(-?\\d+)$");
	private static final Pattern FORMATTING = Pattern.compile("§.");

	/** Feld-Schlüssel (falls opsucht Sprache/Format ändert, hier anpassen). */
	public static final Map<String, List<String>> KEYS = Map.of(
		"id", List.of("ID"),
		"area", List.of("Bereich", "Area"),
		"created", List.of("Erstellt", "Erstellungsdatum", "Created"),
		"owner", List.of("Besitzer", "Owner"),
		"trusted", List.of("Vertraut", "Trusted"),
		"members", List.of("Mitglieder", "Members"),
		"canBuild", List.of("Darf bauen", "Can build"));

	private PlotInfoParser() {
	}

	public static boolean isDelimiter(String line) {
		return DELIMITER.matcher(clean(line)).matches();
	}

	public static String clean(String line) {
		return line == null ? "" : FORMATTING.matcher(line).replaceAll("").trim();
	}

	/** Zeilen zwischen den Trennlinien (ohne diese) → Plot-Info; leer, wenn {@code ID} fehlt. */
	public static Optional<PlotInfo> parse(List<String> lines) {
		Map<String, String> fields = new HashMap<>();
		for (String raw : lines) {
			String line = clean(raw);
			int colon = line.indexOf(':');
			if (colon <= 0) {
				continue;
			}
			String key = line.substring(0, colon).trim();
			String value = line.substring(colon + 1).trim();
			for (Map.Entry<String, List<String>> e : KEYS.entrySet()) {
				for (String alias : e.getValue()) {
					if (alias.equalsIgnoreCase(key)) {
						fields.putIfAbsent(e.getKey(), value);
					}
				}
			}
		}
		Matcher id = ID.matcher(fields.getOrDefault("id", ""));
		if (!id.matches()) {
			return Optional.empty();
		}
		Boolean canBuild = null;
		String build = fields.get("canBuild");
		if (build != null) {
			canBuild = build.equalsIgnoreCase("true") || build.equalsIgnoreCase("ja");
		}
		return Optional.of(new PlotInfo(
			new PlotId(Integer.parseInt(id.group(1)), Integer.parseInt(id.group(2))),
			blankToNull(fields.get("area")),
			blankToNull(fields.get("created")),
			blankToNull(fields.get("owner")),
			names(fields.get("trusted")),
			names(fields.get("members")),
			canBuild));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	/** „lpLars, .qxezen, Nerox27“ → Liste; „Keine“ → leer. */
	static List<String> names(String value) {
		if (value == null || value.isBlank() || value.equalsIgnoreCase("Keine") || value.equalsIgnoreCase("None")) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(result::add);
		return List.copyOf(result);
	}

	/** Ergebnis von {@code /plot info}. */
	public record PlotInfo(
		PlotId id,
		String area,
		String created,
		String owner,
		List<String> trusted,
		List<String> members,
		Boolean canBuildFlag
	) {
		/** Baurecht: {@code Darf bauen}, sonst eigener Name in Besitzer/Vertraut/Mitglieder (oder „*“). */
		public boolean canBuild(String myName) {
			if (canBuildFlag != null) {
				return canBuildFlag;
			}
			String me = myName.toLowerCase(Locale.ROOT);
			if (owner != null && owner.toLowerCase(Locale.ROOT).equals(me)) {
				return true;
			}
			for (String name : concat(trusted, members)) {
				if (name.equals("*") || name.toLowerCase(Locale.ROOT).equals(me)) {
					return true;
				}
			}
			return false;
		}

		/** Gleicher Plot (bei zusammengelegten Plots): gleicher Besitzer + gleiches Erstellungsdatum. */
		public boolean samePlotAs(PlotInfo other) {
			if (other == null) {
				return false;
			}
			if (id.equals(other.id)) {
				return true;
			}
			return owner != null && created != null && owner.equalsIgnoreCase(other.owner) && created.equals(other.created);
		}

		private static List<String> concat(List<String> a, List<String> b) {
			List<String> all = new ArrayList<>(a);
			all.addAll(b);
			return all;
		}
	}
}
