package net.clanimg.blueprint.util;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/** Erkennt, auf welchem Server der Spieler gerade ist (Prompt §2: opsucht.net bzw. Clan-Server). */
public final class Servers {
	public static final String OPSUCHT = "opsucht";
	public static final String CLAN = "clan";

	private Servers() {
	}

	/** {@code opsucht}, {@code clan} oder {@code null} (Einzelspieler, anderer Server). */
	public static String current() {
		ServerData server = Minecraft.getInstance().getCurrentServer();
		return classify(server == null ? null : server.ip);
	}

	static String classify(String address) {
		if (address == null) {
			return null;
		}
		String host = address.trim().toLowerCase(Locale.ROOT);
		int port = host.lastIndexOf(':');
		if (port > 0) {
			host = host.substring(0, port);
		}
		if (host.endsWith(".")) {
			host = host.substring(0, host.length() - 1);
		}
		if (host.equals("opsucht.net") || host.endsWith(".opsucht.net")) {
			return OPSUCHT;
		}
		if (host.equals("mc.clan-img.net") || host.equals("mc2.clan-img.net")) {
			return CLAN;
		}
		return null;
	}
}
