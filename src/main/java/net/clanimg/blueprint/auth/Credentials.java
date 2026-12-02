package net.clanimg.blueprint.auth;

/**
 * Persönliches Mod-Token (einziges Geheimnis der Mod), gespeichert in
 * {@code config/img_blueprint/credentials.json}. Nie loggen – {@link #toString()} schwärzt alles.
 */
public record Credentials(
	String accessToken,
	String refreshToken,
	long accessExpiresAtMillis,
	long deviceId,
	String minecraftUuid,
	String minecraftName
) {
	/** Access-Token läuft in weniger als {@code marginMillis} ab → vorher erneuern. */
	public boolean accessExpiresWithin(long marginMillis) {
		return System.currentTimeMillis() + marginMillis >= accessExpiresAtMillis;
	}

	public Credentials withTokens(String access, String refresh, long accessExpiresAt) {
		return new Credentials(access, refresh, accessExpiresAt, deviceId, minecraftUuid, minecraftName);
	}

	@Override
	public String toString() {
		return "Credentials[device=" + deviceId + ", minecraft=" + minecraftName + ", tokens=***]";
	}
}
