package net.clanimg.blueprint;

import java.util.Locale;
import java.util.Map;
import net.clanimg.blueprint.api.ApiClient;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.auth.CredentialStore;
import net.clanimg.blueprint.command.ImgCommand;
import net.clanimg.blueprint.config.ModConfig;
import net.clanimg.blueprint.timer.ScreenQueue;
import net.clanimg.blueprint.timer.TimerManager;
import net.clanimg.blueprint.tracking.BlockTracker;
import net.clanimg.blueprint.util.Chat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Einstiegspunkt der Client-Mod „IMG Blueprint“. */
public final class ImgBlueprintClient implements ClientModInitializer {
	public static final String MOD_ID = "img_blueprint";
	public static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");

	private static AuthManager auth;
	private static BlockTracker tracker;
	private static String version = "dev";
	private static boolean loginHintShown;

	public static AuthManager auth() {
		return auth;
	}

	public static String version() {
		return version;
	}

	/** Für den Mixin (Block-Updates vom Server). */
	public static BlockTracker tracker() {
		return tracker;
	}

	@Override
	public void onInitializeClient() {
		version = FabricLoader.getInstance().getModContainer(MOD_ID)
			.map(c -> c.getMetadata().getVersion().getFriendlyString())
			.orElse("dev");
		var configDir = FabricLoader.getInstance().getConfigDir();
		ModConfig config = ModConfig.load(configDir);
		ApiClient api = new ApiClient(version, config.apiBaseUrl());
		auth = new AuthManager(api, new CredentialStore(configDir, config.environment()));
		TimerManager timer = new TimerManager(auth);
		BlockTracker blocks = new BlockTracker(auth, timer,
			configDir.resolve("img_blueprint").resolve("block-queue-" + config.environment().id() + ".json"));
		tracker = blocks;
		auth.onLogin(() -> {
			timer.refresh();
			blocks.refresh();
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
			ImgCommand.register(dispatcher, auth, timer, config, configDir));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			offerLoginOnOpsucht(client);
			timer.onJoin();
			timer.refresh().exceptionally(error -> null);
			blocks.refresh();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			timer.onDisconnect();
			blocks.onDisconnect();
		});
		// Antwort von /plot info aus dem Chat filtern (nur solange die Mod selbst gefragt hat)
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || blocks.plotInfo().allowMessage(message));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> timer.onClientStopping());
		ClientTickEvents.END_CLIENT_TICK.register(ScreenQueue::tick);

		// Bau-Aktivität für die Stempeluhr: Blöcke setzen (Block in der Hand) und abbauen
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ClientLevel clientLevel && player.getItemInHand(hand).getItem() instanceof BlockItem) {
				timer.onActivity();
				blocks.onPlaceAttempt(clientLevel, hit);
			}
			return InteractionResult.PASS;
		});
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
			timer.onActivity();
			blocks.onBreak(pos, state);
		});

		LOG.info("IMG Blueprint {} geladen · {} ({}) · {}", version, config.environment().id(), api.baseUrl(),
			auth.isLoggedIn() ? "angemeldet" : "nicht angemeldet");
	}

	/** Auf opsucht.net einmal pro Sitzung {@code /img login} anbieten – nur wenn der Name im Team ist (§3.1). */
	private static void offerLoginOnOpsucht(Minecraft client) {
		if (auth.isLoggedIn() || loginHintShown) {
			return;
		}
		ServerData server = client.getCurrentServer();
		String address = server == null || server.ip == null ? "" : server.ip.toLowerCase(Locale.ROOT);
		if (!address.contains("opsucht.net")) {
			return;
		}
		loginHintShown = true;
		String name = client.getUser().getName();
		auth.api().send("GET", "/mod/public/team/" + ApiClient.pathSegment(name), null, Map.of())
			.thenAccept(result -> {
				if (result.has("member") && result.get("member").getAsBoolean()) {
					Chat.info(Component.literal("IMG Blueprint ist noch nicht verbunden: ")
						.append(Chat.suggest("/img login", "/img login")));
				}
			})
			.exceptionally(error -> null); // reiner Hinweis – Fehler still ignorieren
	}
}
