package dev.clocktower.grimoire;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import dev.clocktower.server.Line;
import dev.clocktower.server.Messenger;
import dev.clocktower.server.ServerData;
import dev.clocktower.snapshot.Snapshot;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;

/**
 * Nights of real games, each played to the moment its name says: the states the tests of the grimoire's clicks, keys,
 * menus and night helper start from. Every game goes through the controller, as the Storyteller's clicks and the
 * players' answers reach it. Only official characters, of Trouble Brewing, Bad Moon Rising and Sects & Violets.
 */
final class Nights {
	/** The players, seat 1's first. */
	private static final String[] NAMES = {"Notch", "TheOneAndOnly", "Papa", "jeb_", "Dinnerbone", "ABCDEFGHIJKLMNOP",
		"Grumm", "Alex", "Steve", "xXDragonSlayerXx", "Moo", "Kat", "Lily", "Bo", "TheChosenOne"};

	private Nights() {
	}

	/** Keeps what the game sends each person: their latest state, and every line of chat. */
	static final class Sent implements Messenger {
		private final Map<UUID, Snapshot> states = new HashMap<>();
		private final Map<UUID, List<Line>> lines = new HashMap<>();

		@Override
		public void send(UUID player, Line line) {
			lines.computeIfAbsent(player, id -> new ArrayList<>()).add(line);
		}

		@Override
		public void state(UUID player, Snapshot state) {
			states.put(player, state);
		}

		/** The latest state sent to this person, or null. */
		Snapshot latest(UUID player) {
			return states.get(player);
		}

		/** The lines sent to this person, oldest first. */
		List<Line> lines(UUID player) {
			return lines.getOrDefault(player, List.of());
		}
	}

	/** A game with its Storyteller and its players, seat 1's first, and what it has sent them. */
	record Table(Controller controller, Sent sent, Actor host, List<Actor> players) {
		/** A circle on that script before its game starts, with these characters in seats 1, 2, ...: the seats can still be moved. */
		static Table inSetup(String script, String... characters) {
			Sent sent = new Sent();
			Controller controller = new Controller(ServerData.builtInOnly(), sent, new Random(3), (message, error) -> fail(message, error));
			Actor host = new Actor(UUID.randomUUID(), "Storyteller", true);
			controller.newGame(host, script);
			List<Actor> players = new ArrayList<>();
			for (int i = 0; i < characters.length; i++) {
				Actor player = new Actor(UUID.randomUUID(), NAMES[i], false);
				players.add(player);
				controller.addPlayer(host, player.id(), player.name());
				controller.assign(host, i + 1, characters[i]);
			}
			return new Table(controller, sent, host, players);
		}

		/** The Storyteller's grimoire: the latest state the game sent them. */
		Snapshot state() {
			return sent.latest(host.id());
		}

		/** The Storyteller does something in their grimoire. */
		void act(Action action) {
			controller.handleAction(host, action);
		}

		/** The Storyteller turns to a player's step of tonight's order. */
		void turnTo(int seat) {
			act(new Action.GoToNightStep(state().nightSheet().stream()
				.filter(step -> step.kind() == NightStep.Kind.CHARACTER && step.seat() == seat).findFirst().orElseThrow().key()));
		}

		/** The key of tonight's first step of that kind: dusk, Minion info, Demon info, dawn. */
		String step(NightStep.Kind kind) {
			return state().nightSheet().stream().filter(step -> step.kind() == kind).findFirst().orElseThrow().key();
		}

		/** The player in that seat answers the card before them. */
		void answer(int seat, Action.CardItem... items) {
			controller.handleAction(players.get(seat - 1), new Action.Answer(List.of(items)));
		}

		/** The Storyteller sends the player in that seat the Grimoire as it is. */
		void showGrimoire(int seat) {
			act(Action.SendMessage.to(seat, Action.Card.of(InfoCard.GRIMOIRE)));
		}

		/** The copy of the Grimoire the player in that seat was sent last, as their screen reads it. */
		Snapshot.GrimoireCopy copyOf(int seat) {
			Snapshot own = sent.latest(players.get(seat - 1).id());
			return own.nightMessages().reversed().stream().map(Snapshot.NightMessage::grimoire).filter(Objects::nonNull).findFirst()
				.orElseThrow(() -> new AssertionError("no Grimoire was sent to seat " + seat)).seenWith(own);
		}

