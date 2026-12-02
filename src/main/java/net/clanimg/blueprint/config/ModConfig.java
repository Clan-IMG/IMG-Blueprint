package net.clanimg.blueprint.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Normale (nicht geheime) Einstellungen in {@code config/img_blueprint/config.json}.
 * Die Tokens liegen getrennt davon in {@code credentials.json}.
 */
public final class ModConfig {
	private static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** API-Adresse. Standard: Live-API; für Tests z. B. die Dev-API (nur HTTPS, HTTP nur für localhost). */
	public String apiBaseUrl = "https://api.clan-img.net";

	public static ModConfig load(Path configDir) {
		Path file = configDir.resolve("img_blueprint").resolve("config.json");
		ModConfig config = new ModConfig();
		if (Files.isRegularFile(file)) {
			try {
				ModConfig read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), ModConfig.class);
				if (read != null) {
					config = read;
				}
			} catch (IOException | JsonParseException e) {
				LOG.warn("config.json ist ungültig – Standardwerte werden verwendet");
				return config;
			}
		}
		if (config.apiBaseUrl == null || config.apiBaseUrl.isBlank()) {
			config.apiBaseUrl = new ModConfig().apiBaseUrl;
		}
		try {
			// neue Felder mit Standardwerten ergänzen, damit man sie in der Datei findet
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOG.warn("config.json konnte nicht geschrieben werden: {}", e.getClass().getSimpleName());
		}
		return config;
	}
}
