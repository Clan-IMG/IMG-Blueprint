package net.clanimg.blueprint.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class ServersTest {
	@Test
	void recognisesOpsuchtAndClanServers() {
		assertEquals(Servers.OPSUCHT, Servers.classify("opsucht.net"));
		assertEquals(Servers.OPSUCHT, Servers.classify("Play.OpSucht.net:25565"));
		assertEquals(Servers.CLAN, Servers.classify("mc.clan-img.net"));
		assertEquals(Servers.CLAN, Servers.classify("mc2.clan-img.net."));
		assertNull(Servers.classify("opsucht.net.evil.com"));
		assertNull(Servers.classify("dash.clan-img.net"));
		assertNull(Servers.classify(null));
	}
}
