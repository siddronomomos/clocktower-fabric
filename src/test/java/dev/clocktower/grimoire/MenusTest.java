package dev.clocktower.grimoire;

import static dev.clocktower.grimoire.Nights.seat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures.Does;
import dev.clocktower.grimoire.Gestures.Entry;
import dev.clocktower.grimoire.Gestures.NightLine;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Line;
import dev.clocktower.server.Settings;
import dev.clocktower.server.VoiceGroups;
import dev.clocktower.snapshot.Snapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.junit.jupiter.api.io.TempDir;

/** What the menus of a grimoire offer, and that the game takes it, in real games. */
class MenusTest {
	private static final String VOTE_ON = "A vote is already in progress.";

	// ------------------------------------------------------------ the games

	/** The first day of the seven. */
	private static Table firstDay() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		assertEquals(Phase.DAY, t.state().phase());
		return t;
	}

	private static Table over(Table t) {
		t.act(new Action.DeclareWinner("evil", null));
		assertEquals(Phase.ENDED, t.state().phase());
		return t;
	}

	/** Before the next game: Alex, the Spy, in seat 1 and Steve, with no character yet, in seat 2. */
	private static Table beforeTheNextGame() {
		Table t = over(Nights.seven());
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

	/** Alex (seat 8) is called for, and everyone votes for the exile. */
	private static Table alexExiled(Table t) {
		t.act(new Action.CallForExile(3, 8));
		t.players().forEach(player -> t.controller().handleAction(player, new Action.Vote(true)));
		return acting(t, new Action.CloseVote());
	}

	private static Table acting(Table t, Action... actions) {
		for (Action action : actions) {
			t.act(action);
		}
		return t;
	}

	/** Voice chat that is there, with everyone in this group of it; with none, nobody is in one. */
	private record Voice(Optional<UUID> group) implements VoiceGroups {
		@Override
		public boolean available() {
			return true;
		}

		@Override
		public boolean uses(UUID player) {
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

	private static List<String> words(List<Entry> menu) {
		return menu.stream().map(Entry::words).toList();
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
			nightCard(4), red("Kill", new Does.Ask(4))), player(4)), rightClick(t.state(), 4));
		t.act(new Action.Wake(4));
		t.act(new Action.Follow(4));
		assertEquals(joined(List.of(heading("Character"), changeCharacter(4), sends("Make good", new Action.SetTeam(4, "good")),
			heading("Tonight"), sends("Put to sleep", new Action.Sleep(4)), sends("Their ability tonight", new Action.OpenPrompt(4)),
			nightCard(4), red("Kill", new Does.Ask(4)), heading("Player"), sends("Stop following", new Action.Follow(4))),
			player(4).subList(2, 6)), rightClick(t.state(), 4));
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
			sends("Their ability tonight", new Action.OpenPrompt(1)), nightCard(1), sends("Revive", new Action.Revive(1, false)), vote),
			player(1)), rightClick(t.state(), 1));
		assertEquals(List.of(nightCard(1), changeCharacter(1), evil, vote), pickedUp(t, 1));
		evil = sends("Make evil", new Action.SetTeam(3, "evil"));
		assertEquals(joined(List.of(heading("Character"), changeCharacter(3), evil, heading("Tonight"),
			sends("Put to sleep", new Action.Sleep(3)), sends("Their ability tonight", new Action.OpenPrompt(3)), nightCard(3),
			red("Kill", new Does.Ask(3))), player(3)), rightClick(t.state(), 3));
		assertEquals(List.of(nightCard(3), changeCharacter(3), evil), pickedUp(t, 3));
	}

	/** Only the Spy looks at the Grimoire among the seven: it is shown from their menu, and taken away again there. */
	@Test
	void theGrimoireIsShownToTheSpyAndTakenAway() {
		Table t = Nights.seven();
		List<Entry> start = joined(List.of(heading("Character"), changeCharacter(2), sends("Make good", new Action.SetTeam(2, "good")),
			heading("Tonight"), sends("Wake", new Action.Wake(2)), sends("Their ability tonight", new Action.OpenPrompt(2)),
			nightCard(2), red("Kill", new Does.Ask(2))), player(2).subList(0, 3));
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
		Table t = withAlex(firstDay());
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
		Table t = acting(withAlex(firstDay()), new Action.Kill(1, false));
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
		assertTrue(seat(t.state(), 1).seesGrimoire(), "the Spy looks at the Grimoire");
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

	/** Nothing about the game changes any more, for the living, the dead or a Traveller. */
	@Test
	void theRightClickMenuAfterTheGame() {
		Table t = over(acting(withAlex(firstDay()), new Action.Kill(1, false)));
		for (int seat : new int[] {1, 5, 8}) {
			assertEquals(joined(List.of(heading("Game"), nightCard(seat)), player(seat)), rightClick(t.state(), seat));
		}
	}

	/** Nobody can be called for with no Traveller in the circle, or none but the exiled. */
	@Test
	void anExileIsCalledForOnlyWithATravellerInTheCircle() {
		Table t = firstDay();
		assertFalse(words(rightClick(t.state(), 1)).contains("Calls for an exile…"));
		withAlex(t);
		assertTrue(words(rightClick(t.state(), 1)).contains("Calls for an exile…"));
		alexExiled(t);
		assertFalse(words(rightClick(t.state(), 1)).contains("Calls for an exile…"), "exiled already");
		t.act(new Action.TravellerLeaves(8));
		assertFalse(words(rightClick(t.state(), 1)).contains("Calls for an exile…"));
	}

	/** With no home, and no circle for a seat to stand in, there is nowhere to go. */
	@Test
	void anOfflinePlayerWithNoHomeIsVisitedOnlyOnceTheCircleIsBuilt() {
		Table t = Nights.seven();
		assertVisited(true, t, "online");
		t.controller().playerLeft(t.players().get(4).id());
		assertVisited(false, t, "offline");
		assertEquals("Dinnerbone is offline and has no home, and the circle isn't built.", refusal(t, new Action.TeleportTo(5)));
		t.controller().setCircle(t.host(), "minecraft:overworld", 0, 64, 0);
		assertVisited(true, t, "offline, with a circle");
		assertNull(refusal(t, new Action.TeleportTo(5)));
	}

	/** The world's file, written by hand, can have a home and no circle. */
	@Test
	void anOfflinePlayersHomeIsVisitedAlsoWithNoCircle(@TempDir Path folder) throws IOException {
		Path world = Files.writeString(folder.resolve(Settings.WORLD_FILE_NAME), """
			{"circle": {"homes": [null, null, null, null, {"x": 40.5, "y": 70, "z": 12.5}]}}""");
		Table t = Nights.seven();
		t.controller().attachFiles(folder.resolve(Settings.FILE_NAME), world);
		t.controller().playerLeft(t.players().get(4).id());
		assertFalse(t.state().town().placed());
		assertVisited(true, t, "offline, with a home");
		assertNull(refusal(t, new Action.TeleportTo(5)));
	}

	/** Whether Dinnerbone, the Empath in seat 5, can be teleported to from their menu and from their line of the night order. */
	private static void assertVisited(boolean there, Table t, String when) {
		assertEquals(there, words(rightClick(t.state(), 5)).contains("Teleport to them"), when);
		assertEquals(there, words(line(t.state(), true, "empath").menu()).contains("Teleport to them"), when);
	}

	/** Neither the Traveller an open vote is on nor the one who made it leaves before it is counted or cancelled. */
	@Test
	void aTravellerLeavesUnlessTheOpenVoteIsTheirs() {
		Table t = withAlex(firstDay());
		for (Action vote : List.of(new Action.Nominate(8, 3), new Action.Nominate(2, 8), new Action.CallForExile(5, 8))) {
			t.act(vote);
			assertNotNull(t.state().vote(), vote.toString());
			assertFalse(words(rightClick(t.state(), 8)).contains("Traveller leaves"), vote.toString());
			t.act(new Action.CancelVote());
			assertTrue(words(rightClick(t.state(), 8)).contains("Traveller leaves"), vote.toString());
		}
		t.act(new Action.Nominate(1, 4));
		assertNotNull(t.state().vote(), "a vote on two others");
		assertTrue(words(rightClick(t.state(), 8)).contains("Traveller leaves"));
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
		assertEquals(List.of(), pickedUp(t, 1), "after the game");

		t = beforeTheNextGame();
		assertEquals(List.of(changeCharacter(1), sends("Make good", new Action.SetTeam(1, "good"))), pickedUp(t, 1));
	}

	/** Those wait for the vote to be counted or cancelled. */
	@Test
	void duringAVoteTheMenusHaveNoNominationNoExileCallAndNoExecution() {
		Table t = withAlex(firstDay());
		List<Entry> before = rightClick(t.state(), 5);
		t.act(new Action.Nominate(1, 3));
		assertNotNull(t.state().vote(), "a vote is on");
		Entry evil = sends("Make evil", new Action.SetTeam(5, "evil"));
		assertEquals(joined(List.of(heading("Character"), changeCharacter(5), evil, heading("Today"), nightCard(5),
			sends("Day ability…", new Action.OpenPrompt(5)), sends("Mark for execution", new Action.Mark(5)),
			red("Kill", new Does.Send(new Action.Kill(5, false)))), player(5)), rightClick(t.state(), 5));
		assertEquals(List.of(changeCharacter(5), evil), pickedUp(t, 5));
		t.act(new Action.CancelVote());
		assertNull(t.state().vote(), "the vote is cancelled");
		assertEquals(before, rightClick(t.state(), 5));
		assertTrue(words(before).containsAll(
			List.of("Nominates themselves", "Calls for an exile…", "Execute (dies)", "Execute (survives)")));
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
		Actor passerby = t.passerby();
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
		Actor passerby = t.passerby();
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
			"Their ability tonight", "Teleport to them", "Done"), words(both.menu()));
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
		assertFalse(line(state, true, "angel").inPlay());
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
		Snapshot state = t.sent().latest(t.passerby().id());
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

	/** What is sent from the Storyteller's menus and keys in every moment of the seven's game, after it too, and these. */
	private static Set<String> andInEveryMoment(String... words) {
		Set<String> all = new TreeSet<>(List.of("Follow", "Show the Grimoire", "Teleport to them", "Recall to the town square"));
		all.addAll(List.of(words));
		return all;
	}

	/** The same in every moment until the game is over, and these. */
	private static Set<String> andWhilePlaying(String... words) {
		Set<String> all = andInEveryMoment(words);
		all.addAll(List.of("Make good", "Make evil"));
		return all;
	}

	/** The same by day with no vote open, and these. */
	private static Set<String> andBetweenVotes(String... words) {
		Set<String> all = andWhilePlaying(words);
		all.addAll(List.of("Day ability…", "Nominates themselves", "Mark for execution", "Execute (dies)", "Execute (survives)", "Kill",
			"Go to the night"));
		return all;
	}

	/** Who is in a voice group the state doesn't say: that row alone may be refused. */
	private static List<Moment> moments() {
		// Notch and Dinnerbone dead, Dinnerbone's ghost vote spent.
		Action[] twoDead = {new Action.Kill(1, false), new Action.Kill(5, false), new Action.TakeGhostVote(5)};
		return List.of(
			new Moment("before the game", () -> acting(beforeTheNextGame(), new Action.AddSeat()),
				Set.of("Make good", "Make evil", "Follow", "Teleport to them", "Remove from game", "Recall to the town square"), Map.of()),
			new Moment("the first night", Nights::seven, andWhilePlaying("Wake", "Their ability tonight", "Give Minion info",
				"Give Demon info", "Done", "Go to the day"), Map.of()),
			new Moment("the second night, with a Traveller, everyone in one voice group", () -> {
				Table t = acting(acting(withAlex(firstDay()), twoDead), new Action.Next(), new Action.Wake(3));
				t.controller().attachVoice(new Voice(Optional.of(UUID.randomUUID())));
				return acting(t, new Action.MarkNightStep(t.step(NightStep.Kind.DUSK), true));
			}, andWhilePlaying("Wake", "Put to sleep", "Their ability tonight", "Revive", "Mark ghost vote used", "Give back ghost vote",
				"Join their voice group", "Traveller leaves", "Done", "Not done yet", "Go to the day"), Map.of()),
			new Moment("the first day, nobody in a voice group", () -> {
				Table t = acting(firstDay(), new Action.Mark(3));
				t.controller().attachVoice(new Voice(Optional.empty()));
				return t;
			}, andBetweenVotes("Clear the mark", "Join their voice group"), Map.of("Join their voice group", "Notch isn't in a voice group.")),
			new Moment("a vote", () -> acting(acting(withAlex(firstDay()), twoDead), new Action.Nominate(2, 3)), andWhilePlaying(
				"Day ability…", "Mark for execution", "Kill", "Revive", "Mark ghost vote used", "Give back ghost vote", "Traveller leaves"),
				Map.of()),
			new Moment("a Traveller's day", () -> withAlex(firstDay()), andBetweenVotes("Traveller leaves"), Map.of()),
			new Moment("a Traveller's nomination", () -> acting(withAlex(firstDay()), new Action.Nominate(8, 3)),
				andWhilePlaying("Day ability…", "Mark for execution", "Kill"), Map.of()),
			new Moment("the vote on an exile", () -> acting(withAlex(firstDay()), new Action.CallForExile(3, 8)),
				andWhilePlaying("Day ability…", "Mark for execution", "Kill"), Map.of()),
			new Moment("after the only Traveller's exile", () -> alexExiled(withAlex(firstDay())),
				andBetweenVotes("Revive", "Mark ghost vote used", "Traveller leaves"), Map.of()),
			new Moment("after the game", () -> over(acting(withAlex(firstDay()), twoDead)), andInEveryMoment(), Map.of()));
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

	/**
	 * In each moment, each row about a player's character, life or ghost vote, about the day's nominations, exiles and
	 * executions, or about a Traveller leaving, that isn't on that player's menus: the game refuses it, "Do it anyway"
	 * pressed if it warns first.
	 */
	@Test
	void theGameRefusesWhatTheMenusLeaveOut() {
		for (Moment moment : moments()) {
			Table t = played(moment);
			Snapshot state = t.state();
			for (Snapshot.Seat seat : state.seats()) {
				if (seat.empty()) {
					continue;
				}
				List<String> menu = words(rightClick(state, seat.id()));
				assertTrue(menu.containsAll(words(Gestures.shortMenu(state, seat))), "the short menu has nothing of its own");
				changes(state, seat).forEach((words, action) -> {
					if (!menu.contains(words)) {
						// (What is refused changes nothing: the next is asked in the same moment.)
						assertNotNull(refusal(t, action), moment.name() + ": " + words + " on " + seat.name());
					}
				});
			}
		}
	}

	/** What those rows ask of the game for that player, by their words. */
	private static Map<String, Action> changes(Snapshot state, Snapshot.Seat seat) {
		int id = seat.id();
		String other = seat.team() == Team.EVIL ? "good" : "evil";
		int called = state.seats().stream().filter(s -> s.traveller() != null).map(Snapshot.Seat::id).findFirst().orElse(id);
		Map<String, Action> rows = new LinkedHashMap<>();
		rows.put("Change character…", new Action.Assign(id, "chef"));
		rows.put("Make " + other, new Action.SetTeam(id, other));
		rows.put("Nominates themselves", new Action.Nominate(id, id));
		rows.put("Calls for an exile…", new Action.CallForExile(id, called));
		rows.put("Execute (dies)", new Action.Execute(id, false, null));
		rows.put("Execute (survives)", new Action.Execute(id, true, null));
		rows.put("Kill", new Action.Kill(id, false));
		rows.put("Revive", new Action.Revive(id, false));
		rows.put("Mark ghost vote used", new Action.TakeGhostVote(id));
		rows.put("Give back ghost vote", new Action.GiveGhostVote(id));
		rows.put("Traveller leaves", new Action.TravellerLeaves(id));
		return rows;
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
