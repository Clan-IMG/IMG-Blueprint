package net.clanimg.blueprint.bank;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import java.lang.reflect.Field;
import java.util.Map;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.timer.ScreenQueue;
import net.clanimg.blueprint.util.Chat;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wer {@code /img bank} benutzen darf: nur wer die Discord-Rolle Team-Orga (1336789042922258627) hat.
 *
 * <ul>
 *   <li>Die Rolle kommt aus {@code /mod/me} ({@code roles.orga}); die API prüft sie gegen die
 *       synchronisierten Discord-Rollen. Hier wird nur die Anzeige gesteuert – Buchungen muss später
 *       ohnehin der Server prüfen.</li>
 *   <li>Ohne Rolle wird {@code bank} aus den Befehlsvorschlägen entfernt (nur aus der Kopie, die der Chat
 *       für die Tab-Vervollständigung nutzt). Ausgeführt wird es trotzdem lokal – mit dem Hinweis, dass die
 *       Berechtigung fehlt. Der Befehl geht dabei nie an den Minecraft-Server.</li>
 * </ul>
 */
public final class BankAccess {
	private static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");

	enum State { UNKNOWN, ALLOWED, DENIED }

	private static volatile State state = State.UNKNOWN;
	private static AuthManager auth;
	/** Zuletzt bereinigter Vorschlags-Baum; ein neuer kommt bei jedem Befehls-Paket des Servers. */
	private static CommandDispatcher<?> lastChecked;

	private BankAccess() {
	}

	public static void init(AuthManager manager) {
		auth = manager;
		manager.onMe(BankAccess::apply);
	}

	public static boolean allowed() {
		return state == State.ALLOWED;
	}

	/** Beim Betreten eines Servers: Rolle neu laden (nur wenn angemeldet). */
	public static void refresh() {
		if (auth == null || !auth.isLoggedIn()) {
			set(State.DENIED);
			return;
		}
		auth.authorized("GET", "/mod/me", null).exceptionally(error -> null); // Ergebnis kommt über onMe
	}

	/** {@code /img bank}: öffnen, Rolle erst prüfen oder ablehnen. */
	public static void openOrDeny() {
		if (auth == null || !auth.isLoggedIn()) {
			Chat.error("Keine Berechtigung für /img bank. Melde dich zuerst mit /img timer start an.");
			return;
		}
		if (state == State.ALLOWED) {
			ScreenQueue.open(new BankScreen());
			return;
		}
		if (state == State.DENIED) {
			deny();
			return;
		}
		auth.authorized("GET", "/mod/me", null)
			.thenAccept(me -> Minecraft.getInstance().execute(() -> {
				if (allowed()) {
					ScreenQueue.open(new BankScreen());
				} else {
					deny();
				}
			}))
			.exceptionally(error -> {
				Chat.error("Berechtigung konnte nicht geprüft werden. Bitte später erneut versuchen.");
				return null;
			});
	}

	private static void deny() {
		Chat.error("Dafür hast du keine Berechtigung.");
	}

	private static void apply(JsonObject me) {
		if (me == null) {
			set(State.DENIED);
			return;
		}
		set(hasOrgaRole(me) ? State.ALLOWED : State.DENIED);
	}

	static boolean hasOrgaRole(JsonObject me) {
		if (!me.has("roles") || !me.get("roles").isJsonObject()) {
			return false;
		}
		JsonElement orga = me.getAsJsonObject("roles").get("orga");
		return orga != null && orga.isJsonPrimitive() && orga.getAsBoolean();
	}

	private static void set(State next) {
		State previous = state;
		state = next;
		if (previous != next) {
			Minecraft.getInstance().execute(BankAccess::syncSuggestions);
		}
	}

	/** Aus {@code END_CLIENT_TICK}: neuen Vorschlags-Baum vom Server sofort bereinigen. */
	public static void tick(Minecraft client) {
		ClientPacketListener connection = client.getConnection();
		if (connection == null) {
			lastChecked = null;
			return;
		}
		CommandDispatcher<?> dispatcher = connection.getCommands();
		if (dispatcher != lastChecked) {
			lastChecked = dispatcher;
			if (!allowed()) {
				hideBank(dispatcher);
			}
		}
	}

	private static void syncSuggestions() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			return;
		}
		if (allowed()) {
			try {
				// spielt das letzte Befehls-Paket lokal neu ein – nichts geht an den Server
				ClientCommandManager.refreshCommandCompletions();
			} catch (IllegalStateException notYet) {
				// noch kein Befehls-Paket: kommt gleich und enthält bank dann schon
			}
		} else {
			hideBank(connection.getCommands());
		}
		lastChecked = connection.getCommands();
	}

	@SuppressWarnings("unchecked")
	private static void hideBank(CommandDispatcher<?> dispatcher) {
		CommandNode<?> img = dispatcher.getRoot().getChild("img");
		if (img == null || img.getChild("bank") == null) {
			return;
		}
		try {
			for (String name : new String[] {"children", "literals"}) {
				Field field = CommandNode.class.getDeclaredField(name);
				field.setAccessible(true);
				((Map<String, ?>) field.get(img)).remove("bank");
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOG.warn("Konnte /img bank nicht aus den Vorschlägen entfernen", e);
		}
	}
}
