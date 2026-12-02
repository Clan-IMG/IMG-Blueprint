package net.clanimg.blueprint.command;

import com.mojang.brigadier.CommandDispatcher;
import java.nio.file.Path;
import net.clanimg.blueprint.ImgBlueprintClient;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.auth.CredentialStore;
import net.clanimg.blueprint.config.ModConfig;
import net.clanimg.blueprint.config.ModConfig.Environment;
import net.clanimg.blueprint.timer.TimerManager;
import net.clanimg.blueprint.util.Chat;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/**
 * Client-Befehle {@code /img …}. Ohne Login gibt es nur {@code /img login} (Prompt §3.4);
 * {@code /img api production|develop} wechselt den Server, {@code timer auto|start|stop}
 * folgen mit der Stempeluhr.
 */
public final class ImgCommand {
	private ImgCommand() {
	}

	public static void register(
		CommandDispatcher<FabricClientCommandSource> dispatcher,
		AuthManager auth,
		TimerManager timer,
		ModConfig config,
		Path configDir
	) {
		dispatcher.register(ClientCommandManager.literal("img")
			.executes(ctx -> {
				help(auth);
				return 1;
			})
			.then(ClientCommandManager.literal("login").executes(ctx -> {
				if (!auth.isLoggedIn()) {
					auth.login();
					return 1;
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
				return 1;
			}))
			.then(ClientCommandManager.literal("logout").executes(ctx -> {
				auth.logout();
				return 1;
			}))
			.then(ClientCommandManager.literal("status").executes(ctx -> {
				status(auth, config);
				return 1;
			}))
			.then(ClientCommandManager.literal("timer")
				.executes(ctx -> {
					timer.status();
					return 1;
				})
				.then(ClientCommandManager.literal("auto").executes(ctx -> {
					timer.setAuto();
					return 1;
				}))
				.then(ClientCommandManager.literal("start").executes(ctx -> {
					timer.start();
					return 1;
				}))
				.then(ClientCommandManager.literal("stop").executes(ctx -> {
					timer.requestStop();
					return 1;
				})))
			.then(ClientCommandManager.literal("api")
				.executes(ctx -> {
					showServer(auth, config);
					return 1;
				})
				.then(ClientCommandManager.literal(Environment.PRODUCTION.id()).executes(ctx -> {
					switchServer(auth, config, configDir, Environment.PRODUCTION);
					timer.refresh();
					return 1;
				}))
				.then(ClientCommandManager.literal(Environment.DEVELOP.id()).executes(ctx -> {
					switchServer(auth, config, configDir, Environment.DEVELOP);
					timer.refresh();
					return 1;
				}))));
	}

	private static void help(AuthManager auth) {
		if (!auth.isLoggedIn()) {
			Chat.info(Component.literal("Nicht angemeldet. Mit ").append(Chat.suggest("/img login", "/img login"))
				.append(" verbindest du die Mod mit deinem IMG-Konto."));
			return;
		}
		Chat.info(Chat.suggest("/img timer start", "/img timer start").append(Chat.text(" · "))
			.append(Chat.suggest("/img timer stop", "/img timer stop")).append(Chat.text(" · "))
			.append(Chat.suggest("/img status", "/img status")).append(Chat.text(" · "))
			.append(Chat.suggest("/img api", "/img api")).append(Chat.text(" · "))
			.append(Chat.suggest("/img logout", "/img logout")));
	}

	private static Component serverLine(AuthManager auth, ModConfig config) {
		return Component.literal("Server ").append(Chat.highlight(config.environment().id()))
			.append(" (" + auth.api().baseUrl().getHost() + ")");
	}

	private static void showServer(AuthManager auth, ModConfig config) {
		Chat.info(serverLine(auth, config));
		Chat.info(Component.literal("Wechseln: ")
			.append(Chat.suggest("/img api production", "/img api production"))
			.append(Chat.text(" · "))
			.append(Chat.suggest("/img api develop", "/img api develop")));
		Chat.info(Component.literal("Einstellungen: ").append(Chat.highlight(String.valueOf(config.file()))));
	}

	private static void switchServer(AuthManager auth, ModConfig config, Path configDir, Environment env) {
		if (config.environment() == env) {
			Chat.info(Component.literal("Schon auf ").append(serverLine(auth, config)).append("."));
			return;
		}
		Environment previous = config.environment();
		config.environment = env.id();
		if (!auth.switchServer(config.apiBaseUrl(), new CredentialStore(configDir, env))) {
			config.environment = previous.id();
			Chat.error("Während einer laufenden Anmeldung kann der Server nicht gewechselt werden.");
			return;
		}
		config.setEnvironment(env); // speichern – gilt auch nach dem Neustart
		Chat.info(Component.literal("Gewechselt zu ").append(serverLine(auth, config)).append(". ")
			.append(auth.isLoggedIn()
				? Component.literal("Angemeldet.")
				: Component.literal("Nicht angemeldet – ").append(Chat.suggest("/img login", "/img login"))));
	}

	private static void status(AuthManager auth, ModConfig config) {
		Chat.info(Component.literal("Version ").append(Chat.highlight(ImgBlueprintClient.version()))
			.append(" · ").append(serverLine(auth, config)));
		if (!auth.isLoggedIn()) {
			Chat.info(Component.literal("Nicht angemeldet. ").append(Chat.suggest("/img login", "/img login")));
			return;
		}
		auth.authorized("GET", "/mod/me", null)
			.thenAccept(me -> {
				var user = me.getAsJsonObject("user");
				var device = me.getAsJsonObject("device");
				Chat.info(Component.literal("Angemeldet als ")
					.append(Chat.highlight(user.get("displayName").getAsString()))
					.append(" (" + user.get("minecraftName").getAsString() + ") · Gerät „" + device.get("name").getAsString()
						+ "“ · " + me.getAsJsonArray("tickets").size() + " offene Tickets."));
			})
			.exceptionally(error -> {
				Chat.error(AuthManager.describe(error));
				return null;
			});
	}
}
