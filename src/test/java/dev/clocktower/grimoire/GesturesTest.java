package dev.clocktower.grimoire;

import static dev.clocktower.grimoire.Nights.seat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.clocktower.action.Action;
import dev.clocktower.core.Phase;
import dev.clocktower.grimoire.Nights.Table;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Line;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * What the clicks in a grimoire do, in real games: which grimoire is only looked at, and what a left click on a seat
 * does, what its tooltip says and what it shows the mouse.
 */
class GesturesTest {
	/** The Spy's seat at the table of seven. */
	private static final int SPY = 2;

	/** The latest state the game sent the player in that seat. */
	private static Snapshot own(Table t, int seat) {
		return t.sent().latest(t.players().get(seat - 1).id());
	}

	// ------------------------------------------------------------ a left click on a seat

	/** Nobody picked up, no exile call being made, nobody picked for a prompt. */
	private static final Gestures.Held NOBODY = new Gestures.Held(null, null, List.of());
	/** The last line of the Storyteller's tooltip on a seat. */
	private static final String REST = "Right-click: everything else. Middle-click: follow";
	private static final String SHIFT = "Shift-click: the same, silently (no show, nothing said)";
	private static final String ADD_TOKEN = "The purple token beside it: add a reminder token";
	private static final List<String> DAY_MENU = List.of("Click: character, alignment, nominate", REST);
	private static final List<String> NIGHT_MENU = List.of("Click: character and alignment, message", REST);
	private static final List<String> PICK = List.of("Click: pick them", REST);
	private static final List<String> UNPICK = List.of("Click: unpick them", REST);

	/** That player picked up. */
	private static Gestures.Held up(int seat) {
		return new Gestures.Held(seat, null, List.of());
	}

	/** These players picked for the open prompt, in this order. */
	private static Gestures.Held picks(Integer... seats) {
		return new Gestures.Held(null, null, List.of(seats));
	}

	/** Whether an ability the mod works out waits for players, in a game that isn't over. */
	private static boolean takesPicks(Snapshot state) {
		Snapshot.Prompt prompt = state.prompt();
		return prompt != null && prompt.automatic() && prompt.max() > 0 && state.phase() != Phase.ENDED;
	}

	/** A left click on a seat in the grimoire of whoever the state is for. */
	private static Gestures.SeatClick click(Snapshot state, int seat, Gestures.Held held, boolean top, boolean voteToken, boolean shift) {
		return Gestures.seatClick(state, state.role(), seat(state, seat), held, top, voteToken, shift);
	}

	/** The same in the middle of the token: below the top quarter, off the vote token's place, no Shift. */
	private static Gestures.SeatClick click(Snapshot state, int seat, Gestures.Held held) {
		return click(state, seat, held, false, false, false);
	}

	private static void assertSeatClick(Gestures.Does does, List<String> hints, Gestures.Offer offer, Gestures.SeatClick seatClick) {
		assertEquals(does, seatClick.does());
		assertEquals(hints, seatClick.hints());
		assertEquals(offer, seatClick.offer());
	}

	/** The game goes on until that seat's token has turned over in the grimoires, as the reveal's light lands there. */
	private static void turnOver(Table t, int id) {
		for (int tick = 0; tick < 100 && seat(t.state(), id).revealing(); tick++) {
			t.controller().tick();
		}
		assertTrue(seat(t.state(), id).shownToAll(), "seat " + id + " has turned over");
	}

	/** Where on a seat a click lands, on or off its top quarter and its vote token's place, and what the grimoire holds. */
	private record Place(Gestures.Held held, Snapshot.Seat seat, boolean top, boolean voteToken) {
		/** The click there with no Shift, in the grimoire of whoever the state is for. */
		Gestures.SeatClick click(Snapshot state) {
			return Gestures.seatClick(state, state.role(), seat, held, top, voteToken, false);
		}

		@Override
		public String toString() {
			return "seat " + seat.id() + " with " + held + (top ? ", top quarter" : "") + (voteToken ? ", vote token's place" : "");
		}
	}

	/** Every place on every seat, with nobody picked up and with each player picked up. */
	private static List<Place> everyPlace(Snapshot state) {
		List<Gestures.Held> helds = new ArrayList<>(List.of(NOBODY));
		state.seats().forEach(seat -> helds.add(up(seat.id())));
		List<Place> places = new ArrayList<>();
		for (Gestures.Held held : helds) {
			for (Snapshot.Seat seat : state.seats()) {
				for (boolean top : new boolean[] {false, true}) {
					for (boolean voteToken : new boolean[] {false, true}) {
						places.add(new Place(held, seat, top, voteToken));
					}
				}
			}
		}
		return places;
	}

	/** Every place on every seat, nobody picked up and each player picked up: no seat carries the hand. */
	private static void noSeatCarriesTheHand(Snapshot state, String moment) {
		for (Place place : everyPlace(state)) {
			assertNotEquals(Gestures.Offer.HAND, place.click(state).offer(), moment + ": " + place);
		}
	}

	// ------------------------------------------------------------ players pointing at players, and an explosion

	/** The Boomdandy in seat 4 was executed on the first day; the Imp is in seat 5. */
	private static Table executedBoomdandy(String... others) {
		List<String> characters = new ArrayList<>(List.of("washerwoman", "empath", "chef", "boomdandy", "imp"));
		characters.addAll(List.of(others));
		Table t = Nights.seated("tb", characters.toArray(String[]::new));
		t.act(new Action.Next());
		t.act(new Action.Execute(4, false, null));
		return t;
	}

	private static List<String> words(List<Gestures.Entry> menu) {
		return menu.stream().map(Gestures.Entry::words).toList();
	}

