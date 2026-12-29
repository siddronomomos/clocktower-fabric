package dev.clocktower.server;

import dev.clocktower.core.Caveats;
import dev.clocktower.core.EvilInfo;
import dev.clocktower.core.ExecutionResult;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightOrder;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.PhaseChange;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.ability.AbilityPrompt;
import dev.clocktower.core.ability.AbilityResult;
import dev.clocktower.core.ability.AbilityRunner;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import dev.clocktower.snapshot.Snapshot.Shown;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The night helper: the Storyteller's work with abilities, one step of tonight's order at a time. It keeps the step it
 * is on and the steps done, the ability prompt the Storyteller has open, the answer worked out for each player until it
 * is told, who is awake, and who is being shown the Grimoire.
 *
 * <p>It tells nobody anything. The controller checks who may do what, {@link NightMessages} tells the players, and the
 * helper hears what was done: a message sent, an answer, a step ticked off, a new phase. The helper works out what
 * follows: the step it goes on to, the prompt it opens there, and the answer it works out ahead, for the Storyteller to
 * send, change or drop.
 */
final class NightHelper {
	private final Game game;
	private final AbilityRunner runner;
	/** A character by its id or name; refuses one it doesn't know. */
	private final Function<String, RoleDefinition> characters;

	/** The step of tonight's order the helper is on ({@link NightStep#key()}); null by day, and once all are done. */
	private String current;
	/** Tonight's steps the Storyteller has done, by {@link NightStep#key()}. */
	private final Set<String> done = new LinkedHashSet<>();
	/** The night {@link #done} is for. */
	private int doneFor = -1;
	/** The ability prompt the Storyteller has open, for the grimoire screen. */
	private Snapshot.Prompt prompt;
	/** The answer worked out for each player, by seat, until it is told, something else is, or it is dropped. */
	private final Map<Integer, Answer> answers = new HashMap<>();
	private final Set<Integer> awake = new LinkedHashSet<>();
	/** The seats being shown the Grimoire (a Spy, a Widow), until the Storyteller takes it away or day comes. */
	private Set<Integer> grimoire = new HashSet<>();
	/**
	 * Those that were before that dawn, until the town knows of it ({@link #changeSeen}): that is at once, or once it has
	 * seen how the last day's execution ended, as its going would tell of it.
	 */
	private Set<Integer> stillThere = new HashSet<>();

	/**
	 * An answer worked out for a player, waiting for the Storyteller: in words; piece by piece, as a night card shows it
	 * (empty: words only); and what may change it (empty: say it as it is).
	 */
	record Answer(String text, List<Shown> shown, List<String> caveats) {
		/** Whether what they learn is the Grimoire itself (the Spy's): sent, it opens on their screen. */
		boolean isGrimoire() {
			return shown.stream().anyMatch(piece -> piece.kind() == PieceKind.GRIMOIRE);
		}
	}

	NightHelper(Game game, AbilityRunner runner, Function<String, RoleDefinition> characters) {
		this.game = game;
		this.runner = runner;
		this.characters = characters;
	}

	// ======================================================= what the grimoire shows

	/** The ability prompt the Storyteller has open; null if none is. */
	Snapshot.Prompt prompt() {
		return prompt;
	}

	/**
	 * The answer waiting for a player, if one is. While their choice is open again, the answer it gave before is kept
	 * behind it, not here to be sent: a new one takes its place, and closing the choice brings it back.
	 */
	Optional<Answer> answer(int seatId) {
		boolean choosing = prompt != null && prompt.seat() == seatId && prompt.needsChoice();
		return choosing ? Optional.empty() : Optional.ofNullable(answers.get(seatId));
	}

	boolean isAwake(int seatId) {
		return awake.contains(seatId);
	}

	/** Whether the Storyteller is showing this player the Grimoire. */
	boolean showsGrimoireTo(int seatId) {
		return grimoire.contains(seatId) || stillThere.contains(seatId);
	}

