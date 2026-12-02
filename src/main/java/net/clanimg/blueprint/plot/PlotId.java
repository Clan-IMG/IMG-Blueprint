package net.clanimg.blueprint.plot;

/** Plot-ID wie bei PlotSquared, z. B. {@code 356;252}. */
public record PlotId(int x, int z) {
	public static PlotId parse(String value) {
		if (value == null) {
			return null;
		}
		String[] parts = value.trim().split(";");
		if (parts.length != 2) {
			return null;
		}
		try {
			return new PlotId(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	@Override
	public String toString() {
		return x + ";" + z;
	}
}
