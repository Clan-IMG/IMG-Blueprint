package net.clanimg.blueprint.timer;

import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Öffnet einen Screen erst im nächsten Client-Tick. Ein direkt aus einem Chat-Befehl geöffneter
 * Screen würde sonst sofort wieder geschlossen, weil der Chat sich danach selbst schließt.
 */
public final class ScreenQueue {
	private static final AtomicReference<Screen> PENDING = new AtomicReference<>();

	private ScreenQueue() {
	}

	public static void open(Screen screen) {
		PENDING.set(screen);
	}

	/** Aus {@code ClientTickEvents.END_CLIENT_TICK}. */
	public static void tick(Minecraft client) {
		Screen screen = PENDING.getAndSet(null);
		if (screen != null) {
			client.setScreen(screen);
		}
	}
}
