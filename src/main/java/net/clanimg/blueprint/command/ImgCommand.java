package net.clanimg.blueprint.command;

import com.mojang.brigadier.CommandDispatcher;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.bank.BankAccess;
import net.clanimg.blueprint.timer.TimerManager;
import net.clanimg.blueprint.util.Chat;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Befehle der Mod: {@code /img login|logout}, {@code /img timer start|stop} und {@code /img bank}
 * (nur Clan-Leader, siehe {@link BankAccess}). Ohne Anmeldung startet {@code timer start} zuerst die
 * Verknüpfung mit dem IMG-Konto. Die API-Umgebung steht in {@code config/img_blueprint/config.json}.
 */
public final class ImgCommand {
	private ImgCommand() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, AuthManager auth,
			TimerManager timer) {
		dispatcher.register(ClientCommandManager.literal("img")
			.executes(ctx -> {
				overview();
				return 1;
			})
			.then(ClientCommandManager.literal("login").executes(ctx -> {
				login(auth);
				return 1;
			}))
			.then(ClientCommandManager.literal("logout").executes(ctx -> {
				auth.logout();
				return 1;
			}))
			.then(ClientCommandManager.literal("timer")
				.executes(ctx -> {
					help();
					return 1;
				})
				.then(ClientCommandManager.literal("start").executes(ctx -> {
					timer.start();
					return 1;
				}))
				.then(ClientCommandManager.literal("stop").executes(ctx -> {
					timer.requestStop();
					return 1;
				})))
			// immer ausführbar (sonst ginge der Befehl an den Server); ohne Rolle kommt nur ein Hinweis,
			// und BankAccess blendet ihn in den Vorschlägen aus
			.then(ClientCommandManager.literal("bank").executes(ctx -> {
				BankAccess.openOrDeny();
				return 1;
			})));
	}

	private static void login(AuthManager auth) {
		if (!auth.isLoggedIn()) {
			auth.login();
			return;
		}
		// lokal angemeldet – gilt das noch? (z. B. im Web getrennt)
		auth.verify().thenAccept(valid -> {
			if (valid) {
				Chat.info(Component.literal("Schon angemeldet als ")
					.append(Chat.highlight(auth.credentials().map(c -> c.minecraftName()).orElse("?")))
					.append(". Zum Wechseln erst ").append(Chat.suggest("/img logout", "/img logout")).append("."));
			} else {
				auth.login();
			}
		});
	}

	/** {@code /img} allein: verfügbare Befehle (die Bank nur mit Rolle). */
	private static void overview() {
		MutableComponent line = Chat.suggest("/img timer start", "/img timer start").append(Chat.text(" · "))
			.append(Chat.suggest("/img timer stop", "/img timer stop")).append(Chat.text(" · "))
			.append(Chat.suggest("/img login", "/img login")).append(Chat.text(" · "))
			.append(Chat.suggest("/img logout", "/img logout"));
		if (BankAccess.allowed()) {
			line.append(Chat.text(" · ")).append(Chat.suggest("/img bank", "/img bank"));
		}
		Chat.info(line);
	}

	private static void help() {
		Chat.info(Chat.suggest("/img timer start", "/img timer start").append(Chat.text(" · "))
			.append(Chat.suggest("/img timer stop", "/img timer stop")));
	}
}