	/**
	 * Tonight's order, step by step: whether each step's player wakes tonight (if not, why not: greyed in the grimoire),
	 * which the Storyteller has done, and the one the helper is on.
	 */
	List<Snapshot.SheetStep> sheet() {
		Set<String> doneTonight = doneTonight();
		if (!game.phase().isNight()) {
			return List.of();
		}
		List<Snapshot.SheetStep> sheet = new ArrayList<>();
		for (NightStep step : NightOrder.tonight(game)) {
			AbilityRunner.Wake wake = runner.wakeTonight(step);
			String key = step.key();
			sheet.add(new Snapshot.SheetStep(step.kind(), step.label(), step.seatId(), step.seatDead(), step.reminder(),
				wake.wakes(), wake.why(), key, doneTonight.contains(key), key.equals(current), game.evilInfo().about(step.kind())));
		}
		return sheet;
	}

	/** The answers waiting for the Storyteller: in a few words and piece by piece, as they go on a card. */
	List<Snapshot.PendingInfo> waitingAnswers() {
		List<Snapshot.PendingInfo> waiting = new ArrayList<>();
		answers.keySet().forEach(seatId -> answer(seatId).ifPresent(answer -> {
			String brief = answer.shown().isEmpty() ? answer.text() : String.join(", ", answer.shown().stream().map(Shown::label).toList());
			waiting.add(new Snapshot.PendingInfo(seatId, answer.text(), brief, answer.shown(), answer.caveats()));
		}));
		return waiting;
	}

	// ======================================================= tonight's steps

	/**
	 * Dawn or dusk ({@code change}). Nobody is awake, no prompt is open, and no answer is waiting: whatever was is the last
	 * phase's. At dawn a Grimoire being shown goes too. (Not at a dusk that a win keeps day: its going would tell of it.)
	 * At night the helper starts on the first step to do.
	 */
	void newPhase(PhaseChange change) {
		awake.clear();
		if (change instanceof PhaseChange.Dawn) {
			if (stillThere.isEmpty()) {
				stillThere = grimoire;
			}
			grimoire = new HashSet<>();
		}
		prompt = null;
		answers.clear();
		advance();
	}

	/** The town knows what phase it is by now. */
	void changeSeen() {
		stillThere = new HashSet<>();
	}

	/**
	 * The helper moves on: to the first step of tonight's order that isn't done and has something in it to do (a player
	 * who wakes tonight, Minion or Demon info, Lil' Monsta). The Storyteller can turn to any other step ({@link #turnTo}).
	 */
	void advance() {
		String next = null;
		if (game.phase().isNight()) {
			for (NightStep step : NightOrder.tonight(game)) {
				boolean toDo = switch (step.kind()) {
					case MINION_INFO, DEMON_INFO -> runner.wakeTonight(step).wakes();
					// (Of the lines with no player: Lil' Monsta's, for whom the Minions wake; a Fabled's asks for nothing.)
					case CHARACTER -> step.seatId() >= 0 ? runner.wakeTonight(step).wakes() : game.isNobodys(step.roleId());
					default -> false;
				};
				if (toDo && !doneTonight().contains(step.key())) {
					next = step.key();
					break;
				}
			}
		}
		goTo(next);
	}

	/**
	 * Something has happened that may have changed tonight's order (a death, a player back from the dead or gone, the
	 * ending taken back). With the helper on none of its steps and no prompt open, it goes on to the first one still to do.
	 */
	void resume() {
		if (prompt != null && game.findSeat(prompt.seat()).isEmpty()) {
			prompt = null;
		}
		if (game.phase().isNight() && prompt == null && tonight(current).isEmpty()) {
			advance();
		}
	}

	/** The Storyteller turns to another step of tonight's order (a click on it in the night helper). */
	void turnTo(String key) {
		requireNight();
		if (tonight(key).isEmpty()) {
			throw new GameRuleException("That isn't a step of tonight's order.");
		}
		goTo(key);
	}

