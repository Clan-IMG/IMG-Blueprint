package net.clanimg.blueprint.bank;

import java.util.Map;

/**
 * Pixel-Grafik als ARGB-Raster. Gezeichnet wird sie zeilenweise in Läufen gleicher Farbe
 * ({@link Canvas#icon}), damit auch große Icons nur wenige Rechtecke kosten.
 * Reines Java ohne Minecraft-Klassen – darum testbar.
 */
final class PixelIcon {
	final int width;
	final int height;
	final int[] argb;

	private PixelIcon(int width, int height, int[] argb) {
		this.width = width;
		this.height = height;
		this.argb = argb;
	}

	int at(int x, int y) {
		return argb[y * width + x];
	}

	// ── Aus Text-Zeilen ─────────────────────────────────────────────────────

	static PixelIcon rows(Map<Character, Integer> palette, String... rows) {
		int width = rows[0].length();
		int[] argb = new int[width * rows.length];
		for (int y = 0; y < rows.length; y++) {
			if (rows[y].length() != width) {
				throw new IllegalArgumentException("Zeile " + y + " hat " + rows[y].length() + " statt " + width);
			}
			for (int x = 0; x < width; x++) {
				char c = rows[y].charAt(x);
				argb[y * width + x] = c == ' ' ? 0 : palette.getOrDefault(c, 0);
			}
		}
		return new PixelIcon(width, rows.length, argb);
	}

