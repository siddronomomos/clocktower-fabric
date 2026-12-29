package dev.clocktower.core.ability;

import static dev.clocktower.core.NightStep.Kind.DEMON_INFO;
import static dev.clocktower.core.NightStep.Kind.MINION_INFO;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.EvilInfo;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Who learns of whom at Minion and Demon info, and what the Storyteller is told is out of the ordinary in it. */
class EvilInfoTest {
	private static List<Integer> ids(List<Seat> seats) {
		return seats.stream().map(Seat::id).toList();
	}

	@Test
	void theMinionsLearnTheDemonAndTheDemonTheMinions() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath", "baron", "saint").start();
		EvilInfo evil = t.game().evilInfo();
		assertEquals(List.of(2, 6), ids(evil.toTell(MINION_INFO)));
		assertEquals(List.of(4), ids(evil.asDemons()));
		assertEquals(List.of(4), ids(evil.toTell(DEMON_INFO)));
		assertEquals(List.of(2, 6), ids(evil.asMinions()));
		assertEquals(List.of(), ids(evil.apartToTheDemon()));
		assertEquals(List.of(), evil.about(MINION_INFO));
		assertEquals(List.of(), evil.about(DEMON_INFO));
	}

	/** To the Minions the Magician is a second Demon, and to the Demon one more Minion: in the circle's order, so nothing tells them apart. */
	@Test
	void aMagicianWhoseAbilityWorksIsAmongBoth() {
		Table t = Table.amongAll("magician", "poisoner", "chef", "imp", "empath", "baron", "saint").start();
		EvilInfo evil = t.game().evilInfo();
		assertEquals(List.of(1, 4), ids(evil.asDemons()));
		assertEquals(List.of(1, 2, 6), ids(evil.asMinions()));
		assertEquals(List.of(2, 6), ids(evil.toTell(MINION_INFO)), "and is told nothing");
		assertEquals(List.of("With P1 (Magician)"), evil.about(MINION_INFO));
		assertEquals(List.of("With P1 (Magician)"), evil.about(DEMON_INFO));

		t.put("poisoner", "Poisoned", 1);
		evil = t.game().evilInfo();
		assertEquals(List.of(4), ids(evil.asDemons()));
		assertEquals(List.of(2, 6), ids(evil.asMinions()));
		assertEquals(List.of(), evil.about(MINION_INFO));
	}

	/** (With the Pope there can be two.) */
	@Test
	void everyMagicianIsAmongBoth() {
		Table t = Table.amongAll("magician", "poisoner", "magician", "imp", "empath", "baron", "magician").start();
		t.put("poisoner", "Poisoned", 7);
		assertEquals(List.of(1, 3, 4), ids(t.game().evilInfo().asDemons()));
		assertEquals(List.of(1, 2, 3, 6), ids(t.game().evilInfo().asMinions()));
		assertEquals(List.of("With P1 (Magician), P3 (Magician)"), t.game().evilInfo().about(MINION_INFO));
	}

	/** Among Legion, who are shown each other, the Magician is one of them; and not a Minion as well, which would give them away. */
	@Test
	void aMagicianIsOneOfLegionToLegion() {
		Table t = Table.amongAll("magician", "legion", "legion", "legion", "empath").start();
		EvilInfo evil = t.game().evilInfo();
		assertTrue(evil.isTheDemonMany());
		assertEquals(List.of(1, 2, 3, 4), ids(evil.asDemons()));
		assertEquals(List.of(), ids(evil.asMinions()));
		assertEquals(List.of("With P1 (Magician)"), evil.about(DEMON_INFO));
	}

	/** A Minion alone, with no Demon to be shown, has nothing to learn. */
	@Test
	void aStepWithNothingInItIsEmpty() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "monk", "empath", "mayor", "saint").start();
		assertTrue(t.game().evilInfo().isEmpty(MINION_INFO));
		assertTrue(t.game().evilInfo().isEmpty(DEMON_INFO));
		NightStep info = NightOrder.tonight(t.game()).stream().filter(step -> step.kind() == MINION_INFO).findFirst().orElseThrow();
		assertEquals(new AbilityRunner.Wake(false, "nobody to tell"), t.runner().wakeTonight(info));
		t.game().changeCharacter(4, Table.role("baron"), true);
		t.game().setTeam(4, Team.EVIL, true);
		assertFalse(t.game().evilInfo().isEmpty(MINION_INFO), "the two learn of each other");
		assertTrue(t.runner().wakeTonight(info).wakes());
		t.game().changeCharacter(4, Table.role("imp"), true);
		assertFalse(t.game().evilInfo().isEmpty(MINION_INFO));
		assertFalse(t.game().evilInfo().isEmpty(DEMON_INFO));
	}

	@Test
	void aMagicianIsAmongNeitherOnceDeadOrWithAVizierInPlay() {
		Table t = Table.amongAll("magician", "poisoner", "chef", "imp", "empath", "vizier", "saint").start();
		assertEquals(List.of(4), ids(t.game().evilInfo().asDemons()), "the Vizier's jinx");
		t = Table.amongAll("magician", "poisoner", "chef", "imp", "empath", "baron", "saint").start();
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals(List.of(4), ids(t.game().evilInfo().asDemons()));
	}

	/** Someone who has gained the Magician's ability is among them as the Magician. */
	@Test
	void aPhilosopherWithTheMagiciansAbilityIsAMagician() {
		Table t = Table.amongAll("magician", "poisoner", "chef", "imp", "empath", "baron", "saint").start();
		t.put("philosopher", "Is the Philosopher", 1);
		assertEquals(List.of(1, 4), ids(t.game().evilInfo().asDemons()));
		assertEquals(List.of("With P1 (Magician)"), t.game().evilInfo().about(MINION_INFO));
	}

	/** The Marionette learns nothing and no Minion learns of them; the Demon is shown who they are. */
	@Test
	void theMarionetteIsShownToTheDemonAlone() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath", "baron", "saint").start();
		t.put("marionette", "Is the Marionette", 5);
		EvilInfo evil = t.game().evilInfo();
		assertEquals(List.of(2, 6), ids(evil.toTell(MINION_INFO)));
		assertEquals(List.of(2, 6), ids(evil.asMinions()));
		assertEquals(List.of(5), ids(evil.apartToTheDemon()));
		assertEquals(List.of("Not P5 (Marionette)"), evil.about(MINION_INFO));
		assertEquals(List.of("And P5 (Marionette)"), evil.about(DEMON_INFO));
	}

	@Test
	void withAMarionetteForTheOnlyMinionThereIsNobodyToTell() {
		Table t = Table.amongAll("chef", "monk", "washerwoman", "imp", "empath", "butler", "saint").start();
		t.put("marionette", "Is the Marionette", 5);
		assertEquals(List.of(), t.game().evilInfo().toTell(MINION_INFO));
		assertEquals(List.of(), t.game().evilInfo().asMinions());
	}

	/** The official jinx: with a Magician about, the Demon isn't told who the Marionette is. */
	@Test
	void theMagicianHidesTheMarionetteFromTheDemon() {
		Table t = Table.amongAll("magician", "poisoner", "washerwoman", "imp", "empath", "baron", "saint").start();
		t.put("marionette", "Is the Marionette", 5);
		assertEquals(List.of(), t.game().evilInfo().apartToTheDemon());
		assertEquals(List.of("With P1 (Magician)", "Without P5 (Marionette)"), t.game().evilInfo().about(DEMON_INFO));
	}

	@Test
	void theDemonLearnsWhoTheLunaticIs() {
		Table t = Table.amongAll("lunatic", "poisoner", "washerwoman", "imp", "empath", "baron", "saint").start();
		EvilInfo evil = t.game().evilInfo();
		assertEquals(List.of(4), ids(evil.toTell(DEMON_INFO)), "the Lunatic learns nothing true");
		assertEquals(List.of(1), ids(evil.apartToTheDemon()));
		assertEquals(List.of("And P1 (Lunatic)"), evil.about(DEMON_INFO));
	}

	@Test
	void aMinionOfTheGoodTeamOrOneWhoDoesntKnowYetIsLeftOutAndSaidToBe() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath", "baron", "saint").start();
		t.game().setTeam(2, Team.GOOD, false);
		t.game().changeCharacter(3, Table.role("spy"), false);
		t.game().setTeam(3, Team.EVIL, false);
		EvilInfo evil = t.game().evilInfo();
		assertEquals(List.of(6), ids(evil.toTell(MINION_INFO)));
		assertEquals(List.of(3, 6), ids(evil.asMinions()), "the Demon learns of those on their side");
		assertEquals(List.of("Not P2 (good)", "Not P3 (not told yet)"), evil.about(MINION_INFO));
	}

	@Test
	void thePoppyGrowerAndTorKeepEvilFromLearningOfEachOther() {
		Table t = Table.amongAll("poppygrower", "poisoner", "washerwoman", "imp", "empath", "baron", "saint").start();
		assertEquals(List.of("Poppy Grower"), t.game().evilInfo().skippedBy());
		assertEquals(List.of("Poppy Grower"), t.game().evilInfo().about(DEMON_INFO));
		assertEquals(List.of("Minion and Demon info is normally skipped (Poppy Grower)."), t.game().evilInfo().warnings(MINION_INFO));
		t.game().kill(1, DeathCause.DAY_KILL);
		assertEquals(List.of(), t.game().evilInfo().skippedBy());
		t.game().addFabled(Table.role("tor"));
		assertEquals(List.of("Tor"), t.game().evilInfo().skippedBy());
	}

	/** Under seven players evil doesn't learn of each other, unless the Toymaker is there. */
	@Test
	void aSmallGameHasNoneWithoutTheToymaker() {
		Table t = Table.amongAll("chef", "poisoner", "washerwoman", "imp", "empath").start();
		assertFalse(t.game().evilInfo().isForAGameThisLarge());
		assertEquals(1, t.game().evilInfo().warnings(MINION_INFO).size());
		t.game().addFabled(Table.role("toymaker"));
		assertTrue(t.game().evilInfo().isForAGameThisLarge());
		assertEquals(List.of(), t.game().evilInfo().warnings(MINION_INFO));
	}

	/** But the Demon of a small game still learns who the Marionette is: there is a step for it, and no warning. */
	@Test
	void inASmallGameTheDemonStillLearnsWhoTheMarionetteIs() {
		Table t = Table.amongAll("chef", "monk", "washerwoman", "imp", "empath").start();
		assertFalse(t.game().evilInfo().isOnlyWhoIsApart());
		t.put("marionette", "Is the Marionette", 5);
		assertTrue(t.game().evilInfo().isOnlyWhoIsApart());
		assertEquals(List.of(), t.game().evilInfo().warnings(DEMON_INFO));
		assertFalse(t.game().evilInfo().warnings(MINION_INFO).isEmpty());
		assertEquals(List.of(NightStep.Kind.DUSK, DEMON_INFO), NightOrder.tonight(t.game()).stream().map(NightStep::kind)
			.filter(kind -> kind != NightStep.Kind.CHARACTER && kind != NightStep.Kind.DAWN).toList());
	}

	/** What keeps evil from learning of each other is asked about in a small game too. */
	@Test
	void withAPoppyGrowerTheDemonOfASmallGameIsAskedAboutToo() {
		Table t = Table.amongAll("poppygrower", "monk", "washerwoman", "imp", "empath").start();
		t.put("marionette", "Is the Marionette", 5);
		assertEquals(List.of("Minion and Demon info is normally skipped (Poppy Grower)."), t.game().evilInfo().warnings(DEMON_INFO));
	}
}