	/** The Storyteller ticks a step of tonight's order off, or back on. */
	void tick(String key, boolean isDone) {
		requireNight();
		if (isDone) {
			// Done by the Storyteller's own hand: an answer that was waiting for that player is dropped with it.
			playerOf(key).ifPresent(seat -> {
				answers.remove(seat.id());
				awake.remove(seat.id());
			});
			stepDone(key);
		} else {
			// Not done after all: the helper goes back to it.
			doneTonight().remove(key);
			goTo(key);
		}
	}

	/**
	 * The Storyteller has dealt with a player tonight: their step is done. They count as asleep again in the
	 * Storyteller's grimoire, so nobody has to be put to sleep by hand. (They are told nothing; tonight's cards stay with
	 * them.)
	 */
	private void dealtWith(Seat seat) {
		if (game.phase().isNight()) {
			awake.remove(seat.id());
			stepDone(stepOf(seat));
		}
	}

	/** Tonight's Minion or Demon info has been given: its step is done. */
	void given(NightStep.Kind kind) {
		if (game.phase().isNight()) {
			NightOrder.tonight(game).stream().filter(step -> step.kind() == kind).findFirst()
				.ifPresent(step -> stepDone(step.key()));
		}
	}

	/**
	 * A player learns which character they are. If the helper was on their step and the new character took it out of
	 * tonight's order, the helper goes on as when a step is done: their new character's step comes in its own place, so
	 * the Monk still protects before the Demon kills. An answer worked out for the character they had goes with it.
	 */
	void tellCharacter(Seat seat, RoleDefinition role) {
		boolean onThem = playerOf(current).map(on -> on.id() == seat.id()).orElse(false);
		if (!role.id().equals(seat.shownRole().id())) {
			answers.remove(seat.id());
		}
		game.tellCharacter(seat.id(), role);
		if (onThem && tonight(current).isEmpty()) {
			advance();
		}
	}

	private void stepDone(String key) {
		doneTonight().add(key);
		if (key.equals(current)) {
			advance();
		}
	}

	/** Tonight's done steps, emptied when a new night begins. */
	private Set<String> doneTonight() {
		if (doneFor != game.night()) {
			done.clear();
			doneFor = game.night();
		}
		return done;
	}

	/** A player's step tonight: as the character they believe they are. */
	private static String stepOf(Seat seat) {
		return NightStep.characterKey(seat.id(), seat.shownRole().id());
	}

	/** Tonight's step with this key: none by day, or once it has left tonight's order (a character changed). */
	private Optional<NightStep> tonight(String key) {
		if (key == null || !game.phase().isNight()) {
			return Optional.empty();
		}
		return NightOrder.tonight(game).stream().filter(step -> step.key().equals(key)).findFirst();
	}

	/** The player who wakes at this step of tonight's order: none for a step with no player (Fabled, Minion info...). */
	private Optional<Seat> playerOf(String key) {
		return tonight(key).filter(step -> step.seatId() >= 0).flatMap(step -> game.findSeat(step.seatId()));
	}

	/** Whether the step the helper is on is a player's who wakes tonight. */
	private boolean stepWakes() {
		return tonight(current).filter(step -> step.seatId() >= 0).map(step -> runner.wakeTonight(step).wakes()).orElse(false);
	}

	/**
	 * Makes a step the one the helper is on and readies it: a character the mod runs has its prompt open, and an answer
	 * that needs no choice is worked out ({@link #readyStep}).
	 */
	private void goTo(String key) {
		current = key;
		prompt = null;
		Optional<Seat> seat = playerOf(key);
		if (seat.isEmpty() || answers.containsKey(seat.get().id())) {
			return;
		}
		runner.nightPrompt(seat.get().id()).ifPresent(p -> {
			List<String> warnings = new ArrayList<>(runner.wakeWarnings(seat.get().id()));
			// A choice to make: only what stops their ability working. (Who reads as what comes with an answer.)
			warnings.addAll(p.needsChoice() ? Caveats.ownState(game, seat.get()) : Caveats.of(game, seat.get()));
			prompt = prompt(seat.get().id(), p, warnings);
		});
		readyStep();
	}

	private void requireNight() {
		if (!game.phase().isNight()) {
			throw new GameRuleException("The night order is for the night.");
		}
	}

