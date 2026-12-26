package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.grimoire.Gestures.Does;
import dev.clocktower.grimoire.Gestures.Entry;
import dev.clocktower.grimoire.Gestures.NightLine;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Line;
import dev.clocktower.server.VoiceGroups;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** What the menus of a grimoire offer, and that the game takes it, in real games. */
class MenusTest {
	private static final String VOTE_ON = "A vote is already in progress.";
	private static final String CLOSE_THE_VOTE = "Close or cancel the current vote first.";
	private static final String BY_DAY_ONLY = "That can only be done during the day.";
	private static final String OVER = "The game is over.";

	// ------------------------------------------------------------ the games

	/** The first day of the seven. */
	private static Table firstDay() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		assertEquals(Phase.DAY, t.state().phase());
		return t;
	}

	/** The seven's game, over on its first night. */
	private static Table afterTheGame() {
		return over(Nights.seven());
	}

	private static Table over(Table t) {
		t.act(new Action.DeclareWinner("evil", null));
		assertEquals(Phase.ENDED, t.state().phase());
		return t;
	}

	/** Before the next game: Alex, the Spy, in seat 1 and Steve, with no character yet, in seat 2. */
	private static Table beforeTheNextGame() {
		Table t = afterTheGame();
		t.act(new Action.NewGame("tb"));
		assertEquals(Phase.SETUP, t.state().phase());
		t.controller().addPlayer(t.host(), UUID.randomUUID(), "Alex");
		t.controller().addPlayer(t.host(), UUID.randomUUID(), "Steve");
		t.act(new Action.Assign(1, "spy"));
		return t;
	}

	/** Alex, the Scapegoat, sits down in the last seat. */
	private static Table withAlex(Table t) {
		t.controller().addTraveller(t.host(), UUID.randomUUID(), "Alex", "scapegoat", "evil");
		return t;
	}

	private static Table acting(Table t, Action... actions) {
		for (Action action : actions) {
			t.act(action);
		}
		return t;
	}

	/** Someone outside the game who opens their grimoire. */
	private static Actor passerby(Table t) {
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		t.controller().requestState(passerby);
		return passerby;
	}

	/** Voice chat that is there, with everyone in this group of it; with none, nobody is in one. */
	private record Voice(Optional<UUID> group) implements VoiceGroups {
		@Override
		public boolean available() {
			return true;
		}

		@Override
		public boolean join(UUID player, String key, String name) {
			return false;
		}

		@Override
		public boolean joinGroup(UUID player, UUID joined) {
			return group.equals(Optional.of(joined));
		}

		@Override
		public void leave(UUID player) {
		}

		@Override
		public Optional<UUID> groupOf(UUID player) {
			return group;
		}

		@Override
		public void removeOwnGroups() {
		}
	}

	// ------------------------------------------------------------ the entries

	private static Entry heading(String words) {
		return new Entry(words, null, false);
	}

	private static Entry opens(String words, Does does) {
		return new Entry(words, does, false);
	}

	private static Entry sends(String words, Action action) {
		return opens(words, new Does.Send(action));
	}

	private static Entry red(String words, Does does) {
		return new Entry(words, does, true);
	}

	private static Entry town() {
		return opens("Town: seats, homes, doors… (3)", new Does.Town());
	}

	private static Entry changeCharacter(int seat) {
		return opens("Change character…", new Does.ChangeCharacter(seat));
	}

	private static Entry nightCard(int seat) {
		return opens("Night card…", new Does.NightCard(seat));
	}

	private static List<Entry> executions(int seat) {
		return List.of(red("Execute (dies)", new Does.Send(new Action.Execute(seat, false, null))),
			sends("Execute (survives)", new Action.Execute(seat, true, null)));
	}

	/** How the Storyteller's menu on a player ends: nobody is followed, and there is no voice chat. */
	private static List<Entry> player(int seat) {
		return List.of(heading("Player"), sends("Follow", new Action.Follow(seat)), opens("Tell…", new Does.Tell(seat)),
			sends("Teleport to them", new Action.TeleportTo(seat)), town(), opens("Substitute…", new Does.Substitute(seat)));
	}

	@SafeVarargs
	private static List<Entry> joined(List<Entry>... parts) {
		List<Entry> all = new ArrayList<>();
		for (List<Entry> part : parts) {
			all.addAll(part);
		}
		return all;
	}

	private static Snapshot.Seat seat(Snapshot state, int id) {
		return state.seats().stream().filter(seat -> seat.id() == id).findFirst().orElseThrow();
	}

	/** The menu of a right click on that seat, in the grimoire of whoever the state is for. */
	private static List<Entry> rightClick(Snapshot state, int seat) {
		return Gestures.seatMenu(state, state.role(), seat(state, seat));
	}

	/** The menu of the player the Storyteller picks up in that seat. */
	private static List<Entry> pickedUp(Table t, int seat) {
		return Gestures.shortMenu(t.state(), seat(t.state(), seat));
	}

	private static Entry entry(List<Entry> menu, String words) {
		return menu.stream().filter(entry -> entry.words().equals(words)).findFirst()
			.orElseThrow(() -> new AssertionError("no " + words + " in " + menu));
	}

	/** What an entry sends to the game; null if it opens something, or is a heading. */
	private static Action sent(Entry entry) {
		return entry.does() == null ? null : sent(entry.does());
	}

	private static Action sent(Does does) {
		return switch (does) {
			case Does.Send(var action) -> action;
			case Does.SendAndPutDown(var action) -> action;
			default -> null;
		};
	}

	// ------------------------------------------------------------ the Storyteller's menus on a player

	@Test
	void theRightClickMenuOnTheFirstNight() {
		Table t = Nights.seven();
		assertEquals(joined(List.of(heading("Character"), changeCharacter(4), sends("Make good", new Action.SetTeam(4, "good")),
			heading("Tonight"), sends("Wake", new Action.Wake(4)), sends("Their ability tonight", new Action.OpenPrompt(4)),
			nightCard(4)), executions(4), List.of(red("Kill", new Does.Ask(4))), player(4)), rightClick(t.state(), 4));
		t.act(new Action.Wake(4));
		t.act(new Action.Follow(4));
		assertEquals(joined(List.of(heading("Character"), changeCharacter(4), sends("Make good", new Action.SetTeam(4, "good")),
			heading("Tonight"), sends("Put to sleep", new Action.Sleep(4)), sends("Their ability tonight", new Action.OpenPrompt(4)),
			nightCard(4)), executions(4), List.of(red("Kill", new Does.Ask(4)), heading("Player"),
			sends("Stop following", new Action.Follow(4))), player(4).subList(2, 6)), rightClick(t.state(), 4));
		assertEquals(sends("Follow", new Action.Follow(3)), fromPlayer(rightClick(t.state(), 3)).get(1), "Papa isn't the one followed");
	}

	/** Notch dies on the first day: their two menus on the second night, and those of Papa, who is awake. */
	@Test
	void theMenusOfTheDeadAndOfTheLivingOnTheSecondNight() {
		Table t = acting(firstDay(), new Action.Kill(1, false), new Action.Next(), new Action.Wake(3));
		assertEquals(Phase.NIGHT, t.state().phase());
		Entry evil = sends("Make evil", new Action.SetTeam(1, "evil"));
		Entry vote = sends("Mark ghost vote used", new Action.TakeGhostVote(1));
		assertEquals(joined(List.of(heading("Character"), changeCharacter(1), evil, heading("Tonight"), sends("Wake", new Action.Wake(1)),
			sends("Their ability tonight", new Action.OpenPrompt(1)), nightCard(1)), executions(1),
			List.of(sends("Revive", new Action.Revive(1, false)), vote), player(1)), rightClick(t.state(), 1));
		assertEquals(List.of(nightCard(1), changeCharacter(1), evil, vote), pickedUp(t, 1));
		evil = sends("Make evil", new Action.SetTeam(3, "evil"));
		assertEquals(joined(List.of(heading("Character"), changeCharacter(3), evil, heading("Tonight"),
			sends("Put to sleep", new Action.Sleep(3)), sends("Their ability tonight", new Action.OpenPrompt(3)), nightCard(3)),
			executions(3), List.of(red("Kill", new Does.Ask(3))), player(3)), rightClick(t.state(), 3));
		assertEquals(List.of(nightCard(3), changeCharacter(3), evil), pickedUp(t, 3));
	}

	/** Only the Spy looks at the Grimoire among the seven: it is shown from their menu, and taken away again there. */
	@Test
	void theGrimoireIsShownToTheSpyAndTakenAway() {
		Table t = Nights.seven();
		List<Entry> start = joined(List.of(heading("Character"), changeCharacter(2), sends("Make good", new Action.SetTeam(2, "good")),
			heading("Tonight"), sends("Wake", new Action.Wake(2)), sends("Their ability tonight", new Action.OpenPrompt(2)),
			nightCard(2)), executions(2), List.of(red("Kill", new Does.Ask(2))), player(2).subList(0, 3));
		Entry show = sends("Show the Grimoire", new Action.ShowGrimoire(2, false));
		Entry takeAway = sends("Take the Grimoire away", new Action.ShowGrimoire(2, true));
		assertEquals(joined(start, List.of(show), player(2).subList(3, 6)), rightClick(t.state(), 2));
		assertEquals(show, pickedUp(t, 2).getLast());
		t.act(sent(show));
		assertEquals(joined(start, List.of(takeAway), player(2).subList(3, 6)), rightClick(t.state(), 2));
		assertEquals(takeAway, pickedUp(t, 2).getLast());
		t.act(sent(takeAway));
		assertEquals(show, pickedUp(t, 2).getLast());
	}

	@Test
	void theRightClickMenuByDay() {
		Table t = firstDay();
		List<Entry> start = List.of(heading("Character"), changeCharacter(1), sends("Make evil", new Action.SetTeam(1, "evil")),
			heading("Today"), nightCard(1), sends("Day ability…", new Action.OpenPrompt(1)),
			sends("Nominates themselves", new Action.Nominate(1, 1)), opens("Calls for an exile…", new Does.CallForExile(1)));
		List<Entry> end = joined(executions(1), List.of(red("Kill", new Does.Send(new Action.Kill(1, false)))), player(1));
		assertEquals(joined(start, List.of(sends("Mark for execution", new Action.Mark(1))), end), rightClick(t.state(), 1));
		t.act(new Action.Mark(1));
		assertEquals(joined(start, List.of(sends("Clear the mark", new Action.Mark(null))), end), rightClick(t.state(), 1));
		assertEquals(new Does.Send(new Action.Mark(2)), entry(rightClick(t.state(), 2), "Mark for execution").does());
	}

	@Test
	void theRightClickMenuOfTheDead() {
		Table t = acting(firstDay(), new Action.Kill(1, false));
		List<Entry> start = joined(List.of(heading("Character"), changeCharacter(1), sends("Make evil", new Action.SetTeam(1, "evil")),
			heading("Today"), nightCard(1), sends("Day ability…", new Action.OpenPrompt(1)),
			sends("Nominates themselves", new Action.Nominate(1, 1)), opens("Calls for an exile…", new Does.CallForExile(1)),
			sends("Mark for execution", new Action.Mark(1))), executions(1), List.of(sends("Revive", new Action.Revive(1, false))));
		assertEquals(joined(start, List.of(sends("Mark ghost vote used", new Action.TakeGhostVote(1))), player(1)),
			rightClick(t.state(), 1));
		t.act(new Action.TakeGhostVote(1));
		assertEquals(joined(start, List.of(sends("Give back ghost vote", new Action.GiveGhostVote(1))), player(1)),
			rightClick(t.state(), 1));
	}

	/** Before the game nothing is shown to the Spy yet, and even a Traveller is removed: nobody leaves a game not begun. */
	@Test
	void theRightClickMenuBeforeTheGame() {
		Table t = withAlex(beforeTheNextGame());
		assertTrue(((Snapshot.StorytellerSeat) seat(t.state(), 1)).seesGrimoire(), "the Spy looks at the Grimoire");
		assertNotNull(seat(t.state(), 3).traveller(), "a Traveller");
		assertEquals(before(1, "good"), rightClick(t.state(), 1));
		assertNull(seat(t.state(), 2).team(), "no character yet");
		assertEquals(before(2, "evil"), rightClick(t.state(), 2));
		assertEquals(before(3, "good"), rightClick(t.state(), 3));
	}

	/** The Storyteller's right-click menu on a player before the game, who can be made of that alignment. */
	private static List<Entry> before(int seat, String other) {
		return joined(List.of(heading("Character"), changeCharacter(seat), sends("Make " + other, new Action.SetTeam(seat, other))),
			player(seat), List.of(red("Remove from game", new Does.SendAndPutDown(new Action.RemovePlayer(seat)))));
	}

	@Test
	void theMenuOfAnEmptySeat() {
		Table t = beforeTheNextGame();
		t.act(new Action.AddSeat());
		int empty = t.state().seats().stream().filter(seat -> seat.empty()).findFirst().orElseThrow().id();
		assertEquals(List.of(heading("Empty seat"), opens("Seat a player here…", new Does.SeatSomeone(empty)), changeCharacter(empty),
			town(), red("Remove from game", new Does.SendAndPutDown(new Action.RemovePlayer(empty)))), rightClick(t.state(), empty));
		t = acting(Nights.seven(), new Action.VacateSeat(3));
		assertEquals(List.of(heading("Empty seat"), opens("Seat a player here…", new Does.SeatSomeone(3)), town()),
			rightClick(t.state(), 3));
	}

	@Test
	void theRightClickMenuAfterTheGame() {
		assertEquals(joined(List.of(heading("Character"), changeCharacter(5), sends("Make evil", new Action.SetTeam(5, "evil")),
			heading("Game"), nightCard(5)), executions(5), List.of(red("Kill", new Does.Send(new Action.Kill(5, false)))), player(5)),
			rightClick(afterTheGame().state(), 5));
	}

	@Test
	void theRightClickMenuOfATravellerWithVoiceChat() {
		Table t = withAlex(firstDay());
		t.controller().attachVoice(new Voice(Optional.empty()));
		t.act(new Action.StartNominations());
		assertTrue(t.state().voice(), "voice chat is there");
		assertEquals(joined(player(8).subList(0, 5), List.of(sends("Join their voice group", new Action.JoinVoiceGroup(8)),
			opens("Let someone into their group…", new Does.LetIntoGroup(8)), opens("Substitute…", new Does.Substitute(8)),
			sends("Traveller leaves", new Action.TravellerLeaves(8)))), fromPlayer(rightClick(t.state(), 8)));
		assertEquals(joined(player(1).subList(0, 5), List.of(sends("Join their voice group", new Action.JoinVoiceGroup(1)),
			opens("Let someone into their group…", new Does.LetIntoGroup(1)), opens("Substitute…", new Does.Substitute(1)))),
			fromPlayer(rightClick(t.state(), 1)));
	}

	/** The rest of a menu, from its heading "Player". */
	private static List<Entry> fromPlayer(List<Entry> menu) {
		return menu.subList(menu.indexOf(heading("Player")), menu.size());
	}

	@Test
	void theMenuOfAPlayerPickedUp() {
		Entry evil = sends("Make evil", new Action.SetTeam(5, "evil"));
		Table t = Nights.seven();
		assertEquals(List.of(nightCard(5), changeCharacter(5), evil), pickedUp(t, 5));
		assertEquals(List.of(nightCard(2), changeCharacter(2), sends("Make good", new Action.SetTeam(2, "good")),
			sends("Show the Grimoire", new Action.ShowGrimoire(2, false))), pickedUp(t, 2));

		t = acting(firstDay(), new Action.Kill(1, false));
		assertEquals(List.of(changeCharacter(5), evil, opens("Nominates themselves", new Does.SendAndPutDown(new Action.Nominate(5, 5)))),
			pickedUp(t, 5));
		assertEquals(List.of(changeCharacter(1), sends("Make evil", new Action.SetTeam(1, "evil")),
			opens("Nominates themselves", new Does.SendAndPutDown(new Action.Nominate(1, 1))),
			sends("Mark ghost vote used", new Action.TakeGhostVote(1))), pickedUp(t, 1));
		t.act(new Action.TakeGhostVote(1));
		assertEquals(sends("Give back ghost vote", new Action.GiveGhostVote(1)), pickedUp(t, 1).getLast());

		t = over(acting(firstDay(), new Action.Kill(1, false)));
		assertEquals(List.of(changeCharacter(1), sends("Make evil", new Action.SetTeam(1, "evil")),
			sends("Mark ghost vote used", new Action.TakeGhostVote(1))), pickedUp(t, 1));

		t = beforeTheNextGame();
		assertEquals(List.of(changeCharacter(1), sends("Make good", new Action.SetTeam(1, "good"))), pickedUp(t, 1));
	}

	@Test
	void duringAVoteOnlyTheRightClickMenuHasNominatesThemselves() {
		Table t = acting(firstDay(), new Action.Nominate(1, 3));
		assertNotNull(t.state().vote(), "a vote is on");
		Entry evil = sends("Make evil", new Action.SetTeam(5, "evil"));
		assertEquals(joined(List.of(heading("Character"), changeCharacter(5), evil, heading("Today"), nightCard(5),
			sends("Day ability…", new Action.OpenPrompt(5)), sends("Nominates themselves", new Action.Nominate(5, 5)),
			opens("Calls for an exile…", new Does.CallForExile(5)), sends("Mark for execution", new Action.Mark(5))), executions(5),
			List.of(red("Kill", new Does.Send(new Action.Kill(5, false)))), player(5)), rightClick(t.state(), 5));
		assertEquals(List.of(changeCharacter(5), evil), pickedUp(t, 5));
		t.act(new Action.CancelVote());
		assertNull(t.state().vote(), "the vote is cancelled");
		assertEquals(sends("Nominates themselves", new Action.Nominate(5, 5)), entry(rightClick(t.state(), 5), "Nominates themselves"));
		assertEquals("Nominates themselves", pickedUp(t, 5).getLast().words());
	}

	// ------------------------------------------------------------ a player's menu, and an onlooker's

	@Test
	void aPlayersMenu() {
		Table t = Nights.seven();
		Actor notch = t.players().getFirst();
		assertEquals(List.of(opens("Add a reminder token…", new Does.AddToken(1))), rightClick(t.sent().latest(notch.id()), 1),
			"their own seat");
		List<Entry> noGuess = List.of(opens("Guess their character…", new Does.Ask(3)), opens("Add a reminder token…", new Does.AddToken(3)));
		assertEquals(noGuess, rightClick(t.sent().latest(notch.id()), 3));
		t.controller().handleAction(notch, new Action.Guess(3, "imp"));
		List<Entry> guessed = rightClick(t.sent().latest(notch.id()), 3);
		Entry clear = sends("Clear guess", new Action.Guess(3, null));
		assertEquals(List.of(noGuess.getFirst(), clear, noGuess.getLast()), guessed);
		t.controller().handleAction(notch, sent(clear));
		assertEquals(noGuess, rightClick(t.sent().latest(notch.id()), 3));
		t.act(new Action.Next());
		assertEquals(Phase.DAY, t.sent().latest(notch.id()).phase());
		assertEquals(noGuess, rightClick(t.sent().latest(notch.id()), 3), "by day");
	}

	@Test
	void anOnlookersMenu() {
		Table t = Nights.seven();
		Actor passerby = passerby(t);
		List<Entry> follow = List.of(sends("Follow", new Action.Follow(3)));
		assertEquals(follow, rightClick(t.sent().latest(passerby.id()), 3));
		t.controller().handleAction(passerby, sent(follow.getFirst()));
		List<Entry> stop = List.of(sends("Stop following", new Action.Follow(3)));
		assertEquals(stop, rightClick(t.sent().latest(passerby.id()), 3));
		assertEquals("Follow", rightClick(t.sent().latest(passerby.id()), 4).getFirst().words(), "jeb_ isn't the one followed");
		t.controller().handleAction(passerby, sent(stop.getFirst()));
		assertEquals(follow, rightClick(t.sent().latest(passerby.id()), 3));
	}

	@Test
	void anOnlookerTakesAnEmptySeatFromItsMenu() {
		Table t = beforeTheNextGame();
		t.act(new Action.AddSeat());
		Actor passerby = passerby(t);
		Snapshot state = t.sent().latest(passerby.id());
		int empty = state.seats().stream().filter(seat -> seat.empty()).findFirst().orElseThrow().id();
		List<Entry> menu = rightClick(state, empty);
		assertEquals(List.of(sends("Take this seat", new Action.ClaimSeat(empty))), menu);
		t.controller().handleAction(passerby, sent(menu.getFirst()));
		assertEquals(Snapshot.Role.PLAYER, t.sent().latest(passerby.id()).role());
		assertEquals(empty, t.sent().latest(passerby.id()).seatId());
	}

	// ------------------------------------------------------------ the lines of a night's order

	/** The line of a character in one of the state's two orders. */
	private static NightLine line(Snapshot state, boolean first, String character) {
		return Gestures.nightLines(state, first).stream().filter(line -> character.equals(line.entry().id())).findFirst().orElseThrow();
	}

	/** The line of a marker of the first night: dusk, the Minion or Demon info, dawn. */
	private static NightLine line(Snapshot state, NightStep.Kind marker) {
		return Gestures.nightLines(state, true).stream().filter(line -> line.entry().kind() == marker).findFirst().orElseThrow();
	}

	private static List<Integer> seats(NightLine line) {
		return line.players().stream().map(Snapshot.Seat::id).toList();
	}

	@Test
	void theMenusOfTheFirstNightsLines() {
		Table t = Nights.seven();
		Snapshot state = t.state();
		NightLine dawn = line(state, NightStep.Kind.DAWN);
		assertEquals(List.of(sends("Done", new Action.MarkNightStep(t.step(NightStep.Kind.DAWN), true))), dawn.menu());
		assertFalse(dawn.asleep());
		assertEquals(List.of(sends("Give Minion info", new Action.MinionInfo()),
			sends("Done", new Action.MarkNightStep(t.step(NightStep.Kind.MINION_INFO), true))),
			line(state, NightStep.Kind.MINION_INFO).menu());
		assertEquals(List.of(sends("Give Demon info", new Action.DemonInfo()),
			sends("Done", new Action.MarkNightStep(t.step(NightStep.Kind.DEMON_INFO), true))),
			line(state, NightStep.Kind.DEMON_INFO).menu());
		assertEquals(List.of(5), seats(line(state, true, "empath")));
		assertEquals(List.of(heading("Dinnerbone"), nightCard(5), sends("Their ability tonight", new Action.OpenPrompt(5)),
			sends("Teleport to them", new Action.TeleportTo(5)), sends("Done", new Action.MarkNightStep("character:5:empath", true))),
			line(state, true, "empath").menu());
		NightLine chef = line(state, true, "chef");
		assertEquals(List.of(), chef.players(), "nobody has the Chef");
		assertEquals(List.of(), chef.menu());
		assertFalse(chef.done());
		assertFalse(chef.asleep());
	}

	/** A line's last entry ticks it, and once ticked it takes the tick back. */
	@Test
	void aLinesTickIsTakenBothWays() {
		Table t = Nights.seven();
		for (boolean done : new boolean[] {false, true, false}) {
			NightLine line = line(t.state(), NightStep.Kind.DAWN);
			assertEquals(done, line.done());
			Entry tick = line.menu().getLast();
			assertEquals(done ? "Not done yet" : "Done", tick.words());
			t.act(sent(tick));
		}
	}

	/** The Washerwoman's answer is sent and her step turned back to: it stays ticked. */
	@Test
	void aDoneStepKeepsItsTickWhileTheHelperIsOnIt() {
		Snapshot state = Nights.aSentStepTurnedBackTo().state();
		NightLine line = line(state, true, "washerwoman");
		assertEquals(1, line.steps().size());
		assertTrue(line.steps().getFirst().done());
		assertTrue(line.steps().getFirst().current(), "the helper is on it");
		assertTrue(line.done());
	}

	/** The first night of the seven with a second Empath, in seat 3, who has been told. */
	private static Table twoEmpaths() {
		return acting(Nights.seven(), new Action.Assign(3, "empath"),
			new Action.ShowCard(3, "you_are", List.of(Action.CardItem.character("empath"))));
	}

	@Test
	void aLineOfTwoPlayersIsTickedWhenBothAreDone() {
		Table t = twoEmpaths();
		NightLine both = line(t.state(), true, "empath");
		assertEquals(List.of(3, 5), seats(both));
		assertEquals(List.of("Papa", "Night card…", "Their ability tonight", "Teleport to them", "Done", "Dinnerbone", "Night card…",
			"Their ability tonight", "Teleport to them", "Done"), both.menu().stream().map(Entry::words).toList());
		assertFalse(both.done());
		t.act(new Action.MarkNightStep("character:3:empath", true));
		assertFalse(line(t.state(), true, "empath").done(), "one of the two");
		t.act(new Action.MarkNightStep("character:5:empath", true));
		assertTrue(line(t.state(), true, "empath").done());
	}

	@Test
	void aLineOfTwoPlayersIsGreyWhenNeitherWakes() {
		Table t = twoEmpaths();
		assertFalse(line(t.state(), true, "empath").asleep());
		t.act(new Action.Kill(5, true));
		assertFalse(line(t.state(), true, "empath").asleep(), "Papa still wakes");
		t.act(new Action.Kill(3, true));
		assertTrue(line(t.state(), true, "empath").asleep());
	}

	/**
	 * The Empath is made the Chef and not told: they are on the line of the one they are and of the one they believe, and
	 * both lines have their step.
	 */
	@Test
	void aLineHasThePlayersWhoBelieveTheyHaveTheCharacter() {
		Table t = acting(Nights.seven(), new Action.Assign(5, "chef"));
		assertEquals("empath", seat(t.state(), 5).believes().id());
		NightLine chef = line(t.state(), true, "chef");
		NightLine empath = line(t.state(), true, "empath");
		assertEquals(List.of(5), seats(chef));
		assertEquals(List.of(5), seats(empath));
		assertEquals(List.of(5), chef.steps().stream().map(Snapshot.SheetStep::seat).toList());
		assertEquals(chef.steps(), empath.steps());
	}

	/** Tonight's order has a step for the Angel, who is no player: it is on no line, nor has the Angel's line a menu. */
	@Test
	void aFabledsStepIsOnNoLine() {
		Snapshot state = Nights.aFabledsLine().state();
		String step = NightStep.characterKey(-1, "angel");
		assertTrue(state.nightSheet().stream().anyMatch(s -> s.key().equals(step)));
		assertTrue(Gestures.nightLines(state, true).stream().flatMap(line -> line.steps().stream()).noneMatch(s -> s.key().equals(step)));
		assertEquals(List.of(), line(state, true, "angel").menu());
	}

	/** The Imp kills on the other nights: they have no line in the first night's order. */
	@Test
	void eachNightHasItsOwnOrder() {
		Table t = Nights.seven();
		for (Phase phase : List.of(Phase.FIRST_NIGHT, Phase.DAY, Phase.NIGHT)) {
			assertEquals(phase, t.state().phase());
			assertTrue(Gestures.nightLines(t.state(), true).stream().noneMatch(line -> "imp".equals(line.entry().id())));
			assertEquals(List.of(4), seats(line(t.state(), false, "imp")));
			t.act(new Action.Next());
		}
	}

	private static boolean hasSteps(Snapshot state, boolean first) {
		return Gestures.nightLines(state, first).stream().anyMatch(line -> !line.steps().isEmpty());
	}

	@Test
	void onlyTonightsOrderHasSteps() {
		Table t = Nights.seven();
		assertTrue(hasSteps(t.state(), true), "the first night");
		assertFalse(hasSteps(t.state(), false));
		t.act(new Action.Next());
		assertFalse(hasSteps(t.state(), true), "the day");
		assertFalse(hasSteps(t.state(), false));
		t.act(new Action.Next());
		assertEquals(Phase.NIGHT, t.state().phase());
		assertFalse(hasSteps(t.state(), true));
		assertTrue(hasSteps(t.state(), false), "the second night");
	}

	/** In a player's own grimoire each night's order is the script's, whatever the Storyteller has done of it. */
	@Test
	void noPlayersNightOrderSaysWhoOrWhatIsDone() {
		Table t = Nights.seven();
		for (Phase phase : List.of(Phase.FIRST_NIGHT, Phase.DAY, Phase.NIGHT)) {
			for (Actor player : t.players()) {
				Snapshot own = t.sent().latest(player.id());
				assertEquals(phase, own.phase());
				for (boolean first : new boolean[] {true, false}) {
					List<NightLine> lines = Gestures.nightLines(own, first);
					assertFalse(lines.isEmpty(), player.name() + " has an order");
					assertTrue(lines.stream().allMatch(line -> line.players().isEmpty() && line.steps().isEmpty()), player.name());
				}
			}
			t.act(new Action.Next());
		}
	}

	@Test
	void theShownGrimoiresNightOrderHasThePlayersButNotTheSteps() {
		Table t = acting(Nights.seven(), new Action.ShowGrimoire(2, false));
		Snapshot own = t.sent().latest(t.players().get(1).id());
		Snapshot shown = own.grimoire().seenWith(own);
		assertEquals(List.of(5), seats(line(shown, true, "empath")));
		assertFalse(hasSteps(shown, true));
	}

	@Test
	void anOnlookerHasNoNightOrder() {
		Table t = Nights.seven();
		Snapshot state = t.sent().latest(passerby(t).id());
		assertEquals(List.of(), Gestures.nightLines(state, true));
		assertEquals(List.of(), Gestures.nightLines(state, false));
	}

	// ------------------------------------------------------------ the game takes what the menus offer

	/** With a vote open a nomination is refused, "Do it anyway" or not, and the vote goes on. */
	@Test
	void duringAVoteTheGameRefusesANomination() {
		Table t = acting(firstDay(), new Action.Nominate(1, 3));
		t.act(new Action.Nominate(7, 7));
		assertNull(t.state().warning(), "no warning: it is refused at once");
		assertRefused(t);
		t.act(new Action.Nominate(1, 1));
		assertNotNull(t.state().warning(), "Notch has nominated today");
		t.act(new Action.Confirm(t.state().warning().id()));
		assertRefused(t);
		assertEquals(1, t.state().vote().nominator());
		assertEquals(3, t.state().vote().nominee());
	}

	private static void assertRefused(Table t) {
		Line last = t.sent().lines(t.host().id()).getLast();
		assertEquals(Line.Kind.ERROR, last.kind());
		assertEquals(VOTE_ON, last.text());
	}

	/**
	 * A moment of a game: the words of everything the menus and keys send in it, and which of them the game refuses, with
	 * what it says.
	 */
	private record Moment(String name, Supplier<Table> game, Set<String> offered, Map<String, String> refused) {
	}

	/** What is sent from the Storyteller's menus and keys in every moment of the seven's game, and these. */
	private static Set<String> andInEveryMoment(String... words) {
		Set<String> all = new TreeSet<>(List.of("Make good", "Make evil", "Execute (dies)", "Execute (survives)", "Follow",
			"Show the Grimoire", "Teleport to them", "Recall to the town square"));
		all.addAll(List.of(words));
		return all;
	}

	/** The game says why; the rows stay, as the way to that line. */
	private static List<Moment> moments() {
		Map<String, String> atNight = Map.of("Execute (dies)", BY_DAY_ONLY, "Execute (survives)", BY_DAY_ONLY);
		Map<String, String> inAVote = Map.of("Nominates themselves", VOTE_ON, "Execute (dies)", CLOSE_THE_VOTE,
			"Execute (survives)", CLOSE_THE_VOTE);
		Map<String, String> inAnExile = new LinkedHashMap<>(inAVote);
		inAnExile.put("Traveller leaves", "Finish or cancel the current vote first.");
		Map<String, String> after = new LinkedHashMap<>(atNight);
		List.of("Make good", "Make evil", "Kill", "Revive", "Mark ghost vote used", "Give back ghost vote", "Traveller leaves")
			.forEach(words -> after.put(words, OVER));
		// Notch and Dinnerbone dead, Dinnerbone's ghost vote spent.
		Action[] twoDead = {new Action.Kill(1, false), new Action.Kill(5, false), new Action.TakeGhostVote(5)};
		return List.of(
			new Moment("before the game", () -> acting(beforeTheNextGame(), new Action.AddSeat()),
				Set.of("Make good", "Make evil", "Follow", "Teleport to them", "Remove from game", "Recall to the town square"), Map.of()),
			new Moment("the first night", Nights::seven, andInEveryMoment("Wake", "Their ability tonight", "Give Minion info",
				"Give Demon info", "Done", "Go to the day"), atNight),
			new Moment("the second night, with a Traveller, everyone in one voice group", () -> {
				Table t = acting(acting(withAlex(firstDay()), twoDead), new Action.Next(), new Action.Wake(3));
				t.controller().attachVoice(new Voice(Optional.of(UUID.randomUUID())));
				return acting(t, new Action.MarkNightStep(t.step(NightStep.Kind.DUSK), true));
			}, andInEveryMoment("Wake", "Put to sleep", "Their ability tonight", "Revive", "Mark ghost vote used", "Give back ghost vote",
				"Join their voice group", "Traveller leaves", "Done", "Not done yet", "Go to the day"), atNight),
			new Moment("the first day, nobody in a voice group", () -> {
				Table t = acting(firstDay(), new Action.Mark(3));
				t.controller().attachVoice(new Voice(Optional.empty()));
				return t;
			}, andInEveryMoment("Day ability…", "Nominates themselves", "Mark for execution", "Clear the mark", "Kill",
				"Join their voice group", "Go to the night"), Map.of("Join their voice group", "Notch isn't in a voice group.")),
			new Moment("a vote", () -> acting(acting(firstDay(), twoDead), new Action.Nominate(2, 3)),
				andInEveryMoment("Day ability…", "Nominates themselves", "Mark for execution", "Kill", "Revive", "Mark ghost vote used",
					"Give back ghost vote"), inAVote),
			new Moment("a Traveller's day", () -> withAlex(firstDay()), andInEveryMoment("Day ability…", "Nominates themselves",
				"Mark for execution", "Kill", "Traveller leaves", "Go to the night"), Map.of()),
			new Moment("the vote on an exile", () -> acting(withAlex(firstDay()), new Action.CallForExile(3, 8)),
				andInEveryMoment("Day ability…", "Nominates themselves", "Mark for execution", "Kill", "Traveller leaves"), inAnExile),
			new Moment("after the game", () -> over(acting(withAlex(firstDay()), twoDead)), andInEveryMoment("Kill", "Revive",
				"Mark ghost vote used", "Give back ghost vote", "Traveller leaves"), after));
	}

	/**
	 * In each moment, everything the Storyteller's menus and keys send, the first of each wording: acted on a game played
	 * to that moment, with "Do it anyway" pressed if the game warns first, it is taken, but for what the moment says.
	 */
	@Test
	void theGameTakesWhatTheMenusOffer() {
		for (Moment moment : moments()) {
			Map<String, Action> offered = offered(played(moment).state());
			assertEquals(moment.offered(), offered.keySet(), moment.name());
			Map<String, String> refused = new LinkedHashMap<>();
			offered.forEach((words, action) -> {
				String why = refusal(played(moment), action);
				if (why != null) {
					refused.put(words, why);
				}
			});
			assertEquals(moment.refused(), refused, moment.name());
		}
	}

	private static Table played(Moment moment) {
		Table t = moment.game().get();
		// (Someone away from their seat is teleported to in the circle.)
		t.controller().setCircle(t.host(), "minecraft:overworld", 0, 64, 0);
		return t;
	}

	private static Map<String, Action> offered(Snapshot state) {
		List<Entry> entries = new ArrayList<>();
		for (Snapshot.Seat seat : state.seats()) {
			entries.addAll(Gestures.seatMenu(state, state.role(), seat));
			entries.addAll(Gestures.shortMenu(state, seat));
		}
		for (boolean first : new boolean[] {true, false}) {
			Gestures.nightLines(state, first).forEach(line -> entries.addAll(line.menu()));
		}
		Gestures.keys(state, false).forEach(key -> entries.add(new Entry(key.row(), key.does(), false)));
		Map<String, Action> offered = new LinkedHashMap<>();
		for (Entry entry : entries) {
			Action action = sent(entry);
			if (action != null) {
				offered.putIfAbsent(entry.words(), action);
			}
		}
		return offered;
	}

	/** What the game says when it refuses this, "Do it anyway" pressed if it warns first; null if it takes it. */
	private static String refusal(Table t, Action action) {
		int before = t.sent().lines(t.host().id()).size();
		t.act(action);
		Snapshot.Warning warning = t.state().warning();
		if (warning != null) {
			t.act(new Action.Confirm(warning.id()));
		}
		List<Line> lines = t.sent().lines(t.host().id());
		return lines.subList(before, lines.size()).stream().filter(line -> line.kind() == Line.Kind.ERROR).map(Line::text)
			.findFirst().orElse(null);
	}
}
