package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.Eyes;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The Wraith: it opens its eyes at night, sees what passes between the Storyteller and the others, and may be noticed. */
class OpenEyesTest {
	private static final int WRAITH = 3;
	private static final int POISONER = 6;
	private static final String[] CHARACTERS = {"chef", "empath", "wraith", "librarian", "monk", "poisoner", "imp"};
	private SeatedGame t;

	/** The first night of seven players, the Wraith in seat 3 and the Imp in seat 7; everyone has read who they are. */
	private void aNight() {
		t = SeatedGame.of("tb", CHARACTERS);
		t.chat().clear();
	}

	/** The same as it begins, for a Wraith who plays without the mod. */
	private void aNightWithoutTheMod() {
		aNightWithoutTheMod(CHARACTERS);
	}

	private void aNightWithoutTheMod(String... characters) {
		t = SeatedGame.inSetup(ServerData.builtInOnly(), "tb", characters.length);
		for (int i = 0; i < characters.length; i++) {
			t.act(new Action.Assign(i + 1, characters[i]));
		}
		t.chat().withoutTheMod.add(t.player(WRAITH));
		t.controller().start(t.host());
	}

	private void eyes(Eyes how) {
		t.controller().handleAction(t.players().get(WRAITH - 1), new Action.OpenEyes(how));
	}

	private Snapshot own(int seat) {
		return t.stateOf(seat);
	}

	/** What the Wraith has been told since this was last asked. */
	private List<String> seen() {
		List<String> lines = List.copyOf(t.chat().texts(t.player(WRAITH), Line.Kind.PRIVATE));
		t.chat().clear();
		return lines;
	}

	private void show(int seat, String word) {
		t.act(Action.SendMessage.to(seat, Action.Card.of(InfoCard.YOU_LEARN, Action.CardItem.word(word))));
	}

	private void answer(int seat, String word) {
		t.controller().handleAction(t.players().get(seat - 1), new Action.Answer(List.of(Action.CardItem.word(word))));
	}

	/** The Storyteller applies the suggestion that begins like this. */
	private void apply(String text) {
		t.act(new Action.ApplySuggestion(suggested(text)));
	}

	private int suggested(String text) {
		return t.state().suggestions().stream().filter(s -> s.text().startsWith(text)).findFirst()
			.orElseThrow(() -> new AssertionError(text + ": " + t.state().suggestions())).id();
	}

	/** Tonight's choice of the Poisoner is the Wraith. */
	private void poisoned() {
		t.act(new Action.WorkOut(POISONER, List.of(WRAITH), List.of()));
		apply("Place \"Poisoned\"");
	}

	private static List<String> notes(Snapshot own) {
		return own.notes().stream().map(note -> note.seat() + " " + note.label()).toList();
	}

