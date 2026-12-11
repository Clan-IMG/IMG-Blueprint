package net.clanimg.blueprint.bank;

/**
 * Zeichnet auf einem festen Design-Raster ({@link #WIDTH}×{@link #HEIGHT} Einheiten), umgerechnet in
 * echte Bildschirmpixel – unabhängig von der GUI-Skalierung. Eine Einheit ist auf großen Monitoren ein
 * ganzzahliges Vielfaches eines Pixels (z. B. 2 px bei Full HD, 4 px bei 4K), Pixel-Grafiken und Schrift
 * werden auf ganze Pixel gerundet und bleiben dadurch gestochen scharf.
 */
final class Canvas {
	static final float WIDTH = 836;
	static final float HEIGHT = 470;
	/** Versalhöhe der Minecraft-Schrift in Schrift-Pixeln. */
	private static final int CAP = 7;

	final Surface surface;
	final float u;
	final float ox;
	final float oy;
	final int guiScale;
	/** Verschiebt alles Gezeichnete waagerecht (Design-Einheiten), z. B. beim Einblenden einer Seite. */
	float offsetX;

	Canvas(Surface surface, int guiScale, int framebufferWidth, int framebufferHeight) {
		this.surface = surface;
		this.guiScale = guiScale;
		float fit = Math.min((framebufferWidth - 24) / WIDTH, (framebufferHeight - 24) / HEIGHT);
		float unit;
		if (fit >= 2) {
			unit = (float) Math.floor(fit); // ganze Pixel je Einheit: absolut scharf
		} else if (fit >= 1) {
			unit = (float) Math.floor(fit * 2) / 2f;
		} else {
			unit = Math.max(0.5f, fit);
		}
		this.u = unit;
		this.ox = Math.round((framebufferWidth - WIDTH * unit) / 2f);
		this.oy = Math.round((framebufferHeight - HEIGHT * unit) / 2f);
	}

	/** Bildschirm-Pixel ← Design-Einheit. */
	int x(float x) {
		return Math.round(ox + (x + offsetX) * u);
	}

	int y(float y) {
		return Math.round(oy + y * u);
	}

	/** Design-Einheit ← GUI-Koordinate (Maus). */
	float toDesignX(double guiX) {
		return (float) ((guiX * guiScale - ox) / u);
	}

	float toDesignY(double guiY) {
		return (float) ((guiY * guiScale - oy) / u);
	}

	// ── Flächen ─────────────────────────────────────────────────────────────

	void rect(float x, float y, float w, float h, int color) {
		if ((color >>> 24) == 0) {
			return;
		}
		int x0 = x(x), y0 = y(y), x1 = x(x + w), y1 = y(y + h);
		if (x1 > x0 && y1 > y0) {
			surface.fill(x0, y0, x1, y1, color);
		}
	}

	void vgrad(float x, float y, float w, float h, int top, int bottom) {
		int x0 = x(x), y0 = y(y), x1 = x(x + w), y1 = y(y + h);
		if (x1 > x0 && y1 > y0) {
			surface.gradient(x0, y0, x1, y1, top, bottom);
		}
	}

	void hgrad(float x, float y, float w, float h, int left, int right) {
		int x0 = x(x), y0 = y(y), x1 = x(x + w), y1 = y(y + h);
		int span = x1 - x0;
		if (span <= 0 || y1 <= y0) {
			return;
		}
		int steps = Math.min(span, 48);
		for (int i = 0; i < steps; i++) {
			int a = x0 + span * i / steps, b = x0 + span * (i + 1) / steps;
			if (b > a) {
				surface.fill(a, y0, b, y1, PixelIcon.mix(left, right, steps == 1 ? 0 : i / (float) (steps - 1)));
			}
		}
	}

	void outline(float x, float y, float w, float h, float t, int color) {
		rect(x, y, w, t, color);
		rect(x, y + h - t, w, t, color);
		rect(x, y + t, t, h - 2 * t, color);
		rect(x + w - t, y + t, t, h - 2 * t, color);
	}

