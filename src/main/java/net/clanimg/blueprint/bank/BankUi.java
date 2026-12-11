package net.clanimg.blueprint.bank;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.clanimg.blueprint.bank.BankData.Account;
import net.clanimg.blueprint.bank.BankData.GoalMode;
import net.clanimg.blueprint.bank.BankData.Interval;
import net.clanimg.blueprint.bank.BankData.StandingOrder;
import net.clanimg.blueprint.bank.BankData.Tx;

/**
 * Clan IMG Bank – Zustand, Zeichnen und Eingabe des Fensters für {@code /img bank}.
 *
 * <p>Komplett clientseitig und mit Testdaten ({@link BankData}): Es wird nichts an den Minecraft-Server
 * gesendet, keine Items bewegt, nichts an die API gebucht. Gezeichnet wird alles selbst auf einem festen
 * Design-Raster ({@link Canvas}), das in echte Bildschirmpixel umgerechnet wird – darum auch in 4K scharf.
 * Minecraft kennt diese Klasse nur über {@link BankScreen}; ohne Spiel lässt sie sich als Bild rendern
 * (Vorschau-Test).
 *
 * <p>Aufbau wie die Vorlage: Kopfzeile mit Logo und Spielername, Navigation links, Inhalt in der Mitte,
 * Daueraufträge und Zielbestände rechts (immer sichtbar).
 */
final class BankUi {
	/** Was das Fenster vom Spiel braucht. */
	interface Host {
		String player();

		long now();

		void sound(Sound sound);

		String clipboard();

		void close();
	}

	enum Sound { CLICK, SUCCESS, ERROR }

	enum Cursor { HAND, TEXT }

	// Farben
	private static final int WHITE = 0xFFF1F7FF;
	private static final int TEXT = 0xFFD6E6F8;
	private static final int MUTED = 0xFF86A9CF;
	private static final int DIM = 0xFF5B7DA5;
	private static final int CYAN = 0xFF3EE6F2;
	private static final int NEON = 0xFF38C8FF;
	private static final int NEON_LIGHT = 0xFF9BEFFF;
	private static final int LINE = 0xFF173F6B;
	private static final int GREEN = 0xFF35E08A;
	private static final int RED = 0xFFFF6B7A;
	private static final int ORANGE = 0xFFFFB347;
	private static final int PANEL_BORDER = 0xFF1F78BF;
	private static final int PANEL_TOP = 0xFF0C2244;
	private static final int PANEL_BOTTOM = 0xFF08172F;

	// Bereiche (Design-Einheiten)
	private static final float CENTER_X = 198;
	private static final float CENTER_W = 402;
	private static final float RIGHT_X = 608;
	private static final float RIGHT_W = 210;
	private static final float CONTENT_TOP = 66;
	private static final float CONTENT_BOTTOM = 408;

	// Einstellungen und Testdaten bleiben erhalten, solange das Spiel läuft
	private static BankData data;
	private static boolean sounds = true;
	private static boolean animations = true;
	private static boolean confirmWithdraw = true;

	private enum Page { OVERVIEW, TRANSFER, DEPOSIT, WITHDRAW, ORDERS, NEW_ORDER, GOALS, SETTINGS, ACCOUNT, NEW_ACCOUNT }

