package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.GrimoireCopy;
import dev.clocktower.snapshot.Snapshot.GrimoireSeat;
import dev.clocktower.snapshot.Snapshot.Guess;
import dev.clocktower.snapshot.Snapshot.Token;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What a player keeps in their own grimoire, and what a copy of the Grimoire puts there. */
class PlayerNotesTest {
	private static Snapshot.Character character(String id) {
		return new Snapshot.Character(id, id, CharacterType.TOWNSFOLK, "", List.of(), List.of());
	}

	private static GrimoireSeat seat(int id, String character, Team team, Token... tokens) {
		return new GrimoireSeat(id, "P" + id, true, true, true, null, null, false, character == null ? null : character(character), null, team, List.of(tokens));
	}

	private static GrimoireCopy copy(List<String> bluffs, GrimoireSeat... seats) {
		return new GrimoireCopy(Phase.FIRST_NIGHT, 0, 1, List.of(), "tb", List.of(), null, null, List.of(seats),
			bluffs.stream().map(PlayerNotesTest::character).toList());
	}

	private static List<String> words(PlayerNotes notes) {
		return notes.notes().stream().map(note -> note.seatId() + " " + note.label()).toList();
	}

	@Test
	void aCopyBringsEveryonesCharacterAndSideButTheirOwn() {
		PlayerNotes notes = new PlayerNotes();
		notes.guess(3, character("saint"));
		notes.guess(4, character("monk"));
		notes.take(copy(List.of(), seat(1, "chef", Team.GOOD), seat(2, "spy", Team.EVIL), seat(3, "imp", Team.EVIL), seat(4, null, null)), 2);
		assertEquals(Map.of(1, new Guess(character("chef"), Team.GOOD), 3, new Guess(character("imp"), Team.EVIL), 4, new Guess(character("monk"), null)), notes.guesses(),
			"their own seat is theirs to know, and where the copy says nothing their guess stays");
		notes.guess(1, character("empath"));
		assertEquals(new Guess(character("empath"), null), notes.guesses().get(1), "a guess of their own says nothing of a side again");
	}

	@Test
	void itsReminderTokensTakeThePlaceOfAnEarlierCopysAndTheirOwnStay() {
		PlayerNotes notes = new PlayerNotes();
		notes.add(1, "trust", "");
		notes.take(copy(List.of(), seat(1, "chef", Team.GOOD, new Token(1, "Poisoned", 1, false, "poisoner"), new Token(2, "Accused", 1, true, "")),
			seat(2, "spy", Team.EVIL)), 2);
		assertEquals(List.of("1 trust", "1 Poisoned"), words(notes), "a public one lies on every table already");
		assertEquals("poisoner", notes.notes().get(1).source());
		notes.move(notes.notes().get(1).id(), 3);
		notes.take(copy(List.of(), seat(1, "chef", Team.GOOD), seat(2, "spy", Team.EVIL, new Token(1, "Safe", 2, false, "monk"))), 2);
		assertEquals(List.of("1 trust", "2 Safe"), words(notes));
	}

	@Test
	void itsBluffsTakeThePlaceOfTheirsWhereItHasAny() {
		PlayerNotes notes = new PlayerNotes();
		notes.bluff(0, character("monk"));
		notes.bluff(2, character("saint"));
		notes.take(copy(List.of(), seat(1, "chef", Team.GOOD)), 2);
		assertEquals(Arrays.asList(character("monk"), null, character("saint")), notes.bluffs());
		notes.take(copy(List.of("mayor", "slayer"), seat(1, "chef", Team.GOOD)), 2);
		assertEquals(Arrays.asList(character("mayor"), character("slayer"), null), notes.bluffs());
	}

	@Test
	void withNoRoomForItsTokensNothingOfItIsTaken() {
		PlayerNotes notes = new PlayerNotes();
		for (int i = 0; i < PlayerNotes.MAX_NOTES; i++) {
			notes.add(1, "x");
		}
		GrimoireCopy copy = copy(List.of("mayor"), seat(1, "chef", Team.GOOD, new Token(1, "Poisoned", 1, false, "poisoner")));
		assertThrows(GameRuleException.class, () -> notes.take(copy, 2));
		assertEquals(Map.of(), notes.guesses());
		assertEquals(Arrays.asList(null, null, null), notes.bluffs());
		assertEquals(PlayerNotes.MAX_NOTES, notes.notes().size());
	}

	/** Through the server: only a Grimoire they were sent, and only while they have it. */
	@Test
	void aPlayerCopiesOnlyWhatTheyWereSent() {
		SeatedGame t = SeatedGame.of("tb", "washerwoman", "spy", "chef", "imp", "empath");
		Actor spy = t.players().get(1);
		UUID chef = t.players().get(2).id();
		t.controller().handleAction(t.host(), new Action.AddToken(5, "Poisoned", "poisoner"));
		t.controller().handleAction(t.host(), Action.SendMessage.to(2, Action.Card.of(InfoCard.GRIMOIRE)));
		int message = t.chat().lastState(spy.id()).nightMessages().getFirst().id();
		t.controller().handleAction(t.players().get(2), new Action.CopyToMyGrimoire(message));
		assertEquals("That Grimoire is gone.", t.chat().texts(chef, Line.Kind.ERROR).getLast());
		assertEquals(Map.of(), t.chat().lastState(chef).guesses());

		t.controller().handleAction(spy, new Action.CopyToMyGrimoire(message));
		Snapshot own = t.chat().lastState(spy.id());
		assertEquals("imp", own.guesses().get(4).character().id());
		assertEquals(Team.EVIL, own.guesses().get(4).team());
		assertEquals(List.of("Poisoned"), own.notes().stream().map(Snapshot.Note::label).toList());
		assertTrue(t.chat().received(spy.id(), "It is in your grimoire now."));
		// It stays when the message goes, at dawn.
		t.controller().next(t.host());
		assertEquals(4, t.chat().lastState(spy.id()).guesses().size());
		t.controller().handleAction(spy, new Action.CopyToMyGrimoire(message));
		assertEquals("That Grimoire is gone.", t.chat().texts(spy.id(), Line.Kind.ERROR).getLast());
	}
}
