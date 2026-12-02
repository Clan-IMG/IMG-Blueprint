package net.clanimg.blueprint.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModConfigTest {
	@TempDir
	Path dir;

	private Path file() {
		return dir.resolve("img_blueprint").resolve("config.json");
	}

	private void write(String json) throws Exception {
		Files.createDirectories(file().getParent());
		Files.writeString(file(), json, StandardCharsets.UTF_8);
	}

	@Test
	void defaultsToProductionAndWritesFile() {
		ModConfig config = ModConfig.load(dir);
		assertEquals(ModConfig.Environment.PRODUCTION, config.environment());
		assertEquals(ModConfig.PRODUCTION_URL, config.apiBaseUrl());
		assertTrue(Files.isRegularFile(file()));
	}

	@Test
	void switchingIsSaved() {
		ModConfig.load(dir).setEnvironment(ModConfig.Environment.DEVELOP);
		ModConfig again = ModConfig.load(dir);
		assertEquals(ModConfig.Environment.DEVELOP, again.environment());
		assertEquals(ModConfig.DEVELOP_URL, again.apiBaseUrl());
	}

	@Test
	void legacyApiBaseUrlAndBomAreUnderstood() throws Exception {
		write("﻿{\n  \"apiBaseUrl\": \"https://qmfcfcdyo2a34ert0l1a8p4l.clan-img.net\"\n}");
		ModConfig config = ModConfig.load(dir);
		assertEquals(ModConfig.Environment.DEVELOP, config.environment());
		assertEquals("https://qmfcfcdyo2a34ert0l1a8p4l.clan-img.net", config.apiBaseUrl());
		assertFalse(Files.readString(file()).contains("\"apiBaseUrl\"")); // altes Feld wird umgeschrieben
	}

	@Test
	void brokenFileFallsBackToProduction() throws Exception {
		write("{ kaputt");
		assertEquals(ModConfig.Environment.PRODUCTION, ModConfig.load(dir).environment());
	}

	@Test
	void parseEnvironment() {
		assertEquals(ModConfig.Environment.DEVELOP, ModConfig.Environment.parse(" Develop ").orElseThrow());
		assertTrue(ModConfig.Environment.parse("staging").isEmpty());
	}
}
