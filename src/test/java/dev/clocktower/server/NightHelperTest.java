package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The night helper in the grimoire: the true answer and what may change it, and who won't wake. */
class NightHelperTest {
	private FakeMessenger chat;
	private Controller controller;
	private Commands commands;
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		begin("tb", CHARACTERS);
	}

	/** A new game on that script, started (the first night), with these characters in seats 1, 2, ... (Player1, Player2, ...). */
	private void begin(String script, String... characters) {
		chat = new FakeMessenger();
		commands = new Commands();
		players.clear();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		controller.newGame(host, script);
		for (int i = 1; i <= characters.length; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), characters[i - 1]);
		}
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return id.equals(host.id()) ? Optional.of(new Location("minecraft:overworld", 40, 70, 40)) : Optional.empty();
			}
		}, null);
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private Snapshot state() {
		return chat.lastState(host.id());
	}

	@Test
	void theTrueAnswerIsWhatToSayUnlessSomethingMayChangeIt() {
		controller.handleAction(host, new Action.WorkOut(1, List.of(), List.of()));
		var info = state().pendingInfo().get(0);
		assertEquals(0, info.caveats().size(), "nothing bends it: the grimoire says \"You should say\"");

		controller.handleAction(host, new Action.SendInfo(1));
		controller.addToken(host, chat.seat("Player1"), "Poisoned", "poisoner");
		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, new Action.WorkOut(1, List.of(), List.of()));
		var caveats = state().pendingInfo().get(0).caveats();
		assertEquals(1, caveats.size());
		assertEquals("Poisoned (Poisoner)", caveats.get(0), "a few words, not a rule");

		controller.handleAction(host, new Action.OpenPrompt(1));
		var again = state().pendingInfo().get(0);
		assertEquals(1, again.seat(), "turning to them again, their answer is there at once");
		assertTrue(again.caveats().toString().contains("Poisoned"));
	}

	@Test
	void aTokenPlacedByHandDoesWhatItsWordsSay() {
		controller.handleAction(host, new Action.AddToken(1, " poisoned ", " "));
		controller.handleAction(host, new Action.AddToken(3, "claims the Chef", "chef"));
		assertEquals("poisoned", seat(1).tokens().getFirst().label(), "its words, without the spaces round them");
		controller.handleAction(host, new Action.WorkOut(1, List.of(), List.of()));
		assertEquals(List.of("Poisoned"), pending(1).caveats());
		controller.handleAction(host, new Action.WorkOut(3, List.of(), List.of()));
		assertEquals(List.of(), pending(3).caveats(), "a note does nothing");
		int poison = seat(1).tokens().getFirst().id();
		controller.handleAction(host, new Action.SetTokenPublic(poison, true));
		controller.handleAction(host, new Action.MoveToken(poison, 5));
		controller.handleAction(host, new Action.WorkOut(5, List.of(), List.of()));
		assertEquals(List.of("Poisoned"), pending(5).caveats(), "shown to everyone and dragged to another player, it still does it");

		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, new Action.AddToken(5, "Safe", "monk"));
		controller.handleAction(host, new Action.WorkOut(4, List.of(5), List.of()));
		assertEquals(List.of("Kill Player5 (they are protected!)"), toApply());
	}

	/** The Angel looks after a new player by what happens to whoever kills them: the Demon still can. */
	@Test
	void theAngelsProtectedStopsNoDeath() {
		controller.handleAction(host, new Action.AddFabled("angel"));
		controller.handleAction(host, new Action.AddToken(5, "Protected", "angel"));
		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, new Action.WorkOut(4, List.of(5), List.of()));
		assertEquals(List.of("Kill Player5"), toApply());
	}

	private String current() {
		for (var e : state().nightSheet()) {
			if (e.current()) {
				return e.key();
			}
		}
		return null;
	}

	private Snapshot.PendingInfo pending(int seat) {
		for (var e : state().pendingInfo()) {
			if (e.seat() == seat) {
				return e;
			}
		}
		return null;
	}

	/** Tonight: the Poisoner (Player2), the Washerwoman (Player3), the Investigator (Player5), the Empath (Player1). */
	@Test
	void theHelperGoesThroughTheNightAStepAtATimeAndTellsNobodyAnythingByItself() {
		assertEquals("character:2:poisoner", current(), "the Poisoner is first tonight");
		assertEquals(2, state().prompt().seat(), "their prompt is open: they choose a player");
		assertEquals("", state().prompt().instruction(), "and it doesn't explain the Poisoner");
		assertEquals(0, state().pendingInfo().size());

		// The Poisoner's choice is worked out: their step is done and the helper is on the Washerwoman. Her answer
		// waits for the poison to be applied or dismissed first (it could change what she is told).
		controller.handleAction(host, new Action.WorkOut(2, List.of(3), List.of()));
		assertEquals("character:3:washerwoman", current());
		assertNull(pending(3), "not while a suggestion waits");
		int poison = state().suggestions().get(0).id();
		controller.handleAction(host, new Action.ApplySuggestion(poison));
		var answer = pending(3);
		assertNotNull(answer, "her answer is there, worked out ahead");
		assertEquals(3, answer.parts().size(), "two players and a character, as they go on her card");
		assertEquals(List.of("Poisoned (Poisoner)"), answer.caveats());
		assertNull(state().prompt(), "nothing to work out by hand");
		assertTrue(chat.texts(players.get(2).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.startsWith("You learn")),
			"nothing is told until the Storyteller sends it");
		String before = answer.brief();
		controller.handleAction(host, new Action.GoToNightStep("character:3:washerwoman"));
		assertEquals(before, pending(3).brief(), "and it stays as it is while it waits");

		// Sent: a night card on her screen, her step done, the helper on the Investigator.
		controller.handleAction(host, new Action.SendInfo(3));
		assertEquals("You learn: " + before, chat.texts(players.get(2).id(), Line.Kind.PRIVATE).getLast());
		assertTrue(chat.opened.contains(players.get(2).id() + " cards -1"), chat.opened.toString());
		assertEquals("character:5:investigator", current());
		for (var e : state().seats()) {
			if (e.id() == 3) {
				assertFalse(e.awake(), "her step is done: nobody has to put her to sleep by hand");
			}
		}

		// The Storyteller can turn to any step: the Empath's answer is 1 (the Poisoner sits beside them).
		controller.handleAction(host, new Action.GoToNightStep("character:1:empath"));
		assertEquals("character:1:empath", current());
		assertEquals("1", pending(1).brief());
		// Done without telling them: the answer is dropped, and the helper is back on the first step still to do.
		controller.handleAction(host, new Action.MarkNightStep("character:1:empath", true));
		assertNull(pending(1));
		assertEquals("character:5:investigator", current());
		assertTrue(chat.texts(players.get(0).id(), Line.Kind.PRIVATE).stream().noneMatch(t -> t.startsWith("You learn")));
		controller.handleAction(host, new Action.SendInfo(5));
		assertNull(current(), "the night's steps are done: dawn is the Storyteller's to call");
	}

	/** A player's answer on their night card is the choice their ability asked for. */
	@Test
	void aPlayersAnswerIsWorkedOutButItsEffectIsStillTheStorytellersToApply() {
		controller.handleAction(host, Action.SendMessage.to(2, new Action.Card("make_a_choice", List.of())));
		assertEquals("character:2:poisoner", current(), "asking them isn't their step done");
		controller.handleAction(players.get(1), new Action.Answer(List.of(Action.CardItem.player(1))));
		assertEquals("Place \"Poisoned\" on Player1 (until dusk)",
			state().suggestions().get(0).text());
		assertEquals("character:3:washerwoman", current(), "the helper moves on");
		Snapshot.Seat empath = null;
		for (var e : state().seats()) {
			if (e.id() == 1) {
				empath = e;
			}
		}
		assertEquals(0, empath.tokens().size(), "nobody is poisoned until the Storyteller applies it");

		// An answer that isn't what was asked for (no player, or too many) is left to the Storyteller.
		controller.handleAction(host, new Action.GoToNightStep("character:2:poisoner"));
		int suggestions = state().suggestions().size();
		controller.handleAction(players.get(1), new Action.Answer(List.of(Action.CardItem.word("Got it"))));
		assertEquals(suggestions, state().suggestions().size());
		assertEquals("character:2:poisoner", current());
	}

	/** Showing them something else than the answer that was waiting is the Storyteller's choice, and closes their step. */
	@Test
	void aCardOfTheStorytellersOwnReplacesTheAnswerThatWasWaiting() {
		controller.handleAction(host, new Action.GoToNightStep("character:1:empath"));
		assertEquals("1", pending(1).brief());
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("you_learn", List.of(Action.CardItem.word("2")))));
		assertNull(pending(1));
		assertEquals("You learn: 2", chat.texts(players.get(0).id(), Line.Kind.PRIVATE).getLast());
		for (var e : state().nightSheet()) {
			if (e.key().equals("character:1:empath")) {
				assertTrue(e.done());
			}
		}
	}

	/** A card that asks is a question, not an answer: the answer that was waiting stays. */
	@Test
	void aCardThatAsksLeavesTheAnswerWaiting() {
		controller.handleAction(host, new Action.GoToNightStep("character:1:empath"));
		controller.handleAction(host, Action.SendMessage.to(1, Action.Card.of(InfoCard.MAKE_A_CHOICE)));
		assertEquals("1", pending(1).brief(), "their answer still waits");
		assertFalse(step("character:1:empath").done());
	}

	/**
	 * A player whose character the Storyteller changed quietly is woken as the character they believe they are, and only
	 * as that: who they really are is the Storyteller's to remember. Each [Done] in chat ticks off its own step.
	 */
	@Test
	void aPlayerChangedQuietlyWakesAsWhoTheyBelieveTheyAre() {
		controller.next(host);
		controller.next(host); // night 2: the Poisoner, the Imp, the Empath
		controller.assign(host, chat.seat("Player2"), "imp");
		List<String> steps = List.of("character:2:poisoner", "character:4:imp", "character:1:empath");
		assertEquals(steps, state().nightSheet().stream().filter(step -> step.seat() >= 0).map(Snapshot.SheetStep::key).toList());
		controller.handleAction(host, new Action.GoToNightStep("character:2:poisoner"));
		assertEquals(2, state().prompt().seat(), "their choice as the Poisoner is open");
		assertEquals(List.of(), state().prompt().warnings(), "and nothing says who they really are");
		int before = chat.lines(host.id()).size();
		controller.nightOrderToChat(host);
		assertEquals(steps.stream().map(key -> Controller.CMD + " st done " + key).toList(),
			chat.lines(host.id()).subList(before, chat.lines(host.id()).size()).stream().flatMap(line -> line.buttons().stream())
				.filter(button -> button.label().equals("[Done]")).map(Line.Button::command).toList());
	}

	/**
	 * Told on their own step that they are a new character, a player's step as the one they believed they were leaves
	 * the night: the helper goes on in the night's order, and comes to their new character's step in its place.
	 */
	@Test
	void aPlayerToldANewCharacterActsInThatCharactersPlace() {
		begin("tb", "empath", "poisoner", "monk", "imp", "investigator");
		controller.next(host);
		controller.next(host); // night 2: the Poisoner, the Monk, the Imp, the Empath
		controller.assign(host, chat.seat("Player2"), "imp");
		assertEquals("character:2:poisoner", current());
		controller.handleAction(host, Action.SendMessage.to(2, new Action.Card("you_are", List.of(Action.CardItem.character("imp")))));
		assertEquals("character:3:monk", current(), "the Monk protects before the Demon kills");
		controller.handleAction(host, new Action.MarkNightStep("character:3:monk", true));
		assertEquals("character:2:imp", current());
		assertEquals(2, state().prompt().seat(), "their choice as the Imp is open");
	}

	@Test
	void toldWhoTheyAreAtNightTheCardOpensOnTheirScreen() {
		chat.opened.clear();
		controller.handleAction(host, new Action.TellWhoTheyAre(1));
		assertEquals(List.of(players.getFirst().id() + " cards -1"), chat.opened);
		assertFalse(seat(1).awake(), "nobody has to put them to sleep by hand");

		controller.next(host);
		chat.opened.clear();
		chat.cards.clear();
		controller.handleAction(host, new Action.TellWhoTheyAre(1));
		assertEquals(List.of(), chat.opened, "by day it is a notice only");
		assertEquals(List.of(players.getFirst().id() + ": You are: Good, Empath"), chat.cards);
	}

	/** Each Fabled who wakes tonight has a step of their own, ticked off by itself. */
	@Test
	void eachFabledHasAStepOfTheirOwn() {
		controller.addFabled(host, "angel");
		controller.addFabled(host, "buddhist");
		controller.handleAction(host, new Action.MarkNightStep("character:-1:angel", true));
		assertTrue(step("character:-1:angel").done());
		assertFalse(step("character:-1:buddhist").done());
	}

	@Test
	void theNightSheetGreysOutWhoWontWake() {
		controller.next(host);
		controller.kill(host, chat.seat("Player1"));
		controller.next(host); // night 2
		for (var step : state().nightSheet()) {
			if (step.seat() == 1) {
				assertFalse(step.wakes(), "dead");
				assertEquals("dead", step.why());
			}
			if (step.seat() == 4) {
				assertTrue(step.wakes(), "the Demon wakes");
			}
		}
	}

	private Snapshot.Seat seat(int id) {
		for (var e : state().seats()) {
			if (e.id() == id) {
				return e;
			}
		}
		throw new AssertionError("no seat " + id);
	}

	private Snapshot.SheetStep step(String key) {
		for (var e : state().nightSheet()) {
			if (e.key().equals(key)) {
				return e;
			}
		}
		throw new AssertionError("no step " + key);
	}

	private List<String> toApply() {
		List<String> out = new ArrayList<>();
		state().suggestions().forEach(e -> out.add(e.text()));
		return out;
	}

	private void apply(String text) {
		for (var e : state().suggestions()) {
			if (e.text().equals(text)) {
				controller.handleAction(host, new Action.ApplySuggestion(e.id()));
				return;
			}
		}
		throw new AssertionError("nothing to apply called \"" + text + "\": " + toApply());
	}

	// ------------------------------------------------------------ Trouble Brewing

	@Test
	void theSpyIsShownTheGrimoireItselfWithOneButton() {
		begin("tb", "washerwoman", "spy", "chef", "imp", "empath");
		controller.handleAction(host, new Action.GoToNightStep("character:2:spy"));
		var answer = pending(2);
		assertNotNull(answer, "there already, like any answer that needs no choice");
		assertEquals("The Grimoire", answer.brief());
		assertEquals(PieceKind.GRIMOIRE, answer.parts().get(0).kind());
		assertNull(state().prompt(), "nothing to do by hand");
		assertEquals(List.of(), chat.lastState(players.get(1).id()).nightMessages(), "not until the Storyteller shows it");

		controller.handleAction(host, new Action.SendInfo(2));
		assertTrue(chat.opened.contains(players.get(1).id() + " cards -1"), "it opens on their screen: " + chat.opened);
		var message = chat.lastState(players.get(1).id()).nightMessages().getLast();
		assertEquals("imp", message.grimoire().seats().get(3).character().id(), "the Storyteller's grimoire, characters and all");
		assertEquals("The Grimoire", message.words(), "and not a card of words");
		assertEquals("The Grimoire", chat.texts(players.get(1).id(), Line.Kind.PRIVATE).getLast());
		assertEquals(List.of(message), seat(2).exchange(), "the Storyteller sees what they were sent");
		assertTrue(step("character:2:spy").done(), "their step is done");
		assertEquals(List.of(), chat.lastState(players.get(0).id()).nightMessages(), "nobody else sees it");
	}

	@Test
	void theButlersStepIsAChoiceAndAToken() {
		begin("tb", "butler", "poisoner", "washerwoman", "imp", "empath");
		controller.handleAction(host, new Action.GoToNightStep("character:1:butler"));
		var prompt = state().prompt();
		assertEquals(1, prompt.seat(), "not \"by hand\": they choose a player");
		assertEquals(1, prompt.max());
		assertEquals("", prompt.instruction(), "and it doesn't explain the Butler");
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
		controller.handleAction(players.get(0), new Action.Answer(List.of(Action.CardItem.player(3))));
		assertEquals(List.of("Place \"Master\" on Player3 (until dusk)"), toApply());
		assertTrue(step("character:1:butler").done());
		assertEquals(0, seat(3).tokens().size(), "nothing is placed until the Storyteller applies it");
		apply("Place \"Master\" on Player3 (until dusk)");
		assertEquals("Master", seat(3).tokens().get(0).label());
	}

	@Test
	void theVirginsExecutionIsTheStorytellersToApplyAndIsShownLikeAnyOther() {
		begin("tb", "virgin", "poisoner", "washerwoman", "imp", "empath");
		controller.next(host); // day 1
		commands.clear();
		controller.handleAction(host, new Action.Nominate(3, 1));
		assertEquals(List.of("Execute Player3 (Townsfolk nominated the Virgin)"), toApply());
		assertTrue(seat(3).alive(), "nobody is executed until the Storyteller applies it");
		apply("Execute Player3 (Townsfolk nominated the Virgin)");
		assertFalse(seat(3).alive());
		assertNull(state().vote(), "the vote on the Virgin is over, uncounted");
		controller.tick();
		assertFalse(commands.summons("ct_exec").isEmpty(), "the execution is shown");
		// The chat says it once the show has reached its end.
		assertFalse(chat.received(players.get(0).id(), "Player3 is executed."), "not while everyone is watching it");
		for (int i = 0; i < 200; i++) {
			controller.tick();
		}
		assertTrue(chat.received(players.get(0).id(), "Player3 is executed."));
	}

	@Test
	void anExecutionAnAbilityCalledForIsShownAsADeath() {
		begin("tb", "virgin", "poisoner", "washerwoman", "imp", "empath");
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Nominate(3, 1));
		commands.clear();
		apply("Execute Player3 (Townsfolk nominated the Virgin)");
		for (int i = 0; i < 200; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().anyMatch(c -> c.contains("CustomName:\"Executioner.axe.dies\"")), "the axe falls");
		assertTrue(commands.stream().noneMatch(c -> c.contains("CustomName:\"Executioner.axe.survives\"")));
	}

	@Test
	void anExecutionAnAbilityCalledForOnSomeoneWhoHasDiedSinceIsShownWithoutADeath() {
		begin("tb", "virgin", "poisoner", "washerwoman", "imp", "empath");
		controller.handleAction(host, new Action.UpdateSettings(new SettingsChange(new SettingsChange.Execution(null, "axe"))));
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Nominate(3, 1));
		controller.kill(host, chat.seat("Player3"));
		commands.clear();
		apply("Execute Player3 (Townsfolk nominated the Virgin)");
		for (int i = 0; i < 200; i++) {
			controller.tick();
		}
		assertTrue(commands.stream().anyMatch(c -> c.contains("CustomName:\"Executioner.axe.survives\"")), "the axe is stopped short");
		assertTrue(commands.stream().noneMatch(c -> c.contains("CustomName:\"Executioner.axe.dies\"")));
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).contains("Player3 was already dead."));
		assertTrue(chat.received(players.get(0).id(), "Player3 is executed."));
		assertFalse(chat.received(players.get(0).id(), "Player3 dies."), "nobody dies twice");
	}

	@Test
	void theMayorsWinWaitsToBeAppliedAsNightFalls() {
		begin("tb", "mayor", "poisoner", "washerwoman", "imp", "empath");
		controller.next(host); // day 1
		controller.kill(host, chat.seat("Player3"));
		controller.kill(host, chat.seat("Player5"));
		controller.next(host); // dusk: nobody was executed, three alive
		assertEquals("good wins: No execution with 3 players alive (Mayor).", toApply().getFirst());
		assertEquals(Phase.NIGHT, state().phase(), "the game goes on until the Storyteller says otherwise");
		apply("good wins: No execution with 3 players alive (Mayor).");
		assertEquals(Team.GOOD, state().result().team());
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).stream().anyMatch(t -> t.startsWith("Reveal the game result")),
			"the game ends as with any other win: the reveal is the Storyteller's");
	}

	/** The Fortune Teller is Player1; their answer waits: "No", for Player3 and Player5 (the Imp is Player4). */
	private void aFortuneTellersAnswerWaits() {
		begin("tb", "fortuneteller", "poisoner", "washerwoman", "imp", "empath");
		controller.handleAction(host, new Action.GoToNightStep("character:1:fortuneteller"));
		controller.handleAction(host, new Action.WorkOut(1, List.of(3, 5), List.of()));
		assertEquals("No", pending(1).brief());
	}

	@Test
	void aWrongClickIsPutRightByOpeningTheAbilityAgainBeforeTheAnswerIsSent() {
		aFortuneTellersAnswerWaits();
		controller.handleAction(host, new Action.OpenPrompt(1));
		assertEquals(1, state().prompt().seat(), "their choice is there again");
		assertTrue(state().prompt().needsChoice());
		assertEquals(List.of(), state().prompt().warnings(), "they haven't been told anything yet");
		assertNull(pending(1), "the old answer isn't shown beside it");
		controller.handleAction(host, new Action.SendInfo(1));
		assertEquals("There is no suggested information waiting for Player1.", chat.texts(host.id(), Line.Kind.ERROR).getLast(),
			"nor can it be sent");

		controller.handleAction(host, new Action.WorkOut(1, List.of(3, 4), List.of()));
		assertNull(state().warning(), "nothing to do anyway: it is the same choice, made again");
		assertEquals("Yes", pending(1).brief(), "the new answer, in place of the old");
		assertNull(state().prompt());
		assertEquals("character:1:fortuneteller", current());
		assertFalse(step("character:1:fortuneteller").done(), "their step is done once it is sent");
		controller.handleAction(host, new Action.SendInfo(1));
		assertEquals(List.of("You learn: Yes"), chat.texts(players.getFirst().id(), Line.Kind.PRIVATE).stream()
			.filter(text -> text.startsWith("You learn")).toList());
		assertTrue(step("character:1:fortuneteller").done());
	}

	@Test
	void aChoiceOpenedAgainAndLeftGivesItsAnswerBack() {
		aFortuneTellersAnswerWaits();
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, new Action.ClosePrompt());
		assertEquals("No", pending(1).brief(), "closed");
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, new Action.GoToNightStep("character:1:fortuneteller"));
		assertEquals("No", pending(1).brief(), "their line in the list clicked");
		assertNull(state().prompt());
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, new Action.GoToNightStep("character:2:poisoner"));
		assertEquals("No", pending(1).brief(), "another step turned to");
		assertFalse(step("character:1:fortuneteller").done());
	}

	@Test
	void aPlayerAskedAgainAnswersInPlaceOfTheirFirstChoice() {
		aFortuneTellersAnswerWaits();
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
		assertEquals(1, state().prompt().seat(), "asking them isn't an answer");
		controller.handleAction(players.getFirst(), new Action.Answer(List.of(Action.CardItem.player(4), Action.CardItem.player(5))));
		assertEquals("Yes", pending(1).brief());
		assertFalse(step("character:1:fortuneteller").done());
	}

	@Test
	void aPlayerAskedAgainInTheStorytellersOwnWordsHasNotBeenToldAnything() {
		aFortuneTellersAnswerWaits();
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("", List.of(Action.CardItem.word("Which two?")))));
		assertFalse(step("character:1:fortuneteller").done(), "as when they were asked the first time");
		assertEquals(1, state().prompt().seat());
		controller.handleAction(players.getFirst(), new Action.Answer(List.of(Action.CardItem.player(4), Action.CardItem.player(5))));
		assertEquals("Yes", pending(1).brief());
	}

	@Test
	void anUnusualChoiceMadeAgainIsStillAWarningAndTheOldAnswerStaysUntilItIsConfirmed() {
		aFortuneTellersAnswerWaits();
		controller.kill(host, chat.seat("Player1"));
		controller.handleAction(host, new Action.OpenPrompt(1));
		assertEquals(List.of("Player1 is dead."), state().prompt().warnings());
		controller.handleAction(host, new Action.WorkOut(1, List.of(3, 4), List.of()));
		assertEquals(List.of("Player1 is dead."), state().warning().lines());
		controller.handleAction(host, new Action.DismissWarning());
		controller.handleAction(host, new Action.ClosePrompt());
		assertEquals("No", pending(1).brief(), "nothing was worked out, and nothing is lost");

		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, new Action.WorkOut(1, List.of(3, 4), List.of()));
		controller.handleAction(host, new Action.Confirm(state().warning().id()));
		assertEquals("Yes", pending(1).brief());
	}

	@Test
	void aStepSkippedWithItsChoiceOpenAgainDropsTheAnswer() {
		aFortuneTellersAnswerWaits();
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, new Action.MarkNightStep("character:1:fortuneteller", true));
		assertNull(pending(1));
		assertTrue(step("character:1:fortuneteller").done());
		controller.handleAction(host, new Action.GoToNightStep("character:1:fortuneteller"));
		assertNull(pending(1), "turned back to, there is only their choice");
		assertEquals(1, state().prompt().seat());
	}

	@Test
	void anEffectWorkedOutAgainIsToApplyOnce() {
		controller.handleAction(host, new Action.WorkOut(2, List.of(1), List.of()));
		controller.handleAction(host, new Action.OpenPrompt(2));
		assertEquals(List.of(), state().prompt().warnings());
		controller.handleAction(host, new Action.WorkOut(2, List.of(3), List.of()));
		assertNull(state().warning(), "nothing was applied yet");
		assertEquals(List.of("Place \"Poisoned\" on Player3 (until dusk)"), toApply());
		assertTrue(step("character:2:poisoner").done());

		apply("Place \"Poisoned\" on Player3 (until dusk)");
		controller.handleAction(host, new Action.WorkOut(2, List.of(5), List.of()));
		assertEquals(List.of("Player2 has already acted tonight."), state().warning().lines());
		assertEquals(List.of(), toApply(), "nothing has changed yet");
		controller.handleAction(host, new Action.Confirm(state().warning().id()));
		assertEquals(List.of("Place \"Poisoned\" on Player5 (until dusk)"), toApply());
	}

	@Test
	void whatTheyLearnOnACardOfTheStorytellersOwnTakesThePlaceOfAnAnswerWhoseChoiceIsOpenAgain() {
		aFortuneTellersAnswerWaits();
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("you_learn", List.of(Action.CardItem.word("Yes")))));
		assertTrue(step("character:1:fortuneteller").done());
		assertNull(pending(1));
		assertEquals("character:2:poisoner", current());
	}

	@Test
	void anAnswerWithNoChoiceIsWorkedOutAfreshWhenTheirAbilityIsOpenedAgain() {
		controller.handleAction(host, new Action.GoToNightStep("character:1:empath"));
		assertEquals("1", pending(1).brief());
		controller.handleAction(host, new Action.SetTeam(2, "good"));
		controller.handleAction(host, new Action.OpenPrompt(1));
		assertEquals("0", pending(1).brief());
		controller.addToken(host, chat.seat("Player1"), "Poisoned", "poisoner");
		controller.handleAction(host, new Action.OpenPrompt(1));
		assertEquals(List.of("Poisoned (Poisoner)"), pending(1).caveats());
	}

	@Test
	void anAnswerGoesWithTheCharacterItWasWorkedOutFor() {
		controller.handleAction(host, new Action.GoToNightStep("character:1:empath"));
		controller.handleAction(host, new Action.Assign(1, "chef"));
		assertEquals("1", pending(1).brief(), "they still believe they are the Empath");
		controller.handleAction(host, new Action.TellWhoTheyAre(1));
		controller.handleAction(host, new Action.GoToNightStep("character:1:chef"));
		assertEquals("0", pending(1).brief(), "the Chef's own");
	}

	@Test
	void theHelperKeepsItsPlaceWhenSomeoneWithNoStepIsOpened() {
		begin("tb", "soldier", "poisoner", "washerwoman", "imp", "investigator");
		controller.handleAction(host, new Action.OpenPrompt(1));
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).getLast().startsWith("Player1: by hand."));
		assertEquals("character:2:poisoner", current());
		assertEquals(2, state().prompt().seat());
	}

	/** A character the mod runs, with nothing to do tonight: dead by hand on the first night, whose order they aren't in. */
	@Test
	void theHelperKeepsItsPlaceWhenARavenkeeperIsOpenedOnTheFirstNight() {
		begin("tb", "ravenkeeper", "poisoner", "washerwoman", "imp", "investigator");
		controller.handleAction(host, new Action.Kill(1, false));
		controller.handleAction(host, new Action.OpenPrompt(1));
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).getLast().startsWith("Player1: by hand."));
		assertEquals("character:2:poisoner", current());
		assertEquals(2, state().prompt().seat());
	}

	@Test
	void theHelperGoesOnToWhoeverNewlyHasToWakeAfterTheLastStep() {
		for (boolean byHand : new boolean[] {false, true}) {
			begin("tb", "imp", "ravenkeeper", "saint", "baron", "soldier");
			controller.next(host);
			controller.next(host); // night 2
			assertEquals("character:1:imp", current());
			if (byHand) {
				controller.handleAction(host, new Action.MarkNightStep("character:1:imp", true));
				assertNull(current(), "all done");
				controller.handleAction(host, new Action.Kill(2, false));
			} else {
				controller.handleAction(host, new Action.WorkOut(1, List.of(2), List.of()));
				assertNull(current(), "all done");
				apply("Kill Player2");
			}
			assertEquals("character:2:ravenkeeper", current());
			assertEquals(2, state().prompt().seat(), "with their choice open");
		}
	}

	@Test
	void theHelperGoesOnWhenWhoeverItIsOnLeavesTheNight() {
		controller.addTraveller(host, UUID.randomUUID(), "Tess", "bureaucrat", "good");
		int tess = chat.seat("Tess");
		controller.handleAction(host, new Action.GoToNightStep("character:" + tess + ":bureaucrat"));
		controller.handleAction(host, new Action.TravellerLeaves(tess));
		assertEquals("character:2:poisoner", current());
		controller.handleAction(host, new Action.AddFabled("angel"));
		controller.handleAction(host, new Action.GoToNightStep("character:-1:angel"));
		assertEquals("character:-1:angel", current());
		controller.handleAction(host, new Action.RemoveFabled("angel"));
		assertEquals("character:2:poisoner", current());
	}

	// ------------------------------------------------------------ Bad Moon Rising

	/** Night 2 of a Bad Moon Rising game. */
	private void bmrNightTwo(String... characters) {
		begin("bmr", characters);
		controller.next(host);
		controller.next(host);
	}

	@Test
	void theDemonTheExorcistChoseIsShownACardAndTheHelperPassesThemBy() {
		bmrNightTwo("exorcist", "assassin", "chambermaid", "po", "pacifist");
		controller.handleAction(host, new Action.GoToNightStep("character:1:exorcist"));
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
		controller.handleAction(players.get(0), new Action.Answer(List.of(Action.CardItem.player(4))));
		assertEquals(List.of("Place \"Chosen\" on Player4 (until dawn)", "Show Player4: This character selected you, Exorcist, Player1"), toApply());
		assertTrue(step("character:4:po").wakes(), "nothing has changed yet");

		apply("Show Player4: This character selected you, Exorcist, Player1");
		assertEquals("This character selected you: Exorcist, Player1", chat.texts(players.get(3).id(), Line.Kind.PRIVATE).getLast());
		assertTrue(chat.opened.contains(players.get(3).id() + " cards -1"), "as a night card on the Demon's screen: " + chat.opened);
		assertFalse(state().seats().get(3).awake(), "it doesn't wake them for more");
		apply("Place \"Chosen\" on Player4 (until dawn)");
		assertFalse(step("character:4:po").wakes());
		assertEquals("Exorcist", step("character:4:po").why(), "greyed, with whose doing it is");
		assertNotEquals("character:4:po", current(), "and the helper doesn't stop at the Demon");
	}

	@Test
	void theHelperDoesntTurnBackToTheDemonAsleepWhenTheExorcistDies() {
		bmrNightTwo("exorcist", "assassin", "pacifist", "po", "tealady");
		controller.handleAction(host, new Action.WorkOut(1, List.of(4), List.of()));
		apply("Place \"Chosen\" on Player4 (until dawn)");
		apply("Show Player4: This character selected you, Exorcist, Player1");
		controller.handleAction(host, new Action.WorkOut(2, List.of(1), List.of()));
		assertNull(current(), "all done");
		apply("Kill Player1 (even if protected)");
		assertNull(current(), "still");
	}

	@Test
	void aGamblersAnswerWithAPlayerAndACharacterIsWorkedOut() {
		bmrNightTwo("gambler", "assassin", "chambermaid", "po", "pacifist");
		controller.handleAction(host, new Action.GoToNightStep("character:1:gambler"));
		var prompt = state().prompt();
		assertEquals(1, prompt.characters(), "the grimoire knows a character is asked for too");
		assertTrue(prompt.ask());
		controller.handleAction(host, Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
		// A player alone isn't the whole answer: it waits for the Storyteller.
		controller.handleAction(players.get(0), new Action.Answer(List.of(Action.CardItem.player(2))));
		assertEquals(List.of(), toApply());
		assertEquals("character:1:gambler", current());
		controller.handleAction(players.get(0), new Action.Answer(List.of(Action.CardItem.player(2), Action.CardItem.character("godfather"),
			Action.CardItem.word("Got it"))));
		assertEquals(List.of("Kill Player1"), toApply(), "the Assassin is no Godfather; the words added are no part of the choice");
		assertTrue(step("character:1:gambler").done());
	}

	@Test
	void theCourtierChoosesACharacterAndNoPlayer() {
		begin("bmr", "courtier", "assassin", "chambermaid", "po", "pacifist");
		controller.handleAction(host, new Action.GoToNightStep("character:1:courtier"));
		var prompt = state().prompt();
		assertEquals(0, prompt.max());
		assertEquals(1, prompt.characters());
		assertNull(pending(1), "nothing is worked out ahead: the choice is theirs");
		// Entered by the Storyteller (they said it aloud), by the character's id.
		controller.handleAction(host, new Action.WorkOut(1, List.of(), List.of("po")));
		assertEquals(List.of("Place \"Drunk\" on Player4 (for 3 days)"), toApply());
		assertTrue(step("character:1:courtier").done());
	}

	/** The Organ Grinder's yes or no is no choice of players: the Storyteller's chat has the question, and then what they said. */
	@Test
	void aYesOrANoReadsAsOneInTheStorytellersChat() {
		begin("tb", "washerwoman", "organgrinder", "chef", "imp", "empath");
		controller.handleAction(host, new Action.OpenPrompt(2));
		assertEquals("Organ Grinder (Player2): Drunk until dusk?", chat.texts(host.id(), Line.Kind.STORYTELLER).getLast());
		controller.handleAction(host, new Action.WorkOut(2, List.of(), List.of()));
		assertEquals("Organ Grinder (Player2): no.", chat.texts(host.id(), Line.Kind.STORYTELLER).getLast());
		controller.handleAction(host, new Action.OpenPrompt(2));
		controller.handleAction(host, new Action.WorkOut(2, List.of(2), List.of()));
		assertTrue(chat.texts(host.id(), Line.Kind.STORYTELLER).contains("Organ Grinder (Player2): Player2 would be drunk until dusk."));
		assertEquals(List.of("Place \"Drunk\" on Player2 (until dusk)"), toApply());
	}

	@Test
	void whatADeadMoonchildChoseIsTheStorytellersToEnter() {
		bmrNightTwo("moonchild", "assassin", "chambermaid", "po", "pacifist");
		assertFalse(step("character:1:moonchild").wakes(), "alive, their step is passed by");
		controller.next(host);
		controller.kill(host, chat.seat("Player1"));
		controller.next(host);
		controller.handleAction(host, new Action.GoToNightStep("character:1:moonchild"));
		var prompt = state().prompt();
		assertFalse(prompt.ask(), "they chose aloud, by day: nobody is asked tonight");
		controller.handleAction(host, new Action.WorkOut(1, List.of(3), List.of()));
		assertEquals(List.of("Kill Player3"), toApply());
	}

	@Test
	void theDevilsAdvocatesPlayerIsWarnedOfAtDuskAndAtTheirExecution() {
		begin("bmr", "pacifist", "devilsadvocate", "chambermaid", "po", "innkeeper");
		controller.handleAction(host, new Action.WorkOut(2, List.of(3), List.of()));
		apply("Place \"Survives Execution\" on Player3 (until dusk)");
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Mark(3));
		controller.next(host); // dusk would execute Player3
		var warning = state().warning();
		assertEquals("Player3 wouldn't normally die: Devil's Advocate.", warning.lines().get(0));
		assertEquals(Phase.DAY, state().phase(), "nothing has happened");
		assertTrue(seat(3).alive());

		// An execution by hand that would kill them is the same warning.
		controller.handleAction(host, new Action.DismissWarning());
		controller.handleAction(host, new Action.Execute(3, false, null));
		assertEquals("Player3 wouldn't normally die: Devil's Advocate.", state().warning().lines().get(0));
		assertTrue(seat(3).alive(), "nothing has happened");

		// The Storyteller has them executed, and live.
		controller.handleAction(host, new Action.DismissWarning());
		controller.handleAction(host, new Action.Execute(3, true, null));
		assertNull(state().warning(), "no warning for an execution they live through");
		assertTrue(seat(3).alive());
		controller.next(host);
		assertEquals(Phase.NIGHT, state().phase());
	}

	@Test
	void afterTheDaysExecutionDuskExecutesNobodyAndWarnsOfNobody() {
		begin("bmr", "pacifist", "devilsadvocate", "chambermaid", "po", "innkeeper");
		controller.handleAction(host, new Action.WorkOut(2, List.of(3), List.of()));
		apply("Place \"Survives Execution\" on Player3 (until dusk)");
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Execute(1, true, null)); // executed, and lives
		controller.handleAction(host, new Action.Mark(3));
		controller.next(host); // dusk: today has had its execution
		assertNull(state().warning(), "nobody would be executed, so there is nothing to warn of");
		assertEquals(Phase.NIGHT, state().phase());
		assertTrue(seat(3).alive(), "marked, and not executed");
	}

	@Test
	void markedInTheNightTheDevilsAdvocatesPlayerIsNotWarnedOfAtDawn() {
		begin("bmr", "pacifist", "devilsadvocate", "chambermaid", "po", "innkeeper");
		controller.handleAction(host, new Action.WorkOut(2, List.of(3), List.of()));
		apply("Place \"Survives Execution\" on Player3 (until dusk)");
		controller.handleAction(host, new Action.Mark(3));
		controller.next(host); // dawn: there is no execution to warn of
		assertNull(state().warning());
		assertEquals(Phase.DAY, state().phase());
	}

	@Test
	void theProfessorsRevivalIsShownAtTheSeat() {
		begin("bmr", "professor", "assassin", "chambermaid", "po", "pacifist");
		controller.next(host);
		controller.kill(host, chat.seat("Player3"));
		controller.next(host);
		controller.handleAction(host, new Action.GoToNightStep("character:1:professor"));
		controller.handleAction(host, new Action.WorkOut(1, List.of(3), List.of()));
		commands.clear();
		apply("Revive Player3");
		assertTrue(seat(3).alive());
		controller.tick();
		assertFalse(commands.isEmpty(), "the revival is staged, as when the Storyteller revives someone");
	}

	@Test
	void aZombuulThatLivesOnWakesToKillAndDiesForGoodWhenExecutedAgain() {
		begin("bmr", "pacifist", "assassin", "chambermaid", "zombuul", "tealady", "gossip");
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Execute(4, false, null));
		assertEquals(Team.GOOD, state().pendingWin().team(), "for all the game can tell");
		assertEquals(List.of("Player4 (Zombuul) lives on, looking dead"), toApply());
		chat.clear();
		apply("Player4 (Zombuul) lives on, looking dead");
		assertNull(state().pendingWin(), "dismissed with it");
		assertEquals(List.of("Win dismissed (Good: The Demon is dead.). The game continues.", "Player4 lives on, dead to everyone's eyes only."),
			chat.texts(host.id(), Line.Kind.STORYTELLER));
		assertFalse(seat(4).alive(), "dead to everyone's eyes");

		controller.next(host); // night 2
		assertEquals("not tonight", step("character:4:zombuul").why(), "someone died today: they did");
		controller.next(host); // day 2
		controller.next(host); // night 3
		assertTrue(step("character:4:zombuul").wakes(), "they look dead, and kill on");
		controller.handleAction(host, new Action.GoToNightStep("character:4:zombuul"));
		assertEquals(List.of(), state().prompt().warnings(), "nothing says they are dead");
		controller.next(host); // day 3

		chat.clear();
		controller.handleAction(host, new Action.Execute(4, false, null));
		assertEquals(List.of("Player4 dies, this time for good.",
			"Win condition met: Good wins. The Demon is dead. Confirm to end the game, or dismiss if an ability changes this."),
			chat.texts(host.id(), Line.Kind.STORYTELLER));
		assertEquals(Team.GOOD, state().pendingWin().team(), "this time they are dead");
	}

	@Test
	void theSlayersShotOnAZombuulThatOnlyLooksDeadKillsItForGood() {
		begin("bmr", "slayer", "assassin", "chambermaid", "zombuul", "tealady", "gossip");
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Execute(4, false, null));
		apply("Player4 (Zombuul) lives on, looking dead");
		controller.handleAction(host, new Action.WorkOut(1, List.of(4), List.of()));
		assertEquals(List.of("Kill Player4 (they are the Demon)"), toApply(), "a Demon still, though they look dead");
		chat.clear();
		apply("Kill Player4 (they are the Demon)");
		assertEquals(List.of("Player4 dies, this time for good.",
			"Win condition met: Good wins. The Demon is dead. Confirm to end the game, or dismiss if an ability changes this."),
			chat.texts(host.id(), Line.Kind.STORYTELLER));
		assertEquals(Team.GOOD, state().pendingWin().team());
	}

	@Test
	void theMastermindsDayDismissesTheWinThatWaits() {
		begin("bmr", "pacifist", "mastermind", "chambermaid", "po", "tealady", "gossip");
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Execute(4, false, null));
		assertEquals(Team.GOOD, state().pendingWin().team(), "the Demon is dead");
		assertEquals(List.of("Play one more day (Mastermind)"), toApply());
		chat.clear();
		apply("Play one more day (Mastermind)");
		assertNull(state().pendingWin(), "dismissed with it");
		assertEquals(List.of("Win dismissed (Good: The Demon is dead.). The game continues.", "The game goes on for one more day (day 2)."),
			chat.texts(host.id(), Line.Kind.STORYTELLER));
	}

	// ------------------------------------------------------------ Sects & Violets

	/** The Seamstress has one choice a game, or may choose nobody: it is hers to make again until she is told. */
	@Test
	void theSeamstressChoosesAgainUntilSheIsTold() {
		begin("snv", "seamstress", "witch", "dreamer", "fanggu", "oracle");
		controller.handleAction(host, new Action.GoToNightStep("character:1:seamstress"));
		controller.handleAction(host, new Action.WorkOut(1, List.of(2, 3), List.of()));
		assertEquals("No", pending(1).brief());
		assertTrue(step("character:1:seamstress").wakes(), "not used up: she hasn't been told");
		controller.handleAction(host, new Action.OpenPrompt(1));
		assertTrue(state().prompt().automatic(), "not by hand");
		controller.handleAction(host, new Action.WorkOut(1, List.of(3), List.of()));
		assertEquals("Seamstress (Player1) chooses two players, or none.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.handleAction(host, new Action.WorkOut(1, List.of(3, 5), List.of()));
		assertEquals("Yes", pending(1).brief());

		// Nobody after all: there is nothing to tell her, and the answer she had goes.
		controller.handleAction(host, new Action.OpenPrompt(1));
		controller.handleAction(host, new Action.WorkOut(1, List.of(), List.of()));
		assertNull(pending(1));
		assertTrue(step("character:1:seamstress").done());
		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, new Action.GoToNightStep("character:1:seamstress"));
		assertEquals(1, state().prompt().seat(), "she still has her one choice");
		controller.handleAction(host, new Action.WorkOut(1, List.of(3, 5), List.of()));
		controller.handleAction(host, new Action.SendInfo(1));
		assertEquals("used up", step("character:1:seamstress").why());
	}

	@Test
	void theMathematiciansNumberIsTheTallyOfTheTokensTheStorytellerPlaced() {
		begin("snv", "mathematician", "witch", "dreamer", "vortox", "oracle");
		controller.addToken(host, chat.seat("Player3"), "Abnormal", "mathematician");
		controller.addToken(host, chat.seat("Player5"), "Abnormal", "mathematician");
		controller.handleAction(host, new Action.GoToNightStep("character:1:mathematician"));
		var answer = pending(1);
		assertEquals("2", answer.brief(), "there already, to send as it is");
		assertEquals(List.of("Vortox"), answer.caveats(), "and what to tell them is still the Storyteller's");
		controller.handleAction(host, new Action.SendInfo(1));
		assertEquals("You learn: 2", chat.texts(players.get(0).id(), Line.Kind.PRIVATE).getLast());
		controller.next(host);
		assertEquals(List.of("It's dawn: remove the Mathematician's \"Abnormal\" tokens"), toApply());
	}

	@Test
	void thePitHagsAnswerMakesAChangeAndThenTellingThemIsNext() {
		begin("snv", "clockmaker", "pithag", "dreamer", "vortox", "oracle");
		controller.next(host);
		controller.next(host);
		controller.handleAction(host, new Action.GoToNightStep("character:2:pithag"));
		controller.handleAction(host, Action.SendMessage.to(2, new Action.Card("make_a_choice", List.of())));
		controller.handleAction(players.get(1), new Action.Answer(List.of(Action.CardItem.player(3), Action.CardItem.character("sage"))));
		assertEquals(List.of("Player3 becomes the Sage"), toApply());
		assertEquals("dreamer", seat(3).character().id(), "nothing has changed yet");

		apply("Player3 becomes the Sage");
		assertEquals("sage", seat(3).character().id());
		assertEquals("dreamer", chat.lastState(players.get(2).id()).me().character().id(),
			"quietly: their own screen still says Dreamer");
		assertEquals(List.of("Tell Player3 who they are"), toApply());
		apply("Tell Player3 who they are");
		assertEquals("sage", chat.lastState(players.get(2).id()).me().character().id());
		assertEquals("You are: Good, Sage", chat.texts(players.get(2).id(), Line.Kind.PRIVATE).getLast());
	}

	@Test
	void theEvilTwinsStepIsTheStorytellersChoiceOfTwinAndACardForEach() {
		begin("snv", "clockmaker", "eviltwin", "dreamer", "vortox", "oracle");
		controller.handleAction(host, new Action.GoToNightStep("character:2:eviltwin"));
		assertFalse(state().prompt().ask(), "nobody is asked: the twin is the Storyteller's choice");
		controller.handleAction(host, new Action.WorkOut(2, List.of(3), List.of()));
		assertEquals(List.of("Place \"Twin\" on Player3", "Show Player2: This player is, Player3, Dreamer",
			"Show Player3: This player is, Player2, Evil Twin"), toApply());
		apply("Show Player3: This player is, Player2, Evil Twin");
		assertEquals("This player is: Player2, Evil Twin", chat.texts(players.get(2).id(), Line.Kind.PRIVATE).getLast());
		assertTrue(chat.opened.contains(players.get(2).id() + " cards -1"), chat.opened.toString());
	}

	@Test
	void theSpysGrimoireCarriesNoWordAboutWhoMightReadAsWhat() {
		begin("tb", "washerwoman", "spy", "recluse", "imp", "empath");
		controller.handleAction(host, new Action.GoToNightStep("character:2:spy"));
		assertEquals(0, pending(2).caveats().size(), "the Grimoire shows the Recluse as the Recluse");
		controller.handleAction(host, new Action.GoToNightStep("character:5:empath"));
		assertTrue(pending(5).caveats().toString().contains("Recluse"), "while the Empath's number may well depend on them");
		controller.handleAction(host, new Action.GoToNightStep("character:1:washerwoman"));
		assertEquals(List.of("Spy", "Recluse"), pending(1).caveats(), "and so may the players and the character the Washerwoman learns");
	}

	@Test
	void anImpWhoKillsThemselvesIsFollowedByTheMinionTheStorytellerChooses() {
		begin("tb", "washerwoman", "poisoner", "chef", "imp", "baron");
		controller.next(host);
		controller.next(host); // night 2
		controller.handleAction(host, new Action.WorkOut(4, List.of(4), List.of()));
		apply("Kill Player4");
		assertEquals(Team.GOOD, state().pendingWin().team(), "the win waits, as at any Demon's death");
		assertEquals(List.of("Player2 (Poisoner) becomes the Imp", "Or Player5 (Baron) becomes the Imp"), toApply());
		chat.clear();
		apply("Or Player5 (Baron) becomes the Imp");
		assertEquals(List.of("Player5 is now the Imp. They haven't been told.", "Win dismissed (Good: The Demon is dead.). The game continues.",
			"Suggested: Tell Player5 who they are"), chat.texts(host.id(), Line.Kind.STORYTELLER));
		assertNull(state().pendingWin(), "dismissed with it");
		assertEquals(List.of("Tell Player5 who they are"), toApply());
		apply("Tell Player5 who they are");
		assertEquals("imp", chat.lastState(players.get(4).id()).me().character().id());
		assertFalse(step("character:5:imp").wakes(), "the new Imp doesn't act tonight");
	}

	@Test
	void theGrandchildIsMarkedFirstAndTheGrandmotherIsShownThem() {
		begin("bmr", "grandmother", "assassin", "chambermaid", "po", "tinker");
		List<String> marking = toApply();
		assertEquals(1, marking.size());
		assertTrue(marking.getFirst().startsWith("Place \"Grandchild\" on Player"), marking.toString());
		controller.handleAction(host, new Action.GoToNightStep("character:1:grandmother"));
		assertNull(pending(1), "her answer waits for the mark");
		apply(marking.getFirst());
		int marked = -1;
		for (var e : state().seats()) {
			for (var token : e.tokens()) {
				if (token.label().equals("Grandchild")) {
					marked = e.id();
				}
			}
		}
		assertEquals(seat(marked).name() + ", " + seat(marked).character().name(),
			pending(1).brief(), "the player with the mark, and their character");
	}

	@Test
	void officialCharactersGetTheModsBehavioursUnlessTheyHaveTheirOwn() {
		List<String> problems = new ArrayList<>();
		JsonArray merged = ReleaseData.rolesWithJinxes("""
			[{"id": "fortuneteller", "name": "Fortune Teller", "team": "townsfolk"},
			 {"id": "monk", "name": "Monk", "team": "townsfolk", "behaviour": {"kind": "protect"}},
			 {"id": "savant", "name": "Savant", "team": "townsfolk"}]""", null, problems);
		assertEquals(List.of(), problems);
		assertEquals("demonCheck", merged.get(0).getAsJsonObject().getAsJsonObject("behaviour").get("kind").getAsString());
		assertFalse(merged.get(1).getAsJsonObject().getAsJsonObject("behaviour").has("token"), "a behaviour in roles.json wins");
		assertFalse(merged.get(2).getAsJsonObject().has("behaviour"), "not mapped: run by hand");
	}
}
