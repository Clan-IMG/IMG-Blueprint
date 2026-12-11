package net.clanimg.blueprint.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Normale (nicht geheime) Einstellungen in {@code config/img_blueprint/config.json}.
 * Die Tokens liegen getrennt davon – je Umgebung eine eigene Datei (siehe CredentialStore).
 *
 * <p>Umschalten: hier {@code "environment": "develop"} eintragen und das Spiel neu starten.
 */
public final class ModConfig {
	private static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public static final String PRODUCTION_URL = "https://api.clan-img.net";
	public static final String DEVELOP_URL = "https://qmfcfcdyo2a34ert0l1a8p4l.clan-img.net";

	/** Server-Umgebung der IMG-API. */
	public enum Environment {
		PRODUCTION, DEVELOP;

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Optional<Environment> parse(String value) {
			for (Environment env : values()) {
				if (env.id().equalsIgnoreCase(String.valueOf(value).trim())) {
					return Optional.of(env);
				}
			}
			return Optional.empty();
		}
	}

	/** {@code production} (Standard) oder {@code develop}. */
	public String environment = Environment.PRODUCTION.id();
	/** Adresse der Entwicklungs-API – hier anpassen, falls sich der Dev-Server ändert. */
	public String developApiBaseUrl = DEVELOP_URL;
	/** Veraltet (0.1.1): eine einzelne Adresse. Wird beim Laden in {@link #environment} übernommen. */
	public String apiBaseUrl;

	private transient Path file;

	public static ModConfig load(Path configDir) {
		Path file = configDir.resolve("img_blueprint").resolve("config.json");
		ModConfig config = new ModConfig();
		if (Files.isRegularFile(file)) {
			try {
				String json = Files.readString(file, StandardCharsets.UTF_8);
				if (json.startsWith("﻿")) {
					json = json.substring(1); // UTF-8-BOM mancher Editoren
				}
				ModConfig read = GSON.fromJson(json, ModConfig.class);
				if (read != null) {
					config = read;
				}
			} catch (IOException | JsonParseException e) {
				LOG.warn("{} ist ungültig ({}) – Standardwerte werden verwendet", file, e.getMessage());
			}
		}
		config.file = file;
		config.migrateLegacyUrl();
		if (Environment.parse(config.environment).isEmpty()) {
			config.environment = Environment.PRODUCTION.id();
		}
		if (config.developApiBaseUrl == null || config.developApiBaseUrl.isBlank()) {
			config.developApiBaseUrl = DEVELOP_URL;
		}
		config.save(); // fehlende Felder mit Standardwerten ergänzen, damit man sie in der Datei findet
		LOG.info("Einstellungen: {}", file);
		return config;
	}

	private void migrateLegacyUrl() {
		if (apiBaseUrl == null || apiBaseUrl.isBlank()) {
			apiBaseUrl = null;
			return;
		}
		String url = apiBaseUrl.trim();
		if (url.replaceAll("/+$", "").equalsIgnoreCase(PRODUCTION_URL)) {
			environment = Environment.PRODUCTION.id();
		} else {
			environment = Environment.DEVELOP.id();
			developApiBaseUrl = url;
		}
		apiBaseUrl = null;
	}

	public Environment environment() {
		return Environment.parse(environment).orElse(Environment.PRODUCTION);
	}

	public String apiBaseUrl() {
		return environment() == Environment.DEVELOP ? developApiBaseUrl : PRODUCTION_URL;
	}

	public void setEnvironment(Environment env) {
		environment = env.id();
		save();
	}

	public Path file() {
		return file;
	}

	public void save() {
		if (file == null) {
			return;
		}
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOG.warn("{} konnte nicht geschrieben werden: {}", file, e.getClass().getSimpleName());
		}
	}
}
