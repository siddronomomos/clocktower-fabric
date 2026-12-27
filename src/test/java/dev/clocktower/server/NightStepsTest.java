package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.Seat;
import dev.clocktower.core.ability.AbilityRunner;
import dev.clocktower.core.script.Script;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The night helper on its own, without a controller: the test does what the Storyteller and the players would, and
 * looks at the step the helper is on and what waits there. ({@link NightHelperTest} plays the helper through whole
 * games.)
 */
class NightStepsTest {
	/** Seven players, so the first night has Minion and Demon info. */
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator", "monk", "chef"};
	private static final String POISONER = NightStep.characterKey(2, "poisoner");
	private static final String WASHERWOMAN = NightStep.characterKey(3, "washerwoman");
	private static final String INVESTIGATOR = NightStep.characterKey(5, "investigator");

	private Game game;
	private AbilityRunner runner;
	private NightHelper helper;

	@BeforeEach
	void setUp() {
		ServerData data = ServerData.builtInOnly();
		Script tb = data.script("tb").orElseThrow();
		game = new Game();
		game.setNightOrderSheet(data.nightOrder());
		game.useScript(tb);
		for (int i = 0; i < CHARACTERS.length; i++) {
			Seat seat = game.addPlayer(UUID.randomUUID().toString(), "Player" + (i + 1));
			game.assignCharacter(seat.id(), tb.find(CHARACTERS[i]).orElseThrow());
		}
		game.start();
		runner = new AbilityRunner(game, new Random(1));
		helper = new NightHelper(game, runner, id -> tb.find(id).orElseThrow());
		helper.advance();
	}

	/** The step the helper is on; null if none. */
	private String on() {
		return helper.sheet().stream().filter(Snapshot.SheetStep::current).map(Snapshot.SheetStep::key).findFirst().orElse(null);
	}

	private Snapshot.SheetStep step(String key) {
		return helper.sheet().stream().filter(step -> step.key().equals(key)).findFirst().orElseThrow();
	}

	private String keyOf(NightStep.Kind kind) {
		return helper.sheet().stream().filter(step -> step.kind() == kind).map(Snapshot.SheetStep::key).findFirst().orElseThrow();
	}

	/** Minion and Demon info given: the helper is on the Poisoner, who chooses. */
	private void toThePoisoner() {
		helper.given(NightStep.Kind.MINION_INFO);
		helper.given(NightStep.Kind.DEMON_INFO);
	}

	/** The Poisoner has chosen and the poison is dropped: the helper is on the Washerwoman, with the answer ready. */
	private void toTheWasherwoman() {
		toThePoisoner();
		helper.workOut(game.seat(2), List.of(1), List.of(), false);
		runner.pendingSuggestions().forEach(suggestion -> helper.dismiss(suggestion.id()));
	}

	@Test
	void itStartsOnTheFirstStepToDoAndGoesOnAsEachIsDone() {
		assertEquals(keyOf(NightStep.Kind.MINION_INFO), on());
		helper.given(NightStep.Kind.MINION_INFO);
		assertEquals(keyOf(NightStep.Kind.DEMON_INFO), on());
		helper.given(NightStep.Kind.DEMON_INFO);
		// The Poisoner chooses: their prompt is open, and nothing is worked out until they have.
		assertEquals(POISONER, on());
		assertEquals(2, helper.prompt().seat());
		assertTrue(helper.prompt().needsChoice());
		assertTrue(helper.answer(2).isEmpty());

		helper.workOut(game.seat(2), List.of(1), List.of(), false);
		// Nothing to tell the Poisoner: their step is done, and the helper is on the Washerwoman's.
		assertTrue(step(POISONER).done());
		assertEquals(WASHERWOMAN, on());
	}

	@Test
	void anAnswerThatNeedsNoChoiceWaitsOnlyForWhatIsStillToBeApplied() {
		toThePoisoner();
		helper.workOut(game.seat(2), List.of(3), List.of(), false);
		// The poison is suggested, not applied: the Washerwoman's answer hangs on it, so it isn't worked out yet.
		assertEquals(WASHERWOMAN, on());
		assertEquals(1, runner.pendingSuggestions().size());
		assertTrue(helper.answer(3).isEmpty());

		helper.apply(runner.pendingSuggestions().getFirst().id());
		helper.readyStep();
		// Worked out, ready to send: the prompt has nothing left to ask, and the answer says what may change it.
		assertNull(helper.prompt());
		assertEquals(List.of("Poisoned (Poisoner)"), helper.answer(3).orElseThrow().caveats());
	}

