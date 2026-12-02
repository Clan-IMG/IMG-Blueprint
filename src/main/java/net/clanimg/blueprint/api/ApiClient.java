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

/**
 * Schlanker HTTP-Client für {@code https://api.clan-img.net/mod/*}.
 *
 * <p>Die Mod enthält keine Secrets. Nur HTTPS – Ausnahme: {@code localhost} für die Entwicklung
 * (System-Property {@code -Dimg_blueprint.api=http://localhost:8000}).
 */
public final class ApiClient {
	public static final String DEFAULT_BASE_URL = "https://api.clan-img.net";
	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
	private static final int MAX_BODY_BYTES = 64 * 1024;

	private final HttpClient http = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(5))
		.followRedirects(HttpClient.Redirect.NEVER)
		.build();
	private final URI baseUrl;
	private final String userAgent;

	public ApiClient(String modVersion) {
		this.baseUrl = resolveBaseUrl(System.getProperty("img_blueprint.api", DEFAULT_BASE_URL));
		this.userAgent = "IMG-Blueprint/" + modVersion;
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
		}
		if (status == 429) {
			code = "rate_limited";
			message = "Zu viele Anfragen – bitte kurz warten.";
		}
		throw new ApiException(status, code, message);
	}
}