		/** Someone outside the game who opens their grimoire. */
		Actor passerby() {
			Actor passerby = new Actor(UUID.randomUUID(), "Passerby", false);
			controller.requestState(passerby);
			return passerby;
		}
	}

	/** Every night here, each played to its moment, by the name of its recipe. */
	static Map<String, Table> all() throws ReflectiveOperationException {
		Map<String, Table> nights = new LinkedHashMap<>();
		for (Method recipe : Nights.class.getDeclaredMethods()) {
			if (!Modifier.isPrivate(recipe.getModifiers()) && recipe.getReturnType() == Table.class && recipe.getParameterCount() == 0) {
				nights.put(recipe.getName(), (Table) recipe.invoke(null));
			}
		}
		assertTrue(nights.size() > 40, nights.size() + " nights");
		return nights;
	}

	static Snapshot.Seat seat(Snapshot state, int id) {
		return state.seats().stream().filter(seat -> seat.id() == id).findFirst().orElseThrow();
	}

	/** A game on that script, started (the first night), with these characters in seats 1, 2, ... */
	static Table seated(String script, String... characters) {
		Table t = Table.inSetup(script, characters);
		t.controller().start(t.host());
		return t;
	}

	// ------------------------------------------------------------ Trouble Brewing, seven players

	/** A first night of seven as it falls: the helper is on Minion info. */
	static Table seven() {
		return seated("tb", "washerwoman", "spy", "recluse", "imp", "empath", "butler", "soldier");
	}

	/** Minion info is given: Demon info is next. */
	static Table demonInfoNext() {
		Table t = seven();
		t.act(new Action.MinionInfo());
		return t;
	}

	/** The Butler's step: they choose a player, and are asked. */
	static Table theButler() {
		Table t = seven();
		t.turnTo(6);
		return t;
	}

	/** The Spy's step: the Grimoire, to show. */
	static Table theSpysGrimoire() {
		Table t = seven();
		t.turnTo(2);
		return t;
	}

	/** "Their ability tonight" on the Soldier, who has no step: the helper is on none, with every step still to do. */
	static Table aPromptForASeatWithNoStep() {
		Table t = seven();
		t.act(new Action.OpenPrompt(7));
		return t;
	}

	/** A Fabled's line of the night, turned to: a step with no player. */
	static Table aFabledsLine() {
		Table t = seven();
		t.act(new Action.AddFabled("angel"));
		t.act(new Action.GoToNightStep(NightStep.characterKey(-1, "angel")));
		return t;
	}

	/** Lil' Monsta's line, on a first night with nothing else to do before it: a character in play that no player has. */
	static Table lilMonstasLine() {
		Table t = Table.inSetup("tb", "washerwoman", "poisoner", "chef", "scarletwoman", "monk");
		t.act(new Action.DealChosen(List.of("soldier", "chef", "monk", "scarletwoman", "baron", "lilmonsta")));
		t.controller().start(t.host());
		return t;
	}

	/** Dusk ticked back on: the helper is on a line that is no step of its list. */
	static Table duskTurnedBackTo() {
		Table t = seven();
		t.act(new Action.MarkNightStep(t.step(NightStep.Kind.DUSK), false));
		return t;
	}

	/** The Butler chose: their Master's token waits to be applied, and the helper is back on Minion info. */
	static Table aMasterToApply() {
		Table t = theButler();
		t.act(new Action.WorkOut(6, List.of(1), List.of()));
		return t;
	}

	/** Then the Empath's step: nothing to choose, and not worked out ahead while the token waits. */
	static Table noChoiceUnderAnApply() {
		Table t = aMasterToApply();
		t.turnTo(5);
		return t;
	}

	/** Then worked out by the Storyteller: the Empath's answer waits under the token. */
	static Table anAnswerUnderAnApply() {
		Table t = noChoiceUnderAnApply();
		t.act(new Action.WorkOut(5, List.of(), List.of()));
		return t;
	}

	/** Then back to Minion info: the token above it, the Empath's answer below. */
	static Table minionInfoBetweenAnApplyAndAnAnswer() {
		Table t = anAnswerUnderAnApply();
		t.act(new Action.GoToNightStep(t.step(NightStep.Kind.MINION_INFO)));
		return t;
	}

