package dev.clocktower.core.ability;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Audience;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameListener;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Message;
import dev.clocktower.core.Pointing;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RuleWarning;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Players pointing at players: a Boomdandy's by day, a Fiddler's, and the Minions' in the night for Lil' Monsta. */
class PointingTest {
	private static Table byDay() {
		return Table.amongAll("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp").start().next();
	}

	/** The first night of a game with Lil' Monsta, the Minions in seats 4 and 5. */
	private static Table byNight() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "poisoner", "spy", "monk", "saint");
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		return t.start();
	}

	/** Both Minions point at this player, and it is frozen. */
	private static void agreeOn(Game game, int babysitter) {
		start(game, "lilmonsta");
		game.point(4, babysitter);
		game.point(5, babysitter);
		game.freezePointing();
	}

	private static Pointing start(Game game, String character, Integer... between) {
		return game.startPointing(Table.role(character), new LinkedHashSet<>(List.of(between)));
	}

	private static String refused(Runnable act) {
		return assertThrows(GameRuleException.class, act::run).getMessage();
	}

	@Test
	void everyoneMayPointTheDeadTooAndChangeTheirMindUntilItIsFrozen() {
		Game game = byDay().game();
		game.kill(2, DeathCause.DAY_KILL);
		Pointing pointing = start(game, "boomdandy");
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7), pointing.pointers());
		assertEquals(List.of(), pointing.most(), "nobody points yet");
		game.point(2, 7);
		game.point(1, 3);
		game.point(1, 7);
		game.point(4, 4);
		game.point(6, 1);
		game.point(6, null);
		assertEquals(Map.of(2, 7, 1, 7, 4, 4), pointing.fingers());
		assertEquals(Map.of(7, 2, 4, 1), pointing.count());
		assertEquals(List.of(4, 7), List.copyOf(pointing.count().keySet()), "in the order they sit");
		assertEquals(List.of(7), pointing.most());
		game.freezePointing();
		assertEquals("It is frozen: nobody can change their mind now.", refused(() -> game.point(1, 2)));
		assertEquals("It is frozen already.", refused(game::freezePointing));
		assertEquals(List.of(7), pointing.most());
		game.closePointing();
		assertTrue(game.currentPointing().isEmpty());
		assertEquals("Nobody is asked to point now.", refused(() -> game.point(1, 2)));
	}

	/** Frozen by mistake: they go on from whom they pointed at. */
	@Test
	void theyCanPointAgain() {
		Game game = byDay().game();
		Pointing pointing = start(game, "boomdandy");
		game.point(1, 7);
		assertEquals("It isn't frozen.", refused(game::pointAgain));
		game.freezePointing();
		game.pointAgain();
		assertFalse(pointing.isFrozen());
		game.point(2, 7);
		assertEquals(Map.of(1, 7, 2, 7), pointing.fingers());
	}

	@Test
	void aTieIsSeveralAndAgreedIsOne() {
		Game game = byDay().game();
		Pointing pointing = start(game, "boomdandy");
		assertFalse(pointing.isAgreed(), "nobody is no agreement");
		game.point(1, 7);
		game.point(2, 7);
		assertTrue(pointing.isAgreed(), "whoever hasn't pointed doesn't matter");
		game.point(3, 1);
		assertFalse(pointing.isAgreed());
		assertEquals(List.of(7), pointing.most());
		game.point(4, 1);
		assertEquals(List.of(1, 7), pointing.most());
	}

	/** (In the order they sit: the Storyteller picks the Demon first, and nobody is to read that off it.) */
	@Test
	void aContestIsBetweenTwo() {
		Game game = byDay().game();
		game.addFabled(Table.role("fiddler"));
		assertEquals("Choose two players.", refused(() -> start(game, "fiddler")));
		assertEquals("Choose two players.", refused(() -> start(game, "fiddler", 7, 3, 1)));
		assertEquals("They may point at anyone.", refused(() -> start(game, "boomdandy", 7, 3)));
		Pointing contest = start(game, "fiddler", 7, 3);
		assertEquals(Pointing.Decides.WHO_WINS, contest.decides());
		assertEquals(List.of(3, 7), contest.among());
		game.point(7, 3);
		assertEquals("You can't point at P1.", refused(() -> game.point(2, 1)));
	}

	private static List<String> pending(Table t) {
		return t.runner().pendingSuggestions().stream().map(Suggestion::text).toList();
	}

	private static void applyFirst(Table t) {
		t.runner().apply(t.runner().blastAndPointing().outcome().orElseThrow().id());
	}

	/** They point at one, and that one is to die of it: suggested, and the pointing is over once it is dealt with. */
	@Test
	void whoeverTheyPointAtIsSuggestedToDie() {
		Table t = byDay();
		Game game = t.game();
		start(game, "boomdandy");
		game.point(1, 7);
		assertEquals(List.of(), pending(t), "not before it is frozen");
		game.freezePointing();
		assertEquals(List.of("Kill P7"), pending(t));
		game.pointAgain();
		assertEquals(List.of(), pending(t), "they may change their mind again");
		game.point(1, 6);
		game.point(2, 7);
		game.point(3, 7);
		game.freezePointing();
		game.drainOutbox();
		applyFirst(t);
		game.townWatches(true);
		assertFalse(game.seat(7).isAlive());
		assertTrue(game.currentPointing().isEmpty());
		assertTrue(game.townView().seat(7).orElseThrow().alive(), "until they have seen it");
		assertEquals(List.of(), said(game));
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
		game.townWatches(false);
		assertFalse(game.townView().seat(7).orElseThrow().alive());
		assertEquals(List.of("P7 dies."), said(game));
	}

	/** What stands in the way is on it, and what to do instead beside it, as with any kill. */
	@Test
	void whatStandsInTheWayIsSaid() {
		Table t = Table.amongAll("fool", "empath", "washerwoman", "librarian", "boomdandy", "vizier", "imp").start().next();
		start(t.game(), "boomdandy");
		t.game().point(2, 1);
		t.game().freezePointing();
		assertEquals(List.of("Kill P1 (Fool!)", "Or place \"No Ability\" on P1"), pending(t));
		t.runner().apply(t.runner().pendingSuggestions().getLast().id());
		assertTrue(t.game().seat(1).isAlive());
		assertTrue(t.game().currentPointing().isEmpty(), "one or the other, and it is over");
		start(t.game(), "boomdandy");
		t.game().point(2, 6);
		t.game().freezePointing();
		assertEquals(List.of("Kill P6 (Vizier!)"), pending(t));
		t.runner().dismiss(t.runner().blastAndPointing().outcome().orElseThrow().id());
		assertTrue(t.game().currentPointing().isEmpty());
	}

	/** With as many pointing at two, nothing is suggested: nobody dies. */
	@Test
	void aTieKillsNobody() {
		Table t = byDay();
		start(t.game(), "boomdandy");
		t.game().point(1, 2);
		t.game().point(3, 4);
		t.game().freezePointing();
		assertEquals(List.of(), pending(t));
		t.game().closePointing();
	}

	/** The side of whoever has more fingers wins; a tie is evil's. */
	@Test
	void aContestIsWonByWhoeverHasMore() {
		Table t = byDay();
		Game game = t.game();
		game.addFabled(Table.role("fiddler"));
		start(game, "fiddler", 7, 3);
		game.point(1, 3);
		game.freezePointing();
		assertEquals(List.of("good wins: P3 won the contest."), pending(t));
		game.pointAgain();
		game.point(2, 7);
		game.freezePointing();
		assertEquals(List.of("evil wins: The contest was a tie."), pending(t));
		applyFirst(t);
		assertEquals(Team.EVIL, game.result().orElseThrow().winner());
	}

	private static List<String> said(Game game) {
		return game.drainOutbox().stream().filter(message -> message.audience().kind() == Audience.Kind.EVERYONE).map(Message::text).toList();
	}

	/** Good can point at a Zombuul that everyone takes for dead; one who is dead can't die again. */
	@Test
	void aZombuulThatLivedOnDiesOfItForGood() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "zombuul").start().next();
		Game game = t.game();
		game.kill(7, DeathCause.DAY_KILL);
		game.livesOn(7);
		t.runner().pendingSuggestions().forEach(s -> t.runner().dismiss(s.id()));
		game.kill(1, DeathCause.DAY_KILL);
		Pointing pointing = start(game, "boomdandy");
		assertTrue(pointing.among().containsAll(List.of(1, 7)));
		game.point(2, 1);
		game.freezePointing();
		assertEquals(List.of(), pending(t), "P1 is dead");
		game.pointAgain();
		game.point(2, 7);
		game.freezePointing();
		assertTrue(game.pendingWin().isEmpty());
		game.drainOutbox();
		applyFirst(t);
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
		assertEquals(List.of("P7 dies."), said(game));
	}

	/** Whom the Minions agree on is the Demon: its token goes beside them, and they are shown it; or none is suggested. */
	@Test
	void whomTheMinionsAgreeOnBabysits() {
		Table t = byNight();
		Game game = t.game();
		start(game, "lilmonsta");
		game.point(4, 5);
		game.point(5, 4);
		game.freezePointing();
		assertEquals(List.of(), pending(t), "they don't agree: the Storyteller chooses");
		game.pointAgain();
		game.point(5, 5);
		game.freezePointing();
		assertEquals(List.of("Place \"Is The Demon\" on P5"), pending(t));
		applyFirst(t);
		assertTrue(game.isTheDemon(game.seat(5)));
		assertTrue(game.currentPointing().isEmpty());
		assertEquals(List.of("Show P5: You are: Lil' Monsta"), pending(t));
	}

	/** Whoever babysits is the Demon, however the token was put down: there is one of it, and beside a dead player good wins. */
	@Test
	void thereIsOneBabysitter() {
		Table t = byNight();
		Game game = t.game();
		t.put("lilmonsta", "Is The Demon", 4);
		ReminderToken second = t.put("lilmonsta", "Is The Demon", 5);
		assertEquals(List.of("Is The Demon"), game.remindersOn(5).stream().map(ReminderToken::label).toList());
		assertEquals(List.of(), game.remindersOn(4));
		t.next();
		t.next();
		game.kill(4, DeathCause.NIGHT_KILL);
		assertTrue(game.pendingWin().isEmpty());
		game.moveReminder(second.id(), 4);
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void aDeadBabysitterIsWarnedOf() {
		Table t = byNight();
		Game game = t.game();
		game.kill(5, DeathCause.NIGHT_KILL);
		agreeOn(game, 5);
		int chosen = t.runner().blastAndPointing().outcome().orElseThrow().id();
		assertEquals(List.of("P5 is dead: good wins."), assertThrows(RuleWarning.class, () -> t.runner().apply(chosen)).warnings());
		assertFalse(game.isTheDemon(game.seat(5)));
		assertTrue(game.currentPointing().isPresent(), "nothing has happened");
		t.runner().apply(chosen, List.of(), true);
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	/** Where they don't agree, say: with the same warning. Put right, a wrong click is no win any more. */
	@Test
	void whoBabysitsCanBeTheStorytellersChoice() {
		Table t = byNight();
		Game game = t.game();
		BlastAndPointing choice = t.runner().blastAndPointing();
		game.kill(5, DeathCause.NIGHT_KILL);
		start(game, "lilmonsta");
		game.point(4, 4);
		game.point(5, 5);
		game.freezePointing();
		assertEquals(List.of("P5 is dead: good wins."), assertThrows(RuleWarning.class, () -> choice.babysits(5, false)).warnings());
		assertEquals(List.of(), game.reminders());
		assertTrue(game.currentPointing().isPresent());
		choice.babysits(5, true);
		assertTrue(game.currentPointing().isEmpty());
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
		choice.babysits(6, false);
		assertTrue(game.pendingWin().isEmpty());
		assertEquals(List.of(6), game.reminders().stream().map(ReminderToken::seatId).toList());
		assertEquals("Nobody has to babysit.", refused(() -> byDay().runner().blastAndPointing().babysits(1, false)));
	}

	/** Chosen again, that night or the next: nobody who had the token before is still to be told that they are it. */
	@Test
	void onlyWhoeverHasTheTokenNowIsToBeShownIt() {
		Table t = byNight();
		BlastAndPointing choice = t.runner().blastAndPointing();
		choice.babysits(4, false);
		choice.babysits(5, false);
		assertEquals(List.of("Show P5: You are: Lil' Monsta"), pending(t));
		t.next().next();
		choice.babysits(1, false);
		assertEquals(List.of("Show P1: You are: Lil' Monsta"), pending(t));
		t.next();
		t.game().moveReminder(t.game().remindersOn(1).getFirst().id(), 2);
		assertEquals(List.of(), pending(t), "by day nobody is shown it");
	}

	/** A wrong click, and the token taken off again: nobody babysits, or is still to be told that they do. */
	@Test
	void theTokenTakenOffNobodyIsToBeShownIt() {
		Table t = byNight();
		BlastAndPointing choice = t.runner().blastAndPointing();
		choice.babysits(1, false);
		assertEquals(Optional.of(t.seat(1)), choice.tonightsBabysitter());
		t.game().removeReminder(t.game().remindersOn(1).getFirst().id());
		assertEquals(List.of(), pending(t));
		assertEquals(Optional.empty(), choice.tonightsBabysitter());
		choice.babysits(2, false);
		t.game().removeFabled("lilmonsta");
		assertEquals(List.of(), pending(t), "nor when it is gone from the game");
		assertEquals(Optional.empty(), choice.tonightsBabysitter());
		assertEquals(List.of(), t.game().reminders());
	}

	/** The Storyteller decides otherwise than they do: by a token of their own, or by last night's, dragged to somebody else. */
	@Test
	void aTokenPutDownByHandTakesThePlaceOfWhatTheMinionsAgreedOn() {
		Table t = byNight();
		Game game = t.game();
		agreeOn(game, 4);
		assertEquals(List.of("Place \"Is The Demon\" on P4"), pending(t));
		t.put("lilmonsta", "Is The Demon", 5);
		assertTrue(game.currentPointing().isEmpty());
		assertEquals(List.of("Show P5: You are: Lil' Monsta"), pending(t));
		t.next().next();
		agreeOn(game, 4);
		game.moveReminder(game.remindersOn(5).getFirst().id(), 1);
		assertTrue(game.currentPointing().isEmpty());
		assertEquals(List.of("Show P1: You are: Lil' Monsta"), pending(t));
	}

	/** The Demon's token is Lil' Monsta's, and not one of the tokens of whoever babysat first. */
	@Test
	void aPoisonersDeathEndsTheirPoisonAndNotTheBabysitting() {
		Table t = byNight();
		Game game = t.game();
		t.nightApplied(4, 1);
		agreeOn(game, 4);
		applyFirst(t);
		game.moveReminder(game.remindersOn(4).getFirst().id(), 5);
		t.applyAll().next();
		game.execute(4, true);
		assertEquals(List.of("The Poisoner died, so their poison ends: remove \"Poisoned\" on P1"), pending(t));
		t.applyAll();
		game.kill(5, DeathCause.DAY_KILL);
		assertEquals(Team.GOOD, game.pendingWin().orElseThrow().winner());
	}

	@Test
	void nothingElseBeginsMeanwhileAndDuskWaits() {
		Table t = byDay();
		Game game = t.game();
		game.nominate(1, 2);
		assertEquals("Close or cancel the current vote first.", refused(() -> start(game, "boomdandy")));
		game.cancelVote();
		start(game, "boomdandy");
		String first = "Finish or cancel the pointing first.";
		assertEquals(first, refused(() -> start(game, "boomdandy")));
		assertEquals(first, refused(() -> game.nominate(3, 4)));
		assertEquals(first, refused(() -> game.execute(3, true)));
		assertEquals(first, refused(t::next));
		game.closePointing();
		t.next();
	}

	@Test
	void onlyWhenItsCharacterHasThemPoint() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "librarian", "boomdandy", "monk", "imp").start();
		assertEquals("Nobody points for the Boomdandy now.", refused(() -> start(t.game(), "boomdandy")), "it is night");
		t.next();
		assertEquals("Nobody points for the Chef now.", refused(() -> start(t.game(), "chef")));
		assertEquals("Nobody points for the Lil' Monsta now.", refused(() -> start(t.game(), "lilmonsta")), "it is day");
	}

	/** The Minions who know that they are one: not a Marionette, nor whoever is really the Alchemist. The dead ones too. */
	@Test
	void inTheNightTheMinionsPoint() {
		Table t = Table.amongAll("chef", "empath", "washerwoman", "poisoner", "spy", "monk", "baron", "saint", "witch");
		t.game().setNobodys(List.of(Table.role("lilmonsta")));
		t.game().placeReminder("marionette", "Is The Marionette", 1, TokenEffect.MARIONETTE);
		t.game().placeReminder("alchemist", "Is The Alchemist", 7, TokenEffect.NONE);
		t.start();
		t.game().kill(5, DeathCause.NIGHT_KILL);
		Pointing pointing = start(t.game(), "lilmonsta");
		assertEquals(List.of(4, 5, 9), pointing.pointers());
		assertEquals("Nobody is asked to point now.", refused(() -> t.game().point(6, 1)), "nobody else learns that they are awake");
		t.game().point(4, 6);
		t.game().point(9, 6);
		assertTrue(pointing.isAgreed());
		assertEquals("Finish or cancel the pointing first.", refused(t::next));
	}

	@Test
	void whoeverLeavesPointsAtNobodyAndNobodyAtThem() {
		Game game = byDay().game();
		game.addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
		Pointing pointing = start(game, "boomdandy");
		assertTrue(pointing.pointers().contains(8));
		game.point(8, 1);
		game.point(2, 8);
		game.point(3, 1);
		game.travellerLeaves(8);
		assertEquals(Map.of(3, 1), pointing.fingers());
		assertFalse(pointing.among().contains(8));
		game.vacateSeat(3);
		assertEquals(Map.of(), pointing.fingers());
	}

	/** By an empty seat, or as a Traveller: they point too, and can be pointed at. But a contest stays between its two. */
	@Test
	void whoeverComesWhileEveryonePointsDoesSoToo() {
		Game game = byDay().game();
		game.vacateSeat(3);
		Pointing pointing = start(game, "boomdandy");
		assertFalse(pointing.pointers().contains(3));
		game.claimSeat(3, "uuid-9", "Late");
		game.addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
		game.point(3, 8);
		game.point(8, 3);
		assertEquals(Map.of(3, 8, 8, 3), pointing.fingers());
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8), pointing.pointers(), "in the order they sit");
		game.closePointing();
		game.addFabled(Table.role("fiddler"));
		start(game, "fiddler", 7, 3);
		game.addTraveller("uuid-10", "P9", Table.role("bureaucrat"), Team.GOOD);
		game.point(9, 3);
		assertEquals("You can't point at P9.", refused(() -> game.point(1, 9)));
	}

	/** (Whoever joins isn't to know that somebody is awake.) */
	@Test
	void whoeverComesInTheNightIsNotAsked() {
		Game game = byNight().game();
		Pointing pointing = start(game, "lilmonsta");
		game.addTraveller("uuid-8", "P8", Table.role("thief"), Team.EVIL);
		assertEquals(List.of(4, 5), pointing.pointers());
		assertEquals("Nobody is asked to point now.", refused(() -> game.point(8, 1)));
	}

	/** Nothing can come of it any more: the others may point again, from whom they pointed at. */
	@Test
	void whomTheyPointedAtLeavesOnceItIsFrozen() {
		Table t = byDay();
		Game game = t.game();
		game.addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
		Pointing pointing = start(game, "boomdandy");
		game.point(1, 8);
		game.point(2, 8);
		game.point(3, 4);
		game.freezePointing();
		assertEquals(List.of("Kill P8"), pending(t));
		game.travellerLeaves(8);
		assertEquals(List.of(), pending(t));
		assertEquals(Map.of(3, 4), pointing.fingers());
		game.point(1, 4);
		game.freezePointing();
		assertEquals(List.of("Kill P4"), pending(t));
	}

	/** Whom they pointed at stood by then, and what comes of it with it. */
	@Test
	void whoeverLeavesOnceItIsFrozenHasPointedAllTheSame() {
		Table t = byDay();
		Game game = t.game();
		game.addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
		Pointing pointing = start(game, "boomdandy");
		game.point(1, 7);
		game.point(8, 7);
		game.point(2, 4);
		game.freezePointing();
		game.travellerLeaves(8);
		assertTrue(pointing.isFrozen());
		assertEquals(Map.of(4, 1, 7, 2), pointing.count());
		assertEquals(List.of("Kill P7"), pending(t));
	}

	/** Seated by the Storyteller in a seat that was nobody's, they point like whoever takes one themselves. */
	@Test
	void whoeverIsSeatedWhileEveryonePointsDoesSoToo() {
		Table t = byDay();
		Game game = t.game();
		game.vacateSeat(4);
		Pointing pointing = start(game, "boomdandy");
		assertFalse(pointing.pointers().contains(4));
		game.substitutePlayer(4, "new", "Newcomer");
		assertTrue(pointing.pointers().contains(4));
		game.point(4, 7);
		game.point(1, 4);
		assertEquals(Map.of(4, 7, 1, 4), pointing.fingers());
	}

	/** ... but not any longer once the others may change their mind: whoever isn't there helps to decide nothing. */
	@Test
	void whoeverHasLeftDoesntPointWhenTheOthersMayAgain() {
		for (boolean whomTheyPointedAtLeaves : new boolean[] {false, true}) {
			Table t = byDay();
			Game game = t.game();
			game.addTraveller("uuid-8", "P8", Table.role("thief"), Team.GOOD);
			game.addTraveller("uuid-9", "P9", Table.role("gunslinger"), Team.GOOD);
			Pointing pointing = start(game, "boomdandy");
			game.point(1, 9);
			game.point(2, 9);
			game.point(3, 4);
			game.point(8, 1);
			game.freezePointing();
			game.travellerLeaves(8);
			assertEquals(4, pointing.fingers().size());
			if (whomTheyPointedAtLeaves) {
				game.travellerLeaves(9);
			} else {
				game.pointAgain();
				game.point(1, null);
				game.point(2, null);
			}
			assertEquals(Map.of(3, 4), pointing.fingers());
			game.freezePointing();
			assertEquals(List.of("Kill P4"), pending(t));
		}
	}

	/** The Storyteller kills them by hand meanwhile: nothing is left to come of it, and it is theirs to close. */
	@Test
	void whoeverDiesOtherwiseIsNotSuggestedToDie() {
		Table t = byDay();
		Game game = t.game();
		start(game, "boomdandy");
		game.point(1, 6);
		game.freezePointing();
		game.kill(2, DeathCause.DAY_KILL);
		assertEquals(List.of("Kill P6"), pending(t));
		game.kill(6, DeathCause.DAY_KILL);
		assertEquals(List.of(), pending(t));
		assertEquals(Optional.empty(), t.runner().blastAndPointing().outcome());
		assertEquals(new BlastAndPointing.Result.One(game.seat(6), true, ""), t.runner().blastAndPointing().result(game.currentPointing().orElseThrow()));
	}

	/** Ended by a wrong click and taken back: what had come of it is gone with it. */
	@Test
	void theEndOfTheGameEndsIt() {
		Table t = byDay();
		Game game = t.game();
		start(game, "boomdandy");
		game.point(1, 7);
		game.freezePointing();
		assertEquals(List.of("Kill P7"), pending(t));
		game.declareWinner(Team.EVIL, "");
		assertTrue(game.currentPointing().isEmpty());
		game.cancelEnding();
		assertEquals(List.of(), pending(t));
	}

	/** When it is over, whether it had been frozen by then or was called off; the end of the game tells them so too. */
	@Test
	void whoeverListensHearsWhatHasBecomeOfIt() {
		Game game = byDay().game();
		List<String> heard = new ArrayList<>();
		game.addListener(new GameListener() {
			@Override
			public void onPointed(Game of, Pointing pointing, Pointing.Moment moment) {
				heard.add(moment + (pointing.isFrozen() ? ", frozen" : "") + (of.currentPointing().isPresent() ? "" : ", nobody points"));
			}
		});
		start(game, "boomdandy");
		game.freezePointing();
		game.pointAgain();
		game.freezePointing();
		game.closePointing();
		start(game, "boomdandy");
		game.declareWinner(Team.EVIL, "");
		assertEquals(List.of("BEGUN", "FROZEN, frozen", "AGAIN", "FROZEN, frozen", "OVER, frozen, nobody points", "BEGUN", "OVER, nobody points"), heard);
	}
}