	// ======================================================= prompts and answers

	/**
	 * Opens the prompt of a player's ability for the Storyteller: what it asks for now, or, for a character the mod
	 * doesn't run and for whoever has no step tonight, a prompt to run it by hand. At night the helper turns to whoever
	 * has a step, and an answer that needs no choice is worked out afresh (the prompt closes then: nothing is left to
	 * work out). A choice whose answer still waits is open to be made again ({@link #answer}). Returns the prompt, with
	 * what may change their answer.
	 */
	Snapshot.Prompt open(Seat seat) {
		boolean night = game.phase().isNight();
		RoleDefinition shown = seat.shownRole();
		boolean noStep = night && (shown == null || tonight(stepOf(seat)).isEmpty());
		Optional<AbilityPrompt> ability = noStep ? Optional.empty() : night ? runner.nightPrompt(seat.id())
			: game.phase() == Phase.DAY ? runner.dayPrompt(seat.id()) : Optional.empty();
		List<String> warnings = new ArrayList<>(night ? runner.wakeWarnings(seat.id()) : List.of());
		// What may change what they learn (poisoned, drunk, the Vortox, the Spy...). A choice to make: only what stops
		// their ability working.
		warnings.addAll(ability.map(AbilityPrompt::needsChoice).orElse(true) ? Caveats.ownState(game, seat) : Caveats.of(game, seat));
		if (ability.isEmpty()) {
			// (What the night sheet says about it is on the message to them and in the night tabs; it isn't repeated here.)
			Snapshot.Prompt byHand = new Snapshot.Prompt(seat.id(), seat.name() + (shown == null ? "" : " (" + shown.name() + ")"), "By hand",
				0, 0, true, false, 0, false, warnings);
			if (noStep) {
				return byHand;
			}
			if (night) {
				current = stepOf(seat);
			}
			prompt = byHand;
			return byHand;
		}
		AbilityPrompt p = ability.get();
		Snapshot.Prompt opened = prompt(seat.id(), p, warnings);
		prompt = opened;
		if (night) {
			current = stepOf(seat);
			if (!p.needsChoice()) {
				answers.remove(seat.id());
			}
			readyStep();
			if (!p.needsChoice() && answers.containsKey(seat.id())) {
				// Their answer is there already: nothing is left open to work out.
				prompt = null;
			}
		}
		return opened;
	}

	/** Closes the prompt with nothing worked out: an answer its choice gave before is there again. */
	void closePrompt() {
		prompt = null;
	}

	/**
	 * Works out a player's ability with the players (and the character) chosen: the answer is kept for the Storyteller,
	 * and effects are suggested. Their own prompt closes (one open for the step the helper is on stays, if this was
	 * someone else), and with nothing to tell them, their step is done. Worked out again, the new answer takes the place
	 * of the one that waited; with nothing to tell them now, that one goes.
	 */
	void workOut(Seat seat, List<Integer> targets, List<RoleDefinition> chosen, boolean override) {
		AbilityResult result = game.phase() == Phase.DAY
			? runner.resolveDay(seat.id(), targets, override)
			: runner.resolveNight(seat.id(), targets, chosen, override);
		if (prompt != null && prompt.seat() == seat.id()) {
			prompt = null;
		}
		if (result.hasInfo()) {
			offer(seat, result);
		} else {
			answers.remove(seat.id());
			dealtWith(seat);
		}
	}

