package dev.clocktower.server;

import static dev.clocktower.server.Commands.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.action.SettingsChange;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Deaths in the night: shown at dawn at each dead player's seat, by themselves or on the Storyteller's button. */
class NightDeathTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Commands commands = new Commands();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@BeforeEach
	void setUp() {
		newGame();
		controller.start(host);
	}

	/** A game of five on Trouble Brewing, its circle laid and the night's deaths shown by the reaper: not started. */
	private void newGame() {
		chat = new FakeMessenger();
		commands.clear();
		players.clear();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.of(new Location("minecraft:overworld", 30, 64, 30));
			}
		}, null);
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		settings(new SettingsChange(new SettingsChange.NightDeaths(null, "reaper")));
	}

	private void settings(SettingsChange change) {
		controller.handleAction(host, new Action.UpdateSettings(change));
	}

	private void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	@Test
	void whoeverDiedInTheNightIsShownAtTheirSeatAtDawnOneAfterAnother() {
		controller.kill(host, chat.seat("Player2"));
		controller.kill(host, chat.seat("Player3")); // not Player4, the Demon: that would end the game
		commands.clear();
		controller.next(host); // dawn
		ticks(NightDeath.DAWN_PAUSE - 1);
		assertTrue(commands.matching("ct_night").isEmpty(), "dawn breaks first");
		ticks(6);
		List<String> reapers = commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"");
		assertEquals(1, reapers.size(), "the first death starts after a pause");
		assertTrue(reapers.getFirst().contains("\"ct_night_2\""), "Player2's, at seat 2");
		// The reaper is a body model in the reaper's skin, with the mod's scythe in its hand.
		assertTrue(reapers.getFirst().contains("summon minecraft:mannequin") && reapers.getFirst().contains("texture:\"clocktower:entity/figure/reaper\"")
			&& reapers.getFirst().contains("\"minecraft:item_model\":\"clocktower:show_scythe\""), reapers.getFirst());
		ticks(NightDeath.EVERY);
		assertEquals(2, commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").size(), "then the next one");
		assertTrue(commands.contains("kill @e[tag=ct_night_2]"), "and the first one's props are gone");
		assertEquals(List.of(), commands.matching(whisked("ct_night_2_body")), "struck, they die slumped in their seat...");
		assertEquals(commands.firstTick("kill @e[tag=ct_night_2]"), commands.firstTick(whiskedAtTheEnd("ct_night_2")), "...and are taken away only when it ends");
		// Their soul left the body: their own body model again, named as a soul.
		String soul = commands.matching("\"ct_night_2_soul\"").getFirst();
		assertTrue(soul.contains("summon minecraft:mannequin") && soul.contains("profile:{name:\"Player2\"}")
			&& soul.contains("CustomName:\"" + CircleStage.SOUL_NAME + "\""), soul);
		assertEquals(0, commands.matching("minecraft:armor_stand").size(), "no armor stands");
		ticks(NightDeath.EVERY);
		assertTrue(commands.contains("kill @e[tag=ct_night_3]"));
		assertTrue(chat.lastState(host.id()).nightDeathsShown());
		assertEquals(List.of("Player2", "Player3"), chat.lastState(host.id()).nightDeaths());
	}

	@Test
	void theChatNamesTheDeadAsTheyDiedAndTheirDeathsAreShownRoundTheCircle() {
		controller.kill(host, chat.seat("Player3"));
		controller.kill(host, chat.seat("Player2"));
		commands.clear();
		controller.next(host); // dawn
		assertTrue(chat.received(players.get(0).id(), "Player3, Player2 died last night."), "in the order they died");
		assertEquals(List.of("Player2", "Player3"), chat.lastState(host.id()).nightDeaths(), "the Storyteller's list goes round the circle");
		ticks(NightDeath.DAWN_PAUSE + 5);
		List<String> reapers = commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"");
		assertEquals(1, reapers.size());
		assertTrue(reapers.getFirst().contains("\"ct_night_2\""), "Player2's death is shown first");
		ticks(NightDeath.EVERY);
		reapers = commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"");
		assertEquals(2, reapers.size());
		assertTrue(reapers.getLast().contains("\"ct_night_3\""), "then Player3's");
	}

	@Test
	void lastNightGoesRoundTheCircleNotBySeatNumber() {
		newGame();
		controller.handleAction(host, new Action.MoveSeat(chat.seat("Player5"), 0)); // Player5 sits first in the circle
		controller.start(host);
		controller.kill(host, chat.seat("Player2"));
		controller.kill(host, chat.seat("Player5"));
		commands.clear();
		controller.next(host); // dawn
		assertTrue(chat.received(players.get(0).id(), "Player2, Player5 died last night."), "in the order they died");
		assertEquals(List.of("Player5", "Player2"), chat.lastState(host.id()).nightDeaths(), "the Storyteller's list goes round the circle");
		ticks(NightDeath.DAWN_PAUSE + 5);
		assertTrue(commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").getFirst().contains("\"ct_night_5\""), "Player5's death is shown first");
		ticks(NightDeath.EVERY);
		assertTrue(commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").getLast().contains("\"ct_night_2\""), "then Player2's");
		ticks(NightDeath.EVERY);

		controller.next(host); // night 2
		controller.revive(host, chat.seat("Player2"));
		controller.revive(host, chat.seat("Player5"));
		commands.clear();
		controller.next(host); // dawn
		assertTrue(chat.received(players.get(0).id(), "Player5, Player2 have come back to life."));
		assertEquals(List.of("Player5", "Player2"), chat.lastState(host.id()).nightRevivals());
		ticks(NightDeath.DAWN_PAUSE + 5);
		assertFalse(commands.matching("\"ct_revive_5\"").isEmpty(), "Player5 is seen coming back first");
		assertTrue(commands.matching("\"ct_revive_2\"").isEmpty());
	}

	@Test
	void theCrowsAreParrotsAndTheGhostIsTheirOwnBodyModel() {
		settings(new SettingsChange(new SettingsChange.NightDeaths(null, "crows")));
		controller.kill(host, chat.seat("Player2"));
		commands.clear();
		controller.next(host);
		ticks(45 + NightDeath.EVERY);
		List<String> crows = commands.matching("summon minecraft:parrot");
		assertEquals(3, crows.size());
		// Grey parrots named "Crow" (the pack paints those black), which do nothing by themselves and drop nothing.
		assertTrue(crows.stream().allMatch(c -> c.contains("CustomName:\"" + CircleStage.CROW_NAME + "\"") && c.contains("Variant:4")
			&& c.contains("NoAI:1b") && c.contains("DeathLootTable:\"minecraft:empty\"")), crows.toString());
		// They are flown by setting where they are, never by /tp (which would land them, and fold their wings).
		assertFalse(commands.matching("data merge entity @e[tag=ct_night_2_crow0,limit=1] {Pos:[").isEmpty());
		assertTrue(commands.matching("tp @e[tag=ct_night_2_crow").isEmpty());
		assertTrue(commands.indexOf(whisked("ct_night_2_crows")) >= 0
			&& commands.indexOf(gone("ct_night_2_crows")) > commands.indexOf(whisked("ct_night_2_crows")),
			"gone without a death scene");
		// The player dies slumped in their seat, and stays there until the show ends: not Minecraft's own death, which
		// would tip them over through the arm of the chair and puff them into smoke.
		assertEquals(List.of(), commands.matching(whisked("ct_night_2_body")));
		int whisked = commands.indexOf(whiskedAtTheEnd("ct_night_2"));
		assertTrue(whisked >= 0 && whisked < commands.indexOf("kill @e[tag=ct_night_2]"), "their body too");
		assertEquals(0, commands.matching("minecraft:armor_stand").size(), "no armor stands");

		controller.revive(host, chat.seat("Player2"));
		ticks(Revival.REVIVE_END + 5);
		controller.next(host); // dusk
		settings(new SettingsChange(new SettingsChange.NightDeaths(null, "ghost")));
		controller.kill(host, chat.seat("Player2"));
		commands.clear();
		controller.next(host);
		ticks(45 + NightDeath.EVERY);
		String ghost = commands.matching("\"ct_night_2_ghost\"").getFirst();
		assertTrue(ghost.contains("summon minecraft:mannequin") && ghost.contains("profile:{name:\"Player2\"}")
			&& ghost.contains("CustomName:\"" + CircleStage.SOUL_NAME + "\""), ghost);
		assertEquals(0, commands.matching("minecraft:armor_stand").size(), "no armor stands");
	}

	@Test
	void byButtonTheyWaitForTheStoryteller() {
		settings(new SettingsChange(new SettingsChange.NightDeaths(false, null)));
		controller.kill(host, chat.seat("Player3"));
		controller.next(host);
		ticks(200);
		assertTrue(commands.matching("ct_night").isEmpty(), "nothing at dawn");
		assertFalse(chat.lastState(host.id()).nightDeathsShown(), "the grimoire offers the button");
		controller.handleAction(host, new Action.ShowNightDeaths());
		ticks(5);
		assertEquals(1, commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").size());
		assertTrue(chat.lastState(host.id()).nightDeathsShown());
	}

	@Test
	void whileTheDayStaysOpenForAWinLastNightIsStillThereToShow() {
		settings(new SettingsChange(new SettingsChange.NightDeaths(false, null)));
		controller.kill(host, chat.seat("Player5"));
		controller.next(host); // dawn
		controller.handleAction(host, new Action.Mark(chat.seat("Player4")));
		controller.next(host); // dusk: the Demon is executed, and it stays day until the Storyteller rules on the win
		assertNotNull(chat.lastState(host.id()).pendingWin());
		assertFalse(chat.lastState(host.id()).phase().isNight());
		assertEquals(List.of("Player5"), chat.lastState(host.id()).nightDeaths());
		assertFalse(chat.lastState(host.id()).nightDeathsShown(), "still the Storyteller's to show");
	}

	@Test
	void onceNightFallsNothingOfLastNightIsLeftToShow() {
		settings(new SettingsChange(new SettingsChange.NightDeaths(false, null)));
		controller.kill(host, chat.seat("Player3"));
		controller.next(host); // dawn
		assertFalse(chat.lastState(host.id()).nightDeathsShown());
		controller.next(host); // dusk
		assertTrue(chat.lastState(host.id()).phase().isNight());
		assertTrue(chat.lastState(host.id()).nightDeathsShown());
	}

	@Test
	void whenEveryoneIsAtHomeTheyWaitForTheTownSquare() {
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
		controller.kill(host, chat.seat("Player5"));
		controller.next(host);
		ticks(200);
		assertTrue(commands.matching("ct_night").isEmpty(), "nobody is there to see it");
		controller.handleAction(host, new Action.SeatEveryone());
		ticks(NightDeath.DAWN_PAUSE - 1);
		assertTrue(commands.matching("ct_night").isEmpty(), "everyone sits down first");
		ticks(6);
		assertTrue(commands.matching("CustomName:\"" + CircleStage.REAPER_NAME + "\"").getFirst().contains("\"ct_night_5\""));
		assertFalse(commands.summons("ct_standin_s" + chat.seat("Player1")).isEmpty(), "the town watches it, back in their seats: a stand-in in each");
	}

	@Test
	void anExecutionAtDuskWhileEveryoneIsAtHomeLeavesTheRestOfTheTownAtHome() {
		settings(new SettingsChange(new SettingsChange.Execution(null, "axe")));
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Mark(chat.seat("Player2")));
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
		commands.clear();
		controller.next(host); // dusk: Player2 is executed, in a square nobody is in
		ticks(Execution.END + 5);
		for (Actor player : players) {
			if (player.name().equals("Player2")) {
				continue;
			}
			assertEquals(List.of(), commands.summons("ct_standin_s" + chat.seat(player.name())), "no stand-in sits in for " + player.name() + ", who isn't watching");
			String as = "execute as " + player.id() + " ";
			assertTrue(commands.matching(as + "unless entity @s[gamemode=spectator] run gamemode spectator").isEmpty(), player.name() + " stays at home");
			assertTrue(commands.seating(player.id()).isEmpty(), player.name() + " isn't sat down in the circle");
		}
	}

	@Test
	void sentHomeDuringTheirOwnExecutionTheyFollowWhenItEnds() {
		// Dusk, then "Everyone home" at once: the executed player is still watching their execution as a spectator.
		String uuid = players.get(1).id().toString();
		controller.handleAction(host, new Action.SetTownSpot("home", 1, false));
		controller.next(host); // day
		controller.execute(host, chat.seat("Player2"), false, "pyre");
		assertFalse(chat.lastState(host.id()).seats().get(1).alive(), "they die of it");
		ticks(20);
		commands.clear();
		controller.handleAction(host, new Action.EveryoneHome());
		assertTrue(commands.matching(uuid).isEmpty(), "they are left watching");
		ticks(Execution.END + 5);
		List<String> home = commands.matching("run tp " + uuid + " ");
		assertEquals(1, home.size(), "then they go home, like everyone else");
		assertTrue(home.getFirst().endsWith(" 30.5 64 30.5 0 0"), "looking the way their home's spot keeps: " + home.getFirst());
		assertEquals(commands.firstTick("kill @e[tag=ct_exec]"), commands.firstTick(home.getFirst()), "as the show's things go");
		assertEquals(commands.firstTick(home.getFirst()) + CircleStage.UNSEEN,
			commands.firstTick("execute as " + uuid + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"), "and nobody sees them on their way");
		assertTrue(commands.seating(players.get(1).id()).isEmpty(), "and aren't sat in the circle alone");
	}

	@Test
	void aSeatThatChangesHandsDuringAShowWhileEveryoneIsAtHomeLeavesItsHomeToWhoeverHoldsIt() {
		// "Everyone home" while an execution plays, then two who watch it give up their seats: only seat 3 has a home.
		controller.handleAction(host, new Action.SetTownSpot("home", 2, false));
		controller.next(host); // day
		int first = chat.seat("Player1");
		controller.execute(host, chat.seat("Player2"), false, "pyre");
		ticks(20);
		controller.handleAction(host, new Action.EveryoneHome());
		Actor newcomer = new Actor(UUID.randomUUID(), "Newcomer", false);
		Actor other = new Actor(UUID.randomUUID(), "Other", false);
		commands.clear();
		controller.substitute(host, chat.seat("Player3"), newcomer.id(), newcomer.name());
		controller.substitute(host, first, other.id(), other.name());
		assertEquals(1, commands.matching("run tp " + newcomer.id() + " 30.5 64 30.5 0 0").size(), "whoever takes a seat with a home is sent there at once");
		commands.clear();
		ticks(Execution.END + 5);
		for (Actor left : List.of(players.get(2), players.get(0))) {
			assertTrue(commands.contains("execute as " + left.id() + " if entity @s[tag=ct_gm_adventure] run gamemode adventure @s"),
				left.name() + " gets their game mode back");
			assertEquals(List.of(), commands.matching("run tp " + left.id() + " "), left.name() + " isn't sent to a home that is someone else's");
			assertEquals(List.of(), commands.seating(left.id()), left.name() + " isn't sat in a seat that is someone else's");
		}
		assertEquals(List.of(), commands.matching("run tp " + newcomer.id() + " "), "whoever holds seat 3 stays at its home");
		assertEquals(List.of(), commands.seating(newcomer.id()), "and isn't brought back to the circle");
		assertEquals(List.of(sitsDown(other.id()) + " @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + first + ",limit=1]"),
			commands.seating(other.id()), "whoever holds a seat with no home sits down in it, like the others without one");
	}

	@Test
	void anExecutionAtDuskWhileEveryoneIsAtHomeFetchesTheCondemnedAloneAndSendsThemHomeAfter() {
		settings(new SettingsChange(new SettingsChange.Execution(null, "axe")));
		UUID condemned = players.get(0).id();
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Mark(chat.seat("Player1")));
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
		commands.clear();
		controller.next(host); // dusk: Player1 is executed, in a square nobody else is in
		ticks(1);
		assertFalse(commands.matching("execute as " + condemned + " unless entity @s[gamemode=spectator] run gamemode spectator").isEmpty(),
			"they alone watch it");
		assertTrue(commands.matching("ct_standin_s").isEmpty(), "nobody else is fetched to the circle");
		ticks(Execution.END + 5);
		List<String> home = commands.matching("run tp " + condemned + " ");
		assertEquals(1, home.size(), "then they go back home: " + home);
		assertTrue(home.getFirst().endsWith(" 30.5 64 30.5 0 0"), "to their home's spot: " + home.getFirst());
		assertTrue(commands.seating(condemned).isEmpty(), "and aren't sat in the circle alone");
	}

	@Test
	void theCondemnedWatchingAloneFromHomeIsToldSoForTheShowsLens() {
		settings(new SettingsChange(new SettingsChange.Execution(null, "axe")));
		controller.next(host); // day 1
		controller.handleAction(host, new Action.Mark(chat.seat("Player1")));
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.EveryoneHome());
		controller.next(host); // dusk: Player1 is executed, and fetched from home to watch it
		ticks(2);
		assertTrue(chat.lastState(players.get(0).id()).watching(), "in the show they are fetched to, as the one it is about");
		assertFalse(chat.lastState(players.get(1).id()).watching(), "nobody else is in it: they stay at home");
		ticks(Execution.END + 5);
		assertFalse(chat.lastState(players.get(0).id()).watching(), "told again when it is over");
	}

	/** Checks that everyone is brought to their own seat to watch the end of the game, a stand-in in each, by what has just run. */
	private void assertEveryoneWatchesTheEndFromTheirSeat() {
		for (int i = 1; i <= 5; i++) {
			Actor player = players.get(i - 1);
			assertFalse(commands.matching("execute as " + player.id() + " unless entity @s[gamemode=spectator] run gamemode spectator").isEmpty(),
				player.name() + " is made a spectator");
			assertFalse(commands.matching("execute as " + player.id() + " unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] in ").isEmpty(),
				player.name() + " is put at their own seat");
			assertTrue(chat.lastState(player.id()).watching(), player.name() + " sees it through the show's lens");
		}
	}

	@Test
	void theEndOfTheGameBringsEveryoneFromTheirHomesToTheirSeats() {
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.SetTownSpot("home", 1, false));
		controller.handleAction(host, new Action.EveryoneHome());
		commands.clear();
		controller.handleAction(host, new Action.DeclareWinner("evil", null)); // at night, with everyone at home
		ticks(1);
		assertEveryoneWatchesTheEndFromTheirSeat();
		for (int seat = 1; seat <= 5; seat++) {
			assertEquals(1, commands.summons("ct_standin_s" + seat).size(), "a stand-in sits in seat " + seat);
		}
		// Taken back, it leaves them in the square: they sit down in the circle.
		commands.clear();
		controller.handleAction(host, new Action.CancelReveal());
		players.forEach(player -> assertFalse(commands.seating(player.id()).isEmpty(), player.name()));
	}

	@Test
	void sentHomeWhileTheEndOfTheGameWaitsForAnExecutionEveryoneIsInTheirSeatWhenItBegins() {
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.SetTownSpot("home", 3, false));
		controller.next(host); // day 1
		controller.execute(host, chat.seat("Player4"), false, "axe"); // the Imp: the good team wins
		controller.handleAction(host, new Action.ConfirmWin());
		ticks(20);
		controller.handleAction(host, new Action.EveryoneHome());
		commands.clear();
		ticks(Execution.END - 21);
		assertEveryoneWatchesTheEndFromTheirSeat();
		commands.clear();
		ticks(5);
		for (Actor player : players) {
			assertTrue(commands.matching("run tp " + player.id() + " ").isEmpty(), player.name() + " isn't sent home as the execution ends");
			assertTrue(commands.seating(player.id()).isEmpty(), player.name() + " goes on watching");
		}
		assertTrue(commands.matching(whisked("ct_standin_s1")).isEmpty(), "and the stand-ins stay in their chairs");
	}

	@Test
	void whileTheTownIsInTheSquareAShowEndsWithEveryoneSatDownThoughTheirSeatsHaveHomes() {
		controller.handleAction(host, new Action.SetTownSpot("home", 0, false));
		controller.handleAction(host, new Action.SetTownSpot("home", 1, false));
		controller.next(host); // day
		commands.clear();
		controller.execute(host, chat.seat("Player2"), false, "pyre");
		ticks(Execution.END + 5);
		// One who watched it, and the condemned: both their seats have a home.
		for (Actor player : players.subList(0, 2)) {
			assertTrue(commands.matching("run tp " + player.id() + " ").isEmpty(), player.name() + " isn't sent home");
			assertFalse(commands.seating(player.id()).isEmpty(), player.name() + " sits down in the circle again");
		}
	}

	@Test
	void deathsByDayAreNotNightDeathsAndAQuietNightShowsNothing() {
		controller.next(host); // dawn: nobody died
		assertEquals(List.of(), chat.lastState(host.id()).nightDeaths());
		controller.handleAction(host, new Action.ShowNightDeaths());
		assertEquals("Nobody died last night.", chat.texts(host.id(), Line.Kind.ERROR).getLast());
		controller.kill(host, chat.seat("Player1")); // by day
		controller.next(host); // night 2
		controller.next(host); // dawn 2
		ticks(200);
		assertTrue(commands.matching("ct_night").isEmpty());
	}

	@Test
	void everyStyleTagsItsPropsAndClearsThemAway() {
		for (NightDeathStyle style : NightDeathStyle.values()) {
			settings(new SettingsChange(new SettingsChange.NightDeaths(null, style.id())));
			while (!chat.lastState(host.id()).phase().isNight()) {
				controller.next(host);
			}
			controller.kill(host, chat.seat("Player2"));
			commands.clear();
			controller.next(host); // dawn
			ticks(45 + NightDeath.EVERY);
			// (Reviving the player for the next round plays its own show; only this death's props are looked at.)
			// (So are the stand-ins that sit in the others' seats while they watch.)
			List<String> summons = commands.matching("summon ").stream().filter(c -> !c.contains("\"ct_revive\"") && !c.contains("\"ct_standin\"")).toList();
			assertFalse(summons.isEmpty(), style + " shows something");
			// Their stand-in sits in their seat; on the clock tower it stands on top of the tower behind it instead.
			assertEquals(style != NightDeathStyle.CLOCK,
				commands.contains("ride @e[tag=ct_night_2_body,tag=!ct_leaving,limit=1] mount @e[type=minecraft:cushion,tag=ct_seat,tag=ct_s2,limit=1]"),
				style + ": their stand-in sits in their seat");
			assertEquals(1, summons.stream().filter(c -> c.startsWith("execute in minecraft:overworld run summon minecraft:mannequin")
				&& c.contains("\"ct_night_2_body\"")).count(), style + ": one stand-in");
			for (String summon : summons) {
				assertTrue(summon.contains("\"ct_night_2\""), style + ": every prop is tagged for this death: " + summon);
				assertFalse(summon.matches(".*[{,]Name:.*") || summon.contains("Properties:"), summon);
			}
			assertTrue(commands.contains("kill @e[tag=ct_night_2]"), style + " clears away");
			controller.revive(host, chat.seat("Player2"));
		}
	}

	@Test
	void theVotingClockIsOutOfSightWhileADeathIsShown() {
		controller.kill(host, chat.seat("Player2"));
		commands.clear();
		controller.next(host); // dawn
		ticks(NightDeath.DAWN_PAUSE + NightDeath.NIGHT_END + 5);
		// It goes with the label over the seat, and comes back with it.
		int hidden = commands.firstTick(nameOver(2, false));
		int back = commands.firstTick(nameOver(2, true));
		assertTrue(hidden >= 0 && back > hidden, "the death is shown");
		for (String part : CLOCK_PARTS) {
			assertEquals(hidden, commands.firstTick(sight(part, false)), part);
			assertEquals(List.of(sight(part, true)), commands.matching(sight(part, true)), part);
			assertEquals(back, commands.firstTick(sight(part, true)), part + " is back");
		}
	}
}
