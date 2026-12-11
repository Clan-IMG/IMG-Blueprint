package net.clanimg.blueprint.bank;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Testdaten der Bank – nur im Speicher dieses Clients. Nichts davon geht an den Minecraft-Server oder
 * die API; es bewegt keine Items. Später ersetzt die API dieses Modell (Konten, Daueraufträge, Ziele,
 * Buchungen), die Oberfläche bleibt gleich.
 */
final class BankData {
	static final long WITHDRAW_LIMIT = 100_000;
	static final Locale DE = Locale.GERMANY;

	enum GoalMode { NONE, FIXED, UNLIMITED }

	enum Interval {
		DAILY("Täglich"), WEEKLY("Wöchentlich"), MONTHLY("Monatlich");

		final String label;

		Interval(String label) {
			this.label = label;
		}
	}

	enum Kind {
		DEPOSIT("Einzahlung"), WITHDRAW("Auszahlung"), TOP_UP("Aufladung"), TRANSFER_IN("Überweisung"),
		TRANSFER_OUT("Überweisung"), STANDING("Dauerauftrag");

		final String label;

		Kind(String label) {
			this.label = label;
		}
	}

	record Tx(long time, Kind kind, long amount, String text, String player, long balanceAfter) {
	}

	static final class Account {
		final String id;
		String name;
		String description;
		int color;
		long balance;
		GoalMode goalMode = GoalMode.NONE;
		long goal;
		final List<Tx> history = new ArrayList<>();

		Account(String id, String name, String description, int color, long balance) {
			this.id = id;
			this.name = name;
			this.description = description;
			this.color = color;
			this.balance = balance;
		}

		/** 0..1, nur bei festem Ziel; sonst -1. */
		float progress() {
			if (goalMode != GoalMode.FIXED || goal <= 0) {
				return -1;
			}
			return Math.min(1f, balance / (float) goal);
		}
	}

	static final class StandingOrder {
		final String id;
		String name;
		String fromId;
		String toId;
		long amount;
		Interval interval;
		/** Wöchentlich: 1 = Montag … 7 = Sonntag; monatlich: Tag 1..28; täglich unbenutzt. */
		int day;
		boolean active;

		StandingOrder(String id, String name, String fromId, String toId, long amount, Interval interval, int day,
			boolean active) {
			this.id = id;
			this.name = name;
			this.fromId = fromId;
			this.toId = toId;
			this.amount = amount;
			this.interval = interval;
			this.day = day;
			this.active = active;
		}

		String schedule() {
			return switch (interval) {
				case DAILY -> "Täglich";
				case WEEKLY -> "Jeden " + DayOfWeek.of(Math.max(1, Math.min(7, day))).getDisplayName(TextStyle.FULL, DE);
				case MONTHLY -> "Am " + day + ". des Monats";
			};
		}
	}

	/** Farben der Konto-Würfel (Auswahl beim Anlegen). */
	static final int[] COLORS = {
		0xFF2F8CFF, 0xFF9B4DFF, 0xFF20D67A, 0xFFFFA321, 0xFFA9B4C8, 0xFFFF4F6A, 0xFF27E0E0, 0xFFF2D23C,
	};

	final List<Account> accounts = new ArrayList<>();
	final List<StandingOrder> orders = new ArrayList<>();
	private int nextId = 100;

