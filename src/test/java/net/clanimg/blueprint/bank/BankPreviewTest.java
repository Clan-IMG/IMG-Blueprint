package net.clanimg.blueprint.bank;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Rendert das Bank-Fenster ohne Spiel als Bild – mit der echten Minecraft-Bitmap-Schrift aus dem
 * Spiel-Jar. Prüft, dass alle Seiten, Auswahllisten und Dialoge ohne Fehler zeichnen. Mit
 * {@code BANK_PREVIEW_DIR=/pfad} werden die Bilder als PNG gespeichert (zum Anschauen).
 */
class BankPreviewTest {
	@Test
	void rendersAllPages() throws IOException {
		Path dir = System.getenv("BANK_PREVIEW_DIR") == null ? null : Path.of(System.getenv("BANK_PREVIEW_DIR"));
		if (dir != null) {
			Files.createDirectories(dir);
		}
		McFont font = McFont.load();

		shot(dir, font, "01-uebersicht-1080p", 1920, 1080, (ui, s) -> s.hover(ui, 540, 323));
		shot(dir, font, "02-uebersicht-4k", 3840, 2160, (ui, s) -> s.hover(ui, 104, 140));
		shot(dir, font, "03-uebersicht-1366", 1366, 768, (ui, s) -> { });
		shot(dir, font, "04-ueberweisung-auswahl", 1920, 1080, (ui, s) -> {
			ui.showPage("TRANSFER");
			s.frame(ui);
			s.click(ui, 500, 135); // „Auf Konto“ öffnen
			s.frame(ui);
			s.hover(ui, 480, 200);
		});
		shot(dir, font, "05-abheben-dialog", 1920, 1080, (ui, s) -> {
			ui.showPage("WITHDRAW");
			s.frame(ui);
			s.click(ui, 300, 185);
			ui.type("2500");
			s.click(ui, 300, 235);
			ui.type("Material für A127");
			s.frame(ui);
			s.click(ui, 300, 311); // Auszahlung bestätigen → Rückfrage
		});
		shot(dir, font, "06-konto-details", 1920, 1080, (ui, s) -> ui.openFirstAccount());
		shot(dir, font, "07-dauerauftraege", 1920, 1080, (ui, s) -> ui.showPage("ORDERS"));
		shot(dir, font, "08-neuer-dauerauftrag", 1920, 1080, (ui, s) -> {
			ui.showPage("NEW_ORDER");
			s.frame(ui);
			s.click(ui, 300, 133);
			ui.type("Lohn Bauteam");
		});
		shot(dir, font, "09-zielbestaende", 1920, 1080, (ui, s) -> ui.showPage("GOALS"));
		shot(dir, font, "10-einstellungen", 1920, 1080, (ui, s) -> ui.showPage("SETTINGS"));
		shot(dir, font, "11-neues-konto", 1920, 1080, (ui, s) -> {
			ui.showPage("NEW_ACCOUNT");
			s.frame(ui);
			s.click(ui, 300, 133);
			ui.type("Eventkasse");
			s.frame(ui);
			s.click(ui, 300, 185); // „Fest“ wählen
		});
		shot(dir, font, "12-einzahlen-fehler", 1920, 1080, (ui, s) -> {
			ui.showPage("DEPOSIT");
			s.frame(ui);
			s.click(ui, 300, 311); // ohne Betrag → Fehlermeldung
		});
		shot(dir, font, "13-kopfmenue", 1920, 1080, (ui, s) -> {
			s.click(ui, 760, 29);
			s.frame(ui);
			s.hover(ui, 720, 89);
		});
	}

	private interface Scenario {
		void run(BankUi ui, Session session);
	}

	/** Ein Fenster in fester Größe mit steuerbarer Uhr. */
	private static final class Session {
		final int width;
		final int height;
		final McFont font;
		long now = 1_000_000;
		double mouseX = -1;
		double mouseY = -1;
		BufferedImage image;
		Canvas canvas;

		Session(int width, int height, McFont font) {
			this.width = width;
			this.height = height;
			this.font = font;
		}