	/** Rechteck mit abgeschrägten Ecken (45°, pixelgenau), senkrechter Verlauf. */
	void chamfer(float x, float y, float w, float h, float c, int top, int bottom) {
		int x0 = x(x), y0 = y(y), x1 = x(x + w), y1 = y(y + h);
		int cut = Math.round(c * u);
		int height = y1 - y0;
		if (x1 <= x0 || height <= 0) {
			return;
		}
		cut = Math.max(0, Math.min(cut, Math.min((x1 - x0) / 2, height / 2)));
		for (int i = 0; i < cut; i++) {
			int inset = cut - i;
			surface.fill(x0 + inset, y0 + i, x1 - inset, y0 + i + 1, PixelIcon.mix(top, bottom, i / (float) height));
			surface.fill(x0 + inset, y1 - 1 - i, x1 - inset, y1 - i, PixelIcon.mix(top, bottom, (height - 1 - i) / (float) height));
		}
		if (top == bottom) {
			surface.fill(x0, y0 + cut, x1, y1 - cut, top);
		} else {
			surface.gradient(x0, y0 + cut, x1, y1 - cut, PixelIcon.mix(top, bottom, cut / (float) height),
				PixelIcon.mix(top, bottom, (height - cut) / (float) height));
		}
	}

	void chamfer(float x, float y, float w, float h, float c, int color) {
		chamfer(x, y, w, h, c, color, color);
	}

	/**
	 * Neon-Fläche: weicher Schein nach außen, Rahmen, Füllung mit Verlauf. {@code glow} 0 = kein Schein.
	 */
	void panel(float x, float y, float w, float h, float c, float border, int borderColor, int fillTop,
		int fillBottom, int glow) {
		if ((glow >>> 24) != 0) {
			int a = glow >>> 24;
			chamfer(x - 3, y - 3, w + 6, h + 6, c + 1.2f, PixelIcon.alpha(glow, a / 4));
			chamfer(x - 2, y - 2, w + 4, h + 4, c + 0.8f, PixelIcon.alpha(glow, a / 3));
			chamfer(x - 1, y - 1, w + 2, h + 2, c + 0.4f, PixelIcon.alpha(glow, a / 2));
		}
		chamfer(x, y, w, h, c, borderColor);
		chamfer(x + border, y + border, w - 2 * border, h - 2 * border, Math.max(0, c - border * 0.45f), fillTop,
			fillBottom);
	}

	/** Schräg angeschnittene Leiste (links oben weiter außen als links unten). */
	void slantBar(float xTop, float xBottom, float right, float y, float h, int top, int bottom) {
		int y0 = y(y), y1 = y(y + h);
		int span = Math.max(1, y1 - y0);
		for (int ry = y0; ry < y1; ry++) {
			float t = (ry - y0) / (float) span;
			int left = Math.round(ox + (xTop + (xBottom - xTop) * t + offsetX) * u);
			surface.fill(left, ry, x(right), ry + 1, PixelIcon.mix(top, bottom, t));
		}
	}

	/** Diagonale Linie entlang der Schräge von {@link #slantBar}. */
	void slantLine(float xTop, float xBottom, float y, float h, float thickness, int color) {
		int y0 = y(y), y1 = y(y + h);
		int span = Math.max(1, y1 - y0);
		int t = Math.max(1, Math.round(thickness * u));
		for (int ry = y0; ry < y1; ry++) {
			float f = (ry - y0) / (float) span;
			int left = Math.round(ox + (xTop + (xBottom - xTop) * f + offsetX) * u);
			surface.fill(left, ry, left + t, ry + 1, color);
		}
	}

	// ── Pixel-Grafik ────────────────────────────────────────────────────────

	/** Ganze Bildschirm-Pixel je Grafik-Pixel bei gewünschter Größe {@code pixel} (Design-Einheiten). */
	int pixelSize(float pixel) {
		return Math.max(1, Math.round(pixel * u));
	}

	void icon(PixelIcon icon, float cx, float cy, float pixel) {
		iconTinted(icon, cx, cy, pixel, -1);
	}

