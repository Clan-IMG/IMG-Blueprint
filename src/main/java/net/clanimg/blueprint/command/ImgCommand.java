package net.clanimg.blueprint.command;

import com.mojang.brigadier.CommandDispatcher;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.util.Chat;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/**
 * Client-Befehle {@code /img …}. Ohne Login gibt es nur {@code /img login} (Prompt §3.4);
 * {@code timer auto|start|stop} folgen mit der Stempeluhr.
 */
public final class ImgCommand {
	private ImgCommand() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, AuthManager auth) {
		dispatcher.register(ClientCommandManager.literal("img")
			.executes(ctx -> {
				help(auth);
				return 1;
			})
			.then(ClientCommandManager.literal("login").executes(ctx -> {
				if (auth.isLoggedIn()) {
					Chat.info("Schon angemeldet als " + auth.credentials().map(c -> c.minecraftName()).orElse("?")
						+ ". Zum Wechseln erst /img logout.");
				} else {
					auth.login();
				}
				return 1;
			}))
			.then(ClientCommandManager.literal("logout").executes(ctx -> {
				auth.logout();
				return 1;
			}))
			.then(ClientCommandManager.literal("status").executes(ctx -> {
				status(auth);
				return 1;
			})));
	}

	private static void help(AuthManager auth) {
		if (!auth.isLoggedIn()) {
			Chat.info("Nicht angemeldet. Mit /img login verbindest du die Mod mit deinem IMG-Konto.");
			return;
		}
		Chat.info("/img status · /img logout");
	}

	private static void status(AuthManager auth) {
		Chat.info("Server: " + auth.api().baseUrl().getHost());
		if (!auth.isLoggedIn()) {
			Chat.info("Nicht angemeldet. /img login");
			return;
		}
		auth.authorized("GET", "/mod/me", null)
			.thenAccept(me -> {
				var user = me.getAsJsonObject("user");
				var device = me.getAsJsonObject("device");
				Chat.success("Angemeldet als " + user.get("displayName").getAsString()
					+ " (" + user.get("minecraftName").getAsString() + ") · Gerät „"
					+ device.get("name").getAsString() + "“ · " + me.getAsJsonArray("tickets").size() + " offene Tickets.");
			})
			.exceptionally(error -> {
				Chat.error(AuthManager.describe(error));
				return null;
			});
	}
}
