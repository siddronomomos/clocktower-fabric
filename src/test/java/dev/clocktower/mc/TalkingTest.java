package dev.clocktower.mc;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TalkingTest {
	private static final UUID ANN = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final UUID BEN = UUID.fromString("00000000-0000-0000-0000-00000000000b");

	@BeforeEach
	void silence() {
		Talking.clear();
	}

	@Test
	void someoneIsTalkingWhileTheirVoiceKeepsComingAndFadesWhenItStops() {
		assertEquals(0, Talking.level(ANN, 1000), "nobody has been heard");
		Talking.heard(ANN, 1000);
		assertEquals(1, Talking.level(ANN, 1000));
		// The gaps between words are bridged.
		assertEquals(1, Talking.level(ANN, 1000 + Talking.HOLD));
		// Then their ring fades...
		float fading = Talking.level(ANN, 1000 + Talking.HOLD + Talking.FADE / 2);
		assertTrue(fading > 0.3f && fading < 0.7f, String.valueOf(fading));
		// ...and is gone.
		assertEquals(0, Talking.level(ANN, 1000 + Talking.HOLD + Talking.FADE));
		assertEquals(0, Talking.level(BEN, 1000), "only whoever was heard");
	}

	@Test
	void whoeverBeganFirstIsListedFirstAndKeepsTheirPlaceWhileTheyGoOn() {
		Talking.heard(BEN, 1000);
		Talking.heard(ANN, 1100);
		assertEquals(List.of(BEN, ANN), Talking.others(1150));
		// Ben goes on talking: still first, though Ann was heard since.
		Talking.heard(BEN, 1200);
		Talking.heard(ANN, 1250);
		assertEquals(List.of(BEN, ANN), Talking.others(1300));
		// Ben stops; when he speaks again he is the later of the two.
		long later = 1250 + Talking.HOLD + Talking.FADE + 50;
		Talking.heard(ANN, later - 200);
		Talking.heard(ANN, later);
		assertEquals(List.of(ANN), Talking.others(later));
		Talking.heard(BEN, later + 10);
		assertEquals(List.of(ANN, BEN), Talking.others(later + 20));
	}

	@Test
	void onesOwnMicrophoneIsOnesOwnAndNotAmongTheOthers() {
		Talking.heardSelf();
		assertEquals(1, Talking.level(ANN, true), "asked as oneself, whatever one's id");
		assertEquals(0, Talking.level(ANN, false), "nobody else is talking");
		assertTrue(Talking.others().isEmpty(), "the faces at the edge of the screen are other people's");
		Talking.heard(BEN);
		assertEquals(List.of(BEN), Talking.others());
		Talking.clear();
		assertEquals(0, Talking.level(ANN, true));
		assertTrue(Talking.others().isEmpty());
	}

	@Test
	void aVoiceWithNoSpeakerIsNobodys() {
		Talking.heard(null, 1000);
		assertTrue(Talking.others(1000).isEmpty());
		assertEquals(0, Talking.level(null, 1000));
	}
}
