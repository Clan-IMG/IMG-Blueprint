package net.clanimg.blueprint.bank;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class BankAccessTest {
	@Test
	void onlyOrgaRoleOpensTheBank() {
		assertTrue(BankAccess.hasOrgaRole(JsonParser.parseString("{\"roles\":{\"team\":true,\"orga\":true}}").getAsJsonObject()));
		assertFalse(BankAccess.hasOrgaRole(JsonParser.parseString("{\"roles\":{\"team\":true,\"orga\":false}}").getAsJsonObject()));
		assertFalse(BankAccess.hasOrgaRole(JsonParser.parseString("{\"roles\":{\"team\":true}}").getAsJsonObject()));
		assertFalse(BankAccess.hasOrgaRole(JsonParser.parseString("{}").getAsJsonObject()));
	}
}
