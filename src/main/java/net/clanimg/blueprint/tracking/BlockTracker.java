package net.clanimg.blueprint.tracking;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import net.clanimg.blueprint.auth.AuthManager;
import net.clanimg.blueprint.timer.TimerManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Zählt gebaute Blöcke für das Ticket der Stempeluhr (Prompt §4, ohne Plot-Erkennung).
 *
 * <p>Ein Block zählt, wenn der Spieler ihn setzt <b>und</b> der Server ihn bestätigt (Block-Update, siehe
 * ClientLevelMixin) – nie die reine Client-Vorhersage. Erfasst wird nur das Item (z. B. Wandfackel → Fackel)
 * und der Zeitpunkt, keine Koordinaten. Gezählt wird, solange die Uhr für ein Ticket läuft oder pausiert ist
 * (der erste Block nach einer Pause setzt sie fort).
 */
public final class BlockTracker {
	private static final long PENDING_MILLIS = 3_000;

	private final TimerManager timer;
	private final BlockUploader uploader;
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "IMG Blueprint Blöcke");
		t.setDaemon(true);
		return t;
	});
	/** Position → Zeitpunkt des Setz-Versuchs (wartet auf die Bestätigung des Servers). */
	private final Map<BlockPos, Long> pending = new HashMap<>();

	public BlockTracker(AuthManager auth, TimerManager timer, Path queueFile) {
		this.timer = timer;
		this.uploader = new BlockUploader(auth, queueFile);
		timer.beforeStop(uploader::flush);
		scheduler.scheduleAtFixedRate(uploader::flush, 5, 5, TimeUnit.SECONDS);
		scheduler.scheduleAtFixedRate(this::expire, 1, 1, TimeUnit.SECONDS);
	}

	/** Rechtsklick mit Block in der Hand: beide möglichen Zielpositionen vormerken. */
	public synchronized void onPlaceAttempt(ClientLevel level, BlockHitResult hit) {
		if (timer.orderId() == null) {
			return;
		}
		long now = System.currentTimeMillis();
		BlockPos clicked = hit.getBlockPos();
		if (level.getBlockState(clicked).canBeReplaced()) {
			pending.put(clicked.immutable(), now);
		}
		pending.put(clicked.relative(hit.getDirection()).immutable(), now);
	}

	/** Block-Update vom Server (aus dem Mixin, Render-Thread). */
	public synchronized void onServerBlockState(BlockPos pos, BlockState state) {
		if (pending.isEmpty() || state.isAir()) {
			return;
		}
		Long at = pending.get(pos);
		if (at == null || System.currentTimeMillis() - at > PENDING_MILLIS) {
			return;
		}
		pending.remove(pos);
		String orderId = timer.orderId();
		String item = itemId(state);
		if (orderId != null && item != null) {
			uploader.add(orderId, item, System.currentTimeMillis());
		}
	}

	/** Item zum Block (Wandfackel → Fackel); {@code null}, wenn es keins gibt (z. B. Feuer). */
	static String itemId(BlockState state) {
		Item item = state.getBlock().asItem();
		return item == Items.AIR ? null : BuiltInRegistries.ITEM.getKey(item).toString();
	}

	private synchronized void expire() {
		long now = System.currentTimeMillis();
		pending.values().removeIf(at -> now - at > PENDING_MILLIS);
	}

	/** Beim Verlassen des Servers: offene Bestätigungen verwerfen, Gesammeltes abschicken. */
	public synchronized void onDisconnect() {
		pending.clear();
		scheduler.execute(uploader::flush);
	}
}