	/** Then dawn is turned to: on no step, the token still to apply and the Empath's answer still waiting. */
	static Table anApplyAndAnAnswerAtDawn() {
		Table t = minionInfoBetweenAnApplyAndAnAnswer();
		t.act(new Action.GoToNightStep(t.step(NightStep.Kind.DAWN)));
		return t;
	}

	/** The Spy's Grimoire, worked out while the Master's token waits to be applied. */
	static Table theSpysGrimoireUnderAnApply() {
		Table t = aMasterToApply();
		t.turnTo(2);
		t.act(new Action.WorkOut(2, List.of(), List.of()));
		return t;
	}

	/** That game declared won there, in the night: the Grimoire to show and the token to apply are still the Storyteller's. */
	static Table endedOnTheSpysGrimoire() {
		Table t = theSpysGrimoireUnderAnApply();
		t.act(new Action.DeclareWinner("evil", null));
		return t;
	}

	/** The Empath's answer waits while the helper is on the Butler. */
	static Table anotherSeatsAnswerWaits() {
		Table t = seven();
		t.turnTo(5);
		t.turnTo(6);
		return t;
	}

	/** That game declared won there, in the night: the Butler's choice and the Empath's answer are still the Storyteller's. */
	static Table endedOnTheButlersChoice() {
		Table t = anotherSeatsAnswerWaits();
		t.act(new Action.DeclareWinner("good", null));
		return t;
	}

	/** Minion info, with the Empath's answer waiting below it. */
	static Table minionInfoOverAnAnswer() {
		Table t = anotherSeatsAnswerWaits();
		t.act(new Action.GoToNightStep(t.step(NightStep.Kind.MINION_INFO)));
		return t;
	}

	/** A first night of seven with the Demon's bluffs chosen, to go through from its first step to its last. */
	static Table sevenWithBluffs() {
		Table t = seated("tb", "washerwoman", "poisoner", "chef", "imp", "empath", "fortuneteller", "investigator");
		t.act(new Action.Bluffs(List.of("monk", "soldier", "mayor")));
		return t;
	}

	/** Minion info and Demon info are given: the Poisoner's step, and the last card before them is "This is the Demon". */
	static Table thePoisonerAfterMinionInfo() {
		Table t = sevenWithBluffs();
		t.act(new Action.MinionInfo());
		t.act(new Action.DemonInfo());
		return t;
	}

	/** The Saint was executed and night fell: the win that ends the game is the first thing to apply. */
	static Table theSaintsWinWaits() {
		Table t = seated("tb", "empath", "poisoner", "washerwoman", "imp", "saint", "chef", "librarian");
		t.act(new Action.Next());
		t.act(new Action.Execute(5, false, null));
		t.act(new Action.Next());
		return t;
	}

	/** By day, "Day ability…" on the Chef: nothing the mod runs, so a prompt to run it by hand. */
	static Table byDayAHandRunPrompt() {
		Table t = seated("tb", "slayer", "poisoner", "washerwoman", "imp", "saint", "chef", "librarian");
		t.act(new Action.Next());
		t.act(new Action.OpenPrompt(6));
		return t;
	}

	/** Then on the Slayer: their shot, to work out. */
	static Table byDayAPrompt() {
		Table t = byDayAHandRunPrompt();
		t.act(new Action.OpenPrompt(1));
		return t;
	}

	/** The Slayer shot the Imp and the Saint was executed: two things to apply by day, and the second ends the game. */
	static Table byDayTwoToApply() {
		Table t = byDayAPrompt();
		t.act(new Action.WorkOut(1, List.of(4), List.of()));
		t.act(new Action.Execute(5, false, null));
		return t;
	}

	/** Then "Day ability…" on the Chef again: a prompt over the two. */
	static Table byDayAPromptOverTwoToApply() {
		Table t = byDayTwoToApply();
		t.act(new Action.OpenPrompt(6));
		return t;
	}

	/** Night falls on the two: the Slayer's kill is the first to apply, the win that ends the game behind it. */
	static Table nightFallsOnTwoToApply() {
		Table t = byDayTwoToApply();
		t.act(new Action.Next());
		return t;
	}

	// ------------------------------------------------------------ Trouble Brewing, five players

	/** A first night of five: the Washerwoman's answer waits, worked out ahead. */
	static Table fiveWithAnAnswer() {
		return seated("tb", "washerwoman", "empath", "slayer", "scarletwoman", "imp");
	}

