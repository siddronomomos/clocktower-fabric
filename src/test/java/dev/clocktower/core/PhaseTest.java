package dev.clocktower.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PhaseTest {
	@Test
	void gameStartsWithFirstNightThenAlternatesDayAndNight() {
		Phase phase = Phase.SETUP;
		phase = phase.next();
		assertEquals(Phase.FIRST_NIGHT, phase);
		phase = phase.next();
		assertEquals(Phase.DAY, phase);
		phase = phase.next();
		assertEquals(Phase.NIGHT, phase);
		phase = phase.next();
		assertEquals(Phase.DAY, phase);
	}

	@Test
	void endedGameStaysEnded() {
		assertEquals(Phase.ENDED, Phase.ENDED.next());
	}

	@Test
	void onlyNightPhasesAreNight() {
		assertTrue(Phase.FIRST_NIGHT.isNight());
		assertTrue(Phase.NIGHT.isNight());
		assertFalse(Phase.DAY.isNight());
		assertFalse(Phase.SETUP.isNight());
		assertFalse(Phase.ENDED.isNight());
	}
}