	@Test
	void whoLivesThroughAnExplosionIsClicked() {
		Table t = executedBoomdandy();
		Snapshot state = t.state();
		assertSeatClick(new Gestures.Does.Picks(List.of(5, 1)), List.of("Click: they live", REST), Gestures.Offer.NONE, click(state, 1, picks(5)));
		assertSeatClick(new Gestures.Does.Picks(List.of(5)), List.of("Click: they die", REST), Gestures.Offer.NONE, click(state, 1, picks(5, 1)));
		// Anywhere on the token, and with a player picked up too: nobody is nominated or shrouded by mistake.
		assertEquals(new Gestures.Does.Picks(List.of(2)), click(state, 2, up(1), true, false, false).does());
		assertTrue(Gestures.wouldDie(state, seat(state, 2), List.of(5, 1)));
		assertFalse(Gestures.wouldDie(state, seat(state, 1), List.of(5, 1)));
		assertFalse(Gestures.wouldDie(state, seat(state, 4), List.of(5, 1)), "dead already");
		// An ability that is open has the clicks first.
		t.act(new Action.OpenPrompt(1));
		assertTrue(Gestures.explosion(t.state()).isEmpty());
		t.act(new Action.ClosePrompt());
		assertTrue(Gestures.explosion(t.state()).isPresent());
	}

	/** The pointing after one explosion waits, and somebody else explodes too (an Alchemist with the same ability): who lives through that is picked all the same. */
	@Test
	void whoLivesIsPickedThoughSomethingElseIsToComeFirst() {
		Table t = executedBoomdandy();
		t.act(new Action.ApplySuggestion(t.state().suggestions().getFirst().id(), List.of(1, 2, 3, 5)));
		t.act(new Action.Confirm(t.state().warning().id()));
		t.act(new Action.Assign(3, "boomdandy"));
		t.act(new Action.Execute(3, true, null));
		t.act(new Action.Confirm(t.state().warning().id()));
		assertEquals(List.of("Start pointing", "Explode"), t.state().suggestions().stream().filter(waits -> waits.toCome() != null).map(waits -> waits.toCome().button()).toList());
		assertEquals("Explode", Gestures.explosion(t.state()).orElseThrow().toCome().button());
		assertEquals(new Gestures.Does.Picks(List.of(1)), click(t.state(), 1, NOBODY).does());
	}

	@Test
	void whoeverPointsClicksThePlayerTheyPointAt() {
		Table t = executedBoomdandy();
		t.act(new Action.ApplySuggestion(t.state().suggestions().getFirst().id(), List.of(1, 2, 5)));
		assertTrue(words(Gestures.seatMenu(t.state(), Snapshot.Role.STORYTELLER, seat(t.state(), 4))).contains("Start pointing"), "from the Boomdandy's own menu");
		assertFalse(words(Gestures.seatMenu(t.state(), Snapshot.Role.STORYTELLER, seat(t.state(), 1))).contains("Start pointing"));
		t.act(new Action.StartPointing("boomdandy", List.of()));
		// The dead too, at anyone, themselves as well.
		assertSeatClick(new Gestures.Does.Send(new Action.Point(5)), List.of("Click: point at them"), Gestures.Offer.NONE, click(own(t, 3), 5, NOBODY));
		assertSeatClick(new Gestures.Does.Send(new Action.Point(3)), List.of("Click: point at them"), Gestures.Offer.NONE, click(own(t, 3), 3, NOBODY));
		t.controller().handleAction(t.players().get(2), new Action.Point(5));
		assertSeatClick(new Gestures.Does.Send(new Action.Point(null)), List.of("Click: point at nobody"), Gestures.Offer.NONE, click(own(t, 3), 5, NOBODY));
		assertEquals(List.of("Points at Dinnerbone", "Click: point at them"), click(own(t, 1), 3, NOBODY).hints());
		assertEquals("Points at Dinnerbone", click(t.state(), 3, NOBODY).hints().getFirst());

		// Meanwhile the game goes no further, and nobody is nominated.
		assertTrue(Gestures.keys(t.state(), false).stream().noneMatch(key -> key.name().equals("N")));
		noSeatCarriesTheHand(t.state(), "while players point");
		List<String> menu = words(Gestures.seatMenu(t.state(), Snapshot.Role.STORYTELLER, seat(t.state(), 1)));
		assertFalse(menu.contains("Nominates themselves") || menu.contains("Execute (dies)"), menu.toString());
		assertFalse(words(Gestures.seatMenu(t.state(), Snapshot.Role.STORYTELLER, seat(t.state(), 4))).contains("Start pointing"), "they do already");

		// Once it is frozen a click does nothing: one a moment too late isn't for guessing.
		t.act(new Action.FreezePointing());
		assertSeatClick(new Gestures.Does.Nothing(), List.of("Points at Dinnerbone"), Gestures.Offer.NONE, click(own(t, 1), 3, NOBODY));
		assertTrue(PointingGestures.onlyPoints(own(t, 1)));
		assertFalse(PointingGestures.onlyPoints(t.state()), "the Storyteller's grimoire is what it always is");
		t.act(new Action.ClosePointing());
		assertEquals(List.of("Click: guess their character", ADD_TOKEN), click(own(t, 1), 3, NOBODY).hints());
	}

	/**
	 * In the night too: from the freeze until they have closed their eyes, a Minion's click that comes a moment too late does
	 * nothing, anywhere on anyone. To guess who somebody is there is the menu of a right click all the while.
	 */
	@Test
	void untilTheMinionsHaveClosedTheirEyesAClickDoesNothing() {
		Table t = Nights.lilMonstasLine();
		List<Integer> minions = t.state().evilInfo().minions().seats();
		int minion = minions.getFirst();
		int babysits = minions.getLast();
		t.act(new Action.StartPointing("lilmonsta", List.of()));
		minions.forEach(id -> t.controller().handleAction(t.players().get(id - 1), new Action.Point(babysits)));
		t.act(new Action.FreezePointing());
		Snapshot frozen = own(t, minion);
		String at = "Points at " + seat(frozen, babysits).name();
		for (Place place : everyPlace(frozen)) {
			List<String> hints = minions.contains(place.seat().id()) ? List.of(at) : List.of();
			assertSeatClick(new Gestures.Does.Nothing(), hints, Gestures.Offer.NONE, place.click(frozen));
		}

		t.act(new Action.ApplySuggestion(t.state().pointing().outcome().suggestion()));
		Snapshot closing = own(t, minion);
		assertEquals("Close your eyes", closing.pointing().title());
		for (Place place : everyPlace(closing)) {
			assertEquals(Gestures.SeatClick.NOTHING, place.click(closing), place.toString());
		}
		for (Snapshot state : List.of(frozen, closing)) {
			assertEquals("Guess their character…", words(Gestures.seatMenu(state, state.role(), seat(state, babysits))).getFirst());
		}
		for (int tick = 0; tick < 100 && own(t, minion).pointing() != null; tick++) {
			t.controller().tick();
		}
		assertSeatClick(new Gestures.Does.Ask(babysits), List.of("Click: guess their character", ADD_TOKEN), Gestures.Offer.NONE,
			click(own(t, minion), babysits, NOBODY));
	}