	static BankData demo(String player) {
		BankData data = new BankData();
		long now = System.currentTimeMillis();
		long day = 86_400_000L;
		Account income = data.add("Einnahmen", "Alle Einnahmen aus Aufträgen und Verkäufen.", COLORS[0], 0);
		Account staff = data.add("Personalkonto", "Löhne und Boni für das Team.", COLORS[1], 0);
		Account reserve = data.add("Rücklagenkonto", "Notgroschen des Clans.", COLORS[2], 0);
		Account invest = data.add("Investitionskonto", "Grundstücke, Material und Projekte.", COLORS[3], 0);
		Account ops = data.add("Betriebskonto", "Laufende Kosten im Alltag.", COLORS[4], 0);

		data.seed(income, now - 26 * day, Kind.DEPOSIT, 21_000, "Auftrag A112 – Spawn-Umbau", "Lukas_IMG");
		data.seed(income, now - 9 * day, Kind.DEPOSIT, 14_320, "Auftrag A119 – Hafen", player);
		data.seed(income, now - 2 * day, Kind.DEPOSIT, 12_000, "Verkauf Shop", "Mia_IMG");
		data.seed(staff, now - 20 * day, Kind.STANDING, 33_750, "Monatliche Abrechnung", "System");
		data.seed(staff, now - 6 * day, Kind.WITHDRAW, -5_000, "Bonus Bauteam", player);
		data.seed(reserve, now - 40 * day, Kind.TOP_UP, 30_120, "Startkapital", "System");
		data.seed(reserve, now - 12 * day, Kind.TRANSFER_IN, 5_000, "Aus Einnahmen", player);
		data.seed(invest, now - 15 * day, Kind.DEPOSIT, 20_000, "Rücklage Grundstück", "Lukas_IMG");
		data.seed(invest, now - 4 * day, Kind.WITHDRAW, -7_420, "Kauf Plot 356;252", player);
		data.seed(ops, now - 18 * day, Kind.DEPOSIT, 22_000, "Betriebskosten Dezember", "Mia_IMG");
		data.seed(ops, now - day, Kind.WITHDRAW, -3_070, "Material Hafen", player);

		staff.goalMode = GoalMode.FIXED;
		staff.goal = 33_000;
		reserve.goalMode = GoalMode.FIXED;
		reserve.goal = 57_000;
		invest.goalMode = GoalMode.UNLIMITED;

		data.orders.add(new StandingOrder("o1", "Monatliche Abrechnung", income.id, staff.id, 50_000,
			Interval.MONTHLY, 1, true));
		data.orders.add(new StandingOrder("o2", "Wöchentliche Verteilung", income.id, ops.id, 10_000,
			Interval.WEEKLY, 1, false));
		data.orders.add(new StandingOrder("o3", "Rücklage auffüllen", income.id, reserve.id, 2_500,
			Interval.MONTHLY, 15, true));
		return data;
	}

	private Account add(String name, String description, int color, long balance) {
		Account account = new Account("k" + nextId++, name, description, color, balance);
		accounts.add(account);
		return account;
	}

	private void seed(Account account, long time, Kind kind, long amount, String text, String player) {
		account.balance += amount;
		account.history.add(0, new Tx(time, kind, amount, text, player, account.balance));
	}

	Account account(String id) {
		for (Account account : accounts) {
			if (account.id.equals(id)) {
				return account;
			}
		}
		return null;
	}

	long total() {
		long sum = 0;
		for (Account account : accounts) {
			sum += account.balance;
		}
		return sum;
	}

