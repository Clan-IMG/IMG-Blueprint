package net.clanimg.blueprint.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ApiClientTest {
	@Test
	void onlyHttpsExceptLocalhost() {
		assertEquals("https://api.clan-img.net", ApiClient.resolveBaseUrl("https://api.clan-img.net/").toString());
		assertEquals("http://localhost:8000", ApiClient.resolveBaseUrl("http://localhost:8000").toString());
		assertThrows(IllegalArgumentException.class, () -> ApiClient.resolveBaseUrl("http://api.clan-img.net"));
		assertThrows(IllegalArgumentException.class, () -> ApiClient.resolveBaseUrl("ftp://localhost"));
	}

	@Test
	void invalidConfiguredUrlFallsBackToLiveApi() {
		assertEquals(ApiClient.DEFAULT_BASE_URL, new ApiClient("test", "http://unsicher.example").baseUrl().toString());
		assertEquals("https://dev.example", new ApiClient("test", "https://dev.example/").baseUrl().toString());
	}

	@Test
	void pathSegmentEncodes() {
		assertEquals("Notch", ApiClient.pathSegment("Notch"));
		assertEquals("a%20b%2Fc", ApiClient.pathSegment("a b/c"));
	}
}
