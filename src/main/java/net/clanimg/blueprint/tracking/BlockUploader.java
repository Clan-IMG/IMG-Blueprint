package net.clanimg.blueprint.tracking;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.clanimg.blueprint.api.ApiException;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.util.Chat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lädt gebaute Blöcke gebündelt hoch ({@code POST /mod/blocks}): alle 5 s, max. 500 pro Paket, jede {@code batchId}
 * genau einmal (Wiederholung nach Abbruch ist sicher). Bei Verbindungsproblemen bleiben die Pakete in
 * einer begrenzten Warteschlange auf der Platte und werden später nachgereicht.
 */
final class BlockUploader {
	private static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");
	private static final int MAX_EVENTS = 500;
	private static final int MAX_QUEUED_BATCHES = 40;
	/** Antworten, bei denen ein erneuter Versuch nichts ändert → Paket verwerfen. */
	private static final Set<String> DROP_CODES = Set.of("ticket_forbidden", "too_large");

	record Batch(String batchId, String orderId, List<JsonObject> events) {
	}

	private final AuthManager auth;
	private final Path file;
	private final Gson gson = new Gson();
	private final Map<String, List<JsonObject>> buffer = new LinkedHashMap<>();
	private final Deque<Batch> outbox = new ArrayDeque<>();
	private boolean sending;
	private String lastDropMessage;

	BlockUploader(AuthManager auth, Path file) {
		this.auth = auth;
		this.file = file;
		load();
	}

	synchronized void add(String orderId, String item, long timestamp) {
		JsonObject event = new JsonObject();
		event.addProperty("item", item);
		event.addProperty("ts", timestamp);
		List<JsonObject> list = buffer.computeIfAbsent(orderId, k -> new ArrayList<>());
		list.add(event);
		if (list.size() >= MAX_EVENTS) {
			seal();
		}
	}

	synchronized int pending() {
		return buffer.values().stream().mapToInt(List::size).sum()
			+ outbox.stream().mapToInt(b -> b.events().size()).sum();
	}

	/** Puffer in Pakete umwandeln (je Ticket, max. 500 Blöcke). */
	private void seal() {
		for (Map.Entry<String, List<JsonObject>> e : buffer.entrySet()) {
			List<JsonObject> events = e.getValue();
			for (int from = 0; from < events.size(); from += MAX_EVENTS) {
				outbox.addLast(new Batch(UUID.randomUUID().toString(), e.getKey(),
					List.copyOf(events.subList(from, Math.min(events.size(), from + MAX_EVENTS)))));
			}
		}
		buffer.clear();
		while (outbox.size() > MAX_QUEUED_BATCHES) {
			Batch dropped = outbox.pollFirst();
			LOG.warn("Warteschlange voll – {} ältere Blöcke verworfen", dropped == null ? 0 : dropped.events().size());
		}
		save();
	}

	/** Alle 5 s: Puffer versiegeln und das nächste Paket senden (eins nach dem anderen, ältestes zuerst). */
	void flush() {
		Batch next;
		synchronized (this) {
			if (!buffer.isEmpty()) {
				seal();
			}
			if (sending || outbox.isEmpty() || !auth.isLoggedIn()) {
				return;
			}
			sending = true;
			next = outbox.peekFirst();
		}
		JsonObject body = new JsonObject();
		body.addProperty("batchId", next.batchId());
		body.addProperty("orderId", next.orderId());
		JsonArray events = new JsonArray();
		next.events().forEach(events::add);
		body.add("events", events);
		auth.authorized("POST", "/mod/blocks", body)
			.whenComplete((result, error) -> {
				synchronized (this) {
					sending = false;
					ApiException api = error == null ? null : unwrap(error);
					if (error == null || (api != null && DROP_CODES.contains(api.code()))) {
						outbox.remove(next);
						save();
					}
					if (api != null && DROP_CODES.contains(api.code()) && !api.getMessage().equals(lastDropMessage)) {
						lastDropMessage = api.getMessage(); // jede Meldung nur einmal zeigen
						Chat.error("Gebaute Blöcke " + next.orderId() + ": " + api.getMessage());
					}
				}
				if (error == null && result.has("rejected") && result.get("rejected").getAsInt() > 0) {
					LOG.info("{} Blöcke vom Server nicht angenommen: {}", result.get("rejected").getAsInt(),
						result.get("reasons"));
				}
				if (error == null) {
					flush(); // Rest der Warteschlange direkt nachschieben
				}
			});
	}

	private static ApiException unwrap(Throwable error) {
		Throwable t = error;
		while (t.getCause() != null && !(t instanceof ApiException)) {
			t = t.getCause();
		}
		return t instanceof ApiException api ? api : null;
	}

	private void save() {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, gson.toJson(new ArrayList<>(outbox)), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOG.warn("Block-Warteschlange konnte nicht gespeichert werden: {}", e.getClass().getSimpleName());
		}
	}

	private void load() {
		if (!Files.isRegularFile(file)) {
			return;
		}
		try {
			List<Batch> saved = gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), new TypeToken<List<Batch>>() { }.getType());
			if (saved != null) {
				saved.stream().filter(b -> b != null && b.batchId() != null && b.orderId() != null && b.events() != null)
					.filter(b -> b.events().stream().allMatch(e -> e != null && e.has("item")))  // altes Format (0.3) verwerfen
					.forEach(outbox::addLast);
			}
		} catch (IOException | JsonParseException e) {
			LOG.warn("Block-Warteschlange unlesbar – wird verworfen");
		}
	}
}
