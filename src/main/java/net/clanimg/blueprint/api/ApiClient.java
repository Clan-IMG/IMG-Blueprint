package net.clanimg.blueprint.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.slf4j.LoggerFactory;

/**
 * Schlanker HTTP-Client für {@code https://api.clan-img.net/mod/*}.
 *
 * <p>Die Mod enthält keine Secrets. Nur HTTPS – Ausnahme: {@code localhost} für die Entwicklung.
 * Adresse kommt aus der Umgebung ({@code /img api production|develop}); ein JVM-Argument
 * {@code -Dimg_blueprint.api=…} gilt beim Start vorrangig (lokale Entwicklung).
 */
public final class ApiClient {
	public static final String DEFAULT_BASE_URL = "https://api.clan-img.net";
	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
	private static final int MAX_BODY_BYTES = 64 * 1024;

	private final HttpClient http = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(5))
		.followRedirects(HttpClient.Redirect.NEVER)
		.build();
	private volatile URI baseUrl;
	private final String userAgent;

	public ApiClient(String modVersion, String configuredBaseUrl) {
		this.userAgent = "IMG-Blueprint/" + modVersion;
		useBaseUrl(System.getProperty("img_blueprint.api", configuredBaseUrl == null ? DEFAULT_BASE_URL : configuredBaseUrl));
	}

	/** Server wechseln (z. B. {@code /img api develop}); ungültige Adressen → Live-API. */
	public URI useBaseUrl(String raw) {
		URI resolved;
		try {
			resolved = resolveBaseUrl(String.valueOf(raw).trim());
		} catch (IllegalArgumentException e) {
			LoggerFactory.getLogger("IMG Blueprint").warn("Ungültige API-Adresse „{}“ – nutze {}", raw, DEFAULT_BASE_URL);
			resolved = resolveBaseUrl(DEFAULT_BASE_URL);
		}
		this.baseUrl = resolved;
		return resolved;
	}

	public URI baseUrl() {
		return baseUrl;
	}

	static URI resolveBaseUrl(String raw) {
		URI uri = URI.create(raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw);
		String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
		boolean local = host.equals("localhost") || host.equals("127.0.0.1");
		if (!"https".equals(uri.getScheme()) && !(local && "http".equals(uri.getScheme()))) {
			throw new IllegalArgumentException("Nur HTTPS erlaubt: " + raw);
		}
		return uri;
	}

	public static String pathSegment(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
	}

	/** Request ohne Login (Team-Check, Link-Start/-Prüfung/-Abfrage, Refresh). */
	public CompletableFuture<JsonObject> send(String method, String path, JsonObject body, Map<String, String> headers) {
		String json = body == null ? null : body.toString();
		if (json != null && json.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
			return CompletableFuture.failedFuture(new ApiException(413, "too_large", "Anfrage zu groß."));
		}
		HttpRequest.Builder request = HttpRequest.newBuilder(baseUrl.resolve(path))
			.timeout(REQUEST_TIMEOUT)
			.header("User-Agent", userAgent)
			.header("Accept", "application/json")
			.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
		if (json != null) {
			request.header("Content-Type", "application/json");
		}
		headers.forEach(request::header);
		return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
			.thenApply(ApiClient::parse);
	}

	private static JsonObject parse(HttpResponse<String> response) {
		JsonObject json = new JsonObject();
		try {
			JsonElement element = JsonParser.parseString(response.body() == null || response.body().isBlank() ? "{}" : response.body());
			if (element.isJsonObject()) {
				json = element.getAsJsonObject();
			}
		} catch (RuntimeException ignored) {
			// kein JSON (z. B. Proxy-Fehlerseite) – unten als Fehler behandeln
		}
		int status = response.statusCode();
		if (status >= 200 && status < 300) {
			return json;
		}
		String code = "http_" + status;
		String message = "Serverfehler (" + status + ").";
		JsonElement detail = json.get("detail");
		if (detail != null && detail.isJsonObject()) {
			JsonObject d = detail.getAsJsonObject();
			if (d.has("code")) code = d.get("code").getAsString();
			if (d.has("message")) message = d.get("message").getAsString();
		} else if (detail != null && detail.isJsonPrimitive()) {
			message = detail.getAsString();
			if (status == 401 && "Invalid or missing token".equals(message)) {
				// Antwort des allgemeinen API-Schlüssel-Checks: dieser Server hat den /mod-Bereich noch nicht
				code = "api_without_mod";
				message = "Dieser IMG-Server unterstützt die Mod noch nicht (Update der API steht aus).";
			}
		}
		if (status == 429) {
			code = "rate_limited";
			message = "Zu viele Anfragen – bitte kurz warten.";
		}
		throw new ApiException(status, code, message);
	}
}
