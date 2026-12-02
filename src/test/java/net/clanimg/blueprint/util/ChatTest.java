package net.clanimg.blueprint.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChatTest {
	@Test
	void gradientRunsFromPurpleToBlue() {
		assertEquals(0x734892, Chat.lerp(Chat.GRADIENT_FROM, Chat.GRADIENT_TO, 0));
		assertEquals(0x2F9CBA, Chat.lerp(Chat.GRADIENT_FROM, Chat.GRADIENT_TO, 1));
		assertEquals(0x5172A6, Chat.lerp(Chat.GRADIENT_FROM, Chat.GRADIENT_TO, 0.5));
	}
}
