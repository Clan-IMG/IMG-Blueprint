package net.clanimg.blueprint.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;

class PixelIconTest {
	@Test
	void allIconsBuild() {
		for (PixelIcon icon : new PixelIcon[] {PixelIcon.HOME, PixelIcon.TRANSFER, PixelIcon.DEPOSIT, PixelIcon.WITHDRAW,
			PixelIcon.CALENDAR, PixelIcon.EXIT, PixelIcon.BARS, PixelIcon.TREND, PixelIcon.WALLET, PixelIcon.PLUS,
			PixelIcon.CHEVRON_RIGHT, PixelIcon.CHEVRON_LEFT, PixelIcon.CHEVRON_DOWN, PixelIcon.CLOSE, PixelIcon.TARGET,
			PixelIcon.GEAR, PixelIcon.CLOCK, PixelIcon.CHECK, PixelIcon.COINS}) {
			assertEquals(icon.width * icon.height, icon.argb.length);
		}
	}

	@Test
	void rowsMustBeRectangular() {
		assertThrows(IllegalArgumentException.class, () -> PixelIcon.rows(Map.of('X', 0xFFFFFFFF), "XX", "X"));
	}

	@Test
	void cubeHasLightTopAndDarkRightFace() {
		PixelIcon cube = PixelIcon.cube(24, 0xFF2F8CFF);
		int top = cube.at(12, 6), left = cube.at(4, 14), right = cube.at(19, 14);
		assertNotEquals(0, top);
		assertNotEquals(0, left);
		assertNotEquals(0, right);
		assertEquals(0, cube.at(0, 0)); // Ecke durchsichtig
		int brightness = (top >> 16 & 0xFF) + (top >> 8 & 0xFF) + (top & 0xFF);
		int dark = (right >> 16 & 0xFF) + (right >> 8 & 0xFF) + (right & 0xFF);
		assertEquals(true, brightness > dark);
	}
}