	/**
	 * A player has answered the Storyteller. The players (and the character) their ability asks for, answered while the
	 * prompt open is theirs, are worked out at once: the Storyteller sees the result, and still decides what is told and
	 * what is applied.
	 */
	void answered(Seat seat, List<Shown> shown) {
		Snapshot.Prompt open = prompt;
		if (open == null || open.seat() != seat.id() || !open.automatic() || !open.ask() || !open.needsChoice()
			|| !game.phase().isNight()) {
			return;
		}
		List<Integer> chosen = shown.stream().filter(s -> s.kind() == PieceKind.PLAYER).map(s -> Integer.parseInt(s.value())).toList();
		// (A character on the card counts only where one is asked for.)
		List<String> named = open.characters() == 0 ? List.of()
			: shown.stream().filter(s -> s.kind() == PieceKind.CHARACTER).map(Shown::value).toList();
		// The players it asks for, and the character if it asks for one: no fewer, no more.
		boolean players = open.max() == 0 ? chosen.isEmpty()
			: !chosen.isEmpty() && chosen.size() >= open.min() && chosen.size() <= open.max();
		if (players && named.size() == open.characters()) {
			try {
				workOut(seat, chosen, named.stream().map(characters).toList(), false);
			} catch (GameRuleException e) {
				// Something unusual about the choice (a dead player, themselves): the Storyteller works it out.
			}
		}
	}

	/** The player has been told their answer, or something else instead: it is dropped, and their step is done. */
	void told(Seat seat) {
		answers.remove(seat.id());
		runner.markActed(seat.id());
		dealtWith(seat);
	}

	/**
	 * Applies one of the mod's suggestions. If that puts the player the helper is on to sleep (the Demon an Exorcist
	 * chose), the helper goes on to the next step; not when it ended the game: the helper keeps its place then, in case
	 * the ending is taken back.
	 *
	 * @return the execution it carried out, if the suggestion called for one
	 */
	Optional<ExecutionResult> apply(int suggestionId) {
		boolean stepWoke = stepWakes();
		Optional<ExecutionResult> executed = runner.apply(suggestionId);
		if (stepWoke && !stepWakes() && game.phase().isNight()) {
			advance();
		}
		return executed;
	}

	/** Dismisses one of the mod's suggestions: an answer waiting on it may be worked out now. */
	void dismiss(int suggestionId) {
		runner.dismiss(suggestionId);
		readyStep();
	}

	/**
	 * Works out the answer of the step the helper is on, if its ability asks the player for no choice: so it is there, to
	 * send or to change, when the Storyteller gets to it. It waits while a suggestion is still to be applied or dismissed
	 * (the Demon's kill, say: the answer may depend on it), and leaves anything unusual (a dead player) to the
	 * Storyteller's own "Work it out".
	 */
	void readyStep() {
		Snapshot.Prompt p = prompt;
		if (p == null || !p.automatic() || p.needsChoice() || !game.phase().isNight()
			|| !stepOf(game.seat(p.seat())).equals(current) || answers.containsKey(p.seat())
			|| !runner.pendingSuggestions().isEmpty() || !runner.wakeWarnings(p.seat()).isEmpty()) {
			return;
		}
		Seat seat = game.seat(p.seat());
		try {
			runner.previewNight(seat.id()).filter(AbilityResult::hasInfo).ifPresent(result -> {
				prompt = null;
				offer(seat, result);
			});
		} catch (GameRuleException e) {
			// Left as an open prompt: the Storyteller works it out.
		}
	}

	/** Keeps a true answer for the Storyteller: to send as it is, to change, or to drop. */
	private void offer(Seat seat, AbilityResult result) {
		// (The Grimoire shows everyone as they are: who might read as what is nothing to do with it.)
		boolean grimoire = result.answer().stream().anyMatch(part -> part.kind() == PieceKind.GRIMOIRE);
		answers.put(seat.id(), new Answer(result.suggestedInfo(), shown(result.answer()),
			grimoire ? Caveats.ownState(game, seat) : Caveats.of(game, seat)));
	}

	/** The pieces of an answer as a night card shows them; a player who has left the game is left out. */
	List<Shown> shown(List<AbilityResult.Part> parts) {
		return parts.stream().map(this::piece).flatMap(Optional::stream).toList();
	}

	private Optional<Shown> piece(AbilityResult.Part part) {
		return switch (part.kind()) {
			case PLAYER -> game.findSeat(Integer.parseInt(part.value())).map(NightMessages::shown);
			case CHARACTER -> Optional.of(Shown.character(part.value(), characterName(part.value())));
			case WORD -> Optional.of(Shown.word(part.value()));
			case GRIMOIRE -> Optional.of(new Shown(PieceKind.GRIMOIRE, "", "The Grimoire"));
		};
	}

