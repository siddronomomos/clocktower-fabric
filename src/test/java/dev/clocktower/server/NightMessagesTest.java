package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.grimoire.NightButtons;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightCard;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The night's messages as they go from the Storyteller's screen to the players': several cards in one, the same to several
 * players, all of it checked before any of it goes; what evil learns; and how long a message lasts.
 */
class NightMessagesTest {
	private SeatedGame t = SeatedGame.of("tb", "washerwoman", "poisoner", "spy", "imp", "empath", "magician", "saint");

	private void send(List<Integer> to, Action.Card... cards) {
		t.act(new Action.SendMessage(to, List.of(cards), null));
	}

	private List<NightMessage> of(int seat) {
		return t.stateOf(seat).nightMessages();
	}

	// ------------------------------------------------------------ one message, several cards and players

	@Test
	void severalCardsGoAsOneMessage() {
		t.chat().opened.clear();
		send(List.of(5), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)), Action.Card.of(InfoCard.USE_YOUR_ABILITY));
		assertEquals(1, of(5).size());
		assertEquals(List.of("this_is_the_demon", "use_your_ability"), of(5).getFirst().cards().stream().map(NightCard::card).toList());
		assertEquals("This is the Demon: jeb_. Use your ability?", of(5).getFirst().words());
		assertEquals(1, t.chat().texts(t.player(5), Line.Kind.PRIVATE).stream().filter("This is the Demon: jeb_. Use your ability?"::equals).count(), "one line");
		assertEquals(List.of(t.player(5) + " cards -1"), t.chat().opened);
		assertEquals(of(5), t.seat(5).exchange(), "the Storyteller sees the same");
	}

	@Test
	void theSameGoesToSeveralPlayersAndTheStorytellerReadsItOnce() {
		send(List.of(1, 5, 1), new Action.Card("", List.of(Action.CardItem.word("Good evening"))));
		for (int id : new int[] {1, 5}) {
			assertEquals("Good evening", of(id).getFirst().words());
			assertTrue(t.seat(id).awake());
		}
		assertEquals(1, of(1).size(), "nobody gets it twice");
		assertEquals(List.of(), of(2));
		assertTrue(t.chat().received(t.host().id(), "[to Notch, Dinnerbone] Good evening"));
	}

	/** Each of them is left out of what the others are shown. */
	@Test
	void nobodyIsAmongTheOtherMinionsToThemself() {
		Action.Card others = Action.Card.of(InfoCard.THE_OTHER_MINIONS, Action.CardItem.player(2), Action.CardItem.player(3));
		send(List.of(2, 3), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)), others);
		assertEquals("This is the Demon: jeb_. The other Minions: Papa", of(2).getFirst().words());
		assertEquals("This is the Demon: jeb_. The other Minions: TheOneAndOnly", of(3).getFirst().words());
		send(List.of(2), Action.Card.of(InfoCard.THE_OTHER_MINIONS, Action.CardItem.player(2)));
		assertEquals(1, of(2).size(), "with nobody else on it there is no such card");
	}

	// ------------------------------------------------------------ what is refused

	/** Refused as a whole: nobody gets any of it, and it stays on the Storyteller's screen. */
	private void refused(String why, List<Integer> to, Action.Card... cards) {
		int errors = t.errors().size();
		t.chat().taken.clear();
		send(to, cards);
		assertEquals(errors + 1, t.errors().size(), why);
		assertEquals(why, t.errors().getLast());
		assertEquals(List.of(), t.chat().taken, "it hasn't been taken");
		assertTrue(IntStream.rangeClosed(1, 7).allMatch(id -> of(id).isEmpty()));
	}

	@Test
	void whatCantBeSentIsRefusedBeforeAnyoneGetsIt() {
		Action.Card hello = new Action.Card("", List.of(Action.CardItem.word("Hello")));
		refused("Nobody is to get it.", List.of(), hello);
		refused("There is nothing on it yet.", List.of(1));
		refused("There is nothing on it yet.", List.of(1), new Action.Card("", List.of(Action.CardItem.word("  "))));
		refused("Unknown card \"nonsense\".", List.of(1), hello, new Action.Card("nonsense", List.of()));
		refused("Notch's character doesn't look at the Grimoire.", List.of(3, 1), Action.Card.of(InfoCard.GRIMOIRE));
		refused("The Grimoire goes in a message once.", List.of(3), Action.Card.of(InfoCard.GRIMOIRE), Action.Card.of(InfoCard.GRIMOIRE));
		refused("Angel is a fabled character and can't be given to a player.", List.of(1), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("angel")));
		t.act(new Action.VacateSeat(7));
		refused("Seat 7 is empty.", List.of(1, 7), hello);
	}

	@Test
	void fortyThingsAreTheMost() {
		Action.CardItem[] many = Collections.nCopies(39, Action.CardItem.word("0")).toArray(Action.CardItem[]::new);
		refused("That is too much for one message.", List.of(1), Action.Card.of(InfoCard.YOU_LEARN, many), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		send(List.of(1), Action.Card.of(InfoCard.YOU_LEARN, many));
		assertEquals(39, of(1).getFirst().cards().getFirst().items().size());
		assertEquals(List.of(t.host().id()), t.chat().taken);
	}

	@Test
	void aPlayerAnswersOnlyAMessageAndNotAtLength() {
		Actor notch = t.players().getFirst();
		t.controller().handleAction(notch, new Action.Answer(List.of(Action.CardItem.word("Yes"))));
		assertEquals("The Storyteller hasn't sent you a message tonight.", t.chat().texts(notch.id(), Line.Kind.ERROR).getLast());
		send(List.of(1), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().handleAction(notch, new Action.Answer(Collections.nCopies(13, Action.CardItem.word("Yes"))));
		assertEquals("That answer is too long.", t.chat().texts(notch.id(), Line.Kind.ERROR).getLast());
		assertFalse(t.chat().taken.contains(notch.id()));
		t.controller().handleAction(notch, new Action.Answer(List.of(Action.CardItem.player(2))));
		assertTrue(t.chat().taken.contains(notch.id()));
		assertEquals(NightMessage.From.PLAYER, t.seat(1).exchange().getLast().from());
	}

	// ------------------------------------------------------------ what evil learns

	@Test
	void minionAndDemonInfoAreGivenAsCardsAndTheStorytellerReadsWhatIsUnusual() {
		t.act(new Action.Bluffs(List.of("monk", "chef", "mayor")));
		t.act(new Action.MinionInfo());
		assertEquals("This is the Demon: jeb_, ABCDEFGHIJKLMNOP. The other Minions: Papa", of(2).getLast().words());
		assertTrue(t.chat().received(t.host().id(), "Minion info sent to TheOneAndOnly, Papa. With ABCDEFGHIJKLMNOP (Magician)."));
		t.act(new Action.DemonInfo());
		assertEquals("These are your Minions: TheOneAndOnly, Papa, ABCDEFGHIJKLMNOP. These characters are not in play: Monk, Chef, Mayor", of(4).getLast().words());
		assertEquals(List.of(), of(6), "the Magician is told nothing");
		assertTrue(t.state().seats().stream().noneMatch(Snapshot.Seat::awake), "nobody has to be put to sleep again");
		assertTrue(t.step(NightStep.Kind.MINION_INFO).done() && t.step(NightStep.Kind.DEMON_INFO).done());
	}

	@Test
	void theMarionetteIsLeftOutAndShownToTheDemon() {
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "spy", "imp", "empath", "chef", "saint");
		t.act(new Action.Bluffs(List.of("monk", "butler", "mayor")));
		t.act(new Action.AddToken(5, "Is the Marionette", "marionette"));
		assertTrue(t.chat().received(t.host().id(), "They are evil now, and haven't been told."), t.chat().texts(t.host().id())::toString);
		assertNotEquals(Team.EVIL, t.stateOf(5).me().team());
		t.act(new Action.MinionInfo());
		assertEquals(List.of(), of(5));
		assertEquals("This is the Demon: jeb_. The other Minions: Papa", of(2).getLast().words(), "nobody learns of them");
		t.act(new Action.DemonInfo());
		assertEquals("These are your Minions: TheOneAndOnly, Papa. These characters are not in play: Monk, Butler, Mayor."
			+ " This player is: Dinnerbone, Marionette", of(4).getLast().words());
	}

	@Test
	void withNobodyToTellItSaysSo() {
		t = SeatedGame.of("tb", "washerwoman", "monk", "butler", "imp", "empath", "chef", "saint");
		t.act(new Action.MinionInfo());
		assertTrue(t.chat().received(t.host().id(), "Minion info: there is nobody to tell."));
		assertFalse(t.step(NightStep.Kind.MINION_INFO).done(), "nothing was given");
		// The Demon has no Minions there, and no bluffs are chosen.
		t.act(new Action.DemonInfo());
		t.act(new Action.Confirm(t.state().warning().id()));
		assertTrue(t.chat().received(t.host().id(), "Demon info: there is nothing to tell."), t.chat().texts(t.host().id())::toString);
		assertTrue(t.step(NightStep.Kind.DEMON_INFO).done(), "that was confirmed");
	}

	@Test
	void aPoppyGrowerIsAskedAboutFirst() {
		t = SeatedGame.of("tb", "poppygrower", "poisoner", "spy", "imp", "empath", "chef", "saint");
		t.act(new Action.MinionInfo());
		assertEquals(List.of("Minion and Demon info is normally skipped (Poppy Grower)."), t.state().warning().lines());
		assertEquals(List.of(), of(2));
		t.act(new Action.Confirm(t.state().warning().id()));
		assertEquals(1, of(2).size());
	}

	/** Sent with changes of the Storyteller's own, it is given just the same. */
	@Test
	void evilInfoSentByHandTicksItsStep() {
		t.turnTo(t.step(NightStep.Kind.MINION_INFO));
		send(List.of(2), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("poisoner")));
		assertFalse(t.step(NightStep.Kind.MINION_INFO).done(), "that isn't it");
		send(List.of(2, 3), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)));
		assertTrue(t.step(NightStep.Kind.MINION_INFO).done());
		t.turnTo(t.step(NightStep.Kind.DEMON_INFO));
		send(List.of(4), Action.Card.of(InfoCard.THESE_ARE_YOUR_MINIONS, Action.CardItem.player(2)));
		assertTrue(t.step(NightStep.Kind.DEMON_INFO).done());
	}

	/** The answer that waited was for who they were: it goes, and the character they are told they are has its own. */
	@Test
	void whoeverIsToldAtTheirStepThatTheyAreSomeoneElseHasThatCharactersStepToo() {
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "chef", "imp", "empath", "monk", "saint");
		for (Snapshot.SheetStep before : List.of(t.step(NightStep.Kind.MINION_INFO), t.step(NightStep.Kind.DEMON_INFO), t.step(2))) {
			t.act(new Action.MarkNightStep(before.key(), true));
		}
		assertTrue(t.step(1).current());
		String washerwomans = t.state().pendingInfo().getFirst().text();
		t.act(new Action.Assign(1, "librarian"));
		send(List.of(1), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("librarian")));
		assertTrue(t.step(1).label().startsWith("Librarian"), t.step(1).label());
		assertFalse(t.step(1).done(), t.state().nightSheet()::toString);
		t.turnTo(t.step(1));
		String librarians = t.state().pendingInfo().stream().filter(answer -> answer.seat() == 1).findFirst().orElseThrow().text();
		assertNotEquals(washerwomans, librarians);
	}

	/** Sent by hand it is as given with one click: nobody has to be put to sleep for it. */
	@Test
	void theMinionsSleepAgainOnceTheirInfoIsSentByHand() {
		t.turnTo(t.step(NightStep.Kind.MINION_INFO));
		send(List.of(2, 3), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)));
		assertFalse(t.seat(2).awake());
		assertFalse(t.seat(3).awake());
	}

	/**
	 * What evil learns is sent to the one Minion by hand, and the helper goes on to that Minion's own step: the answer
	 * worked out for it is still to be told.
	 */
	@Test
	void theInfoSentByHandLeavesTheMinionsOwnAnswerWaiting() {
		t = SeatedGame.of("bmr", "sailor", "godfather", "gossip", "zombuul", "pacifist", "fool", "tinker");
		t.act(new Action.MarkNightStep(t.step(1).key(), true));
		t.act(new Action.MarkNightStep(t.step(NightStep.Kind.DEMON_INFO).key(), true));
		t.turnTo(t.step(NightStep.Kind.MINION_INFO));
		send(List.of(2), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)));
		assertTrue(t.step(NightStep.Kind.MINION_INFO).done());
		assertTrue(t.step(2).current(), t.state().nightSheet()::toString);
		assertFalse(t.step(2).done());
		assertEquals(List.of(2), t.state().pendingInfo().stream().map(Snapshot.PendingInfo::seat).toList());
	}

	/** It waited before their info was sent: it waits still. */
	@Test
	void anAnswerThatWaitedAlreadyIsntDroppedByWhatEvilLearns() {
		t = SeatedGame.of("tb", "washerwoman", "spy", "chef", "imp", "empath", "monk", "saint");
		t.turnTo(t.step(2));
		assertEquals(List.of(2), t.state().pendingInfo().stream().map(Snapshot.PendingInfo::seat).toList());
		t.turnTo(t.step(NightStep.Kind.MINION_INFO));
		send(List.of(2), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)));
		assertTrue(t.step(NightStep.Kind.MINION_INFO).done());
		assertFalse(t.step(2).done());
		assertEquals(List.of(2), t.state().pendingInfo().stream().map(Snapshot.PendingInfo::seat).toList());
	}

	/** With no Demon among the players the Minions are shown each other, and that is the step. */
	@Test
	void theOtherMinionsAloneTickTheStepToo(@TempDir Path config) throws Exception {
		t = withLilMonsta(config);
		t.turnTo(t.step(NightStep.Kind.MINION_INFO));
		send(minions(), Action.Card.of(InfoCard.THE_OTHER_MINIONS, minions().stream().map(Action.CardItem::player).toArray(Action.CardItem[]::new)));
		assertTrue(t.step(NightStep.Kind.MINION_INFO).done());
	}

	// ------------------------------------------------------------ Lil' Monsta and Legion

	private static SeatedGame withLilMonsta(Path config) throws Exception {
		Files.createDirectories(config.resolve("scripts"));
		Files.writeString(config.resolve("scripts/evil.json"), """
			[{"id": "_meta", "name": "Evil"}, "washerwoman", "chef", "monk", "mayor", "soldier", "poisoner", "spy", "legion", "lilmonsta"]""");
		SeatedGame game = SeatedGame.inSetup(ServerData.load(config), "evil", 7);
		game.act(new Action.DealChosen(List.of("washerwoman", "chef", "monk", "mayor", "soldier", "poisoner", "spy", "lilmonsta")));
		game.controller().start(game.host());
		return game;
	}

	private List<Integer> minions() {
		return t.state().evilInfo().minions().seats();
	}

	private int holderOf(String character) {
		return t.state().seats().stream().filter(seat -> seat.character().id().equals(character)).findFirst().orElseThrow().id();
	}

	/** Their token is shown with "You are", as the sheet says: they keep their own character, and their own step. */
	@Test
	void whoeverBabysitsLilMonstaIsStillWhoTheyWere(@TempDir Path config) throws Exception {
		t = withLilMonsta(config);
		int poisoner = holderOf("poisoner");
		send(List.of(poisoner), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("lilmonsta")));
		assertEquals("You are: Lil' Monsta", of(poisoner).getLast().words());
		assertEquals("poisoner", t.stateOf(poisoner).me().character().id());
		assertTrue(t.step(poisoner).label().startsWith("Poisoner"), t.step(poisoner).label());
		// Any other character is one they are told they are.
		send(List.of(poisoner), Action.Card.of(InfoCard.YOU_ARE, Action.CardItem.character("spy")));
		assertEquals("spy", t.stateOf(poisoner).me().character().id());
	}

	/** One Minion and no Demon: the helper passes over the step, and turned to, it is only skipped. */
	@Test
	void aStepWithNobodyToTellIsPassedOver() {
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "chef", "monk", "empath", "mayor", "saint");
		assertFalse(t.step(NightStep.Kind.MINION_INFO).wakes());
		assertEquals("nobody to tell", t.step(NightStep.Kind.MINION_INFO).why());
		assertTrue(t.step(2).current(), t.state().nightSheet()::toString);
		t.turnTo(t.step(NightStep.Kind.MINION_INFO));
		assertEquals(List.of("Skip"), NightButtons.of(t.state(), List.of(), null).step().rows().stream().map(NightButtons.Row::left).toList());
		// Nor is there anything to give from the night's order, or from the chat.
		assertEquals(List.of("Done"), Gestures.nightLines(t.state(), true).stream()
			.filter(line -> line.entry().kind() == NightStep.Kind.MINION_INFO).findFirst().orElseThrow().menu().stream().map(Gestures.Entry::words).toList());
		t.chat().clear();
		t.act(new Action.NightOrderToChat());
		Line inTheChat = t.chat().lines(t.host().id()).stream().filter(line -> line.text().startsWith("Minion info")).findFirst().orElseThrow();
		assertEquals("Minion info (nobody to tell)", inTheChat.text());
		assertEquals(List.of(), inTheChat.buttons());
	}

	/** There are no Minions to show them: what Legion learn is who the others are. */
	@Test
	void legionAreShownEachOther() {
		t = SeatedGame.of("tb", "legion", "chef", "legion", "legion", "empath", "legion", "legion");
		t.act(new Action.Bluffs(List.of("monk", "butler", "mayor")));
		t.act(new Action.DemonInfo());
		assertEquals("This is the Demon: Notch, Papa, jeb_, ABCDEFGHIJKLMNOP, Grumm. These characters are not in play: Monk, Butler, Mayor",
			of(3).getLast().words());
		assertEquals(List.of(), of(2));
	}

	/** What is made up for the Lunatic doesn't tell the Demon; nor does what an evil Traveller learns tell the Minions. */
	@Test
	void whatSomeoneElseIsSentTicksNoStepOfEvils() {
		t = SeatedGame.of("tb", "lunatic", "poisoner", "spy", "imp", "empath", "chef", "saint");
		t.controller().addTraveller(t.host(), UUID.randomUUID(), "Tess", "thief", "evil");
		t.turnTo(t.step(NightStep.Kind.MINION_INFO));
		send(List.of(8), Action.Card.of(InfoCard.THIS_IS_THE_DEMON, Action.CardItem.player(4)));
		assertFalse(t.step(NightStep.Kind.MINION_INFO).done());
		t.turnTo(t.step(NightStep.Kind.DEMON_INFO));
		send(List.of(1), Action.Card.of(InfoCard.THESE_ARE_YOUR_MINIONS, Action.CardItem.player(5)), Action.Card.of(InfoCard.NOT_IN_PLAY,
			Action.CardItem.character("monk")));
		assertFalse(t.step(NightStep.Kind.DEMON_INFO).done());
		// An answer sent in the Storyteller's own cards is that player's step, whatever the helper turns to with it.
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "spy", "imp", "empath", "chef", "saint");
		t.act(new Action.MinionInfo());
		t.turnTo(t.step(1));
		assertEquals(1, t.state().pendingInfo().size());
		send(List.of(1), Action.Card.of(InfoCard.THIS_PLAYER_IS, Action.CardItem.player(6), Action.CardItem.character("chef")));
		assertTrue(t.step(1).done());
		assertTrue(t.step(NightStep.Kind.DEMON_INFO).current());
		assertFalse(t.step(NightStep.Kind.DEMON_INFO).done());
	}

	/** Under seven players the Demon learns who the Marionette is, and no more; with no Marionette, all of it, once asked for. */
	@Test
	void whatTheDemonOfASmallGameLearns() {
		t = SeatedGame.of("tb", "washerwoman", "poisoner", "chef", "imp", "empath");
		t.act(new Action.Bluffs(List.of("monk", "butler", "mayor")));
		t.act(new Action.DemonInfo());
		assertEquals(List.of("Minion and Demon info is normally only given with 7 or more players."), t.state().warning().lines());
		t.act(new Action.Confirm(t.state().warning().id()));
		assertEquals("These are your Minions: TheOneAndOnly. These characters are not in play: Monk, Butler, Mayor", of(4).getLast().words());
		t.act(new Action.AddToken(5, "Is the Marionette", "marionette"));
		t.act(new Action.DemonInfo());
		assertEquals("This player is: Dinnerbone, Marionette", of(4).getLast().words());
	}

	/** What is out of the ordinary in it is said wherever it can be given from, before it is. */
	@Test
	void whoIsDifferentInItIsNamedBeforeItIsGiven() {
		String magician = "With ABCDEFGHIJKLMNOP (Magician)";
		assertEquals(List.of(magician), t.step(NightStep.Kind.MINION_INFO).caveats());
		assertEquals("Give Minion info: " + magician, Gestures.giving(t.state(), NightStep.Kind.MINION_INFO));
		assertEquals("Give Demon info: " + magician, Gestures.nightLines(t.state(), true).stream()
			.filter(line -> line.entry().kind() == NightStep.Kind.DEMON_INFO).findFirst().orElseThrow().menu().getFirst().words());
		t.chat().clear();
		t.act(new Action.NightOrderToChat());
		assertTrue(t.chat().received(t.host().id(), "Minion info: " + magician), t.chat().texts(t.host().id())::toString);
		assertEquals(List.of(), t.step(1).caveats());
	}

	/** From the number of a message its player could tell how many the others have had. */
	@Test
	void theNumbersOfAPlayersMessagesAreTheirOwn() {
		send(List.of(2, 3, 4), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		send(List.of(5), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().handleAction(t.players().get(4), new Action.Answer(List.of(Action.CardItem.word("Yes"))));
		send(List.of(2), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals(List.of(1, 2), of(5).stream().map(NightMessage::id).toList());
		assertEquals(List.of(1, 2), of(2).stream().map(NightMessage::id).toList());
		t.next();
		send(List.of(5), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals(3, of(5).getFirst().id(), "and go on after dawn");
	}

	// ------------------------------------------------------------ who a player is told they are

	/** An evil Marionette isn't to know; a Drunk who has turned evil is. */
	@Test
	void aPlayerIsToldNoMoreOfWhoTheyAreThanTheyMayKnow() {
		t = SeatedGame.of("tb", "chef", "poisoner", "spy", "imp", "empath", "washerwoman", "saint");
		t.act(new Action.AddToken(5, "Is the Marionette", "marionette"));
		assertEquals(Team.EVIL, t.seat(5).team());
		assertEquals(t.seat(5).thinksTeam(), t.seat(5).sideToTell(), "there is nothing to tell them");
		t.act(new Action.Assign(5, "monk"));
		t.act(new Action.TellWhoTheyAre(5));
		assertEquals("You are: Good, Monk", of(5).getLast().words());
		assertEquals("monk", t.stateOf(5).me().character().id());
		assertNotEquals(Team.EVIL, t.stateOf(5).me().team());

		t.act(new Action.Assign(1, "drunk"));
		assertEquals(t.seat(1).thinksTeam(), t.seat(1).sideToTell());
		t.act(new Action.SetTeam(1, "evil"));
		assertEquals(Team.GOOD, t.seat(1).thinksTeam());
		assertEquals(Team.EVIL, t.seat(1).sideToTell());
		t.act(new Action.TellWhoTheyAre(1));
		assertEquals("You are: Evil, Chef", of(1).getLast().words());
		assertEquals(Team.EVIL, t.stateOf(1).me().team());
	}

	@Test
	void aDrunkWhoBeginsEvilIsToldSo() {
		t = SeatedGame.inSetup(ServerData.builtInOnly(), "tb", 5);
		List<String> characters = List.of("chef", "poisoner", "washerwoman", "imp", "empath");
		for (int seat = 1; seat <= 5; seat++) {
			t.act(new Action.Assign(seat, characters.get(seat - 1)));
		}
		t.act(new Action.Assign(1, "drunk"));
		t.act(new Action.SetTeam(1, "evil"));
		t.controller().start(t.host());
		assertEquals(Team.EVIL, t.stateOf(1).me().team());
		assertEquals("chef", t.stateOf(1).me().character().id());
	}

	// ------------------------------------------------------------ how long it lasts

	@Test
	void whoeverIsAwayGetsItWhenTheyAreBack() {
		t.controller().playerLeft(t.player(5));
		t.chat().opened.clear();
		send(List.of(1, 5), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertTrue(t.chat().received(t.host().id(), "Not here now: Dinnerbone. It waits for them."));
		t.chat().opened.clear();
		t.controller().playerJoined(t.player(5), "Dinnerbone");
		assertEquals(List.of(t.player(5) + " cards -1"), t.chat().opened);
		assertEquals(1, of(5).size());
		// It is said of whatever is sent, in whatever way.
		t.controller().playerLeft(t.player(3));
		t.act(new Action.MinionInfo());
		assertEquals("Not here now: Papa. It waits for them.", t.chat().texts(t.host().id(), Line.Kind.WARNING).getLast());
		t.controller().playerJoined(t.player(3), "Papa");
		t.chat().opened.clear();
		t.controller().playerLeft(t.player(5));
		t.controller().playerJoined(t.player(5), "Dinnerbone");
		assertEquals(List.of(), t.chat().opened, "once");
		// What was sent in the night is nothing to come back to by day.
		t.controller().playerLeft(t.player(5));
		send(List.of(5), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().next(t.host());
		t.chat().opened.clear();
		t.controller().playerJoined(t.player(5), "Dinnerbone");
		assertEquals(List.of(), t.chat().opened);
	}

	@Test
	void itOpensForWhoeverTakesTheSeat() {
		t.controller().playerLeft(t.player(3));
		send(List.of(3), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.chat().opened.clear();
		UUID lily = UUID.randomUUID();
		t.controller().substitute(t.host(), 3, lily, "Lily");
		assertEquals(List.of(lily + " cards -1"), t.chat().opened);
		// Or for whoever claims it, once it has been emptied.
		t.controller().playerLeft(t.player(5));
		send(List.of(5), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().vacateSeat(t.host(), 5);
		t.chat().opened.clear();
		Actor bo = new Actor(UUID.randomUUID(), "Bo", false);
		t.controller().claimSeat(bo, 5);
		assertEquals(List.of(bo.id() + " cards -1"), t.chat().opened);
	}

	@Test
	void whoeverIsSeatedFromTheLastGameWithoutBeingThereIsAway() {
		t.controller().endGame(t.host());
		t.controller().newGame(t.host(), "tb");
		t.controller().sameSeatsAgain(t.host()); // nobody is online here
		assertFalse(t.seat(3).connected());
		List<String> characters = List.of("chef", "poisoner", "washerwoman", "imp", "empath", "monk", "saint");
		for (int seat = 1; seat <= 7; seat++) {
			t.act(new Action.Assign(seat, characters.get(seat - 1)));
		}
		t.controller().start(t.host());
		send(List.of(3), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals("Not here now: Papa. It waits for them.", t.chat().texts(t.host().id(), Line.Kind.WARNING).getLast());
		t.chat().opened.clear();
		t.controller().playerJoined(t.player(3), "Papa");
		assertEquals(List.of(t.player(3) + " cards -1"), t.chat().opened);
	}

	/** By day it wakes nobody, and is still there until the next dawn. */
	@Test
	void aMessageByDayWakesNobody() {
		t.controller().next(t.host());
		send(List.of(1), new Action.Card("", List.of(Action.CardItem.word("Later"))));
		assertFalse(t.seat(1).awake());
		assertEquals(0, of(1).getFirst().night());
		t.controller().next(t.host());
		send(List.of(1), new Action.Card("", List.of(Action.CardItem.word("Now"))));
		assertEquals(List.of(0, 2), of(1).stream().map(NightMessage::night).toList());
		t.controller().next(t.host());
		assertEquals(List.of(), of(1));
	}

	/** With the game over the night's cards are put away; taken back, the game goes on with them. */
	@Test
	void theGamesEndPutsThemAwayUntilItIsTakenBack() {
		send(List.of(1), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		t.controller().declareWinner(t.host(), "evil", null);
		assertEquals(List.of(), of(1));
		send(List.of(1), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals("The game is over.", t.errors().getLast());
		t.act(new Action.CancelReveal());
		assertEquals(1, of(1).size());
	}

	/** By the time their game is told to open a message, it has it. */
	@Test
	void aMessageIsThereBeforeItOpens() {
		FakeMessenger chat = new FakeMessenger() {
			@Override
			public void open(UUID player, String screen, int seat) {
				super.open(player, screen, seat);
				assertTrue(!screen.equals("cards") || !lastState(player).nightMessages().isEmpty());
			}
		};
		Controller c = new Controller(ServerData.builtInOnly(), chat, new java.util.Random(3), (m, e) -> fail(m, e));
		c.newGame(t.host(), "tb");
		t.players().subList(0, 5).forEach(p -> c.addPlayer(t.host(), p.id(), p.name()));
		c.deal(t.host());
		c.start(t.host());
		c.handleAction(t.host(), Action.SendMessage.to(1, Action.Card.of(InfoCard.MAKE_A_CHOICE)));
		assertTrue(chat.opened.contains(t.player(1) + " cards -1"));
	}

	// ------------------------------------------------------------ what only one character brings

	/** A card a script gives a character: only whoever thinks they are it sees whose it is. */
	@Test
	void aCharactersOwnCardNamesThemOnlyToThemselves(@TempDir Path config) throws Exception {
		Files.createDirectories(config.resolve("scripts"));
		Files.writeString(config.resolve("scripts/own.json"), """
			[{"id": "_meta", "name": "Own cards"},
			 {"id": "savant", "name": "Savant", "team": "townsfolk", "ability": "Visit the Storyteller.",
			  "special": [{"type": "signal", "name": "card", "time": "night", "value": "One of these is true"},
			   {"type": "signal", "name": "player", "time": "night", "value": "Tell me more"}]},
			 "chef", "empath", "poisoner", "imp"]""");
		t = SeatedGame.of(ServerData.load(config), "own", "savant", "poisoner", "chef", "imp", "empath");
		String id = t.seat(1).specialCards().getFirst().card();
		assertEquals(List.of(), t.seat(3).specialCards());
		assertEquals(List.of("Tell me more"), t.chat().lastState(t.player(1)).ownAnswers());
		assertEquals(List.of(), t.chat().lastState(t.player(3)).ownAnswers());
		send(List.of(1, 3), new Action.Card(id, List.of(Action.CardItem.word("Yes"))));
		assertEquals(new NightCard(id, "One of these is true", List.of(Shown.word("Yes"))), of(1).getFirst().cards().getFirst());
		assertEquals(new NightCard("", "One of these is true", List.of(Shown.word("Yes"))), of(3).getFirst().cards().getFirst());
		assertEquals(List.of(), t.errors());
		t.controller().next(t.host());
		assertEquals(List.of(), t.seat(1).specialCards(), "by night only");
	}

	/** The Shugenja's signs, and the General's third answer. */
	@Test
	void theSignsOfOneCharacterAreOffered() {
		t = SeatedGame.of("tb", "shugenja", "poisoner", "general", "imp", "empath");
		assertEquals(List.of("Clockwise", "Anticlockwise"), t.seat(1).ownSigns());
		assertEquals(List.of("Neutral"), t.seat(3).ownSigns());
		assertEquals(List.of(), t.seat(2).ownSigns());
	}

	/** Who looks at the Grimoire: the Spy and the Widow at night, and an Apprentice, who may have the ability of one but doesn't wake for it. */
	@Test
	void whoLooksAtTheGrimoire() {
		t = SeatedGame.of("tb", "washerwoman", "widow", "spy", "imp", "empath");
		t.controller().addTraveller(t.host(), UUID.randomUUID(), "Tess", "apprentice", "evil");
		assertEquals(List.of(2, 3, 6), t.state().seats().stream().filter(Snapshot.Seat::seesGrimoire).map(Snapshot.Seat::id).toList());
		assertEquals(List.of(2, 3), t.state().nightSheet().stream().filter(Snapshot.SheetStep::grimoire).map(Snapshot.SheetStep::seat).sorted().toList());
		t.act(new Action.AddToken(3, "Poisoned", "poisoner"));
		assertEquals(List.of("Poisoned (Poisoner)"), t.seat(3).caveats());
		assertFalse(t.step(6).grimoire());
		t.controller().next(t.host());
		assertTrue(Stream.of(2, 3, 6).noneMatch(id -> t.seat(id).seesGrimoire()), "not by day");
	}

	@Test
	void whoeverPlaysWithoutTheModCantOpenTheGrimoire() {
		t = SeatedGame.of("tb", "washerwoman", "widow", "spy", "imp", "empath");
		t.chat().withoutTheMod.add(t.player(3));
		send(List.of(2, 3), Action.Card.of(InfoCard.GRIMOIRE));
		assertEquals(List.of("Papa's game doesn't have the mod: they can't open the Grimoire."), t.chat().texts(t.host().id(), Line.Kind.WARNING));
		send(List.of(3), Action.Card.of(InfoCard.MAKE_A_CHOICE));
		assertEquals(1, t.chat().texts(t.host().id(), Line.Kind.WARNING).size(), "any other card they read in the chat");
	}
}