	@Test
	void onceAnAnswerIsToldItsStepIsDoneAndTheNextAnswerIsReady() {
		toTheWasherwoman();
		NightHelper.Answer answer = helper.answer(3).orElseThrow();
		assertEquals(List.of(PieceKind.PLAYER, PieceKind.PLAYER, PieceKind.CHARACTER), answer.shown().stream().map(Shown::kind).toList(),
			"two players and a Townsfolk, as the night card shows them");
		assertEquals(List.of(), answer.caveats());

		helper.told(game.seat(3));
		assertTrue(helper.answer(3).isEmpty());
		assertTrue(step(WASHERWOMAN).done());
		assertEquals(INVESTIGATOR, on());
		assertTrue(helper.answer(5).isPresent(), "worked out as the helper got there");
	}

	@Test
	void aStepTickedOffByHandDropsItsAnswerAndOneTickedBackOnIsTurnedTo() {
		toTheWasherwoman();
		helper.tick(WASHERWOMAN, true);
		assertTrue(helper.answer(3).isEmpty(), "the Storyteller dealt with them their own way");
		assertEquals(INVESTIGATOR, on());

		helper.tick(WASHERWOMAN, false);
		assertEquals(WASHERWOMAN, on());
		assertFalse(step(WASHERWOMAN).done());
		assertTrue(helper.answer(3).isPresent(), "worked out again, to send");
	}

	@Test
	void aStepTurnedBackToKeepsItsTick() {
		toTheWasherwoman();
		helper.told(game.seat(3));
		assertEquals(INVESTIGATOR, on());

		helper.turnTo(WASHERWOMAN);
		assertEquals(WASHERWOMAN, on());
		assertTrue(step(WASHERWOMAN).done());
	}

	@Test
	void aPlayersChoiceOnTheirCardIsWorkedOutWhileTheirPromptIsOpen() {
		toThePoisoner();
		helper.answered(game.seat(2), List.of(Snapshots.playerPiece(game.seat(1))));
		assertEquals(1, helper.cards(2).size(), "kept with tonight's cards");
		assertTrue(step(POISONER).done(), "worked out: there is nothing to tell the Poisoner");
		assertEquals(WASHERWOMAN, on());
	}

	@Test
	void onlyTonightsStepsCanBeTurnedToAndOnlyAtNight() {
		// The Imp doesn't wake on the first night.
		assertEquals("That isn't a step of tonight's order.",
			assertThrows(GameRuleException.class, () -> helper.turnTo(NightStep.characterKey(4, "imp"))).getMessage());
		helper.turnTo(INVESTIGATOR);
		assertEquals(INVESTIGATOR, on());

		helper.newPhase(game.advancePhase());
		assertNull(on());
		assertEquals("The night order is for the night.",
			assertThrows(GameRuleException.class, () -> helper.turnTo(INVESTIGATOR)).getMessage());
	}

	@Test
	void dayTakesTheNightsCardsAndTheGrimoireAway() {
		helper.keep(game.seat(1), "you_learn", "You learn", List.of(Snapshots.wordPiece("0")));
		helper.wake(1);
		helper.showGrimoireTo(2);
		List<NightCard> tonights = helper.cards(1);

		helper.newPhase(game.advancePhase());
		assertFalse(helper.isAwake(1));
		assertEquals(tonights, helper.cards(1), "until the town knows it is day");
		assertTrue(helper.showsGrimoireTo(2));
		helper.keep(game.seat(1), "you_learn", "You learn", List.of(Snapshots.wordPiece("1")));
		helper.changeSeen();
		assertEquals(List.of("1"), helper.cards(1).stream().map(card -> card.items().getFirst().label()).toList(), "one shown since stays");
		assertFalse(helper.showsGrimoireTo(2));
		assertNull(helper.prompt());
		assertEquals(List.of(), helper.sheet());
	}
}
