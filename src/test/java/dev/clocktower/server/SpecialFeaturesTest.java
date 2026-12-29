package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.Bag;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Phase;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.grimoire.Gestures.Does;
import dev.clocktower.snapshot.Snapshot;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a few characters bring to the game's own tools, from the Storyteller's screen to everyone's: votes that count for
 * more, the box of characters with some in it twice or handed to nobody, and the dead's votes given back.
 */
class SpecialFeaturesTest {
	private SeatedGame t;

	@BeforeEach
	void aSquare() {
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "chef", "imp", "empath", "monk", "saint");
	}

	private void die(int seat) {
		t.act(new Action.Kill(seat, true));
	}

	private List<String> ghostVotes() {
		return Gestures.ghostVotesBack(t.state()).stream().map(Gestures.Entry::words).toList();
	}

	private static List<String> menu(Snapshot state) {
		return Gestures.npcMenu(state, state.fabled().getFirst()).stream().map(Gestures.Entry::words).toList();
	}

	// ------------------------------------------------------------ votes

	@Test
	void theNumbersGoOnFromWhatTheVoteHadComeToOnEveryScreen() {
		t.act(new Action.AddToken(2, "Negative Vote", "thief"));
		t.act(new Action.AddToken(5, "3 Votes", "bureaucrat"));
		t.act(new Action.Next());
		t.act(new Action.Nominate(3, 1));
		for (int voter : List.of(2, 5, 6)) {
			t.controller().vote(t.players().get(voter - 1), true);
		}
		assertEquals(0, t.state().vote().counted(), "nothing says so before it is counted");
		t.act(new Action.StartClock(true));
		int each = t.controller().settings().vote().ticksPerPlayer();
		t.ticks(each + 1);
		assertEquals(Map.of(2, -1), t.stateOf(3).voteCounts());
		assertEquals(-1, t.stateOf(3).vote().counted());
		t.ticks(3 * each);
		assertEquals(Map.of(2, -1, 5, 2), t.state().voteCounts());
		t.ticks(400);
		assertNull(t.state().vote());
		assertEquals(Map.of(2, -1, 5, 2, 6, 3), t.stateOf(1).voteCounts(), "they stay until the next nomination");
		assertTrue(t.chat().received(t.player(1), "Notch received 3 votes (4 needed). Nobody is about to die."));
	}

	// ------------------------------------------------------------ the bag

	private static SeatedGame choosing(Path dir, int players) throws Exception {
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("scripts/odd-ones.json"), """
			[{"id": "_meta", "name": "Odd ones"}, "washerwoman", "chef", "empath", "monk", "mayor", "villageidiot", "atheist", "butler", "saint",
			 "poisoner", "spy", "marionette", "imp", "legion", "lilmonsta"]""");
		return SeatedGame.inSetup(ServerData.load(dir), "oddones", players);
	}

	private List<String> dealt() {
		List<String> dealt = new ArrayList<>();
		t.state().seats().forEach(seat -> dealt.add(seat.character().id()));
		Collections.sort(dealt);
		return dealt;
	}

	@Test
	void theBoxKnowsWhatIsOnTheTableWhenItIsOpenedAgain(@TempDir Path dir) throws Exception {
		t = choosing(dir, 8);
		assertEquals(List.of(), Gestures.charactersOnTheTable(t.state()));
		List<String> chosen = List.of("villageidiot", "villageidiot", "villageidiot", "chef", "empath", "saint", "poisoner", "spy", "lilmonsta");
		Bag bag = Gestures.bag(t.state(), chosen);
		assertTrue(bag.isFull());
		assertEquals(2, bag.needed(CharacterType.MINION));
		t.act(new Action.DealChosen(bag.ids()));
		assertEquals(List.of("chef", "empath", "poisoner", "saint", "spy", "villageidiot", "villageidiot", "villageidiot"), dealt());
		assertTrue(t.chat().received(t.host().id(), "Lil' Monsta is in play, and nobody's: one more Minion was dealt."));
		assertEquals(chosen.stream().sorted().toList(), Gestures.charactersOnTheTable(t.state()).stream().sorted().toList());

		// With the Marionette, by its token beside a good player.
		List<String> puppet = List.of("chef", "empath", "monk", "mayor", "washerwoman", "villageidiot", "butler", "marionette", "imp");
		t.act(new Action.DealChosen(puppet));
		assertEquals(puppet.stream().sorted().toList(), Gestures.charactersOnTheTable(t.state()).stream().sorted().toList());
		Snapshot.Seat marionette = t.state().seats().stream().filter(seat -> !seat.tokens().isEmpty()).findFirst().orElseThrow();
		assertEquals("Is The Marionette", marionette.tokens().getFirst().label());
		t.act(new Action.DealChosen(List.of("chef", "empath", "monk", "mayor", "washerwoman", "butler", "poisoner", "imp")));
		assertTrue(t.state().seats().stream().allMatch(seat -> seat.tokens().isEmpty()), "the token goes with the deal");
		assertFalse(t.state().inPlay().contains("lilmonsta"));
	}

	/** (The box keeps what is chosen; what another script doesn't have is not in it.) */
	@Test
	void theBoxForgetsWhatTheNewScriptDoesntHave(@TempDir Path dir) throws Exception {
		t = choosing(dir, 7);
		t.act(new Action.DealChosen(List.of("villageidiot", "villageidiot", "chef", "empath", "monk", "poisoner", "imp")));
		t.act(new Action.UseScript("tb"));
		Bag bag = Gestures.bag(t.state(), Gestures.charactersOnTheTable(t.state()));
		assertEquals(List.of("chef", "empath", "imp", "monk", "poisoner"), bag.ids().stream().sorted().toList());
		assertFalse(bag.isFull());
	}

	@Test
	void eachOfTwoDrunksGetsATokenOfTheirOwn(@TempDir Path dir) throws Exception {
		t = SeatedGame.inSetup(ServerData.builtInOnly(), "tb", 7);
		t.act(new Action.AddFabled("pope"));
		t.act(new Action.DealChosen(List.of("chef", "empath", "monk", "mayor", "washerwoman", "drunk", "drunk", "poisoner", "imp")));
		assertEquals(2, t.state().seats().stream().filter(seat -> !seat.tokens().isEmpty()).count());
		assertEquals(List.of("chef", "drunk", "drunk", "empath", "imp", "mayor", "monk", "poisoner", "washerwoman"),
			Gestures.charactersOnTheTable(t.state()).stream().sorted().toList(), "both are chosen when the box is opened again");
		// Chosen by hand, there is one more of them; without the Pope the token goes from one to the other.
		int townsfolk = t.state().seats().stream().filter(seat -> seat.tokens().isEmpty() && seat.character().type() == CharacterType.TOWNSFOLK)
			.findFirst().orElseThrow().id();
		t.act(new Action.Assign(townsfolk, "drunk"));
		assertEquals(3, t.state().seats().stream().filter(seat -> !seat.tokens().isEmpty()).count());
		t.act(new Action.RemoveFabled("pope"));
		t.act(new Action.Assign(townsfolk, "drunk"));
		assertEquals(List.of(townsfolk), t.state().seats().stream().filter(seat -> !seat.tokens().isEmpty()).map(Snapshot.Seat::id).toList());
	}

	@Test
	void aTableOfTheWrongSizeIsDealtNoRandomCharacters() {
		t = SeatedGame.inSetup(ServerData.builtInOnly(), "tb", 4);
		t.act(new Action.Deal());
		assertEquals("A game needs 5 to 15 players (not counting Travellers), but there are 4.", t.errors().getLast());
		assertTrue(t.state().seats().stream().allMatch(seat -> seat.character() == null));
	}

	/** The Loric of the script that is put away takes the hat along. */
	@Test
	void anotherScriptTakesTheTokensOfTheOldOnesNpcsAway(@TempDir Path dir) throws Exception {
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("scripts/ug.json"), "[{\"id\": \"_meta\", \"name\": \"Ug\"}, \"chef\", \"imp\", \"godofug\"]");
		t = SeatedGame.inSetup(ServerData.load(dir), "ug", 5);
		t.act(new Action.AddToken(2, "Hat", "godofug"));
		t.act(new Action.AddToken(2, "A note", ""));
		t.act(new Action.UseScript("tb"));
		assertEquals(List.of("A note"), t.seat(2).tokens().stream().map(Snapshot.Token::label).toList());
	}

	/** Nobody is handed the Marionette before the game: it is a token beside a good player. */
	@Test
	void theMarionetteIsNobodysOwnCharacterInTheSetup() {
		t = SeatedGame.inSetup(ServerData.builtInOnly(), "tb", 7);
		t.act(new Action.Assign(1, "marionette"));
		assertEquals("The Marionette isn't handed out: give Notch a good character, then choose the Marionette again and its token goes beside them.",
			t.errors().getLast());
		assertNull(t.seat(1).character());
		t.act(new Action.Assign(1, "poisoner"));
		t.act(new Action.Assign(1, "marionette"));
		assertEquals("poisoner", t.seat(1).character().id());
		t.act(new Action.Assign(1, "butler"));
		t.act(new Action.Assign(1, "marionette"));
		assertEquals("butler", t.seat(1).character().id());
		assertEquals("Is The Marionette", t.seat(1).tokens().getFirst().label());
	}

	private Gestures.NightLine line(boolean first, String character) {
		return Gestures.nightLines(t.state(), first).stream().filter(line -> character.equals(line.entry().id())).findFirst().orElseThrow();
	}

	private static List<String> words(Gestures.NightLine line) {
		return line.menu().stream().map(Gestures.Entry::words).toList();
	}

	/** Lil' Monsta is no player's, but one of the characters in play: in the night's order its line is marked, and can be ticked. */
	@Test
	void lilMonstasLineIsTickedLikeAPlayers(@TempDir Path dir) throws Exception {
		t = choosing(dir, 7);
		t.act(new Action.DealChosen(List.of("chef", "washerwoman", "monk", "mayor", "saint", "poisoner", "spy", "lilmonsta")));
		t.controller().start(t.host());
		assertTrue(line(true, "lilmonsta").inPlay());
		assertEquals(List.of(), line(true, "lilmonsta").players());
		assertEquals(List.of("Done", "Remove from the game"), words(line(true, "lilmonsta")));
		Line inTheChat = t.chat().lines(t.host().id()).stream().filter(line -> line.text().startsWith("Lil' Monsta")).reduce((a, b) -> b).orElseThrow();
		assertEquals(List.of("[Done]"), inTheChat.buttons().stream().map(Line.Button::label).toList());
		assertFalse(line(true, "lilmonsta").done());
		t.act(((Does.Send) line(true, "lilmonsta").menu().getFirst().does()).action());
		assertTrue(line(true, "lilmonsta").done());
		assertEquals(List.of("Not done yet", "Remove from the game"), words(line(true, "lilmonsta")));
		assertTrue(line(false, "lilmonsta").inPlay(), "in the other nights' order too");
		assertFalse(line(true, "empath").inPlay());
		assertFalse(Gestures.nightLines(t.stateOf(1), true).stream().anyMatch(Gestures.NightLine::inPlay), "a player's own says nothing of it");
	}

	/** No player has it to be changed for another: it goes from its line, before the game or in it, and only the Storyteller knows. */
	@Test
	void lilMonstaIsTakenOutFromItsLine(@TempDir Path dir) throws Exception {
		t = choosing(dir, 7);
		t.act(new Action.DealChosen(List.of("chef", "washerwoman", "monk", "mayor", "saint", "poisoner", "spy", "lilmonsta")));
		assertEquals(List.of("Remove from the game"), words(line(true, "lilmonsta")));
		assertEquals(List.of("Remove from the game"), words(line(false, "lilmonsta")));
		t.controller().start(t.host());
		t.act(new Action.AddToken(1, "Is The Demon", "lilmonsta"));
		String key = t.state().nightSheet().stream().filter(step -> step.label().equals("Lil' Monsta")).findFirst().orElseThrow().key();
		t.turnTo(t.state().nightSheet().stream().filter(step -> step.key().equals(key)).findFirst().orElseThrow());
		t.chat().clear();
		t.act(((Does.Send) line(true, "lilmonsta").menu().getLast().does()).action());
		assertFalse(t.state().inPlay().contains("lilmonsta"));
		assertEquals(List.of(), words(line(true, "lilmonsta")));
		assertEquals(List.of(), t.seat(1).tokens());
		assertTrue(t.state().nightSheet().stream().anyMatch(Snapshot.SheetStep::current), "the helper goes on");
		assertEquals(List.of("Lil' Monsta is out of the game."), t.chat().texts(t.host().id()));
		assertEquals(List.of(), t.chat().texts(t.player(2)));
	}

	@Test
	void aTravellerIsDealtNothing(@TempDir Path dir) throws Exception {
		t = choosing(dir, 7);
		assertEquals(7, Gestures.playersToDealTo(t.state()));
		t.act(new Action.DealChosen(List.of("chef", "empath", "monk", "mayor", "washerwoman", "poisoner", "imp")));
		t.act(new Action.Assign(3, "thief"));
		assertEquals(6, Gestures.playersToDealTo(t.state()));
		assertFalse(Gestures.charactersOnTheTable(t.state()).contains("thief"));
	}

	// ------------------------------------------------------------ the hat

	/** The number of a token everyone sees says nothing of how many were laid before it. */
	@Test
	void aPublicTokensNumberTellsThePlayersNothing() {
		t.act(new Action.AddToken(1, "Poisoned", "poisoner"));
		t.act(new Action.AddToken(5, "Safe", "monk"));
		t.act(new Action.AddToken(3, "Hat", "godofug"));
		assertEquals(List.of(new Snapshot.Token(1, "Hat", 3, true, "godofug")), ((Snapshot.Player) t.stateOf(2)).publicTokens());
		assertEquals(3, t.seat(3).tokens().getFirst().id(), "the Storyteller's is the game's own");
	}

	// ------------------------------------------------------------ the ghost votes

	@Test
	void theFerrymanGivesTheDeadTheirVotesBackByDay() {
		t.act(new Action.AddFabled("ferryman"));
		assertEquals(List.of("Remove from the game"), menu(t.state()), "at night");
		t.act(new Action.Next());
		die(1);
		die(3);
		assertEquals(List.of(), ghostVotes(), "they have theirs");
		t.act(new Action.TakeGhostVote(1));
		t.act(new Action.TakeGhostVote(3));
		assertEquals(List.of("Give back every ghost vote"), ghostVotes());
		assertEquals(List.of("Give back every ghost vote", "Remove from the game"), menu(t.state()));
		t.act(((Does.Send) Gestures.ghostVotesBack(t.state()).orElseThrow().does()).action());
		assertTrue(t.state().seats().stream().allMatch(Snapshot.Seat::ghost));
		assertEquals(List.of(), ghostVotes());
		t.act(new Action.TakeGhostVote(1));
		t.act(new Action.RemoveFabled("ferryman"));
		assertEquals(List.of(), ghostVotes(), "nobody does that any more");
	}

	@Test
	void anotherFabledsMenuHasNothingOfTheSort() {
		t.act(new Action.AddFabled("angel"));
		t.act(new Action.Next());
		die(1);
		t.act(new Action.TakeGhostVote(1));
		assertEquals(Phase.DAY, t.state().phase());
		assertEquals(List.of("Remove from the game"), menu(t.state()));
	}
}
