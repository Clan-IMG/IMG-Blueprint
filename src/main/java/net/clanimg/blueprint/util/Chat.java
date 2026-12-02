package net.clanimg.blueprint.util;

import java.net.URI;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/** Chat-Ausgaben der Mod mit „[IMG]“-Präfix – immer auf dem Render-Thread. */
public final class Chat {
	private Chat() {
	}

	private static MutableComponent prefix() {
		return Component.literal("[IMG] ").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD);
	}

	public static void info(Component message) {
		send(prefix().append(message.copy().withStyle(ChatFormatting.GRAY)));
	}

	public static void info(String message) {
		info(Component.literal(message));
	}

	public static void success(String message) {
		send(prefix().append(Component.literal(message).withStyle(ChatFormatting.GREEN)));
	}

	public static void error(String message) {
		send(prefix().append(Component.literal(message).withStyle(ChatFormatting.RED)));
	}

	/** Klickbarer Link (öffnet nach Bestätigung durch Minecraft den Browser). */
	public static MutableComponent link(String label, URI uri) {
		return Component.literal(label).withStyle(style -> style
			.withColor(ChatFormatting.AQUA)
			.withUnderlined(true)
			.withClickEvent(new ClickEvent.OpenUrl(uri))
			.withHoverEvent(new HoverEvent.ShowText(Component.literal(uri.toString()))));
	}

	/** Klick schreibt den Befehl ins Chatfeld (der Spieler schickt ihn selbst ab). */
	public static MutableComponent suggest(String label, String command) {
		return Component.literal(label).withStyle(style -> style
			.withColor(ChatFormatting.AQUA)
			.withUnderlined(true)
			.withClickEvent(new ClickEvent.SuggestCommand(command)));
	}

	private static void send(Component message) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (mc.player != null) {
				mc.player.displayClientMessage(message, false);
			} else {
				mc.gui.getChat().addMessage(message);
			}
		});
	}
}