	private record Hit(String id, float x, float y, float w, float h, int layer, Runnable action, Cursor cursor) {
		boolean contains(float px, float py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	private static final class Scroll {
		float target;
		float current;
		float max;
	}

	private record Region(float x, float y, float w, float h, int layer, Scroll scroll) {
		boolean contains(float px, float py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	private record Option(String label, int cubeColor, PixelIcon icon, String right) {
	}

	private record Dropdown(String id, float x, float y, float w, List<Option> options, int selected, IntConsumer pick) {
	}

	private record Modal(String title, String text, String confirm, boolean danger, Runnable onConfirm) {
	}

	private record Drag(Scroll scroll, float startMouse, float startValue, float ratio) {
	}

	private Canvas c;
	private List<Hit> hits = new ArrayList<>();
	private List<Hit> lastHits = new ArrayList<>();
	private final List<Region> regions = new ArrayList<>();
	private final List<Region> lastRegions = new ArrayList<>();
	private final Map<String, Float> anim = new HashMap<>();
	private final Map<String, Scroll> scrolls = new HashMap<>();
	private final Map<Integer, PixelIcon> cubes = new HashMap<>();
	private final List<TextField> fieldOrder = new ArrayList<>();
	private float[] clipRect;
	private int layer;
	private int activeLayer;
	private String hovered;
	private Cursor hoveredCursor;
	private float mx;
	private float my;
	private long lastFrame;
	private float dt;
	private final Host host;
	private final long openedAt;

	private Page page = Page.OVERVIEW;
	private long pageSince;
	private String detailId;
	private Dropdown dropdown;
	private Modal modal;
	private String toast;
	private int toastColor;
	private long toastAt;
	private Drag drag;
	private TextField focused;
	private Runnable submit;
	private String formError;

	// Formulare
	private String trFrom;
	private String trTo;
	private final TextField trAmount = new TextField("0", 9, true);
	private final TextField trText = new TextField("z. B. Lohn Dezember", 48, false);
	private String depTo;
	private boolean topUp;
	private final TextField depAmount = new TextField("0", 9, true);
	private final TextField depText = new TextField("z. B. Auftrag A127", 48, false);
	private String wdFrom;
	private final TextField wdAmount = new TextField("0", 9, true);
	private final TextField wdReason = new TextField("z. B. Material für A127", 48, false);
	private final TextField accName = new TextField("z. B. Eventkasse", 24, false);
	private final TextField accDesc = new TextField("Wofür ist das Konto?", 48, false);
	private int accColor;
	private GoalMode accGoalMode = GoalMode.NONE;
	private final TextField accGoal = new TextField("0", 9, true);
	private final TextField orderName = new TextField("z. B. Lohn Bauteam", 32, false);
	private String orderFrom;
	private String orderTo;
	private final TextField orderAmount = new TextField("0", 9, true);
	private Interval orderInterval = Interval.MONTHLY;
	private int orderWeekday = 1;
	private final TextField orderDay = new TextField("1", 2, true);
	private final Map<String, TextField> goalFields = new HashMap<>();

	BankUi(Host host) {
		this.host = host;
		this.openedAt = host.now();
		this.pageSince = openedAt;
		init();
	}

	private static BankData data(String player) {
		if (data == null) {
			data = BankData.demo(player);
		}
		return data;
	}

	/** Für den Vorschau-Test: immer frische Testdaten und Standard-Einstellungen. */
	static void resetForPreview() {
		data = null;
		sounds = true;
		animations = true;
		confirmWithdraw = true;
	}

	private String player() {
		return host.player();
	}

	private void init() {
		data(player());
		if (trFrom == null && !data.accounts.isEmpty()) {
			trFrom = data.accounts.get(0).id;
			trTo = data.accounts.size() > 1 ? data.accounts.get(1).id : null;
			depTo = trFrom;
			wdFrom = trFrom;
			orderFrom = trFrom;
			orderTo = trTo;
		}
	}

	// ── Rendern ─────────────────────────────────────────────────────────────

	/** Zeichnet ein Bild; gibt den Mauszeiger zurück, den das Spiel zeigen soll (oder {@code null}). */
	Cursor render(Canvas canvas, double guiMouseX, double guiMouseY) {
		long now = host.now();
		dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		c = canvas;
		mx = c.toDesignX(guiMouseX);
		my = c.toDesignY(guiMouseY);

		activeLayer = dropdown != null || modal != null ? 1 : 0;
		Hit top = topHit(lastHits);
		hovered = top == null ? null : top.id();
		hoveredCursor = top == null ? null : top.cursor();

		hits.clear();
		lastRegions.clear();
		lastRegions.addAll(regions);
		regions.clear();
		fieldOrder.clear();
		submit = null;
		layer = 0;

		drawChrome(now);
		drawHeader();
		drawNav(now);

		c.offsetX = animations ? (1 - ease(Math.min(1f, (now - pageSince) / 220f))) * 10 : 0;
		drawPage(now);
		c.offsetX = 0;

		drawStandingOrders(now);
		drawGoals(now);
		drawFooter();

		if (dropdown != null || modal != null || toast != null) {
			c.surface.nextLayer();
			layer = 1;
			if (modal != null) {
				drawModal();
			}
			if (dropdown != null) {
				drawDropdown();
			}
			drawToast(now);
		}

		// Treffer dieses Bildes gelten für Maus und Hover im nächsten
		List<Hit> fresh = hits;
		hits = lastHits;
		lastHits = fresh;
		return hoveredCursor;
	}

	private Hit topHit(List<Hit> list) {
		for (int i = list.size() - 1; i >= 0; i--) {
			Hit hit = list.get(i);
			if (hit.layer() >= activeLayer && hit.contains(mx, my)) {
				return hit;
			}
		}
		return null;
	}

	// ── Rahmen, Kopf, Navigation ────────────────────────────────────────────

	private void drawChrome(long now) {
		c.panel(0, 0, Canvas.WIDTH, Canvas.HEIGHT, 16, 3, 0xFF41587A, 0xFF1C2A40, 0xFF111B2C, 0);
		c.chamfer(5, 5, Canvas.WIDTH - 10, Canvas.HEIGHT - 10, 13, 0xFF0A1322);
		c.panel(8, 8, Canvas.WIDTH - 16, Canvas.HEIGHT - 16, 11, 1.5f, 0xFF1B66A8, 0xFF0A1A33, 0xFF050D1C, 0);
		for (float y = 12; y < Canvas.HEIGHT - 12; y += 5) {
			c.rect(12, y, Canvas.WIDTH - 24, 1, 0x064FD8FF); // feine Scanlines
		}
		// Halteplatte mit Schrauben links oben und Schrauben in den Ecken
		c.panel(14, 14, 18, 40, 3, 1, 0xFF2E4566, 0xFF1A2A42, 0xFF121E31, 0);
		c.icon(PixelIcon.BOLT, 23, 24, 1.3f);
		c.icon(PixelIcon.BOLT, 23, 44, 1.3f);
	}

	private void drawHeader() {
		// Logo-Platte (Achteck) mit Clan-IMG-Logo
		c.panel(38, 10, 78, 56, 14, 2, 0xFF35B6F0, 0xFF0F2D55, 0xFF081A33, 0x7038C8FF);
		c.logo(53, 14, 48, 48);

		c.textOutlined("CLAN IMG", 126, 15, 2.5f, WHITE, 0xFF04101F);
		c.textOutlined("BANK", 126, 39, 2.5f, 0xFF2FD3F5, 0xFF04101F);

		// Kopfleiste mit Schräge und Neonkante
		c.slantBar(262, 290, Canvas.WIDTH - 14, 10, 40, 0xFF0E2546, 0xFF0A1B35);
		c.rect(262, 10, Canvas.WIDTH - 276, 1, 0xFF1C5C96);
		c.slantLine(262, 290, 10, 40, 2, NEON);
		c.rect(290, 48, Canvas.WIDTH - 304, 2, NEON);
		c.rect(290, 50, Canvas.WIDTH - 304, 2, PixelIcon.alpha(NEON, 0x40));
		c.rect(290, 52, Canvas.WIDTH - 304, 1, PixelIcon.alpha(NEON, 0x18));

		// Spielername mit Menü
		String name = player();
		float scale = c.fit(name, 2f, 220);
		float nameW = c.textWidth(name, scale);
		float right = 796;
		float hv = hover("header_menu");
		c.textMid(name, right - nameW, 29, scale, PixelIcon.mix(WHITE, NEON_LIGHT, hv));
		c.icon(PixelIcon.CHEVRON_DOWN, right + 14, 30, 1.2f);
		if (hv > 0.01f) {
			c.rect(right - nameW, 40, nameW + 22, 1, PixelIcon.alpha(NEON, (int) (0xC0 * hv)));
		}
		hit("header_menu", right - nameW - 8, 14, nameW + 34, 30, () -> {
			List<Option> options = List.of(
				new Option("Übersicht", 0, PixelIcon.HOME, ""),
				new Option("Einstellungen", 0, PixelIcon.GEAR, ""),
				new Option("Menü verlassen", 0, PixelIcon.EXIT, ""));
			openDropdown("header_menu", right - 170, 50, 184, options, -1, i -> {
				switch (i) {
					case 0 -> go(Page.OVERVIEW);
					case 1 -> go(Page.SETTINGS);
					default -> host.close();
				}
			});
		});
	}

	private static final String[] NAV_LABELS = {
		"Übersicht", "Überweisung", "Einzahlen", "Abheben", "Daueraufträge", "Zielbestände", "Einstellungen",
	};
	private static final PixelIcon[] NAV_ICONS = {
		PixelIcon.HOME, PixelIcon.TRANSFER, PixelIcon.DEPOSIT, PixelIcon.WITHDRAW, PixelIcon.CALENDAR,
		PixelIcon.TARGET, PixelIcon.GEAR,
	};
	private static final Page[] NAV_PAGES = {
		Page.OVERVIEW, Page.TRANSFER, Page.DEPOSIT, Page.WITHDRAW, Page.ORDERS, Page.GOALS, Page.SETTINGS,
	};

	private void drawNav(long now) {
		c.panel(16, CONTENT_TOP, 176, 336, 8, 1.5f, LINE, 0xFF0A1932, 0xFF071427, 0);
		float labelScale = 1.5f;
		for (String label : NAV_LABELS) {
			labelScale = Math.min(labelScale, c.fit(label, 1.5f, 122));
		}
		Page group = switch (page) {
			case ACCOUNT, NEW_ACCOUNT -> Page.OVERVIEW;
			case NEW_ORDER -> Page.ORDERS;
			default -> page;
		};
		float pulse = (float) (0.5 + 0.5 * Math.sin(now / 420.0));
		for (int i = 0; i < NAV_LABELS.length; i++) {
			String id = "nav" + i;
			float x = 20, y = 72 + i * 46, w = 168, h = 42;
			boolean active = NAV_PAGES[i] == group;
			float hv = hover(id);
			float shift = active ? 0 : hv * 3;
			int border = active ? PixelIcon.mix(0xFF4FD8FF, NEON_LIGHT, pulse * 0.6f) : PixelIcon.mix(0xFF1B416B, 0xFF3E9BE0, hv);
			int top = active ? 0xFF1D69B0 : PixelIcon.mix(0xFF0F2645, 0xFF153862, hv);
			int bottom = active ? 0xFF0E3A6E : PixelIcon.mix(0xFF0A1B35, 0xFF0F2A4D, hv);
			int glow = active ? PixelIcon.alpha(NEON, 0x80 + (int) (0x50 * pulse)) : PixelIcon.alpha(NEON, (int) (0x50 * hv));
			c.panel(x + shift, y, w, h, 6, active ? 2 : 1.25f, border, top, bottom, glow);
			if (active) {
				c.rect(x + shift + 6, y + 3, w - 12, 1, PixelIcon.alpha(0xFFFFFFFF, 0x30));
			}
			c.icon(NAV_ICONS[i], x + shift + 23, y + h / 2, 1.5f);
			c.textMid(NAV_LABELS[i], x + shift + 43, y + h / 2, labelScale,
				active ? WHITE : PixelIcon.mix(0xFFB7D0EC, WHITE, hv));
			Page target = NAV_PAGES[i];
			hit(id, x, y, w, h, () -> {
				if (target == Page.DEPOSIT) {
					topUp = false;
				}
				go(target);
			});
		}

		// Menü verlassen
		float hv = hover("nav_exit");
		c.panel(16, 412, 176, 40, 6, 1.25f, PixelIcon.mix(0xFF33405A, 0xFFFF6B7A, hv), PixelIcon.mix(0xFF101C30, 0xFF2A1426, hv),
			PixelIcon.mix(0xFF0B1424, 0xFF1C0D1A, hv), hv > 0 ? PixelIcon.alpha(RED, (int) (0x50 * hv)) : 0);
		c.icon(PixelIcon.EXIT, 42, 432, 1.5f);
		float exitScale = Math.min(labelScale, c.fit("Menü verlassen", 1.5f, 122));
		c.textMid(c.ellipsize("Menü verlassen", exitScale, 122), 63, 432, exitScale, PixelIcon.mix(MUTED, WHITE, hv));
		hit("nav_exit", 16, 412, 176, 40, host::close);
	}

	private void drawFooter() {
		c.slantLine(198, 184, 420, 16, 1.5f, PixelIcon.alpha(NEON, 0xC0));
		c.rect(198, 420, Canvas.WIDTH - 212, 1.5f, NEON);
		c.rect(198, 421.5f, Canvas.WIDTH - 212, 2, PixelIcon.alpha(NEON, 0x30));
		c.vgrad(200, 426, Canvas.WIDTH - 216, 28, 0xFF081730, 0xFF050F21);
		String note = "Vorschau mit Testdaten – es wird nichts gebucht und es werden keine Items bewegt.";
		c.textMid(c.ellipsize(note, 1f, 600), 214, 440, 1f, DIM);
	}

	// ── Seiten ──────────────────────────────────────────────────────────────

	private void drawPage(long now) {
		switch (page) {
			case OVERVIEW -> drawOverview(now);
			case TRANSFER -> drawTransfer();
			case DEPOSIT -> drawDeposit();
			case WITHDRAW -> drawWithdraw();
			case ORDERS -> drawOrdersPage(now);
			case NEW_ORDER -> drawNewOrder();
			case GOALS -> drawGoalsPage(now);
			case SETTINGS -> drawSettings();
			case ACCOUNT -> drawAccount(now);
			case NEW_ACCOUNT -> drawNewAccount();
		}
	}

	private void panel(float x, float y, float w, float h) {
		c.panel(x, y, w, h, 8, 1.5f, PANEL_BORDER, PANEL_TOP, PANEL_BOTTOM, 0x3038C8FF);
	}

	/** Panel mit Titelzeile; gibt die Oberkante des Inhalts zurück. */
	private float titled(float x, float y, float w, float h, PixelIcon icon, String title, Page back) {
		panel(x, y, w, h);
		c.icon(icon, x + 18, y + 16, 1.4f);
		float maxW = w - 52 - (back != null ? 84 : 0);
		c.textMid(title, x + 38, y + 16, c.fit(title, 2f, maxW), WHITE);
		c.rect(x + 2, y + 32, w - 4, 1, 0xFF1A4A7A);
		c.rect(x + 2, y + 33, w - 4, 1, PixelIcon.alpha(NEON, 0x18));
		if (back != null) {
			secondary("back", x + w - 84, y + 6, 76, 21, "Zurück", PixelIcon.CHEVRON_LEFT, null, () -> go(back));
		}
		return y + 34;
	}

	private void drawOverview(long now) {
		float appear = appear(now, 700);

		// Finanzübersicht
		titled(CENTER_X, CONTENT_TOP, CENTER_W, 98, PixelIcon.BARS, "Finanzübersicht", null);
		c.icon(PixelIcon.COINS, 231, 132, 1.3f);
		float labelScale = Math.min(c.fit("Gesamtvermögen", 1.25f, 150), c.fit("Monatlicher Umsatz", 1.25f, 126));
		c.text("Gesamtvermögen", 262, 110, labelScale, 0xFF7CC8EE);
		String total = BankData.money(Math.round(data.total() * appear));
		c.textGlow(total, 262, 126, c.fit(total, 3f, 150), CYAN);
		c.rect(420, 106, 1.5f, 50, 0xFF1A4A7A);
		c.icon(PixelIcon.TREND, 446, 132, 1.6f);
		c.text(c.ellipsize("Monatlicher Umsatz", labelScale, 126), 470, 110, labelScale, 0xFF7CC8EE);
		String turnover = BankData.signedMoney(Math.round(data.monthlyTurnover(System.currentTimeMillis()) * appear));
		c.textGlow(turnover, 470, 126, c.fit(turnover, 3f, 124), CYAN);

		// Konten
		float top = titled(CENTER_X, 172, CENTER_W, 236, PixelIcon.WALLET, "Deine virtuellen Konten", null);
		float hv = hover("acc_new");
		c.panel(560, 177, 32, 25, 5, 1.5f, PixelIcon.mix(0xFF3FBFF5, NEON_LIGHT, hv), PixelIcon.mix(0xFF0F2A4E, 0xFF1A4F86, hv),
			PixelIcon.mix(0xFF0B2141, 0xFF123C69, hv), PixelIcon.alpha(NEON, 0x30 + (int) (0x60 * hv)));
		c.icon(PixelIcon.PLUS, 576, 189.5f, 1.2f);
		hit("acc_new", 560, 177, 32, 25, () -> {
			accName.clear();
			accDesc.clear();
			accGoal.clear();
			accGoalMode = GoalMode.NONE;
			accColor = data.accounts.size() % BankData.COLORS.length;
			go(Page.NEW_ACCOUNT);
		});

		float listY = top + 1, listH = 406 - listY, rowH = 39;
		List<Account> accounts = data.accounts;
		float off = beginScroll("accounts", 200, listY, 392, listH, accounts.size() * rowH);
		for (int i = 0; i < accounts.size(); i++) {
			Account account = accounts.get(i);
			float ry = listY + i * rowH - off;
			if (ry + rowH < listY || ry > listY + listH) {
				continue;
			}
			String rowId = "acc_row" + account.id;
			float rh = hover(rowId);
			if (rh > 0.01f) {
				c.rect(202, ry + 1, 384, rowH - 2, PixelIcon.alpha(NEON, (int) (0x16 * rh)));
			}
			hit(rowId, 202, ry, 384, rowH, () -> openAccount(account.id));
			c.icon(cube(account.color), 222, ry + rowH / 2, 1f);
			float nameScale = c.fit(account.name, 1.5f, 136);
			c.textMid(c.ellipsize(account.name, nameScale, 136), 244, ry + rowH / 2, nameScale, WHITE);
			String balance = BankData.money(account.balance);
			c.textMid(balance, 388, ry + rowH / 2, c.fit(balance, 1.75f, 106), CYAN);
			secondary("acc_det" + account.id, 500, ry + 7, 80, 25, "Details", null, PixelIcon.CHEVRON_RIGHT,
				() -> openAccount(account.id));
			c.rect(206, ry + rowH - 1, 376, 1, 0xFF143457);
		}
		endScroll("accounts", 200, listY, 392, listH, 590);
	}

	private void drawTransfer() {
		titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, PixelIcon.TRANSFER, "Überweisung", null);
		label("Von Konto", 214, 112);
		accountSelect("tr_from", 214, 122, 178, 26, trFrom, id -> trFrom = id);
		c.icon(PixelIcon.CHEVRON_RIGHT, 400, 135, 1f);
		label("Auf Konto", 408, 112);
		accountSelect("tr_to", 408, 122, 178, 26, trTo, id -> trTo = id);
		label("Betrag", 214, 162);
		field(trAmount, "tr_amount", 214, 172, 178, 26, "G");
		available(trFrom, 408, 185);
		label("Verwendungszweck", 214, 212);
		field(trText, "tr_text", 214, 222, 372, 26, null);
		paragraph("Interne Umbuchung zwischen Clan-Konten: ändert nur die Zuordnung – keine Einnahme und keine Ausgabe.",
			214, 262, 372, MUTED);
		primary("tr_go", 214, 296, 170, 30, "Überweisen", PixelIcon.TRANSFER, this::submitTransfer);
		error(214, 338);
		submit = this::submitTransfer;
	}

	private void submitTransfer() {
		long amount = trAmount.number();
		result(data.transfer(trFrom, trTo, amount, trText.value(), player()),
			"Überwiesen: " + BankData.money(amount), () -> {
				trAmount.clear();
				trText.clear();
			});
	}

	private void drawDeposit() {
		titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, topUp ? PixelIcon.PLUS : PixelIcon.DEPOSIT,
			topUp ? "Manuelle Aufladung" : "Einzahlen", detailId != null && topUp ? Page.ACCOUNT : null);
		label("Zielkonto", 214, 112);
		accountSelect("dep_to", 214, 122, 372, 26, depTo, id -> depTo = id);
		label("Betrag", 214, 162);
		field(depAmount, "dep_amount", 214, 172, 178, 26, "G");
		label(topUp ? "Notiz" : "Buchungstext", 214, 212);
		field(depText, "dep_text", 214, 222, 372, 26, null);
		paragraph(topUp
				? "Aufladung ohne Geld-Items – nur für Korrekturen durch die Leitung. Wird mit deinem Namen protokolliert."
				: "Im echten Betrieb prüft der Server, ob du genug Geld-Items hast, und nimmt sie aus deinem Inventar.",
			214, 262, 372, MUTED);
		primary("dep_go", 214, 296, 210, 30, topUp ? "Aufladen" : "Einzahlung bestätigen",
			topUp ? PixelIcon.PLUS : PixelIcon.DEPOSIT, this::submitDeposit);
		error(214, 338);
		submit = this::submitDeposit;
	}

	private void submitDeposit() {
		long amount = depAmount.number();
		String error = topUp
			? data.topUp(depTo, amount, depText.value(), player())
			: data.deposit(depTo, amount, depText.value(), player());
		result(error, (topUp ? "Aufgeladen: " : "Eingezahlt: ") + BankData.money(amount), () -> {
			depAmount.clear();
			depText.clear();
		});
	}

	private void drawWithdraw() {
		titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, PixelIcon.WITHDRAW, "Abheben", null);
		label("Konto", 214, 112);
		accountSelect("wd_from", 214, 122, 372, 26, wdFrom, id -> wdFrom = id);
		label("Betrag", 214, 162);
		field(wdAmount, "wd_amount", 214, 172, 178, 26, "G");
		available(wdFrom, 408, 185);
		label("Auszahlungsgrund (Pflicht)", 214, 212);
		field(wdReason, "wd_reason", 214, 222, 372, 26, null);
		paragraph("Limit: " + BankData.money(BankData.WITHDRAW_LIMIT)
				+ " pro Auszahlung. Der Server prüft Guthaben, Berechtigung und Limit und gibt dann die Geld-Items aus.",
			214, 262, 372, MUTED);
		primary("wd_go", 214, 296, 210, 30, "Auszahlung bestätigen", PixelIcon.WITHDRAW, this::requestWithdraw);
		error(214, 338);
		submit = this::requestWithdraw;
	}

