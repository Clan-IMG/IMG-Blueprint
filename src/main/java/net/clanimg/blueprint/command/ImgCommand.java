package net.clanimg.blueprint.command;

import com.mojang.brigadier.CommandDispatcher;
import net.clanimg.blueprint.timer.TimerManager;
import net.clanimg.blueprint.util.Chat;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/**
 * Der einzige Befehl der Mod: {@code /img timer start|stop}.
 * Ohne Anmeldung startet {@code start} zuerst die Verknüpfung mit dem IMG-Konto.
 * Abmelden geht auf clan-img.net → Profil → Verknüpfungen; die API-Umgebung steht in
 * {@code config/img_blueprint/config.json}.
 */
public final class ImgCommand {
	private ImgCommand() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, TimerManager timer) {
		dispatcher.register(ClientCommandManager.literal("img")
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
				}))));
	}

	private static void help() {
		Chat.info(Chat.suggest("/img timer start", "/img timer start").append(Chat.text(" · "))
			.append(Chat.suggest("/img timer stop", "/img timer stop")));
	}
}
