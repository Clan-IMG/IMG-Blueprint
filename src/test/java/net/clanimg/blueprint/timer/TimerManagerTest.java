package net.clanimg.blueprint.timer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TimerManagerTest {
	@Test
	void formatsDurations() {
		assertEquals("0 min", TimerManager.formatDuration(59));
		assertEquals("12 min", TimerManager.formatDuration(12 * 60 + 5));
		assertEquals("2 h 5 min", TimerManager.formatDuration(2 * 3600 + 5 * 60));
	}
}