	private void requestWithdraw() {
		long amount = wdAmount.number();
		String problem = data.checkWithdraw(wdFrom, amount, wdReason.value());
		if (problem != null) {
			result(problem, null, null);
			return;
		}
		if (!confirmWithdraw) {
			doWithdraw();
			return;
		}
		Account account = data.account(wdFrom);
		modal = new Modal("Auszahlung bestätigen",
			BankData.money(amount) + " von " + account.name + " auszahlen? Grund: " + wdReason.value().trim(),
			"Auszahlen", false, this::doWithdraw);
	}

	private void doWithdraw() {
		long amount = wdAmount.number();
		result(data.withdraw(wdFrom, amount, wdReason.value(), player()), "Ausgezahlt: " + BankData.money(amount), () -> {
			wdAmount.clear();
			wdReason.clear();
		});
	}

	private void drawOrdersPage(long now) {
		float top = titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, PixelIcon.CALENDAR,
			"Daueraufträge", null);
		float listY = top + 1, listH = 354 - listY, rowH = 50;
		List<StandingOrder> orders = data.orders;
		float off = beginScroll("orders_page", 200, listY, 392, listH, orders.size() * rowH);
		for (int i = 0; i < orders.size(); i++) {
			StandingOrder order = orders.get(i);
			float ry = listY + i * rowH - off;
			if (ry + rowH < listY || ry > listY + listH) {
				continue;
			}
			c.icon(order.active ? PixelIcon.CHECK : PixelIcon.CALENDAR_PURPLE, 222, ry + rowH / 2, 1.4f);
			float nameScale = c.fit(order.name, 1.5f, 200);
			c.text(c.ellipsize(order.name, nameScale, 200), 244, ry + 11, nameScale, WHITE);
			Account from = data.account(order.fromId), to = data.account(order.toId);
			String route = (from == null ? "?" : from.name) + " → " + (to == null ? "?" : to.name) + " · " + order.schedule();
			c.text(c.ellipsize(route, 1f, 270), 244, ry + 30, 1f, MUTED);
			String amount = BankData.money(order.amount);
			c.textRight(amount, 520, ry + 11, c.fit(amount, 1.5f, 100), CYAN);
			String state = !order.active ? "Pausiert" : data.goalReached(order) ? "Ziel erreicht" : "Aktiv";
			int stateColor = !order.active ? DIM : data.goalReached(order) ? ORANGE : GREEN;
			c.textRight(state, 520, ry + 30, 1f, stateColor);
			toggle("ord_tg" + order.id, 532, ry + 17, order.active, () -> {
				order.active = !order.active;
				toast(order.active ? "Dauerauftrag aktiviert" : "Dauerauftrag pausiert", order.active ? GREEN : MUTED);
			});
			iconButton("ord_del" + order.id, 570, ry + 15, 20, 20, PixelIcon.CLOSE, RED, () -> modal = new Modal(
				"Dauerauftrag löschen", "„" + order.name + "“ wirklich löschen?", "Löschen", true, () -> {
					data.orders.remove(order);
					toast("Dauerauftrag gelöscht", MUTED);
				}));
			c.rect(206, ry + rowH - 1, 376, 1, 0xFF143457);
		}
		if (orders.isEmpty()) {
			c.textCentered("Noch keine Daueraufträge.", 399, listY + 30, 1.25f, MUTED);
		}
		endScroll("orders_page", 200, listY, 392, listH, 590);
		primary("ord_new", 214, 364, 194, 30, "Neuer Dauerauftrag", PixelIcon.PLUS, this::newOrder);
		paragraph("Läuft nur mit genug Guthaben. Jede Ausführung wird protokolliert.", 420, 366, 168, DIM);
	}

