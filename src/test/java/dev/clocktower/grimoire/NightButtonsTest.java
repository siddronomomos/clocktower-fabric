package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PieceKind;
import dev.clocktower.grimoire.NightButtons.Press;
import dev.clocktower.grimoire.NightButtons.Row;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Line;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The night helper's buttons as the grimoire is handed them, in nights of real games: which are drawn as the first
 * button, what each does, and what the space bar does. They are the promises of docs/GRIMOIRE.md. (What the server does
 * with a step is NightHelperTest's.)
 */
class NightButtonsTest {
	/** The buttons for this game as it stands, with these players picked, in the order they were clicked. */
	private static NightButtons buttons(Table t, Integer... picked) {
		return buttons(t.state(), List.of(picked), null);
	}

	/** The same with a character picked as well. */
	private static NightButtons buttons(Table t, String character, Integer... picked) {
		return buttons(t.state(), List.of(picked), character);
	}

	/**
	 * Works out the buttons for this state, and checks what holds in every state: the space bar does nothing of the
	 * helper's, or nothing but use the key up, or what the topmost button drawn first does; at night, while a warning or
	 * a win waits, no row is drawn first and the space bar only uses the key up; at night at most one row is drawn first;
	 * a button alone is never drawn first; no button does nothing; each Apply and Dismiss acts on its own suggestion;
	 * what is to apply and the answers that wait come in the state's order; and every Message… opens the empty message to
	 * the step's player, or to the Minions where the step has none (Lil' Monsta).
	 */
	private static NightButtons buttons(Snapshot state, List<Integer> picked, String character) {
		NightButtons night = NightButtons.of(state, picked, character);
		for (Row row : rows(night)) {
			assertFalse(row.onLeft() instanceof Press.Nothing || row.onRight() instanceof Press.Nothing, read(row) + " does nothing");
			assertEquals(row.right() == null, row.onRight() == null, read(row));
			assertFalse(row.right() == null && row.main(), read(row) + " is a button alone drawn first");
		}
		Row first = first(night);
		Press space = night.space();
		assertTrue(space == null || space instanceof Press.Nothing || first != null && space.equals(first.onLeft()),
			"the space bar presses " + space + ", the first button is " + (first == null ? "none" : read(first)));
		if (decides(state)) {
			assertEquals(List.of(), rows(night).stream().filter(Row::main).map(NightButtonsTest::read).toList(), "a warning or a win waits");
			assertEquals(new Press.Nothing(), space, "a warning or a win waits");
		}
		if (atNight(state)) {
			List<Row> drawnFirst = rows(night).stream().filter(Row::main).toList();
			assertTrue(drawnFirst.size() <= 1, drawnFirst.stream().map(NightButtonsTest::read).toList() + " are all drawn first");
		}
		assertEquals(state.suggestions(), night.toApply().stream().map(NightButtons.ToApply::suggestion).toList());
		for (NightButtons.ToApply apply : night.toApply()) {
			int id = apply.suggestion().id();
			assertEquals(send(new Action.ApplySuggestion(id)), apply.row().onLeft(), read(apply.row()));
			assertEquals(send(new Action.DismissSuggestion(id)), apply.row().onRight(), read(apply.row()));
		}
		int seat = night.step() == null ? -1 : night.step().on().seat();
		assertEquals(state.pendingInfo().stream().filter(info -> info.seat() != seat).toList(),
			night.waiting().stream().map(NightButtons.Waiting::answer).toList());
		if (night.step() != null) {
			Press emptyMessage = new Press.Message(seat < 0 ? state.evilInfo().minions().seats() : List.of(seat), List.of());
			for (Row row : night.step().rows()) {
				if (row.left().equals("Message…")) {
					assertEquals(emptyMessage, row.onLeft(), read(row));
				}
				if ("Message…".equals(row.right())) {
					assertEquals(emptyMessage, row.onRight(), read(row));
				}
			}
		}
		return night;
	}

	/** Every row from top to bottom as the night has them: what is to apply, the step's, then the answers that wait. */
	private static List<Row> rows(NightButtons night) {
		List<Row> rows = new ArrayList<>();
		night.toApply().forEach(apply -> rows.add(apply.row()));
		if (night.step() != null) {
			rows.addAll(night.step().rows());
		}
		night.waiting().forEach(waiting -> rows.add(waiting.row()));
		return rows;
	}

	/** The topmost row drawn as the first button; null if none is. */
	private static Row first(NightButtons night) {
		return rows(night).stream().filter(Row::main).findFirst().orElse(null);
	}

	private static boolean atNight(Snapshot state) {
		return state.phase() != null && state.phase().isNight();
	}

	/** At night a warning, or a win to confirm, comes first: the helper has no first button, and the key is used up. */
	private static boolean decides(Snapshot state) {
		return atNight(state) && (state.warning() != null || state.pendingWin() != null);
	}

	/** A row as the panel has it: "[Send]* [Other…]", the star on a button drawn as the first. */
	private static String read(Row row) {
		return "[" + row.left() + "]" + (row.main() ? "*" : "") + (row.right() == null ? "" : " [" + row.right() + "]");
	}

	private static List<String> read(NightButtons.Step step) {
		return step.rows().stream().map(NightButtonsTest::read).toList();
	}

	private static Press send(Action action) {
		return new Press.Send(action);
	}

	private static Press workOut(int seat, List<Integer> players, List<String> characters) {
		return send(new Action.WorkOut(seat, players, characters));
	}

	private static Press ask(int seat, String card) {
		return send(Action.SendMessage.to(seat, new Action.Card(card, List.of())));
	}

	private static Press apply(NightButtons night) {
		return send(new Action.ApplySuggestion(night.toApply().getFirst().suggestion().id()));
	}

	// ------------------------------------------------------------ the next thing to do is the first button

	/**
	 * A first night of seven with nothing but the space bar: each press goes to the game as the grimoire would send it.
	 * Where a player is asked, they answer on their card, and the space bar waits for that.
	 */
	@Test
	void theSpaceBarAloneTakesAFirstNightFromItsFirstStepToItsLast() {
		Table t = Nights.sevenWithBluffs();
		int lines = t.sent().lines(t.host().id()).size();
		List<String> pressed = new ArrayList<>();
		List<Action> sent = new ArrayList<>();
		boolean over = false;
		for (int turn = 0; turn < 30 && !over; turn++) {
			NightButtons night = buttons(t);
			if (night.space() instanceof Press.Send(Action action)) {
				Row first = first(night);
				assertNotNull(first, "the space bar presses a button that is there");
				assertEquals(night.space(), first.onLeft(), "what the space bar does is what the first button does");
				pressed.add(first.left());
				sent.add(action);
				t.act(action);
			} else if (night.step() != null && night.step().awaited()) {
				// They were asked: they answer with as many players as their choice takes, seat 1 first.
				Snapshot.Prompt asked = night.step().prompt();
				Action.CardItem[] choice = IntStream.rangeClosed(1, asked.max()).mapToObj(Action.CardItem::player).toArray(Action.CardItem[]::new);
				sent.add(new Action.Answer(List.of(choice)));
				t.answer(asked.seat(), choice);
			} else {
				assertNull(night.space(), "nothing is left for the key");
				over = true;
			}
		}
		assertTrue(over, "the night ends within thirty turns");
		assertEquals(List.of("Give", "Give", "Ask", "Apply", "Send", "Send", "Send", "Send", "Ask", "Send"), pressed);
		assertEquals(List.of(new Action.MinionInfo(), new Action.DemonInfo(), Action.SendMessage.to(2, new Action.Card("make_a_choice", List.of())),
			new Action.Answer(List.of(Action.CardItem.player(1))), new Action.ApplySuggestion(1), new Action.SendInfo(1),
			new Action.SendInfo(7), new Action.SendInfo(3), new Action.SendInfo(5), Action.SendMessage.to(6, new Action.Card("make_a_choice", List.of())),
			new Action.Answer(List.of(Action.CardItem.player(1), Action.CardItem.player(2))), new Action.SendInfo(6)), sent);
		Snapshot end = t.state();
		assertNull(buttons(t).step(), "the helper is on no step");
		assertTrue(end.nightSheet().stream().filter(step -> step.kind() != NightStep.Kind.DUSK && step.kind() != NightStep.Kind.DAWN)
			.allMatch(Snapshot.SheetStep::done), "every step of the night is done");
		assertEquals(Phase.FIRST_NIGHT, end.phase(), "dawn is the Storyteller's to call");
		assertNull(end.result());
		assertNull(end.warning());
		List<Line> told = t.sent().lines(t.host().id());
		assertEquals(List.of(), told.subList(lines, told.size()).stream()
			.filter(line -> line.kind() == Line.Kind.ERROR || line.kind() == Line.Kind.WARNING).map(Line::text).toList());
	}

	/**
	 * Both ways, in every night and with its prompt's players and character picked: at night a row drawn first is the
	 * space bar's, which presses it (or only uses the key up, where it would end the game); with no such row the space
	 * bar is not the helper's, or only uses the key up while a warning or a win waits.
	 */
	@Test
	void inEveryNightTheFirstButtonIsTheSpaceBarsAndTheSpaceBarsIsTheFirstButton() throws ReflectiveOperationException {
		for (Map.Entry<String, Table> night : Nights.all().entrySet()) {
			Snapshot state = night.getValue().state();
			bothWays(night.getKey(), state, List.of(), null);
			Snapshot.Prompt prompt = state.prompt();
			if (prompt != null && prompt.automatic() && prompt.needsChoice()) {
				List<Integer> picked = state.seats().stream().limit(prompt.max()).map(Snapshot.Seat::id).toList();
				String character = prompt.characters() > 0 ? state.characters().getFirst().id() : null;
				bothWays(night.getKey() + ", picked", state, picked, character);
			}
		}
	}

	private static void bothWays(String night, Snapshot state, List<Integer> picked, String character) {
		NightButtons buttons = buttons(state, picked, character);
		List<Row> claims = !atNight(state) ? List.of() : rows(buttons).stream().filter(Row::main).toList();
		if (claims.isEmpty()) {
			assertEquals(decides(state) ? new Press.Nothing() : null, buttons.space(), night);
			return;
		}
		assertEquals(1, claims.size(), night + ": " + claims.stream().map(NightButtonsTest::read).toList());
		Row claim = claims.getFirst();
		boolean ends = claim.left().equals("Apply") && buttons.toApply().getFirst().suggestion().ends();
		assertEquals(ends ? new Press.Nothing() : claim.onLeft(), buttons.space(), night);
	}

	// ------------------------------------------------------------ the space bar: the step's own

	@Test
	void giveIsTheFirstButtonOfMinionInfoAndOfDemonInfo() {
		Table t = Nights.seven();
		NightButtons night = buttons(t);
		assertEquals(List.of("[Give]* [Other…]", "[Skip]"), read(night.step()));
		assertEquals(send(new Action.MinionInfo()), night.space());
		assertEquals(send(new Action.MarkNightStep(t.step(NightStep.Kind.MINION_INFO), true)), night.step().rows().getLast().onLeft());
		Snapshot.EvilInfo evil = t.state().evilInfo();
		assertEquals(new Press.Message(evil.minions().seats(), evil.minions().cards()), night.step().rows().getFirst().onRight(), "the same cards, to change first");
		t = Nights.demonInfoNext();
		night = buttons(t);
		assertEquals(List.of("[Give]* [Other…]", "[Skip]"), read(night.step()));
		assertEquals(send(new Action.DemonInfo()), night.space());
		assertEquals(send(new Action.MarkNightStep(t.step(NightStep.Kind.DEMON_INFO), true)), night.step().rows().getLast().onLeft());
		evil = t.state().evilInfo();
		assertEquals(new Press.Message(evil.demons().seats(), evil.demons().cards()), night.step().rows().getFirst().onRight());
	}

	@Test
	void sendIsTheFirstButtonOfAnAnswerThatWaits() {
		Table t = Nights.fiveWithAnAnswer();
		NightButtons night = buttons(t);
		assertEquals(List.of("[Send]* [Other…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(send(new Action.SendInfo(1)), night.space());
		assertEquals(t.state().pendingInfo().getFirst(), night.step().answer());
		assertNull(night.step().prompt());
	}

	@Test
	void showIsTheFirstButtonOfTheSpysGrimoire() {
		NightButtons night = buttons(Nights.theSpysGrimoire());
		assertEquals(List.of("[Show]* [Other…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(send(new Action.SendInfo(2)), night.space());
	}

	@Test
	void askIsTheFirstButtonOfAChoiceThatIsThePlayers() {
		Table t = Nights.theButler();
		NightButtons night = buttons(t);
		assertEquals(List.of("[Ask]* [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(t.state().prompt(), night.step().prompt());
		assertEquals(ask(6, "make_a_choice"), night.space());
		assertEquals(new Press.Message(List.of(6), List.of()), night.step().rows().getFirst().onRight());
		// A choice that may be nobody is asked with the card that asks whether they use their ability.
		night = buttons(Nights.thePo());
		assertEquals(List.of("[Ask]* [Nobody]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(ask(4, "use_your_ability"), night.space());
		night = buttons(Nights.theCourtier());
		assertEquals(ask(1, "use_your_ability"), night.space());
	}

	@Test
	void workItOutIsTheFirstButtonOnceThePlayersAreClicked() {
		NightButtons night = buttons(Nights.theButler(), 1);
		assertEquals(List.of("[Work it out]* [Ask]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(6, List.of(1), List.of()), night.space());
		assertEquals(ask(6, "make_a_choice"), night.step().rows().getFirst().onRight());
		night = buttons(Nights.thePo(), 1);
		assertEquals(List.of("[Work it out]* [Ask]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(4, List.of(1), List.of()), night.space());
		// Two to choose: not with one of them, and then in the order they were clicked.
		Table t = Nights.theFortuneTeller();
		assertEquals(ask(1, "make_a_choice"), buttons(t, 1).space());
		assertEquals(workOut(1, List.of(1, 2), List.of()), buttons(t, 1, 2).space());
		assertEquals(workOut(1, List.of(2, 1), List.of()), buttons(t, 2, 1).space());
		// Two players or nobody: with both clicked.
		night = buttons(Nights.theSeamstress(), 1, 2);
		assertEquals(List.of("[Work it out]* [Ask]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(3, List.of(1, 2), List.of()), night.space());
	}

	@Test
	void workItOutIsTheFirstButtonOfAStepLeftOpenWithNoChoice() {
		Table t = Nights.aSentStepTurnedBackTo();
		NightButtons night = buttons(t);
		assertEquals(List.of("[Work it out]* [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(1, List.of(), List.of()), night.space());
		// Its prompt goes with it, for the warning that she has acted tonight.
		assertEquals(t.state().prompt(), night.step().prompt());
	}

	// ------------------------------------------------------------ the space bar: what is to apply

	@Test
	void applyIsTheFirstButtonWhileSomethingWaitsAndTheStepsOwnIsAnOrdinaryOne() {
		NightButtons night = buttons(Nights.aMasterToApply());
		assertEquals("[Apply]* [Dismiss]", read(night.toApply().getFirst().row()));
		assertEquals(List.of("[Give] [Other…]", "[Skip]"), read(night.step()));
		assertEquals(apply(night), night.space());
		Table t = Nights.noChoiceUnderAnApply();
		night = buttons(t);
		assertEquals(List.of("[Work it out] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(t.state().prompt(), night.step().prompt());
		assertEquals(apply(night), night.space());
		night = buttons(Nights.anAnswerUnderAnApply());
		assertEquals(List.of("[Send] [Other…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(apply(night), night.space());
		night = buttons(Nights.theDeadMoonchildUnderAnApply());
		assertEquals(List.of("[Nobody] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(apply(night), night.space());
		// Two to apply: the oldest is the first button, the other an ordinary one.
		night = buttons(Nights.nightFallsOnTwoToApply());
		assertEquals(List.of("[Apply]* [Dismiss]", "[Apply] [Dismiss]"), night.toApply().stream().map(apply -> read(apply.row())).toList());
		assertEquals(List.of("[Ask] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(apply(night), night.space());
		assertEquals(send(new Action.DismissSuggestion(night.toApply().get(1).suggestion().id())), night.toApply().get(1).row().onRight());
	}

	@Test
	void readyUnderAnApplyIsAnOrdinaryPair() {
		NightButtons night = buttons(Nights.nightFallsOnTwoToApply(), 1);
		assertEquals(List.of("[Work it out] [Ask]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(2, List.of(1), List.of()), night.step().rows().getFirst().onLeft());
		assertEquals(apply(night), night.space());
	}

	// ------------------------------------------------------------ the space bar: none

	@Test
	void aChoiceThatIsTheStorytellersToEnterHasNoFirstButtonUntilThePlayersAreClicked() {
		Table t = Nights.theDeadMoonchild();
		NightButtons night = buttons(t);
		assertEquals(List.of("[Nobody] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertNull(night.space());
		night = buttons(t, 1);
		assertEquals(List.of("[Work it out]* [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(1, List.of(1), List.of()), night.space());
		// A card that asks, shown to them by hand, leaves the choice the Storyteller's to enter: no question waits.
		t = Nights.theDeadMoonchild();
		t.act(Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
		assertEquals("Make a choice", t.state().seats().getFirst().exchange().getLast().words());
		night = buttons(t);
		assertEquals(List.of("[Nobody] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertFalse(night.step().awaited());
		assertNull(night.step().reply());
		assertNull(night.space());
		t = Nights.theEvilTwin();
		night = buttons(t);
		assertEquals(List.of("[Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertNull(night.space());
		night = buttons(t, 1);
		assertEquals(List.of("[Work it out]* [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(2, List.of(1), List.of()), night.space());
	}

	@Test
	void onceAskedTheStepWaitsWithAskAgainAndNoFirstButton() {
		NightButtons night = buttons(Nights.thePoisonerAsked());
		assertEquals(List.of("[Ask again] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertTrue(night.step().awaited());
		assertNull(night.space());
		assertEquals(ask(2, "make_a_choice"), night.step().rows().getFirst().onLeft(), "the card that asked them, again");
		night = buttons(Nights.theCourtierAsked());
		assertEquals(List.of("[Ask again] [Nobody]", "[Character…]", "[Go to them] [Skip]"), read(night.step()));
		assertTrue(night.step().awaited());
		assertNull(night.space());
		assertEquals(ask(1, "use_your_ability"), night.step().rows().getFirst().onLeft());
	}

	@Test
	void askedAndThenGivenTheirPlayerWorkItOutIsFirstAndTheStepStillWaits() {
		NightButtons night = buttons(Nights.thePoisonerAsked(), 1);
		assertEquals(List.of("[Work it out]* [Ask]", "[Go to them] [Skip]"), read(night.step()));
		assertTrue(night.step().awaited());
		assertEquals(workOut(2, List.of(1), List.of()), night.space());
	}

	@Test
	void aLastCardThatAsksNothingLeavesAskTheFirstButton() {
		Table t = Nights.thePoisonerAfterMinionInfo();
		Snapshot.Seat poisoner = t.state().seats().get(1);
		assertEquals("This is the Demon: jeb_", poisoner.exchange().getLast().words());
		NightButtons night = buttons(t);
		assertEquals(List.of("[Ask]* [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertFalse(night.step().awaited());
		assertNull(night.step().reply());
		assertEquals(ask(2, "make_a_choice"), night.space());
		// Half an answer (a player, and no character) is the step's reply, and Ask is the first button again.
		t = Nights.theGamblersHalfAnswer();
		night = buttons(t);
		assertEquals(List.of("[Ask]* [Message…]", "[Character…]", "[Go to them] [Skip]"), read(night.step()));
		assertFalse(night.step().awaited());
		assertEquals(t.state().seats().getFirst().exchange().getLast(), night.step().reply());
		assertEquals(List.of(PieceKind.PLAYER), night.step().reply().cards().getFirst().items().stream().map(Snapshot.Shown::kind).toList());
	}

	// ------------------------------------------------------------ the space bar never ends the game

	@Test
	void theSpaceBarNeverEndsTheGame() {
		Table t = Nights.theSaintsWinWaits();
		NightButtons night = buttons(t);
		Row apply = night.toApply().getFirst().row();
		assertTrue(night.toApply().getFirst().suggestion().ends());
		assertEquals("[Apply]* [Dismiss]", read(apply), "it is the first thing to decide");
		assertEquals(new Press.Nothing(), night.space(), "but the key does nothing there, and is used up");
		assertEquals(List.of("[Ask] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		// Pressed until it sends nothing more, the game still goes on.
		Table two = Nights.nightFallsOnTwoToApply();
		for (int presses = 0; presses < 10 && buttons(two).space() instanceof Press.Send(Action action); presses++) {
			two.act(action);
		}
		assertEquals(new Press.Nothing(), buttons(two).space());
		assertNull(two.state().result());
		// A click on Apply is what ends it.
		t.act(((Press.Send) apply.onLeft()).action());
		assertNotNull(t.state().result());
	}

	@Test
	void dismissedTheApplyThatWouldEndTheGameLeavesTheStepsOwnFirst() {
		Table t = Nights.theSaintsWinWaits();
		NightButtons night = buttons(t);
		t.act(((Press.Send) night.toApply().getFirst().row().onRight()).action());
		night = buttons(t);
		assertEquals(List.of(), night.toApply());
		assertEquals(List.of("[Ask]* [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(ask(2, "make_a_choice"), night.space());
		assertNull(t.state().result());
	}

	// ------------------------------------------------------------ a warning or a win comes first

	@Test
	void whileAWarningWaitsAtNightNoButtonOfTheHelpersIsFirstAndTheSpaceBarDoesNothing() {
		Table t = Nights.turnedBackAndWarned();
		assertNotNull(t.state().warning());
		NightButtons night = buttons(t);
		assertEquals(List.of("[Work it out] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(List.of("[Send] [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(new Press.Nothing(), night.space(), "what the warning holds back is not pressed again");
		// Demon info with no bluffs chosen waits for Do it anyway; Cancel gives the step its first button back.
		t = Nights.demonInfoNext();
		t.act(new Action.DemonInfo());
		assertNotNull(t.state().warning());
		night = buttons(t);
		assertEquals(List.of("[Give] [Other…]", "[Skip]"), read(night.step()));
		assertEquals(new Press.Nothing(), night.space());
		t.act(new Action.DismissWarning());
		night = buttons(t);
		assertEquals(List.of("[Give]* [Other…]", "[Skip]"), read(night.step()));
		assertEquals(send(new Action.DemonInfo()), night.space());
	}

	@Test
	void whileAWinWaitsAtNightNoButtonOfTheHelpersIsFirstAndTheSpaceBarDoesNothing() {
		Table t = Nights.aWinWaitsAtNight();
		assertNotNull(t.state().pendingWin());
		NightButtons night = buttons(t);
		assertEquals(List.of("[Apply] [Dismiss]", "[Apply] [Dismiss]"), night.toApply().stream().map(apply -> read(apply.row())).toList());
		assertEquals(List.of("[Ask] [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(new Press.Nothing(), night.space(), "nothing is applied under a win to confirm");
		// Dismissed, the win leaves the oldest to apply the first button again.
		t.act(new Action.DismissWin());
		night = buttons(t);
		assertEquals(List.of("[Apply]* [Dismiss]", "[Apply] [Dismiss]"), night.toApply().stream().map(apply -> read(apply.row())).toList());
		assertEquals(apply(night), night.space());
	}

	@Test
	void byDayAWinToConfirmLeavesTheButtonsAsTheyAre() {
		Table t = Nights.byDayTwoToApply();
		t.act(new Action.ApplySuggestion(t.state().suggestions().getFirst().id()));
		assertNotNull(t.state().pendingWin());
		NightButtons night = buttons(t);
		assertEquals(List.of("[Apply] [Dismiss]"), night.toApply().stream().map(apply -> read(apply.row())).toList());
		assertNull(night.step());
		assertNull(night.space());
	}

	// ------------------------------------------------------------ what the buttons do

	@Test
	void aCharacterToChooseHasItsButtonUnderTheStepsOwn() {
		Table t = Nights.theCourtier();
		NightButtons night = buttons(t);
		assertEquals(List.of("[Ask]* [Nobody]", "[Character…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(new Press.PickCharacter(), night.step().rows().get(1).onLeft());
		// A character and no player is the Courtier's whole choice.
		night = buttons(t, "grandmother");
		assertEquals(List.of("[Work it out]* [Ask]", "[Another character…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(1, List.of(), List.of("grandmother")), night.space());
		// The Gambler's takes both.
		t = Nights.theGambler();
		assertEquals(List.of("[Ask]* [Message…]", "[Character…]", "[Go to them] [Skip]"), read(buttons(t, 1).step()));
		assertEquals(List.of("[Ask]* [Message…]", "[Another character…]", "[Go to them] [Skip]"), read(buttons(t, "grandmother").step()));
		night = buttons(t, "grandmother", 1);
		assertEquals(List.of("[Work it out]* [Ask]", "[Another character…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(1, List.of(1), List.of("grandmother")), night.space());
	}

	@Test
	void nobodySendsWhatWorkItOutWouldWithWhatIsPicked() {
		// Beside Message… where the choice is the Storyteller's to enter, beside Ask, and beside Ask again.
		assertEquals(workOut(1, List.of(), List.of()), buttons(Nights.theDeadMoonchild()).step().rows().getFirst().onLeft());
		assertEquals(workOut(4, List.of(), List.of()), buttons(Nights.thePo()).step().rows().getFirst().onRight());
		assertEquals(workOut(1, List.of(), List.of()), buttons(Nights.theCourtierAsked()).step().rows().getFirst().onRight());
		// The grimoire hands the Courtier's choice no player; handed one, Nobody still sends what Work it out would.
		NightButtons night = buttons(Nights.theCourtier(), 1);
		assertEquals(List.of("[Ask]* [Nobody]", "[Character…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(1, List.of(1), List.of()), night.step().rows().getFirst().onRight());
	}

	@Test
	void aPickHandedToAStepWithNoChoiceIsNotSent() {
		NightButtons night = buttons(Nights.noChoiceUnderAnApply(), 1);
		assertEquals(workOut(5, List.of(), List.of()), night.step().rows().getFirst().onLeft());
		night = buttons(Nights.aSentStepTurnedBackTo(), 1, 2);
		assertEquals(workOut(1, List.of(), List.of()), night.space());
	}

	@Test
	void doneAndSkipTickTheStepOffAndGoToThemTakesTheStorytellerToThePlayer() {
		Table t = Nights.aCharacterRunByHand();
		NightButtons night = buttons(t);
		String key = night.step().on().key();
		assertEquals(send(new Action.MarkNightStep(key, true)), night.step().rows().getFirst().onRight());
		assertEquals(send(new Action.TeleportTo(2)), night.step().rows().get(1).onLeft());
		t.act(((Press.Send) night.step().rows().getFirst().onRight()).action());
		assertTrue(t.state().nightSheet().stream().filter(step -> step.key().equals(key)).findFirst().orElseThrow().done());
		t = Nights.theButler();
		night = buttons(t);
		Row goOrSkip = night.step().rows().getLast();
		assertEquals(send(new Action.TeleportTo(6)), goOrSkip.onLeft());
		assertEquals(send(new Action.MarkNightStep(night.step().on().key(), true)), goOrSkip.onRight());
	}

	@Test
	void otherBeginsTheirCardWithTheAnswerOrOpensTheBoxOfWordsOrTheCopy() {
		Table t = Nights.fiveWithAnAnswer();
		NightButtons night = buttons(t);
		Snapshot.PendingInfo answer = t.state().pendingInfo().getFirst();
		assertEquals(new Press.Message(List.of(1), List.of(new Snapshot.NightCard("you_learn", "You learn", answer.parts()))),
			night.step().rows().getFirst().onRight());
		t = Nights.anAnswerOfWordsOnly();
		night = buttons(t);
		assertEquals(List.of("[Send]* [Other…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(new Press.Words(1, t.state().pendingInfo().getFirst().brief()), night.step().rows().getFirst().onRight());
		night = buttons(Nights.theSpysGrimoire());
		assertEquals(new Press.Copy(2), night.step().rows().getFirst().onRight());
	}

	// ------------------------------------------------------------ no step

	@Test
	void withNoStepTheSpaceBarIsNotTheHelpers() {
		Table dawn = Nights.seven();
		dawn.act(new Action.GoToNightStep(dawn.step(NightStep.Kind.DAWN)));
		// And outside a game, where a state has no phase.
		Table closed = Nights.seven();
		closed.act(new Action.EndGame());
		assertNull(closed.state().phase());
		for (Table t : List.of(Nights.nobodyWakes(), Nights.allDone(), Nights.duskTurnedBackTo(), dawn, closed)) {
			NightButtons night = buttons(t);
			assertNull(night.step());
			assertNull(night.space());
			assertEquals(List.of(), rows(night));
		}
	}

	@Test
	void byDayEveryApplyIsAnOrdinaryButtonAndTheSpaceBarIsNotTheHelpers() {
		for (Table t : List.of(Nights.byDayTwoToApply(), Nights.byDayAPromptOverTwoToApply())) {
			NightButtons night = buttons(t);
			assertEquals(List.of("[Apply] [Dismiss]", "[Apply] [Dismiss]"), night.toApply().stream().map(apply -> read(apply.row())).toList());
			assertNull(night.step());
			assertNull(night.space());
		}
		assertEquals(List.of(), rows(buttons(Nights.byDayAHandRunPrompt())));
	}

	@Test
	void onceTheGameHasEndedEveryAnswerIsDrawnFirstAndTheSpaceBarIsNotTheHelpers() {
		NightButtons night = buttons(Nights.endedOnTheSpysGrimoire());
		assertEquals(List.of("[Show]* [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(List.of("[Apply] [Dismiss]"), night.toApply().stream().map(apply -> read(apply.row())).toList());
		assertNull(night.step());
		assertNull(night.space());
		night = buttons(Nights.endedOnTheButlersChoice(), 1);
		assertEquals(List.of("[Send]* [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(send(new Action.SendInfo(5)), night.waiting().getFirst().row().onLeft());
		assertNull(night.step());
		assertNull(night.space());
		night = buttons(Nights.endedOnTheDeadMoonchildsChoice(), 1);
		assertEquals(List.of("[Apply] [Dismiss]"), night.toApply().stream().map(apply -> read(apply.row())).toList());
		assertEquals(List.of(), night.waiting());
		assertNull(night.step());
		assertNull(night.space());
		// Every answer that waits, each drawn first.
		Table t = Nights.threeAnswersWait();
		t.act(new Action.DeclareWinner("good", null));
		night = buttons(t);
		assertEquals(Set.of(1, 2, 5), night.waiting().stream().map(waiting -> waiting.answer().seat()).collect(Collectors.toSet()));
		assertTrue(night.waiting().stream().allMatch(waiting -> waiting.row().main()));
		assertNull(night.space());
	}

	// ------------------------------------------------------------ whose step it is

	@Test
	void aChoiceOpenedAgainHasTheButtonsItHadBeforeItsAnswer() {
		Table t = Nights.theFortuneTellerChoosesAgain();
		assertEquals(read(buttons(Nights.theFortuneTeller()).step()), read(buttons(t).step()));
		assertNull(buttons(t).step().answer());
		assertEquals(List.of(), buttons(t).waiting(), "the answer it gave isn't there to send");
		NightButtons night = buttons(t, 1, 5);
		assertEquals(List.of("[Work it out]* [Ask]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(workOut(1, List.of(1, 5), List.of()), night.space());
		// Her line in the list is clicked: the answer is back.
		t.turnTo(1);
		assertEquals(List.of("[Send]* [Other…]", "[Go to them] [Skip]"), read(buttons(t).step()));
		assertEquals(buttons(Nights.theFortuneTellersAnswer()), buttons(t));
	}

	@Test
	void aPromptThatIsNotTheStepsOwnChangesNothing() {
		NightButtons byHand = buttons(Nights.aCharacterRunByHand());
		NightButtons withItsPrompt = buttons(Nights.byHandWithItsPromptOpen());
		assertEquals(read(byHand.step()), read(withItsPrompt.step()));
		assertNull(withItsPrompt.step().prompt());
		assertNull(withItsPrompt.space());
	}

	// ------------------------------------------------------------ by hand, other players' answers, and the Spy's Show

	@Test
	void aCharacterRunByHandHasNoFirstButton() {
		NightButtons night = buttons(Nights.aCharacterRunByHand());
		assertEquals(List.of("[Message…] [Done]", "[Go to them]"), read(night.step()));
		assertNull(night.space());
		// Under something to apply, the Apply is the first.
		night = buttons(Nights.byHandUnderAnApply());
		assertEquals("[Apply]* [Dismiss]", read(night.toApply().getFirst().row()));
		assertEquals(List.of("[Message…] [Done]", "[Go to them]"), read(night.step()));
		assertEquals(apply(night), night.space());
	}

	@Test
	void aLineWithNoPlayerIsOnlyTickedOff() {
		NightButtons night = buttons(Nights.aFabledsLine());
		assertEquals(List.of("[Done]"), read(night.step()));
		assertNull(night.space());
	}

	/** Lil' Monsta is nobody's: the helper stops at its line all the same, and the Minions are the ones who point. */
	@Test
	void atLilMonstasLineTheMinionsPoint() {
		Table t = Nights.lilMonstasLine();
		NightButtons night = buttons(t);
		assertEquals("Lil' Monsta", night.step().on().label());
		assertEquals(List.of("[Start pointing]* [Choose…]", "[Message…] [Done]"), read(night.step()));
		List<Integer> minions = t.state().seats().stream().filter(seat -> seat.character().type() == CharacterType.MINION).map(Snapshot.Seat::id).toList();
		assertEquals(2, minions.size());
		assertEquals(new Press.Message(minions, List.of()), night.step().rows().getLast().onLeft());
		assertEquals(new Press.Babysitter(), night.step().rows().getFirst().onRight());
		assertEquals(send(new Action.StartPointing("lilmonsta", List.of())), night.space());

		t.act(((Press.Send) night.space()).action());
		assertEquals(List.of("[Message…]"), read(buttons(t).step()), "the rest is in the box in the middle meanwhile");
		assertNull(buttons(t).space());
		t.act(new Action.ClosePointing());

		// The Storyteller chooses, or they have pointed: it is done, but for whatever else there is to the step.
		t.act(new Action.AddToken(minions.getFirst(), "Is The Demon", "lilmonsta"));
		night = buttons(t);
		assertEquals("[Apply]* [Dismiss]", read(night.toApply().getFirst().row()), "whoever babysits is shown it");
		t.act(((Press.Send) night.space()).action());
		night = buttons(t);
		assertEquals(List.of("[Done]* [Message…]", "[Start pointing] [Choose…]"), read(night.step()));
		t.act(((Press.Send) night.space()).action());
		assertTrue(t.state().nightSheet().stream().noneMatch(step -> step.current() && step.label().equals("Lil' Monsta")));
	}

	/** With a Magician or a Poppy Grower at work how it is chosen is the Storyteller's: they are named, and nothing is the first button. */
	@Test
	void withAMagicianNothingIsFirstAtLilMonstasLine() {
		Table t = Nights.lilMonstasLine();
		int good = t.state().seats().stream().filter(seat -> seat.character().type() == CharacterType.TOWNSFOLK).map(Snapshot.Seat::id).findFirst().orElseThrow();
		t.act(new Action.Assign(good, "magician"));
		NightButtons night = buttons(t);
		assertEquals(List.of("Magician"), night.step().on().caveats());
		assertEquals(List.of("[Start pointing] [Choose…]", "[Message…] [Done]"), read(night.step()));
		assertEquals(new Press.Nothing(), night.space());
	}

	/** A choice that is a yes or a no (the Organ Grinder's): asked with the question on the card, or clicked as the Storyteller has it from them. */
	@Test
	void aYesOrANoIsAskedAndClicked() {
		Table t = Nights.seated("tb", "washerwoman", "organgrinder", "chef", "monk", "imp");
		t.turnTo(2);
		NightButtons night = buttons(t);
		assertEquals("Drunk until dusk?", night.step().prompt().instruction());
		assertEquals(List.of("[Ask]* [Message…]", "[Yes] [No]", "[Go to them] [Skip]"), read(night.step()));
		Action ask = Action.SendMessage.to(2, Action.Card.of(InfoCard.MAKE_A_CHOICE, Action.CardItem.word("Drunk until dusk?")));
		assertEquals(send(ask), night.space());
		t.act(ask);
		night = buttons(t);
		assertEquals(List.of("[Ask again] [Message…]", "[Yes] [No]", "[Go to them] [Skip]"), read(night.step()));
		assertTrue(night.step().awaited());
		assertNull(night.space());
		// Clicking players does nothing: there is nobody to pick.
		assertEquals(new Gestures.Does.PickUp(3),
			Gestures.seatClick(t.state(), Snapshot.Role.STORYTELLER, Nights.seat(t.state(), 3), new Gestures.Held(null, null, List.of()), false, false, false).does());

		t.answer(2, Action.CardItem.word("Yes"));
		NightButtons.ToApply drunk = buttons(t).toApply().getFirst();
		assertEquals("Place \"Drunk\" on TheOneAndOnly (until dusk)", drunk.suggestion().text());
		assertTrue(t.state().nightSheet().stream().filter(step -> step.seat() == 2).allMatch(Snapshot.SheetStep::done));
		t.act(((Press.Send) drunk.row().onLeft()).action());
		assertEquals(List.of("Drunk"), Nights.seat(t.state(), 2).tokens().stream().map(Snapshot.Token::label).toList());

		// It is a new night, and a new question; a no changes nothing.
		t.act(new Action.Next());
		t.act(new Action.Next());
		assertEquals("It's dusk: remove the tokens that last until dusk: \"Drunk\" on TheOneAndOnly", buttons(t).toApply().getFirst().suggestion().text());
		t.act(((Press.Send) buttons(t).toApply().getFirst().row().onLeft()).action());
		assertEquals(List.of(), Nights.seat(t.state(), 2).tokens());
		t.turnTo(2);
		t.act(ask);
		t.answer(2, Action.CardItem.word("Yes"), Action.CardItem.word("No"));
		assertEquals(List.of("[Ask]* [Message…]", "[Yes] [No]", "[Go to them] [Skip]"), read(buttons(t).step()), "both is neither: they are asked once more");
		t.act(((Press.Send) buttons(t).step().rows().get(1).onRight()).action());
		assertEquals(List.of(), t.state().suggestions());
		assertTrue(t.state().nightSheet().stream().filter(step -> step.seat() == 2).allMatch(Snapshot.SheetStep::done));
	}

	/** An explosion: who lives is picked first, by day. */
	@Test
	void whoLivesThroughAnExplosionIsInTheWords() {
		Table t = Nights.seated("tb", "washerwoman", "sailor", "chef", "boomdandy", "imp", "empath");
		t.act(new Action.Next());
		t.act(new Action.Execute(4, false, null));
		Snapshot.Suggestion waits = t.state().suggestions().getFirst();
		assertEquals("Explode", waits.toCome().button());
		assertEquals(List.of(5), waits.toCome().picks().picked(), "the Demon, to begin with");
		NightButtons.ToApply explosion = NightButtons.of(t.state(), waits.toCome().picks().picked(), null).toApply().getFirst();
		assertEquals(new NightButtons.Survivors("Click who lives: 2 more", "Live: Dinnerbone", "Die: Notch, TheOneAndOnly, Papa, ABCDEFGHIJKLMNOP",
			List.of("TheOneAndOnly: Sailor"), false), explosion.survivors());
		assertEquals("[Explode] [Dismiss]", read(explosion.row()));
		explosion = NightButtons.of(t.state(), List.of(5, 1, 2), null).toApply().getFirst();
		assertEquals(new NightButtons.Survivors("", "Live: Notch, TheOneAndOnly, Dinnerbone", "Die: Papa, ABCDEFGHIJKLMNOP", List.of(), true), explosion.survivors());
		assertEquals(send(new Action.ApplySuggestion(waits.id(), List.of(5, 1, 2))), explosion.row().onLeft());
		assertEquals("4 live, not 3", NightButtons.of(t.state(), List.of(5, 1, 2, 3), null).toApply().getFirst().survivors().ask());

		t.act(((Press.Send) explosion.row().onLeft()).action());
		NightButtons.ToApply next = NightButtons.of(t.state(), List.of(), null).toApply().getFirst();
		assertEquals("[Start pointing] [Dismiss]", read(next.row()));
		assertNull(next.survivors());
	}

	/** The Boomdandy in seat 4 has been executed; the Imp is in seat 5, and a Traveller, Alex, in seat 7. */
	private static Table anExplosionWithATraveller() {
		Table t = Nights.seated("tb", "washerwoman", "empath", "chef", "boomdandy", "imp", "monk");
		t.act(new Action.Next());
		t.controller().addTraveller(t.host(), UUID.randomUUID(), "Alex", "scapegoat", "good");
		t.act(new Action.Execute(4, false, null));
		return t;
	}

	/** The explosion in the panel, with these picked to live. */
	private static NightButtons.ToApply explosion(Table t, Integer... picked) {
		return NightButtons.of(t.state(), List.of(picked), null).toApply().getFirst();
	}

	/** They may live through it like anyone, on top of the three. */
	@Test
	void aTravellerPickedToLiveIsNoneOfTheThree() {
		Table t = anExplosionWithATraveller();
		assertEquals(new NightButtons.Survivors("Click who lives: 1 more", "Live: Notch, Dinnerbone, Alex",
			"Die: TheOneAndOnly, Papa, ABCDEFGHIJKLMNOP", List.of(), false), explosion(t, 5, 1, 7).survivors());
		assertEquals(new NightButtons.Survivors("", "Live: Notch, TheOneAndOnly, Dinnerbone, Alex", "Die: Papa, ABCDEFGHIJKLMNOP", List.of(), true),
			explosion(t, 5, 1, 7, 2).survivors());
		assertEquals("", explosion(t, 5, 1, 2).survivors().ask(), "nor are they missed");
		assertEquals("4 live, not 3", explosion(t, 5, 1, 2, 3, 7).survivors().ask());
		t.act(((Press.Send) explosion(t, 5, 1, 7, 2).row().onLeft()).action());
		assertNull(t.state().warning(), "there is nothing unusual in it");
		assertEquals(List.of(1, 2, 5, 7), alive(t));
	}

	/** Whoever has gone since they were picked is in none of the words, and the rest of them live all the same. */
	@Test
	void whoeverHasGoneSinceTheyWerePickedIsNotMissed() {
		Table t = anExplosionWithATraveller();
		t.act(new Action.TravellerLeaves(7));
		NightButtons.ToApply explosion = explosion(t, 5, 7, 1, 2);
		assertEquals(new NightButtons.Survivors("", "Live: Notch, TheOneAndOnly, Dinnerbone", "Die: Papa, ABCDEFGHIJKLMNOP", List.of(), true), explosion.survivors());
		// Of one who has died there is one more to pick.
		t.act(new Action.Kill(2, true));
		assertEquals(new NightButtons.Survivors("Click who lives: 1 more", "Live: Notch, Dinnerbone", "Die: Papa, ABCDEFGHIJKLMNOP",
			List.of(), false), explosion(t, 5, 7, 1, 2).survivors());
		t.act(((Press.Send) explosion(t, 5, 7, 1, 2, 3).row().onLeft()).action());
		assertNull(t.state().warning());
		assertEquals(List.of(1, 3, 5), alive(t));
	}

	private static List<Integer> alive(Table t) {
		return t.state().seats().stream().filter(Snapshot.Seat::alive).map(Snapshot.Seat::id).toList();
	}

	/** Once the Grimoire is shown there is no taking it back: with something in gold over it, showing it takes a click. */
	@Test
	void theGrimoireWithSomethingInGoldOverItTakesAClick() {
		Table t = Nights.theSpysGrimoire();
		assertEquals("[Show]* [Other…]", read(buttons(t).step().rows().getFirst()));
		t.act(new Action.AddToken(2, "Poisoned", "poisoner"));
		NightButtons night = buttons(t);
		assertEquals(List.of("Poisoned (Poisoner)"), night.step().answer().caveats(), "though it was worked out before");
		assertEquals(List.of("[Show] [Other…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(new Press.Nothing(), night.space());

		t = Nights.seated("tb", "washerwoman", "spy", "magician", "imp", "empath", "poppygrower", "soldier");
		t.turnTo(2);
		assertEquals(List.of("Magician", "Poppy Grower"), buttons(t).step().answer().caveats());
		assertEquals(List.of("Magician", "Poppy Grower"), t.state().seats().get(1).caveats());
		assertEquals(new Press.Nothing(), buttons(t).space());
		t.act(new Action.AddToken(3, "Drunk", "philosopher"));
		assertEquals(List.of("Poppy Grower"), buttons(t).step().answer().caveats(), "the one whose ability works");
		// By their official jinx a Magician has no ability while a Vizier is in play.
		t = Nights.seated("tb", "washerwoman", "spy", "magician", "imp", "vizier");
		t.turnTo(2);
		assertEquals(List.of(), buttons(t).step().answer().caveats());
		assertEquals(send(new Action.SendInfo(2)), buttons(t).space());
	}

	/** Nobody runs the Widow but the Storyteller: the Grimoire is shown from the step, and that ticks nothing off. */
	@Test
	void theWidowsStepShowsTheGrimoire() {
		Table t = Nights.seated("tb", "washerwoman", "widow", "chef", "imp", "empath");
		t.turnTo(2);
		NightButtons night = buttons(t);
		assertEquals(List.of("[Show] [Other…]", "[Message…] [Done]", "[Go to them]"), read(night.step()));
		assertNull(night.space());
		assertEquals(new Press.Copy(2), night.step().rows().getFirst().onRight());
		t.act(((Press.Send) night.step().rows().getFirst().onLeft()).action());
		assertTrue(NightButtons.shownTonight(t.state(), 2));
		assertEquals(List.of("[Message…] [Done]", "[Go to them]"), read(buttons(t).step()), "once a night");
		assertFalse(buttons(t).step().on().done());
	}

	@Test
	void anotherPlayersAnswerIsAnOrdinaryPairWhileTheHelperIsOnAStepOrSomethingIsToApply() {
		NightButtons night = buttons(Nights.anotherSeatsAnswerWaits());
		assertEquals(List.of("[Ask]* [Message…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(List.of("[Send] [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(ask(6, "make_a_choice"), night.space(), "the space bar is the step's");
		night = buttons(Nights.minionInfoOverAnAnswer());
		assertEquals(List.of("[Give]* [Other…]", "[Skip]"), read(night.step()));
		assertEquals(List.of("[Send] [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(send(new Action.MinionInfo()), night.space());
		// Under something to apply, the Apply is the first.
		night = buttons(Nights.minionInfoBetweenAnApplyAndAnAnswer());
		assertEquals(List.of("[Give] [Other…]", "[Skip]"), read(night.step()));
		assertEquals(List.of("[Send] [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(apply(night), night.space());
		// And so on no step.
		night = buttons(Nights.anApplyAndAnAnswerAtDawn());
		assertNull(night.step());
		assertEquals("[Apply]* [Dismiss]", read(night.toApply().getFirst().row()));
		assertEquals(List.of("[Send] [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(apply(night), night.space());
	}

	@Test
	void withNoStepLeftTheFirstAnswerThatWaitsInSeatOrderIsTheFirstButton() {
		NightButtons night = buttons(Nights.allDoneWithAnAnswerWaiting());
		assertNull(night.step());
		assertEquals(List.of("[Send]* [Other…]"), night.waiting().stream().map(waiting -> read(waiting.row())).toList());
		assertEquals(send(new Action.SendInfo(1)), night.space());
		// Three wait at dawn: the Washerwoman's (seat 1) is the first, the Empath's (seat 5) an ordinary pair.
		night = buttons(Nights.threeAnswersWaitAtDawn());
		assertNull(night.step());
		assertEquals(List.of(), night.toApply());
		Map<Integer, String> waiting = night.waiting().stream()
			.collect(Collectors.toMap(answer -> answer.answer().seat(), answer -> read(answer.row())));
		assertEquals("[Send]* [Other…]", waiting.get(1));
		assertEquals("[Send] [Other…]", waiting.get(5));
		assertEquals(send(new Action.SendInfo(1)), night.space());
		// Seat order is the circle's: the Empath's seat, moved to its first place, comes before the Washerwoman's.
		Table t = Nights.twoAnswersWaitInAMovedCircle();
		assertEquals(List.of(2, 1, 3, 4, 5), t.state().seats().stream().map(Snapshot.Seat::id).toList());
		night = buttons(t);
		assertNull(night.step());
		waiting = night.waiting().stream()
			.collect(Collectors.toMap(answer -> answer.answer().seat(), answer -> read(answer.row())));
		assertEquals(Map.of(1, "[Send] [Other…]", 2, "[Send]* [Other…]"), waiting);
		assertEquals(send(new Action.SendInfo(2)), night.space());
		// Sent, it leaves the helper on no step, and the next in seat order is the first.
		t.act(new Action.SendInfo(2));
		night = buttons(t);
		assertNull(night.step());
		assertEquals(List.of("[Send]* [Other…]"), night.waiting().stream().map(answer -> read(answer.row())).toList());
		assertEquals(send(new Action.SendInfo(1)), night.space());
	}

	@Test
	void theSpysShowIsAnOrdinaryPairUnderAnApply() {
		NightButtons night = buttons(Nights.theSpysGrimoireUnderAnApply());
		assertEquals("[Apply]* [Dismiss]", read(night.toApply().getFirst().row()));
		assertEquals(List.of("[Show] [Other…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(apply(night), night.space(), "the space bar applies");
	}

	@Test
	void theSpysShowIsAnOrdinaryPairWhileTheHelperIsOnAnotherPlayer() {
		NightButtons night = buttons(Nights.threeAnswersWait());
		assertEquals(List.of("[Send]* [Other…]", "[Go to them] [Skip]"), read(night.step()));
		assertEquals(send(new Action.SendInfo(5)), night.space());
		// Which of the two waiting answers comes first is not the helper's to say.
		Map<Integer, String> waiting = night.waiting().stream()
			.collect(Collectors.toMap(answer -> answer.answer().seat(), answer -> read(answer.row())));
		assertEquals(Map.of(1, "[Send] [Other…]", 2, "[Show] [Other…]"), waiting);
	}

	@Test
	void theSpysShowIsTheFirstButtonWhereTheSpaceBarSendsIt() {
		// On no step, once the Washerwoman's answer is sent, the Spy's Grimoire is the first that waits in seat order.
		Table t = Nights.threeAnswersWaitAtDawn();
		t.act(new Action.SendInfo(1));
		NightButtons night = buttons(t);
		assertNull(night.step());
		Map<Integer, String> waiting = night.waiting().stream()
			.collect(Collectors.toMap(answer -> answer.answer().seat(), answer -> read(answer.row())));
		assertEquals(Map.of(2, "[Show]* [Other…]", 5, "[Send] [Other…]"), waiting);
		assertEquals(send(new Action.SendInfo(2)), night.space());
	}
}
