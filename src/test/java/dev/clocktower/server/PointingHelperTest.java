package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/** Players pointing at players, as the Storyteller runs it and everyone sees it. */
class PointingHelperTest {
	/** A stage with no world that notes what it was shown, and who heard what; a show is on while {@code showing}. */
	private static final class Watched extends EmptyStage {
		private final List<View> square = new ArrayList<>();
		private final List<Scene> scenes = new ArrayList<>();
		private final Map<UUID, List<Sound>> heard = new HashMap<>();
		private final List<String> hotbar = new ArrayList<>();
		private boolean showing;

		@Override
		public void show(View view) {
			square.add(view);
		}

		@Override
		public void play(Scene scene) {
			scenes.add(scene);
		}

		@Override
		public void sound(UUID player, Sound sound) {
			heard.computeIfAbsent(player, k -> new ArrayList<>()).add(sound);
		}

		@Override
		public void actionBar(UUID who, String text) {
			hotbar.add(text);
		}

		@Override
		public boolean inAShow(int seatId) {
			return showing;
		}
	}

	private final Watched stage = new Watched();
	private SeatedGame t;

	/** Seven players on the first day: the Boomdandy in seat 5, the Imp in seat 7. */
	private void aDay() {
		t = SeatedGame.of("tb", "chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		t.controller().attachStage(stage);
		t.next();
		t.chat().clear();
		stage.square.clear();
	}

	/** The Boomdandy has exploded: the Chef, the Empath and the Imp are alive. */
	private void exploded() {
		aDay();
		t.act(new Action.Execute(5, false, null));
		t.act(new Action.ApplySuggestion(suggested("Dinnerbone explodes").id(), List.of(1, 2, 7)));
	}

	private Snapshot.Suggestion suggested(String text) {
		return t.state().suggestions().stream().filter(s -> s.text().startsWith(text)).findFirst()
			.orElseThrow(() -> new AssertionError(text + ": " + t.state().suggestions()));
	}

	private Snapshot.Pointing seen(int seat) {
		return ((Snapshot.Player) t.stateOf(seat)).pointing();
	}

	private void points(int from, Integer at) {
		t.controller().handleAction(t.players().get(from - 1), new Action.Point(at));
	}

	private List<String> lines(int seat) {
		return t.chat().texts(t.player(seat));
	}

	/** Everyone is asked to point, as the explosion calls for. */
	private void everyonePoints() {
		t.act(new Action.ApplySuggestion(suggested("Everyone points at who dies").id()));
	}

	/** Somebody more joins, as a good Traveller, in the last seat. */
	private void joins(String name) {
		Actor player = new Actor(UUID.randomUUID(), name, false);
		t.controller().addTraveller(t.host(), player.id(), name, "thief", "good");
		t.players().add(player);
	}

	/** Where everyone stands, and the way they look; nobody can tell of whoever isn't in it. */
	private final Map<UUID, Players.Location> standing = new HashMap<>();

	/** The circle is laid in a world, round 0, 64, 0. */
	private void inAWorld() {
		t.controller().attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.ofNullable(standing.get(id));
			}
		}, null);
		t.controller().setCircle(t.host(), "minecraft:overworld", 0, 64, 0);
	}

	@Test
	void afterTheBlastEveryonePointsAndTheOneWithTheMostDies() {
		exploded();
		Snapshot.Suggestion start = suggested("Everyone points at who dies");
		t.chat().clear();
		t.act(new Action.ApplySuggestion(start.id()));
		assertEquals("Who dies?", t.state().pointing().title());
		assertEquals("0 of 7 point", t.state().pointing().line());
		assertEquals("Click a player", seen(3).line());
		assertTrue(seen(3).mine(), "the dead too");
		assertEquals(List.of("Who dies? Everyone points, the dead too: click a player in your grimoire, or look at one and use your hand item. It costs no vote."),
			lines(3));
		points(3, 7);
		points(4, 7);
		points(1, 2);
		assertEquals(Map.of(3, 7, 4, 7, 1, 2), seen(6).fingers());
		assertEquals(Map.of(3, 7, 4, 7, 1, 2), stage.square.getLast().pointing());
		assertEquals("Who dies?", stage.square.getLast().centre());
		assertEquals("3 of 7 point", t.state().pointing().line());
		points(1, null);
		assertEquals("2 of 7 point", t.state().pointing().line());
		t.act(new Action.CountDownPointing());
		assertEquals(10, seen(1).countdown());
		t.ticks(20 * 9 + 1);
		assertEquals(1, seen(1).countdown());
		assertEquals("1", stage.square.getLast().centre());
		assertFalse(seen(1).frozen());
		t.ticks(20);
		assertTrue(seen(1).frozen());
		assertEquals("2 point at Grumm", seen(1).line());
		assertEquals("2 point at Grumm.", lines(1).getLast());
		points(1, 7);
		assertTrue(t.chat().received(t.player(1), "It is frozen: nobody can change their mind now."));
		assertNull(seen(1).outcome(), "what comes of it is the Storyteller's");
		assertEquals("Grumm dies", t.state().pointing().outcome().button());
		stage.scenes.clear();
		t.act(new Action.ApplySuggestion(t.state().pointing().outcome().suggestion()));
		assertNull(t.state().pointing());
		assertNull(seen(1));
		assertNull(stage.square.getLast().pointing());
		assertInstanceOf(Stage.Scene.ClockStrikes.class, stage.scenes.getLast());
		assertEquals(Team.GOOD, t.state().pendingWin().team());
	}

	@Test
	void frozenByMistakeTheyPointAgainAndClosedNobodyDies() {
		exploded();
		t.act(new Action.ApplySuggestion(suggested("Everyone points at who dies").id()));
		points(1, 7);
		points(2, 1);
		t.act(new Action.FreezePointing());
		assertEquals("A tie", t.state().pointing().title());
		assertEquals("Notch and Grumm, 1 each", t.state().pointing().line());
		assertNull(t.state().pointing().outcome());
		t.act(new Action.PointAgain());
		assertFalse(seen(1).frozen());
		points(2, 7);
		t.act(new Action.FreezePointing());
		assertNotNull(t.state().pointing().outcome());
		t.chat().clear();
		t.act(new Action.ClosePointing());
		assertNull(t.state().pointing());
		assertEquals(List.of(), t.state().suggestions(), "nothing comes of it");
		assertEquals(List.of(), lines(1), "nobody is told that it was cancelled: it was frozen");
		assertTrue(t.state().warning() == null && t.state().vote() == null);
		// Again, from the menu this time, and thought better of before it is frozen.
		t.act(new Action.StartPointing("boomdandy", List.of()));
		t.act(new Action.ClosePointing());
		assertEquals("The pointing is cancelled.", lines(1).getLast());
	}

	/** A Traveller has to go once it is frozen on them: they may point again, are told so, and every screen goes on. */
	@Test
	void whenWhoeverTheyPointAtLeavesTheyPointAgain() {
		exploded();
		joins("Tom");
		everyonePoints();
		points(1, 8);
		points(2, 8);
		points(3, 7);
		t.act(new Action.FreezePointing());
		assertEquals("Tom dies", t.state().pointing().outcome().button());
		t.chat().clear();
		t.act(new Action.TravellerLeaves(8));
		assertEquals(List.of(), t.errors());
		assertEquals(List.of("Tom the Thief leaves the game.", "You may point again."), lines(1));
		assertEquals("Who dies?", t.state().pointing().title());
		assertEquals("1 of 7 point", t.state().pointing().line());
		assertNull(t.state().pointing().outcome());
		assertEquals(List.of(), t.state().suggestions(), "nor is it offered anywhere else");
		assertEquals(7, seen(2).among().size());
		points(1, 7);
		assertEquals(Map.of(3, 7, 1, 7), seen(2).fingers());
		t.act(new Action.FreezePointing());
		assertEquals("2 point at Grumm", seen(2).line());
		t.act(new Action.ApplySuggestion(t.state().pointing().outcome().suggestion()));
		assertFalse(t.stateOf(2).seats().get(6).alive());
	}

	/** Once it is frozen whoever pointed may leave: it stands, words and button. */
	@Test
	void whoeverPointedStillCountsWhenTheyLeaveOnceItIsFrozen() {
		exploded();
		joins("Tom");
		everyonePoints();
		points(8, 7);
		points(3, 7);
		points(2, 7);
		points(1, 2);
		points(6, 2);
		t.act(new Action.FreezePointing());
		t.act(new Action.TravellerLeaves(8));
		t.act(new Action.VacateSeat(3));
		assertEquals("Who dies?", t.state().pointing().title());
		assertEquals("3 point at Grumm, 2 at TheOneAndOnly", t.state().pointing().line());
		assertEquals("3 point at Grumm, 2 at TheOneAndOnly", seen(1).line());
		assertEquals("Grumm dies", t.state().pointing().outcome().button());
		t.act(new Action.ApplySuggestion(t.state().pointing().outcome().suggestion()));
		assertFalse(t.seat(7).alive());
	}

	/** Whoever takes an empty seat meanwhile, or joins as a Traveller, points too, and can be pointed at. */
	@Test
	void whoeverComesWhileTheyPointPointsToo() {
		exploded();
		t.act(new Action.VacateSeat(3));
		everyonePoints();
		assertEquals("0 of 6 point", t.state().pointing().line());
		Actor late = new Actor(UUID.randomUUID(), "Late", false);
		t.controller().handleAction(late, new Action.ClaimSeat(3));
		t.players().set(2, late);
		joins("Tom");
		assertEquals("0 of 8 point", t.state().pointing().line());
		for (int seat : new int[] {3, 8}) {
			assertTrue(seen(seat).mine());
			assertEquals("Click a player", seen(seat).line());
		}
		t.controller().useItem(late, "hand");
		assertFalse(t.chat().received(late.id(), "Your hand is up"), "their hand item points");
		points(3, 8);
		points(8, 3);
		points(1, 8);
		assertEquals(Map.of(3, 8, 8, 3, 1, 8), seen(2).fingers());
		assertEquals(Map.of(3, 8, 8, 3, 1, 8), stage.square.getLast().pointing());
		t.act(new Action.FreezePointing());
		assertEquals("Tom dies", t.state().pointing().outcome().button());
	}

	/** A contest is between the two there were: whoever comes points at one of them. */
	@Test
	void nobodyPointsAtWhoeverComesDuringAContest() {
		aDay();
		t.act(new Action.AddFabled("fiddler"));
		t.act(new Action.StartPointing("fiddler", List.of(6, 7)));
		joins("Tom");
		assertEquals(List.of(6, 7), seen(8).among());
		points(1, 8);
		assertTrue(t.chat().received(t.player(1), "You can't point at Tom."));
		points(8, 6);
		t.act(new Action.FreezePointing());
		assertEquals("ABCDEFGHIJKLMNOP won", t.state().pointing().title());
	}

	/** What stands in the way of the death is said where the question was. */
	@Test
	void whatStandsInTheWay() {
		t = SeatedGame.of("tb", "fool", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp");
		t.next();
		t.act(new Action.StartPointing("boomdandy", List.of()));
		assertEquals(List.of("The Boomdandy hasn't exploded."), t.state().warning().lines());
		t.act(new Action.Confirm(t.state().warning().id()));
		points(2, 1);
		t.act(new Action.FreezePointing());
		assertEquals("Notch (Fool!)", t.state().pointing().title());
		assertEquals(2, t.state().suggestions().size(), "kill them, or put the Fool's token down instead");
		t.act(new Action.Kill(3, true));
		t.act(new Action.PointAgain());
		points(2, 3);
		t.act(new Action.FreezePointing());
		assertEquals("Papa is dead already", t.state().pointing().title());
		assertNull(t.state().pointing().outcome());
	}

	/** Once it is frozen the bar has what it came to. Opened again, everyone is told, with the bell it began with. */
	@Test
	void whenTheyMayPointAgainEveryoneIsTold() {
		exploded();
		everyonePoints();
		points(3, 7);
		points(4, 7);
		points(1, 2);
		String how = "Who dies? Look at a player and use your hand item";
		assertEquals(how, t.controller().timerBar().title());
		t.act(new Action.FreezePointing());
		assertEquals("2 point at Grumm, 1 at TheOneAndOnly", t.controller().timerBar().title());
		t.chat().clear();
		stage.heard.clear();
		t.act(new Action.PointAgain());
		assertEquals(how, t.controller().timerBar().title());
		for (int seat = 1; seat <= 7; seat++) {
			assertEquals(List.of("You may point again."), lines(seat));
			assertEquals(List.of(Stage.Sound.NOMINATION), stage.heard.get(t.player(seat)));
		}
	}

	/** Nothing of it is anywhere until everyone has seen what came before it. */
	@Test
	void itWaitsForTheShow() {
		exploded();
		stage.showing = true;
		t.controller().tick();
		int start = suggested("Everyone points at who dies").id();
		t.act(new Action.ApplySuggestion(start));
		assertEquals("Everyone is still watching: wait until the show is over.", t.errors().getLast());
		assertNull(t.state().pointing());
		assertEquals(start, suggested("Everyone points at who dies").id(), "it is still there to start");
		stage.showing = false;
		t.act(new Action.ApplySuggestion(start));
		assertNotNull(t.state().pointing());
	}

	/** Two of them, in the order they sit, whoever was picked first; the side with more fingers wins. */
	@Test
	void theFiddlersContest() {
		aDay();
		t.act(new Action.AddFabled("fiddler"));
		t.act(new Action.StartPointing("fiddler", List.of(7, 6)));
		assertEquals("Who wins?", seen(1).title(), "the two are in the light on the table");
		assertTrue(t.chat().texts(t.player(1)).stream().anyMatch(line -> line.startsWith("Who wins: ABCDEFGHIJKLMNOP or Grumm? Everyone points")));
		assertEquals(List.of(6, 7), seen(1).among());
		points(1, 2);
		assertTrue(t.chat().received(t.player(1), "You can't point at TheOneAndOnly."));
		points(1, 6);
		t.act(new Action.FreezePointing());
		assertEquals("ABCDEFGHIJKLMNOP won", t.state().pointing().title());
		assertEquals("Good won", t.state().pointing().outcome().button());
		t.act(new Action.ApplySuggestion(t.state().pointing().outcome().suggestion()));
		assertEquals(Phase.ENDED, t.state().phase());
		assertEquals(Team.GOOD, t.state().result().team());
	}

	@Test
	void twoOfTheSameSideIsAWarning() {
		aDay();
		t.act(new Action.AddFabled("fiddler"));
		t.act(new Action.StartPointing("fiddler", List.of(5, 7)));
		assertEquals(List.of("Dinnerbone and Grumm are both evil."), t.state().warning().lines());
		assertNull(t.state().pointing());
	}

	/** Nor a word of it; and should the ending be taken back, who dies is still to come, though it had been frozen. */
	@Test
	void theEndOfTheGameByDayGoesWithoutAWordOfIt() {
		exploded();
		everyonePoints();
		points(1, 7);
		t.act(new Action.FreezePointing());
		t.chat().clear();
		t.act(new Action.DeclareWinner("evil", null));
		t.act(new Action.CancelReveal());
		assertTrue(lines(1).stream().noneMatch(line -> line.contains("point")), lines(1).toString());
		assertNull(t.state().pointing());
		everyonePoints();
		assertEquals(Map.of(), t.state().pointing().fingers());
	}

	/** Killed by hand once it is frozen: there is no button left to kill them with. */
	@Test
	void whoeverIsDeadByThenIsNotToDieOnceMore() {
		exploded();
		everyonePoints();
		points(1, 2);
		t.act(new Action.FreezePointing());
		assertEquals("TheOneAndOnly dies", t.state().pointing().outcome().button());
		t.act(new Action.Kill(2, true));
		assertEquals("TheOneAndOnly is dead already", t.state().pointing().title());
		assertNull(t.state().pointing().outcome());
		assertEquals(List.of(), t.state().suggestions());
		t.act(new Action.ClosePointing());
		assertNull(t.state().pointing());
	}

	/** Without the mod they point with the buttons in the chat. */
	@Test
	void whoeverHasNoModHasButtons() {
		exploded();
		t.chat().withoutTheMod.add(t.player(2));
		t.act(new Action.ApplySuggestion(suggested("Everyone points at who dies").id()));
		Line buttons = t.chat().lines(t.player(2)).getLast();
		assertEquals("Point at:", buttons.text());
		assertEquals(8, buttons.buttons().size());
		assertEquals("/clocktower point 1", buttons.buttons().getFirst().command());
		assertTrue(t.chat().lines(t.player(1)).stream().noneMatch(line -> line.text().equals("Point at:")));
		t.chat().clear();
		points(2, 7);
		points(1, 7);
		assertEquals(List.of("You point at Grumm."), lines(2), "by day the square shows whom the others point at");
		assertEquals(List.of(), lines(1));
	}

	/** The timer of the day stands still, and what the last vote left goes. */
	@Test
	void theDaysTimerIsPutAway() {
		aDay();
		t.act(new Action.StartNominations());
		t.act(new Action.Execute(5, false, null));
		assertEquals(new Snapshot.DayTimer(Snapshot.DayTimer.Part.AFTERWARDS, -1, false), t.state().dayTimer(), "something is still to come of the execution: nothing is timed any more");
		assertNull(t.controller().timerBar());
		t.act(new Action.ApplySuggestion(suggested("Dinnerbone explodes").id(), List.of(1, 2, 7)));
		t.act(new Action.ApplySuggestion(suggested("Everyone points at who dies").id()));
		assertEquals("Who dies? Look at a player and use your hand item", t.controller().timerBar().title());
		assertTrue(t.state().dayTimer().still());
		assertTrue(t.chat().lastState(t.player(1)).dayTimer().still());
	}

	/** Nothing times what is left of that day but what the Storyteller sets, and nothing opens when it runs out. */
	@Test
	void theStorytellerCanTimeWhatIsLeftOfTheDay() {
		aDay();
		t.act(new Action.StartNominations());
		t.act(new Action.Execute(5, false, null));
		t.act(new Action.ApplySuggestion(suggested("Dinnerbone explodes").id(), List.of(1, 2, 7)));
		assertEquals("Day 1", stage.square.getLast().centre());
		t.chat().clear();
		t.act(new Action.SetDayTimer(180));
		assertEquals(List.of(), t.errors());
		assertEquals(List.of("3 minutes left."), lines(1));
		assertEquals("Time left 3:00", t.controller().timerBar().title());
		assertEquals("Time left 3:00", stage.square.getLast().centre());
		assertEquals(new Snapshot.DayTimer(Snapshot.DayTimer.Part.AFTERWARDS, 180, false), t.stateOf(1).dayTimer());
		t.act(new Action.SetDayTimer(2));
		t.ticks(40);
		assertEquals(List.of("3 minutes left.", "0:02 left.", "Time's up."), lines(1));
		assertEquals("Time's up", stage.square.getLast().centre());
		assertNull(t.controller().timerBar());
		assertEquals(new Snapshot.DayTimer(Snapshot.DayTimer.Part.AFTERWARDS, 0, false), t.stateOf(1).dayTimer(), "no nominations open");
		t.act(new Action.SetDayTimer(0));
		assertEquals("No time limit.", lines(1).getLast());
		assertEquals("Day 1", stage.square.getLast().centre());
	}

	/** However long they take to point, the day has as much time left as when they began. */
	@Test
	void theDaysTimeStandsStillWhileTheyPoint() {
		aDay();
		t.act(new Action.AddFabled("fiddler"));
		t.act(new Action.StartNominations());
		t.act(new Action.SetDayTimer(20));
		t.act(new Action.StartPointing("fiddler", List.of(6, 7)));
		t.ticks(20 * 30);
		points(1, 6);
		assertEquals(20, t.stateOf(1).dayTimer().seconds());
		assertFalse(t.chat().received(t.player(1), "The time for nominations is up."));
		t.act(new Action.ClosePointing());
		assertEquals("Nominations 0:20", t.controller().timerBar().title());
		t.ticks(20 * 5);
		assertEquals("Nominations 0:15", t.controller().timerBar().title());
	}

	/** Dusk asks first, while something is still to come of the day's execution. */
	@Test
	void duskAsksFirst() {
		aDay();
		t.act(new Action.Mark(5));
		t.next();
		assertEquals(Phase.DAY, t.state().phase());
		t.next();
		assertEquals(List.of("Dinnerbone hasn't exploded."), t.state().warning().lines());
		t.act(new Action.ApplySuggestion(suggested("Dinnerbone explodes").id(), List.of(1, 7)));
		assertEquals(List.of("2 would live, not 3."), t.state().warning().lines());
		t.act(new Action.ApplySuggestion(suggested("Dinnerbone explodes").id(), List.of(1, 2, 7)));
		t.next();
		assertEquals(List.of("Nobody has pointed yet."), t.state().warning().lines());
		t.act(new Action.Confirm(t.state().warning().id()));
		assertEquals(Phase.NIGHT, t.state().phase());
	}

	/** Whether the Storyteller's grimoire has anyone inside their home. */
	private boolean atHome() {
		return t.state().seats().stream().anyMatch(seat -> ((Snapshot.StorytellerSeat) seat).inside() != null);
	}

	/** Everyone has been sent home; seat 1's home is far off in the world. */
	private void sentHome() {
		inAWorld();
		standing.put(t.host().id(), new Players.Location("minecraft:overworld", 40, 64, 40));
		t.act(new Action.SetTownSpot("home", 0, false));
		t.act(new Action.EveryoneHome());
		assertTrue(atHome());
	}

	/** They are fetched for an explosion, and sit in the square from then on. */
	@Test
	void anExplosionBringsEveryoneBackFromTheirHomes() {
		aDay();
		t.act(new Action.Execute(5, false, null));
		sentHome();
		t.act(new Action.ApplySuggestion(suggested("Dinnerbone explodes").id(), List.of(1, 2, 7)));
		assertFalse(atHome());
	}

	/** And for the death they have pointed for, if they were sent home meanwhile: night falls with everyone in the circle. */
	@Test
	void theLastDeathBringsEveryoneBackFromTheirHomes() {
		exploded();
		everyonePoints();
		points(1, 7);
		sentHome();
		t.act(new Action.FreezePointing());
		assertTrue(atHome());
		t.act(new Action.ApplySuggestion(t.state().pointing().outcome().suggestion()));
		assertFalse(atHome());
		t.act(new Action.DismissWin());
		t.next();
		assertEquals(7, ((Stage.Scene.Dusk) stage.scenes.getLast()).seated().size());
	}

	/** Somebody in this seat of so many, who looks straight ahead at whoever sits in the other. */
	private static Players.Location lookingAt(Settings.Circle circle, int seats, int from, int at) {
		double[] own = circle.place(from - 1, seats);
		double[] other = circle.place(at - 1, seats);
		return new Players.Location("minecraft:overworld", own[0], own[1] + CircleStage.CUSHION_HEIGHT, own[2],
			CircleStage.yawToward(other[0] - own[0], other[2] - own[2]));
	}

	/** By day the hand item points at whoever its player looks at, and used on them again, at nobody. */
	@Test
	void theHandItemPointsAtWhoeverItsPlayerLooksAt() {
		exploded();
		inAWorld();
		everyonePoints();
		Settings.Circle circle = t.controller().settings().circle();
		Actor chef = t.players().getFirst();
		for (int at : new int[] {7, 2, 5}) {
			standing.put(chef.id(), lookingAt(circle, 7, 1, at));
			t.controller().useItem(chef, "hand");
			assertEquals(Map.of(1, at), seen(3).fingers());
			assertEquals("☞ " + t.seat(at).name(), stage.hotbar.getLast());
		}
		t.controller().useItem(chef, "hand");
		assertEquals(Map.of(), seen(3).fingers());
		assertEquals("You point at nobody", stage.hotbar.getLast());
		int told = stage.hotbar.size();
		double[] own = circle.place(0, 7);
		standing.put(chef.id(), new Players.Location("minecraft:overworld", own[0], own[1], own[2], 180));
		t.controller().useItem(chef, "hand");
		assertEquals(Map.of(), seen(3).fingers(), "out of the circle there is nobody");
		assertEquals(told, stage.hotbar.size());
		assertFalse(t.chat().received(chef.id(), "Your hand is up"));
	}

	/** The hand item points at whoever its player looks at: at their feet or at the name over them, but not from the floor or the sky. */
	@Test
	void somebodyIsLookedAt() {
		Settings.Circle circle = Settings.defaults().circle().at("minecraft:overworld", 0.5, 64, 0.5);
		double[] own = circle.place(0, 7);
		double[] third = circle.place(2, 7);
		float yaw = (float) CircleStage.yawToward(third[0] - own[0], third[2] - own[2]);
		BiFunction<Float, Float, OptionalInt> looking = (turned, down) -> circle.lookedAt(
			new Players.Location("minecraft:overworld", own[0], 64.4, own[2], yaw + turned, down, 1.6), 7);
		assertEquals(2, looking.apply(0f, 10f).orElseThrow());
		assertEquals(2, looking.apply(9f, 25f).orElseThrow(), "beside them, at their feet");
		assertEquals(2, looking.apply(0f, -20f).orElseThrow(), "at the name over their head");
		assertTrue(looking.apply(0f, 60f).isEmpty(), "at the floor before them");
		assertTrue(looking.apply(0f, -50f).isEmpty(), "at the sky");
		assertTrue(looking.apply(180f, 0f).isEmpty(), "out of the circle");
		assertTrue(circle.lookedAt(new Players.Location("minecraft:the_nether", own[0], 64.4, own[2], yaw, 10f, 1.6), 7).isEmpty());
	}

	/**
	 * From every seat of any circle, its player looks at whoever is nearest to the way they look, at their feet and at the name
	 * over their head all the same; or at nobody, between two who sit far apart.
	 */
	@Test
	void fromEverySeatEachOfTheOthersIsLookedAt() {
		for (int seats = 5; seats <= 20; seats++) {
			Settings.Circle circle = Settings.defaults().circle().at("minecraft:overworld", 0.5, 64, 0.5);
			// (As seen from any seat, the others are this many degrees apart.)
			float apart = 180f / seats;
			for (int from = 1; from <= seats; from++) {
				for (int at = 1; at <= seats; at++) {
					if (from == at) {
						continue;
					}
					String which = seats + " seats, from " + from + " at " + at;
					Players.Location looks = lookingAt(circle, seats, from, at);
					assertEquals(OptionalInt.of(at - 1), circle.lookedAt(looks, seats), which);
					double far = Math.hypot(circle.place(at - 1, seats)[0] - looks.x(), circle.place(at - 1, seats)[2] - looks.z());
					for (double high : new double[] {0, 1.6, CircleStage.COUNT_HEIGHT, 3}) {
						float down = (float) Math.toDegrees(Math.atan2(looks.y() + looks.eyes() - 64 - high, far));
						Players.Location there = new Players.Location(looks.dimension(), looks.x(), looks.y(), looks.z(), looks.yaw(), down, looks.eyes());
						assertEquals(OptionalInt.of(at - 1), circle.lookedAt(there, seats), which + ", " + high + " over the floor");
					}
					// (Minecraft counts on where somebody has turned right round.)
					assertEquals(OptionalInt.of(at - 1), circle.lookedAt(turned(looks, apart / 3 - 360), seats), which + ", a little beside them");
					int next = at % seats + 1;
					if (next != from) {
						assertEquals(OptionalInt.of(next - 1), circle.lookedAt(turned(looks, apart * 0.7f + 720), seats), which + ", nearer to the next one");
					}
					if (seats == 5) {
						assertEquals(OptionalInt.empty(), circle.lookedAt(turned(looks, 16), seats), which + ", between two");
					}
				}
				// Out of the circle, or at their own feet, there is nobody.
				double[] own = circle.place(from - 1, seats);
				float out = CircleStage.yawToward(own[0] - 0.5, own[2] - 0.5);
				assertEquals(OptionalInt.empty(), circle.lookedAt(new Players.Location("minecraft:overworld", own[0], own[1], own[2], out), seats));
				assertEquals(OptionalInt.empty(), circle.lookedAt(new Players.Location("minecraft:overworld", own[0], own[1], own[2], out + 180, 85, 1.62), seats));
			}
		}
	}

	private static Players.Location turned(Players.Location from, float degrees) {
		return new Players.Location(from.dimension(), from.x(), from.y(), from.z(), from.yaw() + degrees);
	}
}
