package net.clanimg.blueprint.bank;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class BankAccessTest {
	@Test
	void onlyClanLeaderRoleOpensTheBank() {
		assertTrue(BankAccess.hasLeaderRole(JsonParser.parseString("{\"roles\":{\"team\":true,\"leader\":true,\"orga\":false}}").getAsJsonObject()));
		// Team-Orga ist eine andere Rolle und reicht nicht
		assertFalse(BankAccess.hasLeaderRole(JsonParser.parseString("{\"roles\":{\"team\":true,\"leader\":false,\"orga\":true}}").getAsJsonObject()));
		assertFalse(BankAccess.hasLeaderRole(JsonParser.parseString("{\"roles\":{\"team\":true}}").getAsJsonObject()));
		assertFalse(BankAccess.hasLeaderRole(JsonParser.parseString("{}").getAsJsonObject()));
	}

	@Test
	void retriesUntilTheRoleIsConfirmed() {
		// nach einem Fehlschlag beim Betreten: nach 30 s erneut fragen
		assertFalse(BankAccess.shouldRetry(BankAccess.State.UNKNOWN, false, true, 29_999));
		assertTrue(BankAccess.shouldRetry(BankAccess.State.UNKNOWN, false, true, 30_000));
		// ohne Rolle: selten nachfragen, die Rolle kann inzwischen vergeben sein
		assertFalse(BankAccess.shouldRetry(BankAccess.State.DENIED, false, true, 60_000));
		assertTrue(BankAccess.shouldRetry(BankAccess.State.DENIED, false, true, 5 * 60_000));
		// bestätigt, nicht angemeldet oder schon unterwegs: nichts tun
		assertFalse(BankAccess.shouldRetry(BankAccess.State.ALLOWED, false, true, Long.MAX_VALUE));
		assertFalse(BankAccess.shouldRetry(BankAccess.State.UNKNOWN, false, false, Long.MAX_VALUE));
		assertFalse(BankAccess.shouldRetry(BankAccess.State.UNKNOWN, true, true, Long.MAX_VALUE));
	}
}
