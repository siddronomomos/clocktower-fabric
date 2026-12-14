package dev.clocktower.action;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.GameRuleException;
import org.junit.jupiter.api.Test;

/** The change the settings screen sends: how a box's text is read. */
class SettingsChangeTest {
	@Test
	void aCommaInABoxIsAPointAndAnEmptyBoxIsLeftOut() {
		assertEquals(1.5, SettingsChange.number(" 1,5 "), "a comma is a point, and spaces don't count");
		assertEquals(2.0, SettingsChange.number("2"));
		assertEquals(0.6, SettingsChange.number("0,6"), "as typed, not rounded");
		assertEquals(-5.0, SettingsChange.number("-5"), "a number out of range is the server's to refuse");
		assertNull(SettingsChange.number(""), "an empty box is left out");
		assertNull(SettingsChange.number("   "));
		assertTrue(SettingsChange.number("NaN").isNaN(), "the server refuses it, in the settings file's words");
	}

	@Test
	void aBoxThatIsNotANumberIsRefusedInWords() {
		assertEquals("Nothing was changed. \"soon\" isn't a number.",
			assertThrows(GameRuleException.class, () -> SettingsChange.number(" soon ")).getMessage());
		assertEquals("Nothing was changed. \"1,5s\" isn't a number.",
			assertThrows(GameRuleException.class, () -> SettingsChange.number("1,5s")).getMessage(), "as it was typed");
	}
}