	private String characterName(String roleId) {
		try {
			return characters.apply(roleId).name();
		} catch (GameRuleException e) {
			return roleId;
		}
	}

	/** The prompt the Storyteller has open for an ability the mod runs. */
	private static Snapshot.Prompt prompt(int seatId, AbilityPrompt p, List<String> warnings) {
		return new Snapshot.Prompt(seatId, p.label(), p.instruction(), p.minTargets(), p.maxTargets(), p.allowSelf(), true,
			p.characters(), !p.byStoryteller(), warnings);
	}

	// ======================================================= who is awake, what was sent, the Grimoire

	/** A player is woken: by the Storyteller, or by a card put before them. */
	void wake(int seatId) {
		awake.add(seatId);
	}

	void sleep(int seatId) {
		awake.remove(seatId);
	}

	/**
	 * The Storyteller sends a message of their own. Said before the players are told what is on it: it may be that they are
	 * someone else now, with a step of its own.
	 *
	 * <p>With the helper on Minion or Demon info, that is done, once one of those who learn it is sent what they learn.
	 * (What is made up for the Lunatic doesn't tell the Demon.) Or else, where an answer is waiting for the one player it
	 * goes to, that answer is dropped, and their step is done. (Not by one that asks them something. Nor by one in the
	 * Storyteller's own words, or a script's, while their choice is open again: it may be asking too.)
	 */
	void sends(List<Seat> to, NightMessage message) {
		if (tonight(current).filter(step -> isWhatEvilLearns(step.kind(), to, message)).isPresent()) {
			to.forEach(seat -> awake.remove(seat.id()));
			stepDone(current);
			return;
		}
		List<Optional<InfoCard>> known = message.cards().stream().map(card -> InfoCard.byId(card.card())).toList();
		boolean asks = known.stream().flatMap(Optional::stream).anyMatch(InfoCard::asks);
		boolean onlyWords = known.stream().allMatch(Optional::isEmpty);
		Seat one = to.getFirst();
		if (to.size() == 1 && !asks && !(onlyWords && answer(one.id()).isEmpty()) && answers.containsKey(one.id())) {
			told(one);
		}
	}

	/** Whether that message tells one of those who learn it what evil learns at this step. */
	private boolean isWhatEvilLearns(NightStep.Kind step, List<Seat> to, NightMessage message) {
		EvilInfo evil = game.evilInfo();
		return evil.toTell(step).stream().anyMatch(to::contains) && switch (step) {
			// (With no Demon to show them, the Minions only learn of each other.)
			case MINION_INFO -> message.has(InfoCard.THIS_IS_THE_DEMON) || message.has(InfoCard.THE_OTHER_MINIONS) && evil.asDemons().isEmpty();
			case DEMON_INFO -> Stream.of(InfoCard.THESE_ARE_YOUR_MINIONS, InfoCard.NOT_IN_PLAY, InfoCard.THIS_PLAYER_IS, InfoCard.THIS_IS_THE_DEMON)
				.anyMatch(message::has);
			case CHARACTER, DUSK, DAWN -> false;
		};
	}

	/** True for a character whose ability has them look at the Grimoire: the Spy, the Widow. */
	static boolean seesGrimoire(Seat seat) {
		return seat.hasRole() && (seesGrimoire(seat.trueRole()) || seesGrimoire(seat.shownRole()));
	}

	private static boolean seesGrimoire(RoleDefinition role) {
		return role != null && role.ability().toLowerCase(Locale.ROOT).contains("grimoire");
	}

	/** The Grimoire is shown to a player, until the Storyteller takes it away or day comes. */
	void showGrimoireTo(int seatId) {
		grimoire.add(seatId);
	}

	/** The Grimoire is taken away from a player: false if they weren't being shown it. */
	boolean hideGrimoireFrom(int seatId) {
		boolean shown = showsGrimoireTo(seatId);
		grimoire.remove(seatId);
		stillThere.remove(seatId);
		return shown;
	}
}