	/** The Fiddler's contest is between two players, who are chosen first; nobody else can be pointed at. */
	@Test
	void theFiddlersContestIsBetweenTwo() {
		Table t = Nights.seated("tb", "washerwoman", "empath", "chef", "poisoner", "imp");
		t.act(new Action.AddFabled("fiddler"));
		assertFalse(PointingGestures.canChooseTwo(t.state(), "fiddler"), "not in the night");
		t.act(new Action.Next());
		Snapshot.Character fiddler = t.state().fabled().getFirst();
		assertEquals("Start pointing…", Gestures.npcMenu(t.state(), fiddler).getFirst().words());
		assertEquals(List.of("Start pointing…"), words(PointingGestures.start(t.state())));
		assertTrue(PointingGestures.canChooseTwo(t.state(), "fiddler"));
		assertEquals(5, ((Snapshot.Storyteller) t.state()).theDemon(), "the Demon is one of them, picked beforehand");
		t.act(new Action.StartPointing("fiddler", List.of(5, 2)));
		assertEquals(List.of(2, 5), own(t, 1).pointing().among());
		assertSeatClick(new Gestures.Does.Nothing(), List.of(), Gestures.Offer.NONE, click(own(t, 1), 3, NOBODY));
		assertEquals(new Gestures.Does.Send(new Action.Point(2)), click(own(t, 1), 2, NOBODY).does());
		assertFalse(PointingGestures.canChooseTwo(t.state(), "fiddler"), "while they point");
		t.act(new Action.ClosePointing());
		t.act(new Action.Assign(4, "vigormortis"));
		assertNull(((Snapshot.Storyteller) t.state()).theDemon(), "with two Demons it is the Storyteller's to say which");
	}

	/** The one a contest begins with; null for nobody. */
	private static Integer theDemon(Table t) {
		return ((Snapshot.Storyteller) t.state()).theDemon();
	}

	/** Whoever is the Demon now is picked beforehand: one who has died and lives on, or whoever babysits one that is nobody's; but nobody who is dead. */
	@Test
	void theDemonIsPickedBeforehandHoweverTheyAreIt() {
		Table t = Nights.seated("tb", "washerwoman", "empath", "boomdandy", "poisoner", "zombuul", "chef");
		t.act(new Action.AddFabled("fiddler"));
		t.act(new Action.Next());
		t.act(new Action.Kill(5, false));
		assertNull(theDemon(t), "dead, as far as anyone knows yet");
		Snapshot.Suggestion livesOn = t.state().suggestions().getFirst();
		assertEquals("Dinnerbone (Zombuul) lives on, looking dead", livesOn.text());
		t.act(new Action.ApplySuggestion(livesOn.id()));
		assertFalse(seat(t.state(), 5).alive(), "to everyone's eyes");
		assertEquals(5, theDemon(t));
		t.act(new Action.StartPointing("fiddler", List.of(theDemon(t), 2)));
		assertEquals(List.of(2, 5), own(t, 1).pointing().among());
		t.act(new Action.ClosePointing());
		// Who lives through an explosion begins with the same one.
		t.act(new Action.Execute(3, false, null));
		assertEquals(List.of(5), Gestures.explosion(t.state()).orElseThrow().toCome().picks().picked());

		t = Nights.lilMonstasLine();
		assertNull(theDemon(t), "nobody babysits yet");
		int babysits = t.state().evilInfo().minions().seats().getFirst();
		t.act(new Action.Babysits(babysits));
		assertEquals(babysits, theDemon(t));
		t.act(new Action.Kill(babysits, true));
		assertNull(theDemon(t));
	}

