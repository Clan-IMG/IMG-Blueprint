package net.clanimg.blueprint.util;

import java.net.URI;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * Einheitliches Chat-Format der Mod:
 * {@code <b><gradient:#734892:#2F9CBA>Clan IMG</gradient></b> &8» &7{message}} –
 * Hervorhebungen (Codes, Namen, Links, Befehle) in der Zweitfarbe {@link #SECONDARY}.
 * Außer dem Präfix nichts fett/unterstrichen. Ausgabe immer auf dem Render-Thread.
 */
public final class Chat {
	public static final int GRADIENT_FROM = 0x734892;
	public static final int GRADIENT_TO = 0x2F9CBA;
	public static final int ARROW = 0x555555;     // &8
	public static final int TEXT = 0xAAAAAA;      // &7
	public static final int SECONDARY = 0x2F9CBA; // Zweitfarbe für Hervorhebungen
	public static final int ERROR = 0xE05A5A;

	private static final String BRAND = "Clan IMG";

	private Chat() {
	}

	/** „Clan IMG“ fett mit Farbverlauf #734892 → #2F9CBA, dann „ » “. */
	static MutableComponent prefix() {
		MutableComponent prefix = Component.empty();
		int last = BRAND.length() - 1;
		for (int i = 0; i < BRAND.length(); i++) {
			int color = lerp(GRADIENT_FROM, GRADIENT_TO, last == 0 ? 0 : (double) i / last);
			prefix.append(Component.literal(String.valueOf(BRAND.charAt(i)))
				.withStyle(style -> style.withColor(color).withBold(true)));
		}
		return prefix.append(Component.literal(" » ").withStyle(style -> style.withColor(ARROW).withBold(false)));
	}

	static int lerp(int from, int to, double t) {
		int r = (int) Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
		int g = (int) Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
		int b = (int) Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
		return (r << 16) | (g << 8) | b;
	}

	/** Normaler Text (&7). */
	public static MutableComponent text(String value) {
		return Component.literal(value).withStyle(style -> style.withColor(TEXT));
	}

	/** Hervorhebung in der Zweitfarbe. */
	public static MutableComponent highlight(String value) {
		return Component.literal(value).withStyle(style -> style.withColor(SECONDARY));
	}

	public static void info(Component message) {
		// ungefärbte Teile der Nachricht erben &7
		send(prefix().append(Component.empty().withStyle(style -> style.withColor(TEXT)).append(message)));
	}

	public static void info(String message) {
		info(Component.literal(message));
	}

	public static void error(String message) {
		send(prefix().append(Component.literal(message).withStyle(style -> style.withColor(ERROR))));
	}

	/** Klickbarer Link (Minecraft fragt vor dem Öffnen nach). */
	public static MutableComponent link(String label, URI uri) {
		return Component.literal(label).withStyle(style -> style
			.withColor(SECONDARY)
			.withClickEvent(new ClickEvent.OpenUrl(uri))
			.withHoverEvent(new HoverEvent.ShowText(Component.literal(uri.toString()))));
	}

	/** Klick schreibt den Befehl ins Chatfeld (der Spieler schickt ihn selbst ab). */
	public static MutableComponent suggest(String label, String command) {
		return Component.literal(label).withStyle(style -> style
			.withColor(SECONDARY)
			.withClickEvent(new ClickEvent.SuggestCommand(command))
			.withHoverEvent(new HoverEvent.ShowText(text("Klicken zum Einfügen"))));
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