	@Test
	void withOpenEyesItReadsWhatPasses() {
		aNight();
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, true), own(WRAITH).eyes());
		assertNull(own(1).eyes(), "nobody else has any to open");
		show(1, "2");
		assertEquals(List.of(), seen());

		eyes(Eyes.OPEN);
		assertEquals(new Snapshot.OwnEyes(Eyes.OPEN, true), own(WRAITH).eyes());
		assertEquals(Eyes.OPEN, t.seat(WRAITH).eyes(), "the Storyteller sees it on their token");
		assertNull(t.seat(1).eyes());
		show(1, "2");
		answer(1, "Got it");
		assertEquals(List.of("Notch is shown: You learn: 2", "Notch answers: Got it"), seen());
		assertTrue(own(WRAITH).inbox().containsAll(List.of("Notch is shown: You learn: 2", "Notch answers: Got it")), "and it stays with what they were told");

		eyes(Eyes.HALF);
		show(2, "0");
		answer(2, "Got it");
		assertEquals(List.of("TheOneAndOnly is shown something", "TheOneAndOnly answers"), seen());

		eyes(Eyes.CLOSED);
		show(2, "1");
		assertEquals(List.of(), seen());
	}

	/** The same put before several at once is one line, with all their names; what is only words is seen too, and what it is shown itself isn't. */
	@Test
	void itSeesEverythingButItsOwn() {
		aNight();
		eyes(Eyes.OPEN);
		t.act(new Action.SendMessage(List.of(1, 2, WRAITH), List.of(Action.Card.of(InfoCard.YOU_LEARN, Action.CardItem.word("Good"))), null));
		assertTrue(seen().contains("Notch, TheOneAndOnly are shown: You learn: Good"), t.errors().toString());
		t.act(new Action.Tell(4, "Wake up"));
		assertEquals(List.of("jeb_ is shown: Wake up"), seen());
		show(WRAITH, "1");
		assertEquals(List.of("You learn: 1"), seen());
	}

	/** The Storyteller doesn't read what they sent a second time. */
	@Test
	void theStorytellerIsntToldWhatItSees() {
		aNight();
		eyes(Eyes.OPEN);
		show(1, "2");
		assertTrue(t.chat().texts(t.host().id()).stream().noneMatch(line -> line.contains("is shown")));
	}

	/** Whoever is shown something may notice, once a night; the Storyteller reads that they did. */
	@Test
	void whoeverIsShownSomethingMayNotice() {
		aNight();
		eyes(Eyes.HALF);
		String notices = "You notice that Papa's eyes are open.";
		int shown = 0;
		while (!t.chat().received(t.player(1), notices)) {
			show(1, String.valueOf(++shown));
			assertTrue(shown < 200, "one time in ten");
		}
		assertTrue(t.chat().received(t.host().id(), "[to Notch] " + notices));
		assertEquals(List.of(notices), own(1).noticed());
		assertEquals(List.of("3 Eyes open"), notes(own(1)), "a note of their own beside them");
		assertEquals("eyes", own(1).notes().getFirst().source(), "with a picture of eyes");
		assertFalse(SnapshotJson.write(own(1)).toLowerCase().contains("wraith"), "that they are open is all there was to notice");
		assertEquals(List.of(), own(2).noticed(), "each for themself");
		t.chat().clear();
		for (int i = 0; i < 100; i++) {
			show(1, "again");
		}
		assertFalse(t.chat().received(t.player(1), notices), "once a night");

		t.next();
		assertEquals(Phase.DAY, t.state().phase());
		assertEquals(List.of(), notes(own(1)), "until dawn");
		assertEquals(List.of(), own(1).noticed());
		assertNull(own(WRAITH).eyes());
	}

	/** Nobody notices eyes that are closed, or by an answer of their own, or while they are away. */
	@Test
	void nobodyNoticesClosedEyes() {
		aNight();
		for (int i = 0; i < 100; i++) {
			show(1, "0");
		}
		eyes(Eyes.OPEN);
		for (int i = 0; i < 100; i++) {
			answer(1, "Yes");
		}
		assertEquals(List.of(), own(1).noticed());
		t.controller().playerLeft(t.player(2));
		for (int i = 0; i < 100; i++) {
			show(2, "0");
		}
		t.controller().playerJoined(t.player(2), "TheOneAndOnly");
		assertEquals(List.of(), own(2).noticed());
		assertEquals(List.of(), notes(own(2)));
	}

	@Test
	void theyAreShutAtDawnAndClosedAgainTheNextNight() {
		aNight();
		eyes(Eyes.OPEN);
		t.next();
		assertNull(own(WRAITH).eyes());
		eyes(Eyes.OPEN);
		assertTrue(t.chat().received(t.player(WRAITH), "You may not open your eyes."));
		t.next();
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, true), own(WRAITH).eyes());
	}

	/** Poisoned they may not be open: they are told so once a night, and the Storyteller reads it. */
	@Test
	void withNoAbilityTheyStayShut() {
		aNight();
		eyes(Eyes.OPEN);
		t.act(new Action.AddToken(WRAITH, "Poisoned", "poisoner"));
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, false), own(WRAITH).eyes());
		assertEquals(List.of("You may not open your eyes."), seen());
		show(1, "2");
		assertEquals(List.of(), seen());
		eyes(Eyes.OPEN);
		assertEquals(Eyes.CLOSED, own(WRAITH).eyes().how());
		t.act(new Action.RemoveToken(t.seat(WRAITH).tokens().getFirst().id()));
		assertEquals(Eyes.OPEN, own(WRAITH).eyes().how(), "as they were");
	}

	/** Last night's poison is over as the next night falls: its token still lies there for the Storyteller to take off, and nothing is said of it. */
	@Test
	void aTokenWhoseTimeIsUpIsNotWhatTheyAreToldOf() {
		aNight();
		poisoned();
		assertEquals(List.of("You may not open your eyes."), seen());
		t.next();
		t.next();
		assertEquals(Phase.NIGHT, t.state().phase());
		assertEquals(List.of(), seen());
		apply("It's dusk: remove the tokens");
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, true), own(WRAITH).eyes());
		assertEquals(List.of(), seen());
		poisoned();
		assertEquals(List.of("You may not open your eyes."), seen(), "tonight's they are told of, once it is there");

		t.next();
		t.next();
		assertEquals(List.of(), seen());
		t.act(new Action.DismissSuggestion(suggested("It's dusk: remove the tokens")));
		assertEquals(List.of("You may not open your eyes."), seen(), "left there by the Storyteller, it does what it says");
	}

	/** The buttons in the Wraith's chat to open its eyes with, since this was last asked. */
	private List<Line> offered() {
		List<Line> lines = t.chat().lines(t.player(WRAITH)).stream().filter(line -> !line.buttons().isEmpty()).toList();
		t.chat().clear();
		return lines;
	}

	/** Without the mod it has buttons for its eyes in the chat as each night falls. */
	@Test
	void withoutTheModItHasButtonsInTheChat() {
		aNightWithoutTheMod();
		List<Line> offered = offered();
		assertEquals(List.of("Your eyes are closed."), offered.stream().map(Line::text).toList());
		assertEquals(List.of("/clocktower eyes open", "/clocktower eyes half", "/clocktower eyes closed"),
			offered.getFirst().buttons().stream().map(Line.Button::command).toList());
		eyes(Eyes.HALF);
		assertEquals(List.of("Your eyes are half open."), t.chat().texts(t.player(WRAITH)));
		t.next();
		assertEquals(List.of(), offered());
		t.next();
		assertEquals(1, offered().size());
	}

	/** Poisoned last night, it may open them again once that is over: the buttons come then, and once. */
	@Test
	void withoutTheModItHasThemOnceLastNightsPoisonIsGone() {
		aNightWithoutTheMod();
		poisoned();
		t.next();
		t.next();
		assertEquals(List.of(), offered().stream().filter(line -> line.text().contains("eyes")).skip(1).toList());
		assertEquals(List.of(), offered());
		apply("It's dusk: remove the tokens");
		assertEquals(List.of("Your eyes are closed."), offered().stream().map(Line::text).toList());
		show(1, "Yes");
		assertEquals(List.of(), offered());
	}

	/** Drunk, it is told that it may not open them, and has no buttons that would say so once more. */
	@Test
	void withoutTheModItHasNoButtonsWhileItMayNot() {
		aNightWithoutTheMod();
		t.next();
		t.act(new Action.AddToken(WRAITH, "Drunk", "philosopher"));
		t.chat().clear();
		t.next();
		assertEquals(List.of("You may not open your eyes."), t.chat().texts(t.player(WRAITH), Line.Kind.PRIVATE));
	}

	@Test
	void withoutTheModADeadOneHearsNothingOfItsEyes() {
		aNightWithoutTheMod();
		t.next();
		t.act(new Action.Kill(WRAITH, true));
		t.chat().clear();
		t.next();
		assertEquals(Phase.NIGHT, t.state().phase());
		assertEquals(List.of(), t.chat().texts(t.player(WRAITH), Line.Kind.PRIVATE));
	}

	/** By their official jinx an Alchemist with the Wraith's ability has none while somebody else is the Wraith. */
	@Test
	void anAlchemistsStayShutBesideAWraith() {
		t = SeatedGame.of("tb", "chef", "empath", "wraith", "librarian", "wraith", "poisoner", "imp");
		t.chat().clear();
		t.act(new Action.AddToken(5, "Is The Alchemist", "alchemist"));
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, false), own(5).eyes());
		assertEquals(List.of("You may not open your eyes."), t.chat().texts(t.player(5), Line.Kind.PRIVATE));
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, true), own(WRAITH).eyes());
		t.act(new Action.Assign(WRAITH, "spy"));
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, true), own(5).eyes());
	}

	/** Killed in the night, they aren't to learn of it by their eyes shutting. By the next night they know. */
	@Test
	void killedInTheNightTheyStayOpenUntilDawn() {
		aNight();
		t.next();
		t.next();
		eyes(Eyes.OPEN);
		t.act(new Action.Kill(WRAITH, false));
		assertEquals(new Snapshot.OwnEyes(Eyes.OPEN, true), own(WRAITH).eyes());
		t.next();
		t.next();
		t.chat().clear();
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, false), own(WRAITH).eyes());
		show(1, "2");
		assertEquals(List.of(), seen(), "a dead player isn't told why, night after night");
	}

	/** Chosen by the Preacher, it isn't to learn by its eyes that the Preacher is poisoned, or has just died: of that it hears at dawn, as everyone. */
	@Test
	void whatThePreacherTookIsGoneUntilItCanTellThatItIsBack() {
		aNightWithoutTheMod("preacher", "empath", "wraith", "librarian", "chef", "poisoner", "imp");
		t.chat().clear();
		t.act(new Action.AddToken(WRAITH, "No Ability", "preacher"));
		assertEquals(List.of("You may not open your eyes."), seen());
		t.act(new Action.AddToken(1, "Poisoned", "poisoner"));
		assertEquals(List.of(), seen());
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, false), own(WRAITH).eyes());
		t.act(new Action.RemoveToken(t.seat(1).tokens().getFirst().id()));
		t.next();
		t.next();
		assertEquals(List.of(), offered());
		t.act(new Action.Kill(1, false));
		assertEquals(List.of(), offered());
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, false), own(WRAITH).eyes());
		t.next();
		t.chat().clear();
		t.next();
		assertEquals(1, offered().size(), "the Preacher is dead, and everyone knows");
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, true), own(WRAITH).eyes());

		eyes(Eyes.OPEN);
		t.act(new Action.Revive(1, false));
		assertEquals(new Snapshot.OwnEyes(Eyes.OPEN, true), own(WRAITH).eyes(), "nor does it learn that the Preacher is back");
		t.next();
		t.next();
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, false), own(WRAITH).eyes());
	}

	/** Whoever poisoned it dies in the same night, and the token goes with them: of that, too, it hears at dawn. */
	@Test
	void thatItsPoisonerHasDiedIsNothingItsEyesTell() {
		aNightWithoutTheMod();
		poisoned();
		assertTrue(seen().contains("You may not open your eyes."));
		t.act(new Action.Kill(POISONER, false));
		apply("The Poisoner died, so their poison ends");
		assertEquals(List.of(), t.seat(WRAITH).tokens());
		assertEquals(List.of(), t.chat().lines(t.player(WRAITH)));
		assertEquals(new Snapshot.OwnEyes(Eyes.CLOSED, false), own(WRAITH).eyes());
		t.next();
		t.chat().clear();
		t.next();
		assertEquals(1, offered().size());
	}

	/** Its step of the night order is its own business. */
	@Test
	void nobodyWakesIt() {
		aNight();
		Snapshot.SheetStep step = t.step(WRAITH);
		assertFalse(step.wakes());
		assertEquals("on their own", step.why());
		assertEquals(NightStep.Kind.CHARACTER, step.kind());
	}

	/** With open eyes it may whisper to anyone in the circle, and they may answer it: that night. */
	@Test
	void withOpenEyesItWhispersToAnyone() {
		aNight();
		UUID wraith = t.player(WRAITH);
		UUID far = t.player(6);
		assertNotNull(t.controller().whisperRefusal(wraith, far, id -> true));
		eyes(Eyes.HALF);
		assertNull(t.controller().whisperRefusal(wraith, far, id -> false), "and seated or not");
		assertNotNull(t.controller().whisperRefusal(far, wraith, id -> true), "but not they to it, unasked");
		assertNotNull(t.controller().whisperRefusal(wraith, UUID.randomUUID(), id -> true), "nobody outside the game");
		t.controller().whispered(wraith, far);
		assertNull(t.controller().whisperRefusal(far, wraith, id -> true));
		eyes(Eyes.CLOSED);
		assertNull(t.controller().whisperRefusal(far, wraith, id -> true), "they may still answer");
		assertNotNull(t.controller().whisperRefusal(wraith, far, id -> true));
		t.next();
		assertNotNull(t.controller().whisperRefusal(far, wraith, id -> true));
	}
}
