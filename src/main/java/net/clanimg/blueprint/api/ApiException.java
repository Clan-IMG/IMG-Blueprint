package net.clanimg.blueprint.api;

/** Fehler der IMG-API mit festem {@code code} (z.&nbsp;B. {@code token_expired}), damit die Mod gezielt reagiert. */
public final class ApiException extends RuntimeException {
	private final int status;
	private final String code;

	public ApiException(int status, String code, String message) {
		super(message);
		this.status = status;
		this.code = code == null ? "" : code;
	}

	public int status() {
		return status;
	}

	public String code() {
		return code;
	}

	/** Anmeldung ist endgültig weg (gesperrt, entknüpft, kein Team mehr) – lokal abmelden. */
	public boolean isFatalAuth() {
		return switch (code) {
			case "token_reused", "uuid_mismatch", "not_team", "banned", "device_revoked" -> true;
			default -> false;
		};
	}
}