	/** Her answer is sent and her step turned back to: done, with the helper on it again and the Empath's answer below. */
	static Table aSentStepTurnedBackTo() {
		Table t = fiveWithAnAnswer();
		t.act(new Action.SendInfo(1));
		t.turnTo(1);
		return t;
	}

	/** Worked out a second time: a warning first, as she has acted tonight. */
	static Table turnedBackAndWarned() {
		Table t = aSentStepTurnedBackTo();
		t.act(new Action.WorkOut(1, List.of(), List.of()));
		return t;
	}

	/** Done anyway, and on to the Empath: both answers wait. */
	static Table twoAnswersWait() {
		Table t = turnedBackAndWarned();
		t.act(new Action.Confirm(t.state().warning().id()));
		t.turnTo(2);
		return t;
	}

	/** The Empath's is sent: every step is done, and the Washerwoman's second answer still waits. */
	static Table allDoneWithAnAnswerWaiting() {
		Table t = twoAnswersWait();
		t.act(new Action.SendInfo(2));
		return t;
	}

	/** That one sent too: all done. */
	static Table allDone() {
		Table t = allDoneWithAnAnswerWaiting();
		t.act(new Action.SendInfo(1));
		return t;
	}

	/** A first night on which nobody wakes. */
	static Table nobodyWakes() {
		return seated("tb", "soldier", "mayor", "slayer", "scarletwoman", "imp");
	}

	/** The Scarlet Woman's line on the second night: nothing the mod runs tonight, so it is the Storyteller's, by hand. */
	static Table aCharacterRunByHand() {
		Table t = seated("tb", "empath", "scarletwoman", "washerwoman", "imp", "undertaker");
		t.act(new Action.Next());
		t.act(new Action.Next());
		t.turnTo(2);
		return t;
	}

	/** Then "Their ability tonight" on her: a prompt to run it by hand is open. */
	static Table byHandWithItsPromptOpen() {
		Table t = aCharacterRunByHand();
		t.act(new Action.OpenPrompt(2));
		return t;
	}

	/** Then the Imp's kill is worked out: it waits to be applied, above her step. */
	static Table byHandUnderAnApply() {
		Table t = byHandWithItsPromptOpen();
		t.act(new Action.WorkOut(4, List.of(3), List.of()));
		return t;
	}

	/** Three answers wait: the Empath's, on the step the helper is on, the Washerwoman's, and the Spy's Grimoire. */
	static Table threeAnswersWait() {
		Table t = seated("tb", "washerwoman", "spy", "recluse", "imp", "empath");
		t.turnTo(2);
		t.turnTo(5);
		return t;
	}

	/** Then dawn is turned to: on no step, with nothing to apply, the three still wait. */
	static Table threeAnswersWaitAtDawn() {
		Table t = threeAnswersWait();
		t.act(new Action.GoToNightStep(t.step(NightStep.Kind.DAWN)));
		return t;
	}

	/**
	 * Five, the Empath's seat moved to the circle's first place before the game; her step turned to, then dawn: on no
	 * step, her answer and the Washerwoman's wait, and hers is the first in seat order.
	 */
	static Table twoAnswersWaitInAMovedCircle() {
		Table t = Table.inSetup("tb", "washerwoman", "empath", "slayer", "scarletwoman", "imp");
		t.act(new Action.MoveSeat(2, 0));
		t.controller().start(t.host());
		t.turnTo(2);
		t.act(new Action.GoToNightStep(t.step(NightStep.Kind.DAWN)));
		return t;
	}

	/** A first night of five with the Poisoner first: they choose a player, and are asked. */
	static Table thePoisonerFirst() {
		return seated("tb", "empath", "poisoner", "washerwoman", "imp", "investigator");
	}

	/** Asked: their answer is awaited. */
	static Table thePoisonerAsked() {
		Table t = thePoisonerFirst();
		t.act(Action.SendMessage.to(2, new Action.Card("make_a_choice", List.of())));
		return t;
	}

	/** The Fortune Teller's step: two players to choose. */
	static Table theFortuneTeller() {
		return seated("tb", "fortuneteller", "mayor", "slayer", "scarletwoman", "imp");
	}

	/** Worked out: their answer waits. */
	static Table theFortuneTellersAnswer() {
		Table t = theFortuneTeller();
		t.act(new Action.WorkOut(1, List.of(2, 3), List.of()));
		return t;
	}

