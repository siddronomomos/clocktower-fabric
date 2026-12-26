package dev.clocktower.action;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What the settings screen's boxes take, and what is said of one that is wrong. */
class NumberSettingTest {
	@Test
	void aBoxTakesTheNumbersOfItsRangeAndMayBeEmpty() {
		for (String typed : List.of("0.1", "0,1", " 1,5 ", "10", "", "   ")) {
			assertTrue(NumberSetting.MOVE_SECONDS.takes(typed), "\"" + typed + "\"");
		}
		assertTrue(NumberSetting.RADIUS.takes("64"));
		assertTrue(NumberSetting.DISCUSSION_MINUTES.takes("0"), "no time limit");
	}

	@Test
	void aBoxThatIsNoNumberOrIsOutOfItsRangeIsWrong() {
		for (String typed : List.of("0", "0,09", "10.1", "-1", "soon", "1.5s", "1,5,0", ".")) {
			assertFalse(NumberSetting.MOVE_SECONDS.takes(typed), "\"" + typed + "\"");
		}
		for (NumberSetting setting : NumberSetting.values()) {
			for (String typed : List.of("NaN", "Infinity", "-Infinity", "1e999")) {
				assertFalse(setting.takes(typed), setting + ": \"" + typed + "\"");
			}
		}
	}

	@Test
	void aWrongBoxIsNamedAsOnTheScreenWithTheNumbersItTakes() {
		assertEquals(List.of(
			"Move to a player (s) must be a number from 0.1 to 10",
			"Stop at a player (s) must be a number from 0 to 10",
			"Countdown (s) must be a number from 0 to 10",
			"Discussion must be a number from 0 to 60",
			"Nominations must be a number from 0 to 60",
			"Radius (0 = fit) must be a number from 0 to 64"),
			Arrays.stream(NumberSetting.values()).map(setting -> setting.label() + " " + setting.range().rule()).toList());
	}
}
