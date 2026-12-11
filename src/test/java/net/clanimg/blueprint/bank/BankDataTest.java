package net.clanimg.blueprint.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.clanimg.blueprint.bank.BankData.Account;
import net.clanimg.blueprint.bank.BankData.GoalMode;
import net.clanimg.blueprint.bank.BankData.Interval;
import org.junit.jupiter.api.Test;

class BankDataTest {
	@Test
	void formatsMoneyGerman() {
		assertEquals("47.320 G", BankData.money(47_320));
		assertEquals("0 G", BankData.money(0));
		assertEquals("1.234.567 G", BankData.money(1_234_567));
		assertEquals("999 G", BankData.money(999));
		assertEquals("+26.320 G", BankData.signedMoney(26_320));
		assertEquals("-500 G", BankData.signedMoney(-500));
	}

	@Test
	void demoMatchesTemplateBalances() {
		BankData data = BankData.demo("Tester");
		assertEquals(5, data.accounts.size());
		assertEquals(47_320, data.accounts.get(0).balance);
		assertEquals(142_700, data.total());
		assertEquals(3, data.orders.size());
	}

	@Test
	void transferMovesOnlyBetweenAccounts() {
		BankData data = BankData.demo("Tester");
		Account from = data.accounts.get(0), to = data.accounts.get(1);
		long total = data.total();
		assertNotNull(data.transfer(from.id, from.id, 100, "", "Tester"));
		assertNotNull(data.transfer(from.id, to.id, from.balance + 1, "", "Tester"));
		assertNotNull(data.transfer(from.id, to.id, 0, "", "Tester"));
		assertNull(data.transfer(from.id, to.id, 1_000, "Lohn", "Tester"));
		assertEquals(46_320, from.balance);
		assertEquals(29_750, to.balance);
		assertEquals(total, data.total()); // Umbuchung ist weder Einnahme noch Ausgabe
	}

	@Test
	void withdrawNeedsReasonBalanceAndLimit() {
		BankData data = BankData.demo("Tester");
		Account account = data.accounts.get(0);
		assertNotNull(data.withdraw(account.id, 100, " ", "Tester"));
		assertNotNull(data.withdraw(account.id, BankData.WITHDRAW_LIMIT + 1, "zu viel", "Tester"));
		assertNotNull(data.withdraw(account.id, account.balance + 1, "zu viel", "Tester"));
		assertNull(data.withdraw(account.id, 320, "Material", "Tester"));
		assertEquals(47_000, account.balance);
		assertEquals(-320, account.history.get(0).amount());
	}

	@Test
	void turnoverCountsDepositsAndTopUpsOnly() {
		BankData data = new BankData();
		assertNull(data.createAccount("A", "", BankData.COLORS[0], GoalMode.NONE, 0));
		assertNull(data.createAccount("B", "", BankData.COLORS[1], GoalMode.NONE, 0));
		String a = data.accounts.get(0).id, b = data.accounts.get(1).id;
		assertNull(data.deposit(a, 1_000, "", "Tester"));
		assertNull(data.topUp(a, 500, "", "Tester"));
		assertNull(data.transfer(a, b, 200, "", "Tester"));
		assertEquals(1_500, data.monthlyTurnover(System.currentTimeMillis()));
	}

	@Test
	void accountsAndOrdersAreValidated() {
		BankData data = BankData.demo("Tester");
		assertNotNull(data.createAccount("einnahmen", "", BankData.COLORS[0], GoalMode.NONE, 0));
		assertNotNull(data.createAccount("Neu", "", BankData.COLORS[0], GoalMode.FIXED, 0));
		assertNull(data.createAccount("Eventkasse", "Feste", BankData.COLORS[5], GoalMode.FIXED, 20_000));
		String first = data.accounts.get(0).id, second = data.accounts.get(1).id;
		assertNotNull(data.createOrder("X", first, second, 100, Interval.MONTHLY, 29));
		assertNotNull(data.createOrder("X", first, first, 100, Interval.DAILY, 0));
		assertNull(data.createOrder("Lohn", first, second, 100, Interval.WEEKLY, 5));
		assertEquals("Jeden Freitag", data.orders.get(data.orders.size() - 1).schedule());
	}

	@Test
	void reachedGoalPausesAutomaticFilling() {
		BankData data = BankData.demo("Tester");
		var order = data.orders.get(0); // → Personalkonto, Ziel 33.000
		Account staff = data.account(order.toId);
		assertFalse(data.goalReached(order));
		staff.balance = 33_000;
		assertTrue(data.goalReached(order));
		assertEquals(1f, staff.progress());
	}
}
