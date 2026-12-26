package dev.clocktower.grimoire;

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
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

	/** The Grimoire as that player's screen reads it while it is shown. */
	private static Snapshot shownTo(Table t, int seat) {
		Snapshot own = own(t, seat);
		assertNotNull(own.grimoire(), "the Grimoire is being shown");
		return own.grimoire().seenWith(own);
	}

	/** Neither the Storyteller's grimoire nor any player's own is only looked at, at this moment of the game. */
	private static void noOwnGrimoireIsOnlyLookedAt(Table t, String moment) {
		assertFalse(Gestures.lookOnly(t.state()), moment + ": the Storyteller's grimoire");
		for (Actor player : t.players()) {
			Snapshot own = t.sent().latest(player.id());
			assertNotNull(own, moment + ": " + player.name() + " has been sent a state");
			assertFalse(Gestures.lookOnly(own), moment + ": " + player.name() + "'s grimoire");
		}
	}

	@Test
	void theGrimoireShownToTheSpyIsOnlyLookedAt() {
		Table t = Nights.seven();
		t.act(new Action.ShowGrimoire(SPY, false));
		Snapshot own = own(t, SPY);
		assertEquals(Phase.FIRST_NIGHT, own.phase());
		assertTrue(Gestures.lookOnly(own.grimoire()), "the Grimoire as it is sent");
		assertTrue(Gestures.lookOnly(shownTo(t, SPY)), "the Grimoire as it is read");
		assertFalse(Gestures.lookOnly(own), "the Spy's own grimoire");
	}

	@Test
	void theStorytellersOwnGrimoireIsNeverOnlyLookedAt() {
		Table t = Nights.seven();
		assertFalse(Gestures.lookOnly(t.state()), "the first night");
		t.act(new Action.ShowGrimoire(SPY, false));
		assertFalse(Gestures.lookOnly(t.state()), "the Grimoire being shown");
		t.act(new Action.Next());
		assertEquals(Phase.DAY, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the day");
		t.act(new Action.Next());
		assertEquals(Phase.NIGHT, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the next night");
		t.act(new Action.DeclareWinner("evil", null));
		assertEquals(Phase.ENDED, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the game over");
		t.act(new Action.NewGame("tb"));
		assertEquals(Phase.SETUP, t.state().phase());
		assertFalse(Gestures.lookOnly(t.state()), "the next game, before it starts");
	}

	/** Every night of {@link Nights}, each played to its moment, by the name of its recipe. */
	private static Map<String, Table> nights() throws ReflectiveOperationException {
		Map<String, Table> nights = new LinkedHashMap<>();
		for (Method recipe : Nights.class.getDeclaredMethods()) {
			if (!Modifier.isPrivate(recipe.getModifiers()) && recipe.getReturnType() == Table.class) {
				nights.put(recipe.getName(), (Table) recipe.invoke(null));
			}
		}
		assertTrue(nights.size() > 40, nights.size() + " nights");
		return nights;
	}

	/**
	 * Every night of {@link Nights}, with whatever waits in it for the Storyteller (a prompt, a warning, a win to
	 * confirm): the grimoires the game sends are each their owner's own.
	 */
	@Test
	void inEveryNightNoOwnGrimoireIsOnlyLookedAt() throws ReflectiveOperationException {
		nights().forEach((name, t) -> noOwnGrimoireIsOnlyLookedAt(t, name));
	}

	@Test
	void noOwnGrimoireIsOnlyLookedAtWhileAVoteIsOn() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.Nominate(1, 3));
		assertNotNull(t.state().vote(), "a vote is on");
		noOwnGrimoireIsOnlyLookedAt(t, "the vote");
	}

	@Test
	void anOnlookersGrimoireIsNotOnlyLookedAt() {
		Table t = Nights.seven();
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		t.controller().requestState(passerby);
		Snapshot state = t.sent().latest(passerby.id());
		assertEquals(Snapshot.Role.NONE, state.role());
		assertFalse(Gestures.lookOnly(state));
	}

	@Test
	void aGrimoireShownByDayIsOnlyLookedAtBeforeAVoteAndThroughIt() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.ShowGrimoire(SPY, false));
		Snapshot before = shownTo(t, SPY);
		assertEquals(Phase.DAY, before.phase());
		assertNull(before.vote(), "no vote yet");
		assertTrue(Gestures.lookOnly(before), "before the vote");
		t.act(new Action.Nominate(1, 3));
		Snapshot shown = shownTo(t, SPY);
		assertNotNull(shown.vote(), "a vote is on");
		assertTrue(Gestures.lookOnly(shown), "through the vote");
	}

	@Test
	void aGrimoireShownByDayIsStillOnlyLookedAtInTheNightThatFollows() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.ShowGrimoire(SPY, false));
		t.act(new Action.Next());
		Snapshot shown = shownTo(t, SPY);
		assertEquals(Phase.NIGHT, shown.phase());
		assertTrue(Gestures.lookOnly(shown));
	}

	@Test
	void whereTheGameEndsWithTheGrimoireShownItIsStillOnlyLookedAt() {
		Table t = Nights.seven();
		t.act(new Action.ShowGrimoire(SPY, false));
		t.act(new Action.DeclareWinner("evil", null));
		Snapshot shown = shownTo(t, SPY);
		assertEquals(Phase.ENDED, shown.phase());
		assertTrue(Gestures.lookOnly(shown));
	}

	// ------------------------------------------------------------ a left click on a seat

	/** Nobody picked up, no exile call being made, nobody picked for a prompt. */
	private static final Gestures.Held NOBODY = new Gestures.Held(null, null, List.of());
	/** The last line of the Storyteller's tooltip on a seat. */
	private static final String REST = "Right-click: everything else. Middle-click: follow";
	private static final String SHIFT = "Shift-click: the same, silently (no show, nothing said)";
	private static final String ADD_TOKEN = "The purple token beside it: add a reminder token";
	private static final List<String> DAY_MENU = List.of("Click: character, alignment, nominate", REST);
	private static final List<String> NIGHT_MENU = List.of("Click: character and alignment, night card", REST);
	private static final List<String> PICK = List.of("Click: pick them", REST);
	private static final List<String> UNPICK = List.of("Click: unpick them", REST);

	private static Snapshot.Seat seat(Snapshot state, int id) {
		return state.seats().stream().filter(seat -> seat.id() == id).findFirst().orElseThrow();
	}

	/** That player picked up. */
	private static Gestures.Held up(int seat) {
		return new Gestures.Held(seat, null, List.of());
	}

	/** These players picked for the open prompt, in this order. */
	private static Gestures.Held picks(Integer... seats) {
		return new Gestures.Held(null, null, List.of(seats));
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
		Snapshot next = t.state();
		assertEquals(Phase.FIRST_NIGHT, first.phase());
		assertEquals(Phase.NIGHT, next.phase());
		for (Snapshot state : List.of(first, next)) {
			assertSeatClick(new Gestures.Does.Ask(1), List.of("Click: shroud (choose how they died)", SHIFT, REST), Gestures.Offer.SHROUD,
				click(state, 1, NOBODY, true, false, false));
			assertEquals(new Gestures.Does.Send(new Action.Kill(1, true)), click(state, 1, NOBODY, true, false, true).does());
		}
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

	@Test
	void withAnAbilityOpenTheTopQuarterStillShrouds() {
		Snapshot state = Nights.byDayAPrompt().state();
		assertSeatClick(new Gestures.Does.Send(new Action.Kill(4, false)), List.of("Click: shroud (kill)", SHIFT, REST),
			Gestures.Offer.SHROUD, click(state, 4, NOBODY, true, false, false));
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
	void whileAnExileIsCalledTheTooltipNamesTheCall() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		Snapshot state = t.state();
		Gestures.Does calls = new Gestures.Does.SendExileCall(new Action.CallForExile(1, 3));
		Gestures.Held exile = new Gestures.Held(null, 1, List.of());
		List<String> names = List.of("Click: Notch calls for the exile of Papa", REST);
		assertSeatClick(calls, names, Gestures.Offer.NONE, click(state, 3, exile));
		assertSeatClick(calls, names, Gestures.Offer.SHROUD, click(state, 3, exile, true, false, false));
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
		for (Map.Entry<String, Table> night : nights().entrySet()) {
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
		for (Map.Entry<String, Table> night : nights().entrySet()) {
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
		for (Map.Entry<String, Table> night : nights().entrySet()) {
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
	 * Every seat in every night of {@link Nights} but those after the game, with nobody picked up: a click on a living
	 * player's top quarter shrouds them, by day at once and at night after asking how they died; a click on a dead
	 * player's vote token's place marks their ghost vote used, or gives it back.
	 */
	@Test
	void inEveryNightTheTopQuarterShroudsAndTheVoteTokensPlaceMarksTheGhostVote() throws ReflectiveOperationException {
		for (Map.Entry<String, Table> night : nights().entrySet()) {
			Snapshot state = night.getValue().state();
			if (state.phase() == Phase.ENDED) {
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
	void aPlayerShownTheGrimoireClicksNothingInIt() {
		Table t = Nights.seven();
		t.act(new Action.Next());
		t.act(new Action.Kill(1, true));
		t.act(new Action.ShowGrimoire(SPY, false));
		Snapshot shown = shownTo(t, SPY);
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
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		t.controller().requestState(passerby);
		Snapshot onlookers = t.sent().latest(passerby.id());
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
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		t.controller().requestState(passerby);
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
		Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
		t.controller().requestState(passerby);
		Snapshot state = t.sent().latest(passerby.id());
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