	private void newOrder() {
		orderName.clear();
		orderAmount.clear();
		orderDay.set("1");
		orderInterval = Interval.MONTHLY;
		orderWeekday = 1;
		go(Page.NEW_ORDER);
	}

	private void drawNewOrder() {
		titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, PixelIcon.CALENDAR, "Neuer Dauerauftrag",
			Page.ORDERS);
		label("Name", 214, 110);
		field(orderName, "no_name", 214, 120, 372, 26, null);
		label("Von Konto", 214, 158);
		accountSelect("no_from", 214, 168, 178, 26, orderFrom, id -> orderFrom = id);
		c.icon(PixelIcon.CHEVRON_RIGHT, 400, 181, 1f);
		label("Auf Konto", 408, 158);
		accountSelect("no_to", 408, 168, 178, 26, orderTo, id -> orderTo = id);
		label("Betrag", 214, 206);
		field(orderAmount, "no_amount", 214, 216, 178, 26, "G");
		label("Intervall", 408, 206);
		Interval[] intervals = Interval.values();
		String[] names = new String[intervals.length];
		for (int i = 0; i < intervals.length; i++) {
			names[i] = intervals[i].label;
		}
		segmented("no_iv", 408, 216, 178, 26, names, orderInterval.ordinal(), i -> orderInterval = intervals[i]);
		label("Ausführungstag", 214, 254);
		switch (orderInterval) {
			case DAILY -> c.textMid("Jeden Tag", 214, 277, 1.25f, MUTED);
			case WEEKLY -> segmented("no_wd", 214, 264, 372, 26, new String[] {"Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"},
				orderWeekday - 1, i -> orderWeekday = i + 1);
			case MONTHLY -> {
				field(orderDay, "no_day", 214, 264, 60, 26, null);
				c.textMid(". des Monats (1–28)", 280, 277, 1.25f, MUTED);
			}
		}
		primary("no_save", 214, 306, 150, 30, "Speichern", PixelIcon.CHECK, this::saveOrder);
		error(214, 346);
		submit = this::saveOrder;
	}

	private void saveOrder() {
		int day = orderInterval == Interval.WEEKLY ? orderWeekday : (int) Math.min(99, orderDay.number());
		String error = data.createOrder(orderName.value(), orderFrom, orderTo, orderAmount.number(), orderInterval, day);
		if (error == null) {
			sound(true);
			toast("Dauerauftrag angelegt", GREEN);
			go(Page.ORDERS);
		} else {
			result(error, null, null);
		}
	}

	private void drawGoalsPage(long now) {
		float top = titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, PixelIcon.TARGET, "Zielbestände",
			null);
		float textBottom = paragraph(
			"Ist ein festes Ziel erreicht, pausiert die automatische Auffüllung durch Daueraufträge. Manuelle Einzahlungen gehen weiter.",
			214, top + 8, 372, MUTED);
		float listY = textBottom + 6, listH = 406 - listY, rowH = 46;
		float off = beginScroll("goals_page", 200, listY, 392, listH, data.accounts.size() * rowH);
		String[] modes = {"Kein", "Fest", "Unbegrenzt"};
		for (int i = 0; i < data.accounts.size(); i++) {
			Account account = data.accounts.get(i);
			float ry = listY + i * rowH - off;
			if (ry + rowH < listY || ry > listY + listH) {
				continue;
			}
			c.icon(cube(account.color), 222, ry + rowH / 2, 1f);
			c.text(c.ellipsize(account.name, 1.25f, 100), 244, ry + 10, 1.25f, WHITE);
			float progress = account.progress();
			if (progress >= 0) {
				bar(244, ry + 30, 60, 5, progress * appear(now, 700));
				c.textMid(Math.round(progress * 100) + "%", 310, ry + 32.5f, 1f, TEXT);
			} else {
				c.text(account.goalMode == GoalMode.UNLIMITED ? "Unbegrenzt" : "Kein Ziel", 244, ry + 28, 1f, DIM);
			}
			segmented("goal_mode" + account.id, 350, ry + 11, 146, 24, modes, account.goalMode.ordinal(), m -> {
				account.goalMode = GoalMode.values()[m];
				if (account.goalMode == GoalMode.FIXED && account.goal <= 0) {
					account.goal = Math.max(10_000, (account.balance / 10_000 + 1) * 10_000);
				}
				goalField(account).set(Long.toString(account.goal));
			});
			if (account.goalMode == GoalMode.FIXED) {
				TextField goal = goalField(account);
				field(goal, "goal_amount" + account.id, 502, ry + 11, 86, 24, "G");
				if (!goal.value().isEmpty()) {
					account.goal = goal.number();
				}
			}
			c.rect(206, ry + rowH - 1, 376, 1, 0xFF143457);
		}
		endScroll("goals_page", 200, listY, 392, listH, 590);
	}

	private TextField goalField(Account account) {
		return goalFields.computeIfAbsent(account.id, id -> {
			TextField field = new TextField("0", 9, true);
			if (account.goal > 0) {
				field.set(Long.toString(account.goal));
			}
			return field;
		});
	}

	private void drawSettings() {
		titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, PixelIcon.GEAR, "Einstellungen", null);
		settingRow(0, "Klick-Geräusche", "Kurzer Ton bei jedem Klick.", sounds, () -> sounds = !sounds);
		settingRow(1, "Animationen", "Einblenden, Zähler und Fortschrittsbalken.", animations, () -> animations = !animations);
		settingRow(2, "Auszahlungen bestätigen", "Vor jeder Auszahlung nachfragen.", confirmWithdraw,
			() -> confirmWithdraw = !confirmWithdraw);
		secondary("reset", 214, 262, 210, 28, "Testdaten zurücksetzen", null, null, () -> modal = new Modal(
			"Testdaten zurücksetzen", "Alle Konten, Daueraufträge und Ziele auf den Ausgangsstand setzen?", "Zurücksetzen",
			true, () -> {
				data = BankData.demo(player());
				goalFields.clear();
				detailId = null;
				trFrom = null;
				init();
				toast("Testdaten zurückgesetzt", MUTED);
			}));
		paragraph("Alles hier sind Testdaten. Die echte Bank bucht später über den Server und clan-img.net – "
			+ "Einzahlungen und Auszahlungen bewegen dann die Geld-Items.", 214, 304, 372, DIM);
	}

	private void settingRow(int index, String title, String description, boolean on, Runnable flip) {
		float y = 108 + index * 48;
		c.text(title, 214, y + 8, 1.5f, WHITE);
		c.text(c.ellipsize(description, 1f, 300), 214, y + 26, 1f, MUTED);
		toggle("set" + index, 552, y + 12, on, flip);
		c.rect(206, y + 44, 376, 1, 0xFF143457);
	}

	private void drawAccount(long now) {
		Account account = data.account(detailId);
		if (account == null) {
			go(Page.OVERVIEW);
			return;
		}
		panel(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP);
		secondary("back", 516, 74, 76, 21, "Zurück", PixelIcon.CHEVRON_LEFT, null, () -> go(Page.OVERVIEW));
		c.icon(cube(account.color), 238, 108, 1.9f);
		float nameScale = c.fit(account.name, 2.5f, 236);
		c.text(c.ellipsize(account.name, nameScale, 236), 270, 80, nameScale, WHITE);
		String desc = account.description.isBlank() ? "Keine Beschreibung" : account.description;
		c.text(c.ellipsize(desc, 1f, 316), 270, 102, 1f, MUTED);
		String balance = BankData.money(account.balance);
		c.textGlow(balance, 270, 116, c.fit(balance, 3f, 200), CYAN);
		String goal = switch (account.goalMode) {
			case NONE -> "Kein Ziel";
			case UNLIMITED -> "Ziel: unbegrenzt";
			case FIXED -> "Ziel: " + BankData.money(account.goal) + " · " + Math.round(account.progress() * 100) + "%";
		};
		c.text(c.ellipsize(goal, 1f, 120), 470, 124, 1f, TEXT);
		if (account.goalMode == GoalMode.FIXED) {
			bar(470, 136, 116, 5, account.progress() * appear(now, 700));
		}

		float bw = 88;
		secondary("acc_dep", 214, 156, bw, 26, "Einzahlen", PixelIcon.DEPOSIT, null, () -> {
			depTo = account.id;
			topUp = false;
			go(Page.DEPOSIT);
		});
		secondary("acc_wd", 308, 156, bw, 26, "Abheben", PixelIcon.WITHDRAW, null, () -> {
			wdFrom = account.id;
			go(Page.WITHDRAW);
		});
		secondary("acc_top", 402, 156, bw, 26, "Aufladen", PixelIcon.PLUS, null, () -> {
			depTo = account.id;
			topUp = true;
			go(Page.DEPOSIT);
		});
		secondary("acc_tr", 496, 156, 90, 26, "Umbuchen", PixelIcon.TRANSFER, null, () -> {
			trFrom = account.id;
			if (account.id.equals(trTo)) {
				trTo = null;
			}
			go(Page.TRANSFER);
		});
		c.rect(200, 192, 398, 1, 0xFF1A4A7A);
		c.text("Buchungen", 214, 200, 1.25f, WHITE);
		c.textRight(account.history.size() + " Einträge", 586, 201, 1f, DIM);

		float listY = 214, listH = 406 - listY, rowH = 30;
		float off = beginScroll("history", 200, listY, 392, listH, account.history.size() * rowH);
		DateTimeFormatter date = DateTimeFormatter.ofPattern("dd.MM.").withZone(ZoneId.systemDefault());
		for (int i = 0; i < account.history.size(); i++) {
			Tx tx = account.history.get(i);
			float ry = listY + i * rowH - off;
			if (ry + rowH < listY || ry > listY + listH) {
				continue;
			}
			c.textMid(date.format(Instant.ofEpochMilli(tx.time())), 214, ry + rowH / 2, 1f, DIM);
			c.text(c.ellipsize(tx.text(), 1f, 220), 256, ry + 7, 1f, TEXT);
			c.text(c.ellipsize(tx.kind().label + " · " + tx.player(), 1f, 220), 256, ry + 18, 1f, DIM);
			String amount = BankData.signedMoney(tx.amount());
			c.textRight(amount, 586, ry + 8, c.fit(amount, 1.25f, 100), tx.amount() >= 0 ? GREEN : RED);
			c.rect(206, ry + rowH - 1, 376, 1, 0xFF112C4C);
		}
		if (account.history.isEmpty()) {
			c.textCentered("Noch keine Buchungen.", 399, listY + 24, 1.25f, MUTED);
		}
		endScroll("history", 200, listY, 392, listH, 590);
	}

	private void drawNewAccount() {
		titled(CENTER_X, CONTENT_TOP, CENTER_W, CONTENT_BOTTOM - CONTENT_TOP, PixelIcon.WALLET, "Neues Konto", Page.OVERVIEW);
		label("Kontoname", 214, 110);
		field(accName, "na_name", 214, 120, 372, 26, null);
		label("Beschreibung", 214, 158);
		field(accDesc, "na_desc", 214, 168, 372, 26, null);
		label("Farbe", 214, 206);
		for (int i = 0; i < BankData.COLORS.length; i++) {
			float x = 214 + i * 38, y = 216;
			boolean selected = i == accColor;
			float hv = hover("na_color" + i);
			if (selected || hv > 0.01f) {
				c.panel(x, y, 32, 32, 5, 1.5f, selected ? NEON : PixelIcon.alpha(NEON, (int) (0xA0 * hv)), 0xFF0E2A4F, 0xFF0A1F3D,
					selected ? 0x6038C8FF : 0);
			}
			c.icon(cube(BankData.COLORS[i]), x + 16, y + 16, 1f);
			int index = i;
			hit("na_color" + i, x, y, 32, 32, () -> accColor = index);
		}
		label("Zielbestand", 214, 262);
		segmented("na_goal", 214, 272, 230, 26, new String[] {"Kein Ziel", "Fest", "Unbegrenzt"}, accGoalMode.ordinal(),
			i -> accGoalMode = GoalMode.values()[i]);
		if (accGoalMode == GoalMode.FIXED) {
			field(accGoal, "na_goal_amount", 452, 272, 134, 26, "G");
		}
		primary("na_go", 214, 314, 170, 30, "Konto erstellen", PixelIcon.PLUS, this::createAccount);
		error(214, 354);
		submit = this::createAccount;
	}

	private void createAccount() {
		String error = data.createAccount(accName.value(), accDesc.value(), BankData.COLORS[accColor], accGoalMode,
			accGoal.number());
		if (error == null) {
			sound(true);
			toast("Konto „" + accName.value().trim() + "“ erstellt", GREEN);
			go(Page.OVERVIEW);
		} else {
			result(error, null, null);
		}
	}

	// ── Rechte Spalte ───────────────────────────────────────────────────────

	private void drawStandingOrders(long now) {
		float top = titled(RIGHT_X, CONTENT_TOP, RIGHT_W, 168, PixelIcon.CLOCK, "Daueraufträge", null);
		float listY = top + 1, listH = 190 - listY, rowH = 45;
		List<StandingOrder> orders = data.orders;
		float off = beginScroll("orders", 610, listY, 202, listH, orders.size() * rowH);
		for (int i = 0; i < orders.size(); i++) {
			StandingOrder order = orders.get(i);
			float ry = listY + i * rowH - off;
			if (ry + rowH < listY || ry > listY + listH) {
				continue;
			}
			c.icon(order.active ? PixelIcon.CHECK : PixelIcon.CALENDAR_PURPLE, 628, ry + rowH / 2, 1.3f);
			c.text(c.ellipsize(order.name, 1f, 118), 648, ry + 10, 1f, WHITE);
			String sub = order.schedule() + " · " + BankData.money(order.amount);
			c.text(c.ellipsize(sub, 1f, 156), 648, ry + 25, 1f, data.goalReached(order) && order.active ? ORANGE : MUTED);
			toggle("r_tg" + order.id, 772, ry + 7, order.active, () -> {
				order.active = !order.active;
				toast(order.active ? "Dauerauftrag aktiviert" : "Dauerauftrag pausiert", order.active ? GREEN : MUTED);
			});
			c.rect(614, ry + rowH - 1, 194, 1, 0xFF143457);
		}
		if (orders.isEmpty()) {
			c.textCentered("Keine Daueraufträge.", 713, listY + 30, 1f, MUTED);
		}
		endScroll("orders", 610, listY, 202, listH, 811);
		secondary("r_new_order", 616, 196, 194, 30, "Neuer Dauerauftrag", PixelIcon.PLUS, null, this::newOrder);
	}

	private void drawGoals(long now) {
		float top = titled(RIGHT_X, 242, RIGHT_W, 166, PixelIcon.TARGET, "Zielbestände", null);
		float listY = top + 1, listH = 364 - listY, rowH = 44;
		List<Account> withGoal = new ArrayList<>();
		for (Account account : data.accounts) {
			if (account.goalMode != GoalMode.NONE) {
				withGoal.add(account);
			}
		}
		float appear = appear(now, 800);
		float off = beginScroll("goals", 610, listY, 202, listH, withGoal.size() * rowH);
		for (int i = 0; i < withGoal.size(); i++) {
			Account account = withGoal.get(i);
			float ry = listY + i * rowH - off;
			if (ry + rowH < listY || ry > listY + listH) {
				continue;
			}
			c.icon(cube(account.color), 628, ry + rowH / 2, 0.9f);
			c.text(c.ellipsize(account.name, 1.25f, 116), 648, ry + 9, 1.25f, WHITE);
			float progress = account.progress();
			if (progress >= 0) {
				String goal = "Ziel: " + BankData.money(account.goal);
				c.text(c.ellipsize(goal, 1f, 76), 648, ry + 27, 1f, MUTED);
				bar(728, ry + 28, 50, 5, progress * appear);
				c.textRight(Math.round(progress * 100 * appear) + "%", 806, ry + 9, 1.25f, TEXT);
			} else {
				c.text("Ziel: unbegrenzt", 648, ry + 27, 1f, MUTED);
				c.textRight("offen", 806, ry + 9, 1.25f, DIM);
			}
			c.rect(614, ry + rowH - 1, 194, 1, 0xFF143457);
		}
		if (withGoal.isEmpty()) {
			c.textCentered("Noch keine Ziele.", 713, listY + 30, 1f, MUTED);
		}
		endScroll("goals", 610, listY, 202, listH, 811);
		secondary("r_goals", 616, 370, 194, 30, "Ziele bearbeiten", PixelIcon.GEAR, null, () -> go(Page.GOALS));
	}

	// ── Overlays ────────────────────────────────────────────────────────────

	private void openDropdown(String id, float x, float y, float w, List<Option> options, int selected, IntConsumer pick) {
		if (dropdown != null && dropdown.id().equals(id)) {
			dropdown = null;
			return;
		}
		float h = Math.min(options.size(), 6) * 24 + 4;
		float top = y + h > 456 ? y - h - 32 : y;
		float width = Math.max(w, 236);
		float left = Math.min(x, Canvas.WIDTH - 14 - width);
		dropdown = new Dropdown(id, left, top, width, options, selected, pick);
		scrolls.remove("dropdown");
	}

	private void drawDropdown() {
		Dropdown d = dropdown;
		float rowH = 24;
		float h = Math.min(d.options().size(), 6) * rowH + 4;
		c.panel(d.x(), d.y(), d.w(), h, 5, 1.5f, 0xFF3FBFF5, 0xFF0C2342, 0xFF081830, 0x9038C8FF);
		hit("dd_bg", d.x(), d.y(), d.w(), h, () -> { });
		float off = beginScroll("dropdown", d.x() + 2, d.y() + 2, d.w() - 4, h - 4, d.options().size() * rowH);
		for (int i = 0; i < d.options().size(); i++) {
			Option option = d.options().get(i);
			float ry = d.y() + 2 + i * rowH - off;
			String id = "dd" + i;
			float hv = hover(id);
			boolean selected = i == d.selected();
			if (hv > 0.01f || selected) {
				c.chamfer(d.x() + 3, ry + 1, d.w() - 6, rowH - 2, 3,
					PixelIcon.alpha(NEON, selected ? 0x30 + (int) (0x30 * hv) : (int) (0x38 * hv)));
			}
			if (selected) {
				c.rect(d.x() + 3, ry + 5, 2, rowH - 10, NEON);
			}
			float textX = d.x() + 12;
			if (option.cubeColor() != 0) {
				c.icon(cube(option.cubeColor()), d.x() + 17, ry + rowH / 2, 0.6f);
				textX = d.x() + 30;
			} else if (option.icon() != null) {
				c.icon(option.icon(), d.x() + 18, ry + rowH / 2, 0.9f);
				textX = d.x() + 32;
			}
			float rightW = option.right().isEmpty() ? 0 : c.textWidth(option.right(), 1f) + 10;
			c.textMid(c.ellipsize(option.label(), 1.25f, d.w() - (textX - d.x()) - rightW - 8), textX, ry + rowH / 2, 1.25f,
				PixelIcon.mix(TEXT, WHITE, hv));
			if (!option.right().isEmpty()) {
				c.textMid(option.right(), d.x() + d.w() - 10 - c.textWidth(option.right(), 1f), ry + rowH / 2, 1f, MUTED);
			}
			int index = i;
			hit(id, d.x() + 2, ry, d.w() - 4, rowH, () -> {
				dropdown = null;
				d.pick().accept(index);
			});
		}
		endScroll("dropdown", d.x() + 2, d.y() + 2, d.w() - 4, h - 4, d.x() + d.w() - 6);
	}

	private void drawModal() {
		c.rect(8, 8, Canvas.WIDTH - 16, Canvas.HEIGHT - 16, 0xB0020814);
		float w = 320, h = 136, x = (Canvas.WIDTH - w) / 2, y = (Canvas.HEIGHT - h) / 2;
		int accent = modal.danger() ? RED : NEON;
		c.panel(x, y, w, h, 9, 2, accent, 0xFF0E2647, 0xFF091A33, PixelIcon.alpha(accent, 0x90));
		hit("modal_bg", x, y, w, h, () -> { });
		c.text(c.ellipsize(modal.title(), 2f, w - 32), x + 16, y + 16, 2f, WHITE);
		c.rect(x + 2, y + 38, w - 4, 1, 0xFF1A4A7A);
		paragraph(modal.text(), x + 16, y + 50, w - 32, TEXT);
		secondary("modal_cancel", x + 16, y + h - 40, 130, 28, "Abbrechen", null, null, () -> modal = null);
		Runnable confirm = () -> {
			Runnable action = modal.onConfirm();
			modal = null;
			action.run();
		};
		if (modal.danger()) {
			danger("modal_ok", x + w - 146, y + h - 40, 130, 28, modal.confirm(), confirm);
		} else {
			primary("modal_ok", x + w - 146, y + h - 40, 130, 28, modal.confirm(), null, confirm);
		}
	}

	private void drawToast(long now) {
		if (toast == null) {
			return;
		}
		long age = now - toastAt;
		if (age > 2800) {
			toast = null;
			return;
		}
		float in = ease(Math.min(1f, age / 180f));
		float out = age > 2500 ? ease((age - 2500) / 300f) : 0;
		float w = Math.min(380, c.textWidth(toast, 1.25f) + 44);
		float x = CENTER_X + (CENTER_W - w) / 2;
		float y = 56 - 14 * (1 - in) - 14 * out;
		c.panel(x, y, w, 26, 5, 1.5f, toastColor, 0xFF0E2647, 0xFF0A1C38, PixelIcon.alpha(toastColor, 0x70));
		c.rect(x + 8, y + 9, 8, 8, toastColor);
		c.textMid(c.ellipsize(toast, 1.25f, w - 36), x + 24, y + 13, 1.25f, WHITE);
	}

	// ── Bausteine ───────────────────────────────────────────────────────────

	private void hit(String id, float x, float y, float w, float h, Runnable action) {
		hit(id, x, y, w, h, action, Cursor.HAND);
	}

	private void hit(String id, float x, float y, float w, float h, Runnable action, Cursor cursor) {
		if (clipRect != null) {
			float x0 = Math.max(x, clipRect[0]), y0 = Math.max(y, clipRect[1]);
			float x1 = Math.min(x + w, clipRect[0] + clipRect[2]), y1 = Math.min(y + h, clipRect[1] + clipRect[3]);
			if (x1 <= x0 || y1 <= y0) {
				return;
			}
			x = x0;
			y = y0;
			w = x1 - x0;
			h = y1 - y0;
		}
		hits.add(new Hit(id, x, y, w, h, layer, action, cursor));
	}

	/** 0..1, weich ein- und ausgeblendet, solange die Maus auf {@code id} steht. */
	private float hover(String id) {
		return approach("h:" + id, id.equals(hovered) ? 1 : 0, 14);
	}

	private float approach(String key, float target, float speed) {
		float value = anim.getOrDefault(key, target == 1 && !animations ? 1f : 0f);
		if (!animations) {
			value = target;
		} else {
			value += (target - value) * Math.min(1f, dt * speed);
			if (Math.abs(target - value) < 0.002f) {
				value = target;
			}
		}
		anim.put(key, value);
		return value;
	}

	private float appear(long now, float millis) {
		return animations ? ease(Math.min(1f, (now - openedAt) / millis)) : 1;
	}

	private static float ease(float t) {
		float inv = 1 - t;
		return 1 - inv * inv * inv;
	}

	private PixelIcon cube(int color) {
		return cubes.computeIfAbsent(color, col -> PixelIcon.cube(24, col));
	}

	private void label(String text, float x, float y) {
		c.text(text, x, y, 1f, MUTED);
	}

	/** Umbrochener Text; gibt die Unterkante zurück. */
	private float paragraph(String text, float x, float y, float maxWidth, int color) {
		float lineH = c.capHeight(1f) + 5;
		StringBuilder line = new StringBuilder();
		float cy = y;
		for (String word : text.split(" ")) {
			String candidate = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && c.textWidth(candidate, 1f) > maxWidth) {
				c.text(line.toString(), x, cy, 1f, color);
				cy += lineH;
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(candidate);
			}
		}
		if (!line.isEmpty()) {
			c.text(line.toString(), x, cy, 1f, color);
			cy += lineH;
		}
		return cy;
	}

	private void error(float x, float y) {
		if (formError != null) {
			c.text(c.ellipsize(formError, 1.25f, 372), x, y, 1.25f, RED);
		}
	}

	private void available(String accountId, float x, float cy) {
		Account account = data.account(accountId);
		if (account != null) {
			String text = "Verfügbar: " + BankData.money(account.balance);
			c.textMid(c.ellipsize(text, 1f, 178), x, cy, 1f, DIM);
		}
	}

	private void primary(String id, float x, float y, float w, float h, String label, PixelIcon icon, Runnable action) {
		float hv = hover(id);
		c.panel(x, y, w, h, 6, 1.5f, PixelIcon.mix(0xFF3FBFF5, NEON_LIGHT, hv), PixelIcon.mix(0xFF1B6FB4, 0xFF2489D6, hv),
			PixelIcon.mix(0xFF0F4A84, 0xFF16609F, hv), PixelIcon.alpha(NEON, 0x40 + (int) (0x60 * hv)));
		c.rect(x + 6, y + 2.5f, w - 12, 1, PixelIcon.alpha(0xFFFFFFFF, 0x38));
		buttonContent(x, y, w, h, label, icon, null, 1.5f, WHITE);
		hit(id, x, y, w, h, action);
	}

	private void danger(String id, float x, float y, float w, float h, String label, Runnable action) {
		float hv = hover(id);
		c.panel(x, y, w, h, 6, 1.5f, PixelIcon.mix(0xFFFF6B7A, 0xFFFFA3AD, hv), PixelIcon.mix(0xFF8A1E33, 0xFFA82640, hv),
			PixelIcon.mix(0xFF5C1022, 0xFF73162C, hv), PixelIcon.alpha(RED, 0x40 + (int) (0x60 * hv)));
		buttonContent(x, y, w, h, label, null, null, 1.5f, WHITE);
		hit(id, x, y, w, h, action);
	}

	private void secondary(String id, float x, float y, float w, float h, String label, PixelIcon before, PixelIcon after,
		Runnable action) {
		float hv = hover(id);
		c.panel(x, y, w, h, 5, 1.25f, PixelIcon.mix(0xFF2A6BB0, 0xFF5FD8FF, hv), PixelIcon.mix(0xFF10305A, 0xFF184579, hv),
			PixelIcon.mix(0xFF0B2141, 0xFF10305A, hv), hv > 0.01f ? PixelIcon.alpha(NEON, (int) (0x60 * hv)) : 0);
		buttonContent(x, y, w, h, label, before, after, 1.25f, PixelIcon.mix(TEXT, WHITE, hv));
		hit(id, x, y, w, h, action);
	}

	private void buttonContent(float x, float y, float w, float h, String label, PixelIcon before, PixelIcon after,
		float preferred, int color) {
		float iconW = 0;
		float pixel = Math.min(1f, (h - 12) / 16f);
		if (before != null) {
			iconW += before.width * c.pixelSize(pixel) / c.u + 6;
		}
		if (after != null) {
			iconW += after.width * c.pixelSize(0.8f) / c.u + 6;
		}
		float scale = c.fit(label, preferred, w - 14 - iconW);
		float textW = c.textWidth(label, scale);
		float total = textW + iconW;
		float cx = x + (w - total) / 2;
		float cy = y + h / 2;
		if (before != null) {
			float iw = before.width * c.pixelSize(pixel) / c.u;
			c.icon(before, cx + iw / 2, cy, pixel);
			cx += iw + 6;
		}
		c.textMid(label, cx, cy, scale, color);
		cx += textW + 6;
		if (after != null) {
			float iw = after.width * c.pixelSize(0.8f) / c.u;
			c.icon(after, cx + iw / 2, cy, 0.8f);
		}
	}

	private void iconButton(String id, float x, float y, float w, float h, PixelIcon icon, int accent, Runnable action) {
		float hv = hover(id);
		c.panel(x, y, w, h, 4, 1, PixelIcon.mix(0xFF23476F, accent, hv), PixelIcon.mix(0xFF0E2645, PixelIcon.shade(accent, 0.35f), hv),
			PixelIcon.mix(0xFF0A1C36, PixelIcon.shade(accent, 0.25f), hv), 0);
		c.iconTinted(icon, x + w / 2, y + h / 2, 0.9f, PixelIcon.mix(MUTED, WHITE, hv));
		hit(id, x, y, w, h, action);
	}

	private void toggle(String id, float x, float y, boolean on, Runnable flip) {
		float w = 34, h = 16;
		float t = approach("tg:" + id, on ? 1 : 0, 12);
		float hv = hover(id);
		int track = PixelIcon.mix(0xFF2A3D5C, 0xFF1FCF6A, t);
		if (hv > 0.01f) {
			track = PixelIcon.mix(track, PixelIcon.shade(track, 1.25f), hv);
		}
		c.chamfer(x, y, w, h, 6, PixelIcon.shade(track, 0.65f));
		c.chamfer(x + 1, y + 1, w - 2, h - 2, 5.5f, track);
		c.rect(x + 6, y + 2, w - 12, 1, PixelIcon.alpha(0xFFFFFFFF, 0x30));
		float knob = h - 4;
		float kx = x + 2 + t * (w - 4 - knob);
		c.chamfer(kx, y + 3, knob, knob, 4, 0x50000000);
		c.chamfer(kx, y + 2, knob, knob, 4, PixelIcon.mix(0xFFC9D6E8, 0xFFFFFFFF, t));
		hit(id, x - 3, y - 3, w + 6, h + 6, flip);
	}

	private void bar(float x, float y, float w, float h, float progress) {
		c.rect(x, y, w, h, 0xFF0A223F);
		c.rect(x, y + h - 1, w, 1, 0xFF0D2C52);
		float fill = Math.max(0, Math.min(1, progress)) * w;
		if (fill > 0) {
			c.hgrad(x, y, fill, h, 0xFF14B85E, 0xFF39F28E);
			c.rect(x, y, fill, Math.max(1, h * 0.35f), PixelIcon.alpha(0xFFFFFFFF, 0x45));
		}
	}

	private void segmented(String id, float x, float y, float w, float h, String[] labels, int selected, IntConsumer pick) {
		c.panel(x, y, w, h, 4, 1, 0xFF1D4C80, 0xFF061329, 0xFF081A35, 0);
		float pad = 8;
		float scale = 1.25f;
		for (int round = 0; round < 4; round++) {
			float natural = 0;
			for (String label : labels) {
				natural += c.textWidth(label, scale) + pad;
			}
			if (natural <= w - 4 || c.textPixels(scale) <= (c.u >= 1.5f ? 2 : 1)) {
				break;
			}
			scale = (c.textPixels(scale) - 1) / c.u;
		}
		float natural = 0;
		for (String label : labels) {
			natural += c.textWidth(label, scale) + pad;
		}
		float sx = x + 2;
		for (int i = 0; i < labels.length; i++) {
			float sw = (w - 4) * (c.textWidth(labels[i], scale) + pad) / natural;
			String segId = id + "#" + i;
			float hv = hover(segId);
			boolean sel = i == selected;
			if (sel) {
				c.chamfer(sx + 1, y + 2, sw - 2, h - 4, 3, 0xFF1E7FC4, 0xFF145A94);
				c.rect(sx + 4, y + 3, sw - 8, 1, PixelIcon.alpha(0xFFFFFFFF, 0x38));
			} else if (hv > 0.01f) {
				c.chamfer(sx + 1, y + 2, sw - 2, h - 4, 3, PixelIcon.alpha(NEON, (int) (0x30 * hv)));
			}
			String text = c.ellipsize(labels[i], scale, sw - 4);
			c.textCentered(text, sx + sw / 2, y + h / 2 - c.capHeight(scale) / 2, scale,
				sel ? WHITE : PixelIcon.mix(MUTED, WHITE, hv));
			int index = i;
			hit(segId, sx, y, sw, h, () -> pick.accept(index));
			sx += sw;
		}
	}

	private void field(TextField field, String id, float x, float y, float w, float h, String suffix) {
		boolean focus = focused == field;
		float hv = hover(id);
		int border = focus ? NEON : PixelIcon.mix(0xFF1D4C80, 0xFF3A8FD6, hv);
		c.panel(x, y, w, h, 4, focus ? 1.5f : 1, border, 0xFF051127, 0xFF081A35, focus ? 0x6038C8FF : 0);
		float scale = 1.25f;
		float suffixW = suffix == null ? 0 : c.textWidth(suffix, scale) + 8;
		float inner = w - 16 - suffixW;
		String shown = field.display();
		float cy = y + h / 2;
		c.clip(x + 3, y + 2, w - 6 - suffixW, h - 4);
		if (shown.isEmpty() && !focus) {
			c.textMid(field.placeholder, x + 8, cy, scale, DIM);
		} else {
			float tw = c.textWidth(shown, scale);
			float shift = Math.max(0, tw - inner + 2);
			c.textMid(shown, x + 8 - shift, cy, scale, WHITE);
			if (focus && (host.now() / 530) % 2 == 0) {
				float ch = c.capHeight(scale);
				c.rect(x + 8 - shift + tw + 1, cy - ch / 2 - 1, 1, ch + 2, NEON_LIGHT);
			}
		}
		c.unclip();
		if (suffix != null) {
			c.textMid(suffix, x + w - 8 - c.textWidth(suffix, scale), cy, scale, MUTED);
		}
		fieldOrder.add(field);
		hit(id, x, y, w, h, () -> focused = field, Cursor.TEXT);
	}

	private void accountSelect(String id, float x, float y, float w, float h, String accountId, Consumer<String> onPick) {
		boolean open = dropdown != null && dropdown.id().equals(id);
		float hv = hover(id);
		int border = open ? NEON : PixelIcon.mix(0xFF1D4C80, 0xFF3A8FD6, hv);
		c.panel(x, y, w, h, 4, open ? 1.5f : 1, border, 0xFF071633, 0xFF0A1F42, open ? 0x6038C8FF : 0);
		Account account = data.account(accountId);
		float cy = y + h / 2;
		if (account != null) {
			c.icon(cube(account.color), x + 14, cy, 0.6f);
			c.textMid(c.ellipsize(account.name, 1.25f, w - 50), x + 26, cy, 1.25f, WHITE);
		} else {
			c.textMid("Konto wählen", x + 10, cy, 1.25f, DIM);
		}
		c.icon(PixelIcon.CHEVRON_DOWN, x + w - 14, cy, 0.9f);
		hit(id, x, y, w, h, () -> {
			List<Option> options = new ArrayList<>();
			int selected = -1;
			for (int i = 0; i < data.accounts.size(); i++) {
				Account a = data.accounts.get(i);
				options.add(new Option(a.name, a.color, null, BankData.money(a.balance)));
				if (a.id.equals(accountId)) {
					selected = i;
				}
			}
			openDropdown(id, x, y + h + 2, w, options, selected, i -> onPick.accept(data.accounts.get(i).id));
		});
	}

	// ── Scrollen ────────────────────────────────────────────────────────────

	private float beginScroll(String id, float x, float y, float w, float h, float content) {
		Scroll scroll = scrolls.computeIfAbsent(id, key -> new Scroll());
		scroll.max = Math.max(0, content - h);
		scroll.target = Math.max(0, Math.min(scroll.max, scroll.target));
		if (animations) {
			scroll.current += (scroll.target - scroll.current) * Math.min(1f, dt * 16);
			if (Math.abs(scroll.target - scroll.current) < 0.05f) {
				scroll.current = scroll.target;
			}
		} else {
			scroll.current = scroll.target;
		}
		scroll.current = Math.max(0, Math.min(scroll.max, scroll.current));
		regions.add(new Region(x, y, w, h, layer, scroll));
		c.clip(x, y, w, h);
		clipRect = new float[] {x, y, w, h};
		return scroll.current;
	}

	private void endScroll(String id, float x, float y, float w, float h, float barX) {
		c.unclip();
		clipRect = null;
		Scroll scroll = scrolls.get(id);
		if (scroll == null || scroll.max <= 0) {
			return;
		}
		float trackY = y + 3, trackH = h - 6;
		float thumbH = Math.max(16, trackH * h / (h + scroll.max));
		float thumbY = trackY + (trackH - thumbH) * (scroll.current / scroll.max);
		String thumbId = "sb:" + id;
		float hv = hover(thumbId);
		boolean dragging = drag != null && drag.scroll() == scroll;
		c.rect(barX, trackY, 3, trackH, 0xFF0C2747);
		c.rect(barX - 0.5f, thumbY, 4, thumbH, dragging ? NEON_LIGHT : PixelIcon.mix(0xFF2FA8E6, NEON_LIGHT, hv));
		float ratio = scroll.max / Math.max(1, trackH - thumbH);
		hit(thumbId, barX - 4, thumbY, 11, thumbH, () -> drag = new Drag(scroll, my, scroll.target, ratio));
	}

	// ── Aktionen ────────────────────────────────────────────────────────────

	private void go(Page next) {
		if (next != page) {
			pageSince = host.now();
		}
		page = next;
		formError = null;
		focused = null;
		dropdown = null;
	}

	private void openAccount(String id) {
		detailId = id;
		scrolls.remove("history");
		go(Page.ACCOUNT);
	}

	private void result(String error, String success, Runnable onSuccess) {
		if (error == null) {
			formError = null;
			if (onSuccess != null) {
				onSuccess.run();
			}
			if (success != null) {
				toast(success, GREEN);
			}
			focused = null;
			sound(true);
		} else {
			formError = error;
			sound(false);
		}
	}

	private void toast(String text, int color) {
		toast = text;
		toastColor = color;
		toastAt = host.now();
	}

	private void click() {
		if (sounds) {
			host.sound(Sound.CLICK);
		}
	}

	private void sound(boolean success) {
		if (sounds) {
			host.sound(success ? Sound.SUCCESS : Sound.ERROR);
		}
	}

	// ── Eingabe (GUI-Koordinaten des Spiels) ────────────────────────────────

	void mouseClicked(double guiX, double guiY, int button) {
		if (c == null || button != 0) {
			return;
		}
		clickAt(c.toDesignX(guiX), c.toDesignY(guiY));
	}

	/** Klick in Design-Einheiten (auch für den Vorschau-Test). */
	void clickAt(float x, float y) {
		mx = x;
		my = y;
		Hit hit = topHit(lastHits);
		if (hit == null) {
			// Klick daneben schließt Auswahl/Dialog
			dropdown = null;
			modal = null;
			focused = null;
			return;
		}
		boolean isField = hit.cursor() == Cursor.TEXT;
		if (!isField) {
			focused = null;
		}
		if (!hit.id().equals("dd_bg") && !hit.id().equals("modal_bg") && !hit.id().startsWith("sb:") && !isField) {
			click();
		}
		hit.action().run();
	}

	void mouseReleased() {
		drag = null;
	}

	void mouseDragged(double guiY) {
		if (drag != null && c != null) {
			float y = c.toDesignY(guiY);
			Scroll scroll = drag.scroll();
			scroll.target = Math.max(0, Math.min(scroll.max, drag.startValue() + (y - drag.startMouse()) * drag.ratio()));
			scroll.current = scroll.target;
		}
	}

	void mouseScrolled(double guiX, double guiY, double amount) {
		if (c == null) {
			return;
		}
		float x = c.toDesignX(guiX), y = c.toDesignY(guiY);
		for (int i = lastRegions.size() - 1; i >= 0; i--) {
			Region region = lastRegions.get(i);
			if (region.layer() >= activeLayer && region.contains(x, y)) {
				Scroll scroll = region.scroll();
				scroll.target = Math.max(0, Math.min(scroll.max, scroll.target - (float) amount * 36));
				return;
			}
		}
	}

	/** Esc: erst Auswahl, dann Dialog, dann Eingabefeld schließen, sonst das Fenster. */
	void escape() {
		if (dropdown != null) {
			dropdown = null;
		} else if (modal != null) {
			modal = null;
		} else if (focused != null) {
			focused = null;
		} else {
			host.close();
		}
	}

	boolean typing() {
		return focused != null;
	}

	void enter() {
		if (modal != null) {
			Runnable action = modal.onConfirm();
			modal = null;
			action.run();
		} else if (submit != null) {
			submit.run();
		}
	}

	void backspace(boolean word) {
		if (focused != null) {
			focused.backspace(word);
		}
	}

	void paste() {
		if (focused != null) {
			focused.type(host.clipboard());
		}
	}

	void tab(boolean backwards) {
		if (focused != null && !fieldOrder.isEmpty()) {
			int index = fieldOrder.indexOf(focused);
			focused = fieldOrder.get(Math.floorMod(index + (backwards ? -1 : 1), fieldOrder.size()));
		}
	}

	void type(String text) {
		if (focused != null) {
			focused.type(text);
		}
	}

	// ── Für den Vorschau-Test ───────────────────────────────────────────────

	void showPage(String name) {
		go(Page.valueOf(name));
	}

	void openFirstAccount() {
		openAccount(data.accounts.get(0).id);
	}
}
