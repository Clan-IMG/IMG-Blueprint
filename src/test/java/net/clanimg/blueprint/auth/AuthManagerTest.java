package net.clanimg.blueprint.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AuthManagerTest {
	@Test
	void opensOnlyHttpsLinksOnClanImg() {
		assertTrue(AuthManager.safeSiteUrl("https://clan-img.net/link/minecraft?code=K7Q-2MF").isPresent());
		assertTrue(AuthManager.safeSiteUrl("https://dash.clan-img.net/link/minecraft").isPresent());
		assertFalse(AuthManager.safeSiteUrl("http://clan-img.net/link/minecraft").isPresent());
		assertFalse(AuthManager.safeSiteUrl("https://evil-clan-img.net/x").isPresent());
		assertFalse(AuthManager.safeSiteUrl("https://clan-img.net.evil.com/x").isPresent());
		assertFalse(AuthManager.safeSiteUrl("kein link").isPresent());
	}

	@Test
	void credentialsNeverPrintTokens() {
		Credentials creds = new Credentials("geheim-access", "geheim-refresh", 0, 1, "uuid", "Notch");
		assertFalse(creds.toString().contains("geheim"));
		assertTrue(creds.accessExpiresWithin(0));
	}
}