	PixelIcon mirrored() {
		int[] out = new int[argb.length];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				out[y * width + x] = argb[y * width + (width - 1 - x)];
			}
		}
		return new PixelIcon(width, height, out);
	}

	PixelIcon tinted(int color) {
		int[] out = new int[argb.length];
		for (int i = 0; i < argb.length; i++) {
			out[i] = argb[i] == 0 ? 0 : (argb[i] & 0xFF000000) | (color & 0x00FFFFFF);
		}
		return new PixelIcon(width, height, out);
	}

	// ── Farben ──────────────────────────────────────────────────────────────

	static int mix(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int aa = a >>> 24, ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
		int ba = b >>> 24, br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
		return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16
			| Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
	}

	static int shade(int color, float factor) {
		return factor >= 1 ? mix(color, 0xFFFFFFFF, factor - 1) : mix(color, 0xFF000000, 1 - factor);
	}

	static int alpha(int color, int alpha) {
		return (alpha & 0xFF) << 24 | (color & 0x00FFFFFF);
	}

	// ── Bitmaps ─────────────────────────────────────────────────────────────

	private static final int CYAN = 0xFF4FD8FF;
	private static final int CYAN_LIGHT = 0xFF9BEFFF;
	private static final int NAVY = 0xFF0B2547;
	private static final int WHITE = 0xFFF2F8FF;

	static final PixelIcon HOME = rows(Map.of('W', CYAN_LIGHT, 'C', CYAN, 'D', NAVY),
		"       WW       ",
		"      WWWW      ",
		"     WWWWWW     ",
		"    WWWWWWWW    ",
		"   WWWWWWWWWW   ",
		"  WWWWWWWWWWWW  ",
		" WWWWWWWWWWWWWW ",
		"WWWWWWWWWWWWWWWW",
		"  CCCCCCCCCCCC  ",
		"  CCCCCCCCCCCC  ",
		"  CCCCCDDCCCCC  ",
		"  CCCCDDDDCCCC  ",
		"  CCCCDDDDCCCC  ",
		"  CCCCDDDDCCCC  ",
		"  CCCCDDDDCCCC  ",
		"  CCCCDDDDCCCC  ");

	static final PixelIcon TRANSFER = rows(Map.of('C', CYAN),
		"         C      ",
		"         CC     ",
		" CCCCCCCCCCC    ",
		" CCCCCCCCCCCC   ",
		" CCCCCCCCCCC    ",
		"         CC     ",
		"         C      ",
		"                ",
		"      C         ",
		"     CC         ",
		"    CCCCCCCCCCC ",
		"   CCCCCCCCCCCC ",
		"    CCCCCCCCCCC ",
		"     CC         ",
		"      C         ");

	static final PixelIcon DEPOSIT = rows(Map.of('C', CYAN, 'W', CYAN_LIGHT),
		"      WWWW      ",
		"      WWWW      ",
		"      WWWW      ",
		"      WWWW      ",
		"   WWWWWWWWWW   ",
		"    WWWWWWWW    ",
		"     WWWWWW     ",
		"      WWWW      ",
		"       WW       ",
		"                ",
		"CC            CC",
		"CC            CC",
		"CC            CC",
		"CCCCCCCCCCCCCCCC",
		"CCCCCCCCCCCCCCCC");

	static final PixelIcon WITHDRAW = rows(Map.of('C', CYAN, 'W', CYAN_LIGHT),
		"       WW       ",
		"      WWWW      ",
		"     WWWWWW     ",
		"    WWWWWWWW    ",
		"   WWWWWWWWWW   ",
		"      WWWW      ",
		"      WWWW      ",
		"      WWWW      ",
		"      WWWW      ",
		"                ",
		"CC            CC",
		"CC            CC",
		"CC            CC",
		"CCCCCCCCCCCCCCCC",
		"CCCCCCCCCCCCCCCC");

	static PixelIcon calendar(int frame, int cells) {
		return rows(Map.of('C', frame, 'W', cells),
			"   CC      CC   ",
			"CCCCCCCCCCCCCCCC",
			"CCCCCCCCCCCCCCCC",
			"CCCCCCCCCCCCCCCC",
			"CC            CC",
			"CC WW  WW  WW CC",
			"CC WW  WW  WW CC",
			"CC            CC",
			"CC WW  WW  WW CC",
			"CC WW  WW  WW CC",
			"CC            CC",
			"CC WW  WW     CC",
			"CC WW  WW     CC",
			"CC            CC",
			"CCCCCCCCCCCCCCCC");
	}

	static final PixelIcon CALENDAR = calendar(CYAN, CYAN_LIGHT);
	static final PixelIcon CALENDAR_PURPLE = calendar(0xFF9E6BFF, 0xFFD7C2FF);

	static final PixelIcon EXIT = rows(Map.of('C', 0xFF6F8FB8, 'W', 0xFFFF6B7A),
		"CCCCCCCCC       ",
		"C       C       ",
		"C       C       ",
		"C       C   W   ",
		"C       C   WW  ",
		"C    WWWWWWWWWW ",
		"C    WWWWWWWWWWW",
		"C    WWWWWWWWWW ",
		"C       C   WW  ",
		"C       C   W   ",
		"C       C       ",
		"C       C       ",
		"CCCCCCCCC       ");

	static final PixelIcon BARS = rows(Map.of('C', CYAN),
		"             CCC",
		"             CCC",
		"             CCC",
		"        CCC  CCC",
		"        CCC  CCC",
		"        CCC  CCC",
		"   CCC  CCC  CCC",
		"   CCC  CCC  CCC",
		"   CCC  CCC  CCC",
		"   CCC  CCC  CCC",
		"CCCCCCCCCCCCCCCC");

	static final PixelIcon TREND = rows(Map.of('G', 0xFF2BE07A),
		"         GGGGGG ",
		"           GGGG ",
		"          GGGGG ",
		"         GGG GG ",
		"  GG    GGG  GG ",
		" GGGG  GGG      ",
		"GGGGGGGGG       ",
		"GGG GGGG        ",
		"GG   GG         ");

	static final PixelIcon WALLET = rows(Map.of('C', CYAN, 'D', 0xFF1E7FB8, 'W', CYAN_LIGHT),
		"   CCCCCCCCC    ",
		"  CWWWWWWWWWC   ",
		" CCCCCCCCCCCCCC ",
		"CCCCCCCCCCCCCCCC",
		"CCCCCCCCCCCCCCCC",
		"CCCCCCCCCCDDDDDD",
		"CCCCCCCCCCDWWDDD",
		"CCCCCCCCCCDWWDDD",
		"CCCCCCCCCCDDDDDD",
		"CCCCCCCCCCCCCCCC",
		"CCCCCCCCCCCCCCCC",
		" CCCCCCCCCCCCCC ");

	static final PixelIcon PLUS = rows(Map.of('W', WHITE),
		"    WWW    ",
		"    WWW    ",
		"    WWW    ",
		"    WWW    ",
		"WWWWWWWWWWW",
		"WWWWWWWWWWW",
		"WWWWWWWWWWW",
		"    WWW    ",
		"    WWW    ",
		"    WWW    ",
		"    WWW    ");

	static final PixelIcon CHEVRON_RIGHT = rows(Map.of('W', WHITE),
		"WW    ",
		"WWW   ",
		" WWW  ",
		"  WWW ",
		"   WWW",
		"   WWW",
		"  WWW ",
		" WWW  ",
		"WWW   ",
		"WW    ");

	static final PixelIcon CHEVRON_LEFT = CHEVRON_RIGHT.mirrored();

	static final PixelIcon CHEVRON_DOWN = rows(Map.of('W', WHITE),
		"WW      WW",
		"WWW    WWW",
		" WWW  WWW ",
		"  WWWWWW  ",
		"   WWWW   ",
		"    WW    ");

	static final PixelIcon CLOSE = rows(Map.of('W', WHITE),
		"WW     WW",
		"WWW   WWW",
		" WWW WWW ",
		"  WWWWW  ",
		"   WWW   ",
		"  WWWWW  ",
		" WWW WWW ",
		"WWW   WWW",
		"WW     WW");

	static final PixelIcon BOLT = rows(Map.of('A', 0xFF5D708C, 'B', 0xFF2A3850, 'H', 0xFF8EA2BF),
		" AAA ",
		"AHAAA",
		"AABAA",
		"AAAAB",
		" BBB ");

	// ── Prozedural ──────────────────────────────────────────────────────────

	private interface Painter {
		int color(float x, float y);
	}

	private static PixelIcon paint(int width, int height, Painter painter) {
		int[] argb = new int[width * height];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				argb[y * width + x] = painter.color(x + 0.5f, y + 0.5f);
			}
		}
		return new PixelIcon(width, height, argb);
	}

	/** Zielscheibe mit Pfeil (rot/weiß). */
	static final PixelIcon TARGET = target();

	private static PixelIcon target() {
		PixelIcon icon = paint(16, 16, (x, y) -> {
			float d = (float) Math.hypot(x - 7.5f, y - 8.5f);
			if (d > 7.4f) {
				return 0;
			}
			int ring = (int) (d / 1.55f);
			return ring % 2 == 0 ? 0xFFE8343F : 0xFFF4F4F6;
		});
		for (int i = 0; i < 7; i++) {
			set(icon, 8 + i, 8 - i, 0xFF3A3F55);
		}
		set(icon, 14, 0, 0xFFF5C542);
		set(icon, 15, 0, 0xFFF5C542);
		set(icon, 15, 1, 0xFFF5C542);
		set(icon, 13, 0, 0xFFE0A92A);
		set(icon, 15, 2, 0xFFE0A92A);
		return icon;
	}

	/** Zahnrad mit Verlauf von oben hell nach unten dunkel. */
	static PixelIcon gear(int top, int bottom) {
		return paint(16, 16, (x, y) -> {
			float dx = x - 8f, dy = y - 8f;
			float d = (float) Math.hypot(dx, dy);
			double angle = Math.atan2(dy, dx);
			boolean tooth = Math.cos(8 * angle) > 0.15;
			boolean body = d <= 5.4f && d > 2.3f;
			boolean edge = tooth && d > 5.4f && d <= 7.7f;
			return body || edge ? mix(top, bottom, y / 16f) : 0;
		});
	}

	static final PixelIcon GEAR = gear(0xFF8FE3FF, 0xFF2D8FD6);

	/** Uhr mit Zeigern (Daueraufträge). */
	static final PixelIcon CLOCK = paint(16, 16, (x, y) -> {
		float d = (float) Math.hypot(x - 8f, y - 8f);
		boolean ring = d >= 5.6f && d <= 7.6f;
		boolean hourHand = x >= 7f && x <= 9f && y >= 3.5f && y <= 9f;
		boolean minuteHand = y >= 7f && y <= 9f && x >= 7f && x <= 12f;
		if (ring) {
			double angle = Math.toDegrees(Math.atan2(y - 8f, x - 8f));
			return angle > 150 || angle < -165 ? 0 : CYAN;
		}
		return hourHand || minuteHand ? CYAN_LIGHT : 0;
	});

	/** Grüner Kreis mit weißem Haken (aktiver Dauerauftrag). */
	static final PixelIcon CHECK = check();

	private static PixelIcon check() {
		PixelIcon icon = paint(16, 16, (x, y) -> {
			float d = (float) Math.hypot(x - 8f, y - 8f);
			if (d > 7.7f) {
				return 0;
			}
			return d > 6.6f ? 0xFF14A653 : mix(0xFF3BF08A, 0xFF18C060, y / 16f);
		});
		int[][] points = {{3, 8}, {4, 9}, {5, 10}, {6, 11}, {7, 10}, {8, 9}, {9, 8}, {10, 7}, {11, 6}, {12, 5}};
		for (int[] p : points) {
			set(icon, p[0], p[1], 0xFF0B3B1E);
			set(icon, p[0], p[1] - 1, 0xFF0B3B1E);
		}
		return icon;
	}

	/** Zwei Münzstapel (Gesamtvermögen). */
	static final PixelIcon COINS = coins();

	private static PixelIcon coins() {
		int width = 34, height = 30;
		int[] argb = new int[width * height];
		PixelIcon icon = new PixelIcon(width, height, argb);
		int[][] stackA = {{10, 24}, {10, 20}, {10, 16}, {10, 12}, {10, 8}};
		int[][] stackB = {{23, 25}, {23, 21}, {23, 17}};
		for (int[] coin : stackA) {
			coin(icon, coin[0], coin[1]);
		}
		for (int[] coin : stackB) {
			coin(icon, coin[0], coin[1]);
		}
		return icon;
	}

	private static void coin(PixelIcon icon, float cx, float cy) {
		float rx = 9.5f, ry = 3.4f;
		int thickness = 3;
		for (int y = 0; y < icon.height; y++) {
			for (int x = 0; x < icon.width; x++) {
				float px = x + 0.5f, py = y + 0.5f;
				float top = sq((px - cx) / rx) + sq((py - cy) / ry);
				if (top <= 1f) {
					int color = top > 0.62f ? 0xFFE8A91C : 0xFFFFD84A;
					if (top < 0.25f && px < cx && py < cy) {
						color = 0xFFFFEFA0;
					}
					set(icon, x, y, color);
					continue;
				}
				for (int k = 1; k <= thickness; k++) {
					if (sq((px - cx) / rx) + sq((py - cy - k) / ry) <= 1f) {
						set(icon, x, y, (x % 3 == 0) ? 0xFFB57A0E : 0xFFD99A18);
						break;
					}
				}
			}
		}
	}

	/** Isometrischer Würfel in der Kontofarbe: Deckel hell, links Grundfarbe, rechts dunkel, Glanzkante. */
	static PixelIcon cube(int size, int base) {
		float n = size;
		float half = n / 2f, quarter = n / 4f;
		int top = shade(base, 1.38f);
		int topFar = shade(base, 1.15f);
		int left = base;
		int right = shade(base, 0.62f);
		int gloss = shade(base, 1.75f);
		return paint(size, size, (x, y) -> {
			float dx = Math.abs(x - half);
			// Deckel: Raute mit Steigung 1:2
			if (dx + 2 * Math.abs(y - quarter) <= half) {
				float edge = half - (dx + 2 * Math.abs(y - quarter));
				if (edge < 1.2f && y < quarter + 0.5f) {
					return gloss;
				}
				return mix(top, topFar, y / (half));
			}
			if (x < half) {
				float upper = quarter + x / 2f;
				if (y >= upper && y <= upper + half) {
					if (x < 1.2f || y - upper < 1.0f) {
						return shade(left, 1.25f);
					}
					return mix(left, shade(left, 0.82f), (y - upper) / half);
				}
			} else {
				float upper = half - (x - half) / 2f;
				if (y >= upper && y <= upper + half) {
					if (y - upper < 1.0f) {
						return shade(right, 1.3f);
					}
					return mix(right, shade(right, 0.8f), (y - upper) / half);
				}
			}
			return 0;
		});
	}

	private static float sq(float v) {
		return v * v;
	}

	private static void set(PixelIcon icon, int x, int y, int color) {
		if (x >= 0 && y >= 0 && x < icon.width && y < icon.height) {
			icon.argb[y * icon.width + x] = color;
		}
	}
}
