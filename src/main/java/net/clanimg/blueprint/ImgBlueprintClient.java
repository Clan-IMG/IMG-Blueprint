package net.clanimg.blueprint;

import java.util.Locale;
import java.util.Map;
import net.clanimg.blueprint.api.ApiClient;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.auth.CredentialStore;
import net.clanimg.blueprint.bank.BankAccess;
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
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Einstiegspunkt der Client-Mod „IMG Blueprint“: Stempeluhr mit automatischer Pause, gebaute Blöcke, Bank (Vorschau). */
public final class ImgBlueprintClient implements ClientModInitializer {
	public static final String MOD_ID = "img_blueprint";
	public static final Logger LOG = LoggerFactory.getLogger("IMG Blueprint");
	/** Ab dieser Strecke (Blöcke) zwischen zwei Ticks gilt der Spieler als aktiv (Laufen, Fliegen, Springen). */
	private static final double MOVE_EPSILON = 0.05;

	private static AuthManager auth;
	private static BlockTracker tracker;
	private static String version = "dev";
	private static boolean loginHintShown;
	private static Vec3 lastPosition;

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
		auth.onLogin(timer::onLogin);
		BankAccess.init(auth);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
			ImgCommand.register(dispatcher, auth, timer));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			lastPosition = null;
			offerLoginOnOpsucht(client);
			timer.refresh().exceptionally(error -> null);
			BankAccess.refresh();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			timer.onDisconnect();
			blocks.onDisconnect();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> timer.onClientStopping());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ScreenQueue.tick(client);
			BankAccess.tick(client);
			detectMovement(client, timer);
		});

		// Aktivität: Blöcke setzen (Block in der Hand) und abbauen
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ClientLevel clientLevel && player.getItemInHand(hand).getItem() instanceof BlockItem) {
				timer.onActivity();
				blocks.onPlaceAttempt(clientLevel, hit);
			}
			return InteractionResult.PASS;
		});
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> timer.onActivity());

		LOG.info("IMG Blueprint {} geladen · {} ({}) · {}", version, config.environment().id(), api.baseUrl(),
			auth.isLoggedIn() ? "angemeldet" : "nicht angemeldet");
	}

	/** Bewegung (Laufen, Fliegen, Schwimmen) zählt als Aktivität – Stillstehen/AFK nicht. */
	private static void detectMovement(Minecraft client, TimerManager timer) {
		var player = client.player;
		if (player == null) {
			lastPosition = null;
			return;
		}
		Vec3 now = player.position();
		if (lastPosition != null && now.distanceToSqr(lastPosition) > MOVE_EPSILON * MOVE_EPSILON) {
			timer.onActivity();
		}
		lastPosition = now;
	}

	/** Auf opsucht.net einmal pro Sitzung auf die Mod hinweisen – nur wenn der Name im Team ist (§3.1). */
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
						.append(Chat.suggest("/img timer start", "/img timer start")));
				}
			})
			.exceptionally(error -> null); // reiner Hinweis – Fehler still ignorieren
	}
}
