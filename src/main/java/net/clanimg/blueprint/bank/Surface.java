package net.clanimg.blueprint.bank;

/**
 * Worauf {@link Canvas} zeichnet – alles in echten Bildschirmpixeln. Im Spiel ist das {@link GuiSurface}
 * (GuiGraphics), im Vorschau-Test ein Bild.
 */
interface Surface {
	void fill(int x0, int y0, int x1, int y1, int argb);

	/** Senkrechter Verlauf. */
	void gradient(int x0, int y0, int x1, int y1, int top, int bottom);

	/** Minecraft-Schrift; {@code pixels} = Bildschirmpixel je Schrift-Pixel, ({@code x}, {@code y}) = linke Oberkante. */
	void text(String text, int x, int y, int pixels, int argb);

	/** Breite in Schrift-Pixeln (wie {@code Font.width}). */
	int textWidth(String text);

	/** Clan-IMG-Logo. */
	void logo(int x0, int y0, int x1, int y1);

	void pushClip(int x0, int y0, int x1, int y1);

	void popClip();

	/** Alles danach liegt sicher über dem bisher Gezeichneten (Auswahllisten, Dialoge). */
	void nextLayer();
}
