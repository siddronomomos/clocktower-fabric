package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Buttons that keep their places while their words change take no press meant for what they said before. */
class SteadyButtonsTest {
	private long now = 10_000;
	private final SteadyButtons buttons = new SteadyButtons(() -> now);

	@Test
	void whatIsThereAsTheScreenOpensTakesAPressAtOnce() {
		buttons.show(List.of("Countdown", "Freeze", "Cancel"));
		assertTrue(buttons.takes(0));
		assertTrue(buttons.takes(2));
		assertFalse(buttons.takes(3), "there is no fourth");
	}

	@Test
	void aButtonWhoseWordsJustChangedTakesNoneForAMoment() {
		buttons.show(List.of("Countdown", "Freeze", "Cancel"));
		now += 5_000;
		buttons.show(List.of("Papa dies", "Point again", "Cancel"));
		assertFalse(buttons.takes(0));
		assertFalse(buttons.takes(1));
		assertTrue(buttons.takes(2), "it says what it said");
		now += SteadyButtons.MOMENT - 1;
		buttons.show(List.of("Papa dies", "Point again", "Cancel"));
		assertFalse(buttons.takes(0));
		now++;
		assertTrue(buttons.takes(0), "the same words put there again begin no new moment");
		assertTrue(buttons.takes(1));
	}

	@Test
	void whatComesUpWhereThereWasNothingTakesNoneForAMoment() {
		buttons.show(List.of());
		now += 5_000;
		buttons.show(List.of("Do it anyway"));
		assertFalse(buttons.takes(0));
		now += SteadyButtons.MOMENT;
		assertTrue(buttons.takes(0));
		buttons.show(List.of());
		now += 5_000;
		buttons.show(List.of("Do it anyway"));
		assertFalse(buttons.takes(0), "and once more, when it comes back");
	}
}