	/** Zentriert um ({@code cx}, {@code cy}); {@code tint} ≠ -1 ersetzt alle Farben (Alpha bleibt). */
	void iconTinted(PixelIcon icon, float cx, float cy, float pixel, int tint) {
		int p = pixelSize(pixel);
		int left = Math.round(ox + (cx + offsetX) * u) - icon.width * p / 2;
		int top = Math.round(oy + cy * u) - icon.height * p / 2;
		for (int y = 0; y < icon.height; y++) {
			int x = 0;
			while (x < icon.width) {
				int color = icon.at(x, y);
				int start = x;
				while (x < icon.width && icon.at(x, y) == color) {
					x++;
				}
				if ((color >>> 24) != 0) {
					int c = tint == -1 ? color : (color & 0xFF000000) | (tint & 0x00FFFFFF);
					surface.fill(left + start * p, top + y * p, left + x * p, top + (y + 1) * p, c);
				}
			}
		}
	}

	void logo(float x, float y, float w, float h) {
		surface.logo(x(x), y(y), x(x + w), y(y + h));
	}

	// ── Schrift ─────────────────────────────────────────────────────────────

	/** Ganze Bildschirm-Pixel je Schrift-Pixel für die Schriftgröße {@code scale}. */
	int textPixels(float scale) {
		return Math.max(1, Math.round(scale * u));
	}

	float textWidth(String text, float scale) {
		return surface.textWidth(text) * textPixels(scale) / u;
	}

	float capHeight(float scale) {
		return CAP * textPixels(scale) / u;
	}

	/** Text, {@code y} = Oberkante der Großbuchstaben. */
	void text(String text, float x, float y, float scale, int color) {
		surface.text(text, x(x), y(y), textPixels(scale), color);
	}

	void textRight(String text, float right, float y, float scale, int color) {
		text(text, right - textWidth(text, scale), y, scale, color);
	}

	void textCentered(String text, float cx, float y, float scale, int color) {
		text(text, cx - textWidth(text, scale) / 2f, y, scale, color);
	}

	/** Senkrecht mittig um {@code cy}. */
	void textMid(String text, float x, float cy, float scale, int color) {
		text(text, x, cy - capHeight(scale) / 2f, scale, color);
	}

	/** Pixel-Umriss wie bei Spiele-Logos: dunkle Kontur je ein Schrift-Pixel, dann die Schrift. */
	void textOutlined(String text, float x, float y, float scale, int color, int outline) {
		int p = textPixels(scale);
		float step = p / u;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 2; dy++) {
				if (dx != 0 || dy != 0) {
					text(text, x + dx * step, y + dy * step, scale, outline);
				}
			}
		}
		text(text, x, y, scale, color);
	}

	/** Leuchtende Zahl: weicher Schein in der Textfarbe, dann scharf darüber. */
	void textGlow(String text, float x, float y, float scale, int color) {
		float step = 1f / u;
		int glow = PixelIcon.alpha(color, 0x38);
		text(text, x - step, y, scale, glow);
		text(text, x + step, y, scale, glow);
		text(text, x, y - step, scale, glow);
		text(text, x, y + step, scale, glow);
		text(text, x, y, scale, color);
	}

	/** Größte Schriftgröße ≤ {@code scale}, bei der {@code text} in {@code maxWidth} passt. */
	float fit(String text, float scale, float maxWidth) {
		// bei 1,5 px je Einheit nie unter 2 px je Schrift-Pixel – lieber kürzen als unlesbar klein
		int minPixels = u >= 1.5f ? 2 : 1;
		float s = scale;
		while (textWidth(text, s) > maxWidth) {
			int p = textPixels(s);
			if (p <= minPixels) {
				break;
			}
			s = (p - 1) / u;
		}
		return s;
	}

	/** Kürzt mit „…“, falls zu breit. */
	String ellipsize(String text, float scale, float maxWidth) {
		if (textWidth(text, scale) <= maxWidth) {
			return text;
		}
		String cut = text;
		while (cut.length() > 1 && textWidth(cut + "…", scale) > maxWidth) {
			cut = cut.substring(0, cut.length() - 1);
		}
		return cut.stripTrailing() + "…";
	}

	// ── Ausschnitt ──────────────────────────────────────────────────────────

	void clip(float x, float y, float w, float h) {
		surface.pushClip(x(x), y(y), x(x + w), y(y + h));
	}

	void unclip() {
		surface.popClip();
	}
}