		void frame(BankUi ui) {
			now += 3000; // Animationen sind fertig
			image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			g.setColor(new Color(0x3F, 0x5E, 0x2C));
			g.fillRect(0, 0, width, height);
			g.setColor(new Color(0x02, 0x08, 0x14, 0xC8));
			g.fillRect(0, 0, width, height);
			ImageSurface surface = new ImageSurface(g, font);
			canvas = new Canvas(surface, 1, width, height);
			ui.render(canvas, mouseX, mouseY);
			g.dispose();
		}

		void hover(BankUi ui, float x, float y) {
			mouseX = canvas.ox + x * canvas.u;
			mouseY = canvas.oy + y * canvas.u;
			frame(ui);
			frame(ui);
		}

		void click(BankUi ui, float x, float y) {
			hover(ui, x, y);
			ui.clickAt(x, y);
		}
	}

	private static void shot(Path dir, McFont font, String name, int width, int height, Scenario scenario)
		throws IOException {
		BankUi.resetForPreview();
		long[] clock = {0};
		Session session = new Session(width, height, font);
		BankUi ui = new BankUi(new BankUi.Host() {
			@Override
			public String player() {
				return "Micha_IMG";
			}

			@Override
			public long now() {
				return session.now;
			}

			@Override
			public void sound(BankUi.Sound sound) {
				clock[0]++;
			}

			@Override
			public String clipboard() {
				return "";
			}

			@Override
			public void close() {
			}
		});
		session.frame(ui);
		session.frame(ui);
		scenario.run(ui, session);
		session.frame(ui);
		session.frame(ui);
		assertTrue(session.image.getRGB(width / 2, height / 2) != 0);
		if (dir != null) {
			ImageIO.write(session.image, "png", dir.resolve(name + ".png").toFile());
		}
	}

	// ── Bild als Zeichenfläche ──────────────────────────────────────────────

	private static final class ImageSurface implements Surface {
		private final Graphics2D g;
		private final McFont font;
		private final Deque<Rectangle> clips = new ArrayDeque<>();
		private static BufferedImage logo;

		ImageSurface(Graphics2D g, McFont font) {
			this.g = g;
			this.font = font;
			g.setComposite(AlphaComposite.SrcOver);
		}

		@Override
		public void fill(int x0, int y0, int x1, int y1, int argb) {
			if (x1 <= x0 || y1 <= y0) {
				return;
			}
			g.setColor(new Color(argb, true));
			g.fillRect(x0, y0, x1 - x0, y1 - y0);
		}

		@Override
		public void gradient(int x0, int y0, int x1, int y1, int top, int bottom) {
			int h = y1 - y0;
			for (int i = 0; i < h; i++) {
				fill(x0, y0 + i, x1, y0 + i + 1, PixelIcon.mix(top, bottom, h <= 1 ? 0 : i / (float) (h - 1)));
			}
		}

		@Override
		public void text(String text, int x, int y, int pixels, int argb) {
			g.setColor(new Color(argb, true));
			font.draw(g, text, x, y, pixels);
		}

		@Override
		public int textWidth(String text) {
			return font.width(text);
		}

		@Override
		public void logo(int x0, int y0, int x1, int y1) {
			try {
				if (logo == null) {
					try (InputStream in = BankPreviewTest.class.getResourceAsStream(
						"/assets/img_blueprint/textures/gui/bank_logo.png")) {
						logo = ImageIO.read(in);
					}
				}
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(logo, x0, y0, x1 - x0, y1 - y0, null);
		}

		@Override
		public void pushClip(int x0, int y0, int x1, int y1) {
			Rectangle next = new Rectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
			if (!clips.isEmpty()) {
				next = next.intersection(clips.peek());
			}
			clips.push(next);
			g.setClip(next);
		}

		@Override
		public void popClip() {
			clips.pop();
			g.setClip(clips.isEmpty() ? null : clips.peek());
		}

		@Override
		public void nextLayer() {
		}
	}

	// ── Minecraft-Bitmap-Schrift ────────────────────────────────────────────

	/** Liest die Bitmap-Schrift wie das Spiel: erster Anbieter mit dem Zeichen gewinnt. */
	private static final class McFont {
		private record Glyph(BufferedImage sheet, int cellX, int cellY, int cellW, int cellH, float scale, int width,
			int ascent) {
			int advance() {
				return (int) (0.5 + width * scale) + 1;
			}
		}

