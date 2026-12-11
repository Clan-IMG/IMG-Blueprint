package net.clanimg.blueprint.auth;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import net.clanimg.blueprint.config.ModConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Speichert die Mod-Tokens getrennt von der normalen Config. Auf Linux/macOS nur für den
 * eigenen Benutzer lesbar (rw-------). Inhalt wird nie geloggt.
 */
public final class CredentialStore {
	private static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path file;

	/** Eine Datei je Umgebung – beim Wechsel production ↔ develop bleibt die jeweilige Anmeldung erhalten. */
	public CredentialStore(Path configDir, ModConfig.Environment environment) {
		String name = environment == ModConfig.Environment.PRODUCTION
			? "credentials.json"
			: "credentials-" + environment.id() + ".json";
		this.file = configDir.resolve("img_blueprint").resolve(name);
	}

	public Optional<Credentials> load() {
		if (!Files.isRegularFile(file)) {
			return Optional.empty();
		}
		try {
			Credentials creds = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Credentials.class);
			if (creds == null || creds.refreshToken() == null || creds.minecraftUuid() == null) {
				return Optional.empty();
			}
			return Optional.of(creds);
		} catch (IOException | JsonParseException e) {
			LOG.warn("Anmeldedaten konnten nicht gelesen werden – bitte /img timer start");
			return Optional.empty();
		}
	}

	public void save(Credentials creds) {
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.deleteIfExists(tmp);
			createOwnerOnly(tmp); // Rechte setzen, bevor das Token hineingeschrieben wird
			Files.writeString(tmp, GSON.toJson(creds), StandardCharsets.UTF_8);
			try {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			LOG.warn("Anmeldedaten konnten nicht gespeichert werden: {}", e.getClass().getSimpleName());
		}
	}

	public void clear() {
		try {
			Files.deleteIfExists(file);
		} catch (IOException e) {
			LOG.warn("Anmeldedaten konnten nicht gelöscht werden: {}", e.getClass().getSimpleName());
		}
	}

	private static void createOwnerOnly(Path path) throws IOException {
		try {
			Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
		} catch (UnsupportedOperationException e) {
			Files.createFile(path); // Windows: kein POSIX – das Benutzerprofil schützt die Datei
		}
	}
}