	/** Einnahmen dieses Monats: Einzahlungen und Aufladungen (Umbuchungen zählen nicht). */
	long monthlyTurnover(long now) {
		LocalDate today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault());
		long monthStart = today.withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
		long sum = 0;
		for (Account account : accounts) {
			for (Tx tx : account.history) {
				if (tx.time() >= monthStart && (tx.kind() == Kind.DEPOSIT || tx.kind() == Kind.TOP_UP)) {
					sum += tx.amount();
				}
			}
		}
		return sum;
	}

	// ── Buchungen (Rückgabe: Fehlermeldung oder null) ───────────────────────

	String deposit(String accountId, long amount, String text, String player) {
		Account account = account(accountId);
		if (account == null) {
			return "Bitte ein Konto wählen.";
		}
		if (amount <= 0) {
			return "Bitte einen Betrag eingeben.";
		}
		book(account, Kind.DEPOSIT, amount, text.isBlank() ? "Einzahlung" : text, player);
		return null;
	}

	String topUp(String accountId, long amount, String text, String player) {
		Account account = account(accountId);
		if (account == null) {
			return "Bitte ein Konto wählen.";
		}
		if (amount <= 0) {
			return "Bitte einen Betrag eingeben.";
		}
		book(account, Kind.TOP_UP, amount, text.isBlank() ? "Manuelle Aufladung" : text, player);
		return null;
	}

	/** Prüft eine Auszahlung, ohne zu buchen (für die Rückfrage vorher). */
	String checkWithdraw(String accountId, long amount, String reason) {
		Account account = account(accountId);
		if (account == null) {
			return "Bitte ein Konto wählen.";
		}
		if (amount <= 0) {
			return "Bitte einen Betrag eingeben.";
		}
		if (reason.isBlank()) {
			return "Bitte einen Auszahlungsgrund angeben.";
		}
		if (amount > WITHDRAW_LIMIT) {
			return "Abhebelimit: höchstens " + money(WITHDRAW_LIMIT) + " pro Auszahlung.";
		}
		if (amount > account.balance) {
			return "Nicht genug Guthaben auf " + account.name + ".";
		}
		return null;
	}

	String withdraw(String accountId, long amount, String reason, String player) {
		String problem = checkWithdraw(accountId, amount, reason);
		if (problem != null) {
			return problem;
		}
		book(account(accountId), Kind.WITHDRAW, -amount, reason.trim(), player);
		return null;
	}

	String transfer(String fromId, String toId, long amount, String text, String player) {
		Account from = account(fromId);
		Account to = account(toId);
		if (from == null || to == null) {
			return "Bitte beide Konten wählen.";
		}
		if (from == to) {
			return "Quell- und Zielkonto müssen verschieden sein.";
		}
		if (amount <= 0) {
			return "Bitte einen Betrag eingeben.";
		}
		if (amount > from.balance) {
			return "Nicht genug Guthaben auf " + from.name + ".";
		}
		String label = text.isBlank() ? "Umbuchung" : text;
		book(from, Kind.TRANSFER_OUT, -amount, label + " → " + to.name, player);
		book(to, Kind.TRANSFER_IN, amount, label + " ← " + from.name, player);
		return null;
	}

	private void book(Account account, Kind kind, long amount, String text, String player) {
		account.balance += amount;
		account.history.add(0, new Tx(System.currentTimeMillis(), kind, amount, text, player, account.balance));
	}

	String createAccount(String name, String description, int color, GoalMode mode, long goal) {
		String clean = name.trim();
		if (clean.isEmpty()) {
			return "Bitte einen Kontonamen eingeben.";
		}
		for (Account account : accounts) {
			if (account.name.equalsIgnoreCase(clean)) {
				return "Ein Konto mit diesem Namen gibt es schon.";
			}
		}
		if (mode == GoalMode.FIXED && goal <= 0) {
			return "Bitte einen Zielbetrag eingeben.";
		}
		Account account = add(clean, description.trim(), color, 0);
		account.goalMode = mode;
		account.goal = mode == GoalMode.FIXED ? goal : 0;
		return null;
	}

	String createOrder(String name, String fromId, String toId, long amount, Interval interval, int day) {
		if (name.isBlank()) {
			return "Bitte einen Namen eingeben.";
		}
		if (account(fromId) == null || account(toId) == null) {
			return "Bitte beide Konten wählen.";
		}
		if (fromId.equals(toId)) {
			return "Quell- und Zielkonto müssen verschieden sein.";
		}
		if (amount <= 0) {
			return "Bitte einen Betrag eingeben.";
		}
		if (interval == Interval.MONTHLY && (day < 1 || day > 28)) {
			return "Ausführungstag: 1 bis 28.";
		}
		orders.add(new StandingOrder("o" + nextId++, name.trim(), fromId, toId, amount, interval, day, true));
		return null;
	}

	/** Pausiert die automatische Auffüllung, weil das Zielkonto sein festes Ziel erreicht hat? */
	boolean goalReached(StandingOrder order) {
		Account to = account(order.toId);
		return to != null && to.goalMode == GoalMode.FIXED && to.goal > 0 && to.balance >= to.goal;
	}

	// ── Format ──────────────────────────────────────────────────────────────

	/** {@code 47320} → {@code 47.320 G}. */
	static String money(long value) {
		return group(value) + " G";
	}

	static String signedMoney(long value) {
		return (value > 0 ? "+" : value < 0 ? "-" : "") + group(Math.abs(value)) + " G";
	}

	static String group(long value) {
		String digits = Long.toString(Math.abs(value));
		StringBuilder out = new StringBuilder();
		int lead = digits.length() % 3;
		for (int i = 0; i < digits.length(); i++) {
			if (i > 0 && (i - lead) % 3 == 0) {
				out.append('.');
			}
			out.append(digits.charAt(i));
		}
		return (value < 0 ? "-" : "") + out;
	}
}