	@Test
	void byDayAClickPicksAPlayerUpAndASecondPutsThemDown() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		Snapshot state = t.state();
		assertEquals(Phase.DAY, state.phase());
		assertSeatClick(new Gestures.Does.PickUp(3), DAY_MENU, Gestures.Offer.NONE, click(state, 3, NOBODY));
		assertSeatClick(new Gestures.Does.PutDown(), DAY_MENU, Gestures.Offer.NONE, click(state, 3, up(3)));
	}

	@Test
	void byDayWithAPlayerPickedUpTheOthersCarryTheHandAndAClickNominates() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		Snapshot state = t.state();
		Gestures.Does nominates = new Gestures.Does.SendAndPutDown(new Action.Nominate(3, 1));
		for (boolean top : new boolean[] {false, true}) {
			for (boolean voteToken : new boolean[] {false, true}) {
				for (boolean shift : new boolean[] {false, true}) {
					assertSeatClick(nominates, List.of("Click: Papa nominates Notch", REST), Gestures.Offer.HAND,
						click(state, 1, up(3), top, voteToken, shift));
				}
			}
		}
		t.act(new Action.Nominate(3, 1));
		Snapshot.Vote vote = t.state().vote();
		assertNotNull(vote, "a vote is on");
		assertEquals(3, vote.nominator());
		assertEquals(1, vote.nominee());
	}

	@Test
	void aTravellerPickedUpWhoHasLeftNominatesAsSomeoneUnknown() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.controller().addTraveller(t.host(), UUID.randomUUID(), "Alex", "scapegoat", "evil");
		int alex = t.state().seats().stream().filter(seat -> seat.name().equals("Alex")).findFirst().orElseThrow().id();
		t.act(new Action.TravellerLeaves(alex));
		Snapshot state = t.state();
		assertTrue(state.seats().stream().noneMatch(seat -> seat.id() == alex), "their seat has gone");
		assertSeatClick(new Gestures.Does.SendAndPutDown(new Action.Nominate(alex, 1)), List.of("Click: ? nominates Notch", REST),
			Gestures.Offer.HAND, click(state, 1, up(alex)));
	}

	@Test
	void duringAVoteNoClickNominates() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.Nominate(1, 3));
		Snapshot state = t.state();
		assertNotNull(state.vote(), "a vote is on");
		assertSeatClick(new Gestures.Does.PickUp(2), List.of("Click: character and alignment", REST), Gestures.Offer.NONE,
			click(state, 2, up(5)));
		noSeatCarriesTheHand(state, "the vote");
	}

	@Test
	void onTheTopQuarterByDayAClickKillsAndWithShiftSilently() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		Snapshot state = t.state();
		assertSeatClick(new Gestures.Does.Send(new Action.Kill(1, false)), List.of("Click: shroud (kill)", SHIFT, REST),
			Gestures.Offer.SHROUD, click(state, 1, NOBODY, true, false, false));
		Gestures.Does quietly = click(state, 1, NOBODY, true, false, true).does();
		assertEquals(new Gestures.Does.Send(new Action.Kill(1, true)), quietly);
		t.act(((Gestures.Does.Send) quietly).action());
		assertFalse(seat(t.state(), 1).alive());
	}

	@Test
	void onTheTopQuarterAtNightAClickAsksHowTheyDied() {
		Table t = Nights.seven();
		Snapshot first = t.state();
		t.act(new Action.Next());
		t.act(new Action.Next());
		// (The Imp's step waits for a player: a click would pick.)
		t.act(new Action.ClosePrompt());
		Snapshot next = t.state();
		assertEquals(Phase.FIRST_NIGHT, first.phase());
		assertEquals(Phase.NIGHT, next.phase());
		for (Snapshot state : List.of(first, next)) {
			assertSeatClick(new Gestures.Does.Ask(1), List.of("Click: shroud (choose how they died)", SHIFT, REST), Gestures.Offer.SHROUD,
				click(state, 1, NOBODY, true, false, false));
			assertEquals(new Gestures.Does.Send(new Action.Kill(1, true)), click(state, 1, NOBODY, true, false, true).does());
		}
	}

	/** The answers offered to how a player died in the night, in a game with these characters. */
	private static List<String> deathTokens(String script, String... characters) {
		Table t = Table.inSetup(script, characters);
		t.controller().start(t.host());
		return Gestures.deathTokens(t.state()).stream().map(token -> token.character().name() + ": " + token.words()).toList();
	}

	/** (The Undertaker's, the Godfather's and the Zombuul's "Died Today" notes a death by day: nobody dies of it.) */
	@Test
	void howTheyDiedIsAnsweredWithTheTokensOfDeathsAndNoOthers() {
		assertEquals(List.of("Imp: Dead"), deathTokens("tb", "undertaker", "imp", "washerwoman", "empath", "poisoner"));
		assertEquals(List.of("Zombuul: Dead", "Godfather: Dead", "Gossip: Dead"),
			deathTokens("bmr", "zombuul", "godfather", "gossip", "fool", "tealady"));
	}

	/** (To be put beside a player: the Drunk's as well as the Chef's it holds, the Fabled's, and the Undertaker's note.) */
	@Test
	void theTokensToPlaceAreThoseOfEveryCharacterInPlay() {
		Table t = Table.inSetup("tb", "undertaker", "imp", "washerwoman", "chef", "poisoner");
		t.act(new Action.AddToken(4, "Is The Drunk", "drunk"));
		t.act(new Action.AddFabled("angel"));
		t.controller().start(t.host());
		Map<String, List<String>> tokens = new HashMap<>();
		Gestures.charactersInPlay(t.state()).forEach(c -> assertNull(tokens.put(c.name(), c.reminders()), c.name() + " is there once"));
		assertEquals(Set.of("Undertaker", "Imp", "Washerwoman", "Chef", "Drunk", "Poisoner", "Angel"), tokens.keySet());
		assertEquals(List.of("Died Today"), tokens.get("Undertaker"));
	}

	@Test
	void onADeadPlayersShroudAClickRevivesAndTheVoteTokensPlaceMarksTheirVote() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.Kill(1, true));
		Snapshot state = t.state();
		assertFalse(seat(state, 1).alive());
		assertTrue(seat(state, 1).ghost(), "they have their ghost vote");
		assertSeatClick(new Gestures.Does.Send(new Action.Revive(1, false)), List.of("Click: remove the shroud (revive)", SHIFT, REST),
			Gestures.Offer.NONE, click(state, 1, NOBODY, true, false, false));
		assertEquals(new Gestures.Does.Send(new Action.Revive(1, true)), click(state, 1, NOBODY, true, false, true).does());
		// The vote token's place lies in the top quarter: the screen asks with both, and the vote token comes first.
		for (boolean top : new boolean[] {false, true}) {
			for (boolean shift : new boolean[] {false, true}) {
				assertSeatClick(new Gestures.Does.Send(new Action.TakeGhostVote(1)), List.of("Click: mark their ghost vote used"),
					Gestures.Offer.VOTE_TOKEN, click(state, 1, NOBODY, top, true, shift));
			}
		}
		t.act(new Action.TakeGhostVote(1));
		Snapshot spent = t.state();
		assertFalse(seat(spent, 1).ghost(), "their ghost vote is spent");
		for (boolean top : new boolean[] {false, true}) {
			for (boolean shift : new boolean[] {false, true}) {
				assertSeatClick(new Gestures.Does.Send(new Action.GiveGhostVote(1)), List.of("Click: give back their ghost vote"),
					Gestures.Offer.NONE, click(spent, 1, NOBODY, top, true, shift));
			}
		}
		// A living player has no vote token: that place is the top quarter's where it lies in it, and the token's below.
		assertEquals(new Gestures.Does.Send(new Action.Kill(2, false)), click(state, 2, NOBODY, true, true, false).does());
		assertEquals(new Gestures.Does.PickUp(2), click(state, 2, NOBODY, false, true, false).does());
	}

	@Test
	void atNightTheVoteTokensPlaceStillMarksTheirVote() {
		Table t = Nights.seven();
		t.act(new Action.Kill(1, true));
		Snapshot state = t.state();
		assertEquals(Phase.FIRST_NIGHT, state.phase());
		assertFalse(seat(state, 1).alive());
		assertTrue(seat(state, 1).ghost(), "they have their ghost vote");
		for (boolean top : new boolean[] {false, true}) {
			for (boolean shift : new boolean[] {false, true}) {
				assertSeatClick(new Gestures.Does.Send(new Action.TakeGhostVote(1)), List.of("Click: mark their ghost vote used"),
					Gestures.Offer.VOTE_TOKEN, click(state, 1, NOBODY, top, true, shift));
			}
		}
	}

	@Test
	void theVoteTokensPlaceIsForTheHandWhileAPlayerIsPickedUp() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.Kill(1, true));
		Snapshot state = t.state();
		assertSeatClick(new Gestures.Does.SendAndPutDown(new Action.Nominate(3, 1)), List.of("Click: Papa nominates Notch", REST),
			Gestures.Offer.HAND, click(state, 1, up(3), true, true, false));
	}

	@Test
	void withAnAbilityOpenTheTooltipSaysWhoAClickPicks() {
		Snapshot state = Nights.byDayAPrompt().state();
		assertEquals(Phase.DAY, state.phase());
		assertTrue(state.prompt().automatic());
		assertEquals(1, state.prompt().max());
		assertSeatClick(new Gestures.Does.Picks(List.of(4)), PICK, Gestures.Offer.NONE, click(state, 4, NOBODY));
		assertSeatClick(new Gestures.Does.Picks(List.of()), UNPICK, Gestures.Offer.NONE, click(state, 4, picks(4)));
		// No room left: the click does nothing, and the tooltip has no line for it.
		assertSeatClick(new Gestures.Does.Nothing(), List.of(REST), Gestures.Offer.NONE, click(state, 5, picks(4)));
		Snapshot butler = Nights.theButler().state();
		assertTrue(butler.phase().isNight());
		assertSeatClick(new Gestures.Does.Picks(List.of(1)), PICK, Gestures.Offer.NONE, click(butler, 1, NOBODY));
		assertSeatClick(new Gestures.Does.Picks(List.of()), UNPICK, Gestures.Offer.NONE, click(butler, 1, picks(1)));
		assertSeatClick(new Gestures.Does.Nothing(), List.of(REST), Gestures.Offer.NONE, click(butler, 2, picks(1)));
	}

	@Test
	void theFortuneTellersTwoPicksKeepTheOrderTheyWereClickedIn() {
		Snapshot state = Nights.theFortuneTeller().state();
		assertEquals(2, state.prompt().max());
		assertEquals(new Gestures.Does.Picks(List.of(2)), click(state, 2, NOBODY).does());
		assertEquals(new Gestures.Does.Picks(List.of(2, 3)), click(state, 3, picks(2)).does());
		// No room left.
		assertSeatClick(new Gestures.Does.Nothing(), List.of(REST), Gestures.Offer.NONE, click(state, 4, picks(2, 3)));
		assertSeatClick(new Gestures.Does.Picks(List.of(3)), UNPICK, Gestures.Offer.NONE, click(state, 2, picks(2, 3)));
		assertEquals(new Gestures.Does.Picks(List.of(3, 2)), click(state, 2, picks(3)).does());
	}

	/** An ability that may take nobody takes players up to the most it allows, in the order they were clicked. */
	@Test
	void anAbilityThatMayTakeNobodyTakesPlayersUpToItsMost() {
		Snapshot po = Nights.thePo().state();
		assertEquals(0, po.prompt().min());
		assertEquals(1, po.prompt().max());
		assertEquals(new Gestures.Does.Picks(List.of(1)), click(po, 1, NOBODY).does());
		assertEquals(new Gestures.Does.Nothing(), click(po, 2, picks(1)).does(), "no room left");
		Snapshot seamstress = Nights.theSeamstress().state();
		assertEquals(0, seamstress.prompt().min());
		assertEquals(2, seamstress.prompt().max());
		assertEquals(new Gestures.Does.Picks(List.of(2)), click(seamstress, 2, NOBODY).does());
		assertEquals(new Gestures.Does.Picks(List.of(2, 1)), click(seamstress, 1, picks(2)).does());
		assertEquals(new Gestures.Does.Nothing(), click(seamstress, 4, picks(2, 1)).does(), "no room left");
	}

	@Test
	void anAbilityThatTakesNoPlayerLeavesTheClickToPickThePlayerUp() {
		Snapshot state = Nights.theCourtier().state();
		assertTrue(state.prompt().automatic());
		assertEquals(0, state.prompt().max(), "a character and no player");
		assertSeatClick(new Gestures.Does.PickUp(2), NIGHT_MENU, Gestures.Offer.NONE, click(state, 2, NOBODY));
	}

	/** Also where the shroud and the vote token go: nobody is killed, revived or loses their ghost vote by mistake. */
	@Test
	void withAnAbilityOpenAClickAnywhereOnATokenPicksThePlayer() {
		Table t = Nights.byDayAPrompt();
		t.act(new Action.Kill(3, true));
		Snapshot state = t.state();
		assertFalse(seat(state, 3).alive());
		assertTrue(takesPicks(state), "the Slayer's shot waits for a player");
		for (int id : new int[] {3, 4}) {
			for (boolean top : new boolean[] {false, true}) {
				for (boolean voteToken : new boolean[] {false, true}) {
					for (boolean shift : new boolean[] {false, true}) {
						assertSeatClick(new Gestures.Does.Picks(List.of(id)), PICK, Gestures.Offer.NONE,
							click(state, id, NOBODY, top, voteToken, shift));
						assertSeatClick(new Gestures.Does.Picks(List.of()), UNPICK, Gestures.Offer.NONE,
							click(state, id, picks(id), top, voteToken, shift));
						assertSeatClick(new Gestures.Does.Nothing(), List.of(REST), Gestures.Offer.NONE,
							click(state, id, picks(5), top, voteToken, shift));
					}
				}
			}
		}
		t.act(new Action.ClosePrompt());
		assertSeatClick(new Gestures.Does.Send(new Action.Kill(4, false)), List.of("Click: shroud (kill)", SHIFT, REST),
			Gestures.Offer.SHROUD, click(t.state(), 4, NOBODY, true, false, false));
	}

	@Test
	void withAnAbilityOpenThatTakesNoPlayerTheTopQuarterStillShrouds() {
		Snapshot byHand = Nights.byDayAHandRunPrompt().state();
		assertSeatClick(new Gestures.Does.Send(new Action.Kill(4, false)), List.of("Click: shroud (kill)", SHIFT, REST),
			Gestures.Offer.SHROUD, click(byHand, 4, NOBODY, true, false, false));
		Snapshot courtier = Nights.theCourtier().state();
		assertSeatClick(new Gestures.Does.Ask(2), List.of("Click: shroud (choose how they died)", SHIFT, REST), Gestures.Offer.SHROUD,
			click(courtier, 2, NOBODY, true, false, false));
	}

	@Test
	void withAnAbilityOpenNoPlayerCarriesTheHand() {
		Snapshot automatic = Nights.byDayAPrompt().state();
		noSeatCarriesTheHand(automatic, "the Slayer's shot");
		noSeatCarriesTheHand(Nights.byDayAHandRunPrompt().state(), "an ability run by hand");
		assertEquals(new Gestures.Does.Picks(List.of(4)), click(automatic, 4, up(3)).does());
	}

	/** The click moves the pick-up, as at night; once the ability is closed, it nominates again. */
	@Test
	void withAByHandAbilityOpenASecondClickPicksTheOtherPlayerUp() {
		Table t = Nights.byDayAHandRunPrompt();
		Snapshot state = t.state();
		assertEquals(Phase.DAY, state.phase());
		assertNull(state.vote(), "no vote is on");
		assertNotNull(state.prompt(), "an ability is open");
		assertFalse(state.prompt().automatic(), "run by hand");
		assertSeatClick(new Gestures.Does.PickUp(1), DAY_MENU, Gestures.Offer.NONE, click(state, 1, up(3)));
		t.act(new Action.ClosePrompt());
		assertSeatClick(new Gestures.Does.SendAndPutDown(new Action.Nominate(3, 1)), List.of("Click: Papa nominates Notch", REST),
			Gestures.Offer.HAND, click(t.state(), 1, up(3)));
	}

	@Test
	void onTheFirstNightASecondClickMovesThePickUp() {
		Snapshot state = Nights.seven().state();
		assertEquals(Phase.FIRST_NIGHT, state.phase());
		assertSeatClick(new Gestures.Does.PickUp(1), NIGHT_MENU, Gestures.Offer.NONE, click(state, 1, up(3)));
		noSeatCarriesTheHand(state, "the first night");
	}

	@Test
	void atNightWithAByHandAbilityASecondClickMovesThePickUp() {
		Snapshot state = Nights.byHandWithItsPromptOpen().state();
		assertTrue(state.phase().isNight());
		assertFalse(state.prompt().automatic(), "run by hand");
		assertSeatClick(new Gestures.Does.PickUp(1), NIGHT_MENU, Gestures.Offer.NONE, click(state, 1, up(3)));
	}

	@Test
	void whileAnExileIsCalledAClickAnywhereOnATokenIsTheCalls() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		Snapshot state = t.state();
		Gestures.Does calls = new Gestures.Does.SendExileCall(new Action.CallForExile(1, 3));
		Gestures.Held exile = new Gestures.Held(null, 1, List.of());
		List<String> names = List.of("Click: Notch calls for the exile of Papa", REST);
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(state, 3, exile));
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(state, 3, exile, true, false, false));
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(state, 3, new Gestures.Held(5, 1, List.of())));
		// Also on a dead player's vote token, which lies in the top quarter.
		t.act(new Action.Kill(3, true));
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(t.state(), 3, exile, true, true, false));
	}

	@Test
	void anExileCallLeftOnCallsAtNightAfterTheGameAndBeforeTheNext() {
		Table t = Nights.seven();
		Gestures.Held exile = new Gestures.Held(null, 1, List.of());
		Gestures.Does calls = new Gestures.Does.SendExileCall(new Action.CallForExile(1, 3));
		List<String> names = List.of("Click: Notch calls for the exile of Papa", REST);
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(t.state(), 3, exile));
		t.act(new Action.CallForExile(1, 3));
		assertNull(t.state().vote(), "the game refuses it");
		assertEquals(Line.Kind.ERROR, t.sent().lines(t.host().id()).getLast().kind());
		t.act(new Action.DeclareWinner("evil", null));
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(t.state(), 3, exile));
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(t.state(), 3, exile, true, false, false));
		t.act(new Action.NewGame("tb"));
		t.controller().addPlayer(t.host(), UUID.randomUUID(), "Alex");
		Snapshot next = t.state();
		assertEquals(Phase.SETUP, next.phase());
		int alex = next.seats().getFirst().id();
		// The call is still seat 1's, and in the new game seat 1 is Alex's.
		assertSeatClick(new Gestures.Does.SendExileCall(new Action.CallForExile(1, alex)),
			List.of("Click: Alex calls for the exile of Alex", REST), Gestures.Offer.NONE, click(next, alex, exile, true, false, false));
	}

	@Test
	void afterTheGameAClickRevealsAPlayerOnce() {
		Table t = Nights.seven();
		t.act(new Action.DeclareWinner("evil", null));
		Snapshot state = t.state();
		assertEquals(Phase.ENDED, state.phase());
		Gestures.Does reveals = new Gestures.Does.Send(new Action.RevealCharacter(3));
		for (Gestures.Held held : List.of(NOBODY, up(3), up(1))) {
			for (boolean top : new boolean[] {false, true}) {
				for (boolean voteToken : new boolean[] {false, true}) {
					for (boolean shift : new boolean[] {false, true}) {
						assertSeatClick(reveals, List.of("Click: reveal them to everyone"), Gestures.Offer.NONE,
							click(state, 3, held, top, voteToken, shift));
					}
				}
			}
		}
		t.act(new Action.RevealCharacter(3));
		assertSeatClick(new Gestures.Does.Nothing(), List.of("Being revealed…"), Gestures.Offer.NONE, click(t.state(), 3, NOBODY));
		turnOver(t, 3);
		assertSeatClick(new Gestures.Does.Nothing(), List.of("Everyone has been shown their character"), Gestures.Offer.NONE,
			click(t.state(), 3, NOBODY));
	}

	/**
	 * Every place on every seat in every night of {@link Nights} but those after the game, with nobody and with each
	 * player picked up: the hand only where the click nominates, by day with no vote; the faint vote token only where the
	 * click marks a dead player's ghost vote used.
	 */
	@Test
	void inEveryNightTheHandAndTheVoteTokenAreOfferedOnlyForTheirClicks() throws ReflectiveOperationException {
		for (Map.Entry<String, Table> night : Nights.all().entrySet()) {
			Snapshot state = night.getValue().state();
			if (state.phase() == Phase.ENDED) {
				continue;
			}
			for (Place place : everyPlace(state)) {
				Gestures.SeatClick click = place.click(state);
				String where = night.getKey() + ": " + place;
				if (click.offer() == Gestures.Offer.HAND) {
					assertTrue(state.phase() == Phase.DAY && state.vote() == null, where);
					assertTrue(nominates(click), where);
				}
				if (click.offer() == Gestures.Offer.VOTE_TOKEN) {
					assertTrue(!place.seat().alive() && place.seat().ghost(), where);
					assertEquals(new Gestures.Does.Send(new Action.TakeGhostVote(place.seat().id())), click.does(), where);
				}
			}
		}
	}

	private static boolean nominates(Gestures.SeatClick click) {
		return click.does() instanceof Gestures.Does.SendAndPutDown(var action) && action instanceof Action.Nominate;
	}

	/**
	 * Every place on every seat in every night of {@link Nights}, with nobody and with each player picked up: a click
	 * nominates only where the hand shows.
	 */
	@Test
	void inEveryNightNoClickNominatesWithoutTheHand() throws ReflectiveOperationException {
		for (Map.Entry<String, Table> night : Nights.all().entrySet()) {
			Snapshot state = night.getValue().state();
			for (Place place : everyPlace(state)) {
				Gestures.SeatClick click = place.click(state);
				if (nominates(click)) {
					assertEquals(Gestures.Offer.HAND, click.offer(), night.getKey() + ": " + place);
				}
			}
		}
	}

	/**
	 * Every place on every seat in every night of {@link Nights}, with nobody and with each player picked up, and the
	 * first players picked for the open ability, as many as it takes: the tooltip's first line says what a click does
	 * wherever it does something, and nowhere else.
	 */
	@Test
	void inEveryNightAClickThatDoesNothingSaysNoClick() throws ReflectiveOperationException {
		for (Map.Entry<String, Table> night : Nights.all().entrySet()) {
			Snapshot state = night.getValue().state();
			Snapshot.Prompt prompt = state.prompt();
			List<Integer> full = state.seats().stream().map(Snapshot.Seat::id).limit(prompt == null ? 0 : prompt.max()).toList();
			for (Place place : everyPlace(state)) {
				Place picked = new Place(new Gestures.Held(place.held().pickedUp(), null, full), place.seat(), place.top(), place.voteToken());
				Gestures.SeatClick click = picked.click(state);
				assertEquals(!(click.does() instanceof Gestures.Does.Nothing), click.hints().getFirst().startsWith("Click: "),
					night.getKey() + ": " + picked + ": " + click);
			}
		}
	}

	/**
	 * Every place on every seat in every night of {@link Nights} where an ability waits for players, with nobody and with
	 * each player picked up: a click there picks the player, and the seat shows the mouse nothing.
	 */
	@Test
	void inEveryNightAClickPicksWhileAnAbilityWaitsForPlayers() throws ReflectiveOperationException {
		int waiting = 0;
		for (Map.Entry<String, Table> night : Nights.all().entrySet()) {
			Snapshot state = night.getValue().state();
			if (!takesPicks(state)) {
				continue;
			}
			waiting++;
			for (Place place : everyPlace(state)) {
				assertEquals(new Gestures.SeatClick(new Gestures.Does.Picks(List.of(place.seat().id())), PICK, Gestures.Offer.NONE),
					place.click(state), night.getKey() + ": " + place);
			}
		}
		assertTrue(waiting > 5, waiting + " nights");
	}

	/**
	 * Every seat in every night of {@link Nights} but those after the game and those where an ability waits for players,
	 * with nobody picked up: a click on a living player's top quarter shrouds them, by day at once and at night after
	 * asking how they died; a click on a dead player's vote token's place marks their ghost vote used, or gives it back.
	 */
	@Test
	void inEveryNightTheTopQuarterShroudsAndTheVoteTokensPlaceMarksTheGhostVote() throws ReflectiveOperationException {
		for (Map.Entry<String, Table> night : Nights.all().entrySet()) {
			Snapshot state = night.getValue().state();
			if (state.phase() == Phase.ENDED || takesPicks(state)) {
				continue;
			}
			boolean day = state.phase() == Phase.DAY;
			for (Place place : everyPlace(state)) {
				if (!place.held().equals(NOBODY)) {
					continue;
				}
				Snapshot.Seat seat = place.seat();
				int id = seat.id();
				String where = night.getKey() + ": " + place;
				if (seat.alive() && place.top()) {
					Gestures.SeatClick shrouds = day
						? new Gestures.SeatClick(new Gestures.Does.Send(new Action.Kill(id, false)), List.of("Click: shroud (kill)", SHIFT, REST),
							Gestures.Offer.SHROUD)
						: new Gestures.SeatClick(new Gestures.Does.Ask(id), List.of("Click: shroud (choose how they died)", SHIFT, REST),
							Gestures.Offer.SHROUD);
					assertEquals(shrouds, place.click(state), where);
				}
				if (!seat.alive() && place.voteToken()) {
					Gestures.SeatClick marks = new Gestures.SeatClick(new Gestures.Does.Send(new Action.TakeGhostVote(id)),
						List.of("Click: mark their ghost vote used"), Gestures.Offer.VOTE_TOKEN);
					Gestures.SeatClick givesBack = new Gestures.SeatClick(new Gestures.Does.Send(new Action.GiveGhostVote(id)),
						List.of("Click: give back their ghost vote"), Gestures.Offer.NONE);
					assertEquals(seat.ghost() ? marks : givesBack, place.click(state), where);
				}
			}
		}
	}

	@Test
	void aPlayerClickGuessesAnotherPlayerAndNotThemselves() {
		Snapshot papa = own(Nights.seven(), 3);
		assertEquals(Snapshot.Role.PLAYER, papa.role());
		assertSeatClick(new Gestures.Does.Ask(1), List.of("Click: guess their character", ADD_TOKEN), Gestures.Offer.NONE,
			click(papa, 1, NOBODY));
		assertSeatClick(new Gestures.Does.Nothing(), List.of(ADD_TOKEN), Gestures.Offer.NONE, click(papa, 3, NOBODY));
	}

	/** After the game a click still opens the guess, on a token face down or turned over. */
	@Test
	void afterTheGameAPlayerStillGuessesFaceDownTokens() {
		Table t = Nights.seven();
		t.act(new Action.DeclareWinner("evil", null));
		Snapshot papa = own(t, 3);
		assertEquals(Phase.ENDED, papa.phase());
		assertSeatClick(new Gestures.Does.Ask(1), List.of("Face down until the Storyteller reveals it"), Gestures.Offer.NONE,
			click(papa, 1, NOBODY));
		t.act(new Action.RevealCharacter(1));
		turnOver(t, 1);
		Snapshot revealed = own(t, 3);
		assertNotNull(seat(revealed, 1).revealed());
		assertSeatClick(new Gestures.Does.Ask(1), List.of("Revealed by the Storyteller"), Gestures.Offer.NONE, click(revealed, 1, NOBODY));
	}

	@Test
	void aPlayerSentTheGrimoireClicksNothingInIt() {
		Table t = Nights.seven();
		t.act(new Action.Kill(1, true));
		t.showGrimoire(SPY);
		Snapshot shown = t.copyOf(SPY);
		for (Gestures.Held held : List.of(NOBODY, up(3), new Gestures.Held(3, 1, List.of(4)))) {
			for (Snapshot.Seat seat : shown.seats()) {
				for (boolean top : new boolean[] {false, true}) {
					for (boolean voteToken : new boolean[] {false, true}) {
						for (boolean shift : new boolean[] {false, true}) {
							assertSeatClick(new Gestures.Does.Nothing(), List.of(), Gestures.Offer.NONE,
								Gestures.seatClick(shown, shown.role(), seat, held, top, voteToken, shift));
						}
					}
				}
			}
		}
	}

	/**
	 * A click follows the rules of the grimoire it is made in: until the screen is swapped for the one of a new role,
	 * the screen still open asks with its own, whatever the latest state says.
	 */
	@Test
	void aClickFollowsTheRulesOfTheGrimoireItIsMadeIn() {
		Table t = Nights.seven();
		Snapshot onlookers = t.sent().latest(t.passerby().id());
		assertEquals(Snapshot.Role.NONE, onlookers.role());
		Snapshot.Seat notch = seat(onlookers, 1);
		assertEquals(new Gestures.Does.Send(new Action.Follow(1)),
			Gestures.seatClick(onlookers, Snapshot.Role.NONE, notch, NOBODY, false, false, false).does());
		assertEquals(new Gestures.Does.Ask(1), Gestures.seatClick(onlookers, Snapshot.Role.PLAYER, notch, NOBODY, false, false, false).does());
		assertEquals(new Gestures.Does.PickUp(1),
			Gestures.seatClick(onlookers, Snapshot.Role.STORYTELLER, notch, NOBODY, false, false, false).does());
	}

	@Test
	void anOnlookerFollowsAPlayerAndStopsFollowing() {
		Table t = Nights.seven();
		Actor passerby = t.passerby();
		Snapshot state = t.sent().latest(passerby.id());
		assertEquals(Snapshot.Role.NONE, state.role());
		assertSeatClick(new Gestures.Does.Send(new Action.Follow(1)), List.of("Click: follow (they glow for you)"), Gestures.Offer.NONE,
			click(state, 1, NOBODY));
		t.controller().handleAction(passerby, new Action.Follow(1));
		Snapshot following = t.sent().latest(passerby.id());
		assertEquals(Integer.valueOf(1), following.following(), "they follow Notch");
		assertSeatClick(new Gestures.Does.Send(new Action.Follow(1)), List.of("Click: stop following"), Gestures.Offer.NONE,
			click(following, 1, NOBODY));
	}

	@Test
	void anOnlookerTakesAnEmptySeat() {
		Table t = Nights.seven();
		t.act(new Action.DeclareWinner("evil", null));
		t.act(new Action.NewGame("tb"));
		t.act(new Action.AddSeat());
		Snapshot state = t.sent().latest(t.passerby().id());
		Snapshot.Seat empty = state.seats().stream().filter(Snapshot.Seat::empty).findFirst().orElseThrow();
		assertSeatClick(new Gestures.Does.Send(new Action.ClaimSeat(empty.id())), List.of("Click: take this seat"), Gestures.Offer.NONE,
			click(state, empty.id(), NOBODY));
	}

	@Test
	void beforeTheGameAClickOnTheTopQuarterPicksThePlayerUp() {
		Table t = Nights.seven();
		t.act(new Action.DeclareWinner("evil", null));
		t.act(new Action.NewGame("tb"));
		t.controller().addPlayer(t.host(), UUID.randomUUID(), "Alex");
		Snapshot state = t.state();
		assertEquals(Phase.SETUP, state.phase());
		int id = state.seats().getFirst().id();
		assertSeatClick(new Gestures.Does.PickUp(id), List.of("Click: character and alignment", REST), Gestures.Offer.NONE,
			click(state, id, NOBODY, true, false, false));
	}

	@Test
	void beforeTheGameASecondClickPicksAnotherPlayerUp() {
		Table t = Nights.seven();
		t.act(new Action.DeclareWinner("evil", null));
		t.act(new Action.NewGame("tb"));
		t.controller().addPlayer(t.host(), UUID.randomUUID(), "Alex");
		t.controller().addPlayer(t.host(), UUID.randomUUID(), "Steve");
		Snapshot state = t.state();
		assertEquals(Phase.SETUP, state.phase());
		int alex = state.seats().get(0).id();
		int steve = state.seats().get(1).id();
		assertSeatClick(new Gestures.Does.PickUp(steve), List.of("Click: character and alignment", REST), Gestures.Offer.NONE,
			click(state, steve, up(alex)));
		noSeatCarriesTheHand(state, "before the game");
	}
}