		private final Map<Integer, Glyph> glyphs = new HashMap<>();
		private final Map<Integer, Integer> spaces = new HashMap<>();

		static McFont load() throws IOException {
			McFont font = new McFont();
			font.spaces.put((int) ' ', 4);
			font.spaces.put(0x200C, 0);
			JsonObject json;
			try (InputStream in = resource("assets/minecraft/font/include/default.json")) {
				json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			}
			for (JsonElement element : json.getAsJsonArray("providers")) {
				JsonObject provider = element.getAsJsonObject();
				if (!"bitmap".equals(provider.get("type").getAsString())) {
					continue;
				}
				String file = provider.get("file").getAsString().replace("minecraft:", "");
				BufferedImage sheet;
				try (InputStream in = resource("assets/minecraft/textures/" + file)) {
					sheet = ImageIO.read(in);
				}
				int height = provider.has("height") ? provider.get("height").getAsInt() : 8;
				int ascent = provider.get("ascent").getAsInt();
				JsonArray rows = provider.getAsJsonArray("chars");
				int[][] codepoints = new int[rows.size()][];
				for (int r = 0; r < rows.size(); r++) {
					codepoints[r] = rows.get(r).getAsString().codePoints().toArray();
				}
				int cols = codepoints[0].length;
				int cellW = sheet.getWidth() / cols;
				int cellH = sheet.getHeight() / codepoints.length;
				float scale = height / (float) cellH;
				for (int r = 0; r < codepoints.length; r++) {
					for (int col = 0; col < codepoints[r].length; col++) {
						int cp = codepoints[r][col];
						if (cp == 0 || font.glyphs.containsKey(cp)) {
							continue;
						}
						int width = 0;
						for (int x = cellW - 1; x >= 0 && width == 0; x--) {
							for (int y = 0; y < cellH; y++) {
								if ((sheet.getRGB(col * cellW + x, r * cellH + y) >>> 24) != 0) {
									width = x + 1;
									break;
								}
							}
						}
						font.glyphs.put(cp, new Glyph(sheet, col * cellW, r * cellH, cellW, cellH, scale, width, ascent));
					}
				}
			}
			return font;
		}

		private static InputStream resource(String path) throws IOException {
			InputStream in = BankPreviewTest.class.getClassLoader().getResourceAsStream(path);
			if (in == null) {
				throw new IOException("nicht im Klassenpfad: " + path);
			}
			return in;
		}

		int width(String text) {
			int sum = 0;
			for (int cp : text.codePoints().toArray()) {
				sum += advance(cp);
			}
			return sum;
		}

		private int advance(int cp) {
			if (spaces.containsKey(cp)) {
				return spaces.get(cp);
			}
			Glyph glyph = glyphs.get(cp);
			return glyph == null ? 6 : glyph.advance(); // im Spiel übernimmt Unifont
		}

		void draw(Graphics2D g, String text, int x, int y, int pixels) {
			float cursor = x;
			for (int cp : text.codePoints().toArray()) {
				Glyph glyph = glyphs.get(cp);
				if (glyph != null) {
					int top = y + Math.round((7 - glyph.ascent()) * pixels);
					for (int gy = 0; gy < glyph.cellH(); gy++) {
						for (int gx = 0; gx < glyph.width(); gx++) {
							if ((glyph.sheet().getRGB(glyph.cellX() + gx, glyph.cellY() + gy) >>> 24) > 0x40) {
								int px = Math.round(cursor + gx * glyph.scale() * pixels);
								int py = Math.round(top + gy * glyph.scale() * pixels);
								int size = Math.max(1, Math.round(glyph.scale() * pixels));
								g.fillRect(px, py, size, size);
							}
						}
					}
				} else if (!spaces.containsKey(cp)) {
					g.drawRect(Math.round(cursor), y, 4 * pixels, 7 * pixels); // fehlt hier, im Spiel Unifont
				}
				cursor += advance(cp) * pixels;
			}
		}
	}
}