	/** Then "Their ability tonight" once more, before it is sent: their choice is open again. */
	static Table theFortuneTellerChoosesAgain() {
		Table t = theFortuneTellersAnswer();
		t.act(new Action.OpenPrompt(1));
		return t;
	}

	/** The Imp killed themself on the second night: good's win waits to be confirmed, over the Minion who becomes the Imp. */
	static Table aWinWaitsAtNight() {
		Table t = seated("tb", "washerwoman", "poisoner", "chef", "imp", "baron");
		t.act(new Action.Next());
		t.act(new Action.Next());
		t.act(new Action.WorkOut(4, List.of(4), List.of()));
		t.act(new Action.ApplySuggestion(t.state().suggestions().stream()
			.filter(suggestion -> suggestion.text().startsWith("Kill ")).findFirst().orElseThrow().id()));
		return t;
	}

	// ------------------------------------------------------------ Bad Moon Rising

	/** The Courtier's first night: a character to choose and no player, and they are asked. */
	static Table theCourtier() {
		return seated("bmr", "courtier", "assassin", "chambermaid", "po", "pacifist");
	}

	/** Asked: their answer is awaited, and it may be nobody. */
	static Table theCourtierAsked() {
		Table t = theCourtier();
		t.act(Action.SendMessage.to(1, new Action.Card("use_your_ability", List.of())));
		return t;
	}

	/** The Gambler on the second night: a player and a character to choose. */
	static Table theGambler() {
		Table t = seated("bmr", "gambler", "assassin", "chambermaid", "po", "pacifist");
		t.act(new Action.Next());
		t.act(new Action.Next());
		return t;
	}

	/** Asked, the Gambler answers with a player alone: half an answer, kept and not worked out. */
	static Table theGamblersHalfAnswer() {
		Table t = theGambler();
		t.act(Action.SendMessage.to(1, new Action.Card("make_a_choice", List.of())));
		t.answer(1, Action.CardItem.player(2));
		return t;
	}

	/** The Po's step in that night: they may choose a player, or nobody. */
	static Table thePo() {
		Table t = theGambler();
		t.turnTo(4);
		return t;
	}

	/** A Moonchild who died by day: who they chose is the Storyteller's to enter, and nobody is asked. */
	static Table theDeadMoonchild() {
		Table t = moonchildDeadAtNightfall();
		t.turnTo(1);
		return t;
	}

	/** The same with the Po's kill waiting to be applied. */
	static Table theDeadMoonchildUnderAnApply() {
		Table t = moonchildDeadAtNightfall();
		t.act(new Action.WorkOut(4, List.of(3), List.of()));
		t.turnTo(1);
		return t;
	}

	/** That game declared won there, in the night: the Moonchild's choice and the kill to apply are still the Storyteller's. */
	static Table endedOnTheDeadMoonchildsChoice() {
		Table t = theDeadMoonchildUnderAnApply();
		t.act(new Action.DeclareWinner("evil", null));
		return t;
	}

	/** The second night falls on a Moonchild who died by day. */
	private static Table moonchildDeadAtNightfall() {
		Table t = seated("bmr", "moonchild", "assassin", "chambermaid", "po", "pacifist");
		t.act(new Action.Next());
		t.act(new Action.Kill(1, false));
		t.act(new Action.Next());
		return t;
	}

	// ------------------------------------------------------------ Sects & Violets

	/** The Evil Twin's first night: the twin is the Storyteller's choice, and it can't be nobody. */
	static Table theEvilTwin() {
		return seated("snv", "clockmaker", "eviltwin", "dreamer", "vortox", "oracle");
	}

	/** The Seamstress's step on her first night: two players to choose, or nobody, and she is asked. */
	static Table theSeamstress() {
		Table t = seated("snv", "witch", "dreamer", "seamstress", "fanggu", "oracle");
		t.turnTo(3);
		return t;
	}

	/** The Snake Charmer chose a player who isn't the Demon: an answer in words alone. */
	static Table anAnswerOfWordsOnly() {
		Table t = seated("snv", "snakecharmer", "witch", "dreamer", "fanggu", "oracle", "clockmaker");
		t.act(new Action.WorkOut(1, List.of(6), List.of()));
		return t;
	}
}
