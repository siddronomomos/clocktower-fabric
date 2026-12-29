package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.PieceKind;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The night helper's buttons, worked out from the Storyteller's state and what they have picked for the open prompt:
 * which there are and in what order, which are drawn as the first button's pair, what each does, and what the space bar
 * does.
 *
 * <p>Each list holds its rows from top to bottom. Where its block goes in the panel is the grimoire's: at night what
 * is to apply, then the step, then the answers that wait; by day the answers, then what is to apply. By day there is
 * no step and the space bar is not the helper's.
 *
 * @param toApply what the mod suggests, the oldest first
 * @param step    the step the helper is on; null by day, and when it is on no step of tonight's
 * @param waiting the answers that wait for players the helper is not on; by day, every answer that waits
 * @param space   what the space bar does: what the first button does, or {@link Press.Nothing} where that would end
 *                the game and, at night, while a warning or a win waits; null when the key is not the helper's
 */
public record NightButtons(List<ToApply> toApply, Step step, List<Waiting> waiting, Press space) {
	public NightButtons {
		toApply = List.copyOf(toApply);
		waiting = List.copyOf(waiting);
	}

	/**
	 * The buttons for this state.
	 *
	 * @param picked    the players picked, in the order they were picked: for the open prompt, or by day to live through the
	 *                  explosion that waits
	 * @param character the character picked for it; null if none
	 */
	public static NightButtons of(Snapshot state, List<Integer> picked, String character) {
		boolean night = state.phase() != null && state.phase().isNight();
		List<Snapshot.Suggestion> suggestions = suggested(state);
		// At night the oldest of what waits to be applied has the first button, and the step's own next thing is an
		// ordinary one under it.
		Snapshot.Suggestion ahead = night && !suggestions.isEmpty() ? suggestions.getFirst() : null;
		List<ToApply> toApply = new ArrayList<>();
		for (int i = 0; i < suggestions.size(); i++) {
			Snapshot.Suggestion suggestion = suggestions.get(i);
			Press dismiss = new Press.Send(new Action.DismissSuggestion(suggestion.id()));
			if (suggestion.toCome() == null) {
				toApply.add(new ToApply(suggestion, new Row("Apply", apply(suggestion), "Dismiss", dismiss, ahead != null && i == 0), null));
				continue;
			}
			// Still to come of the day's execution: it waits until the town has seen what there is to see.
			Snapshot.Picks picks = suggestion.toCome().picks();
			Survivors living = picks == null ? null : survivors(state, picks, picked);
			Press goes = state.showOn() ? null : living == null ? apply(suggestion) : new Press.Send(new Action.ApplySuggestion(suggestion.id(), picked));
			toApply.add(new ToApply(suggestion, new Row(suggestion.toCome().button(), goes, "Dismiss", dismiss, false), living));
		}
		Snapshot.SheetStep on = night ? current(state) : null;
		Own own = on == null ? new Own(null, null) : forStep(state, on, ahead == null, picked, character);
		int stepSeat = on == null ? -1 : on.seat();
		// With no step and nothing to apply, the next thing to do is the first answer that waits, in seat order.
		int nextSeat = night && on == null && ahead == null ? firstWaiting(state) : -1;
		Press next = own.next();
		List<Waiting> waiting = new ArrayList<>();
		for (Snapshot.PendingInfo info : state.pendingInfo()) {
			if (!night) {
				// By day every answer that waits is listed, its Send drawn as the first button.
				waiting.add(new Waiting(info, answer(info, true)));
			} else if (info.seat() == nextSeat) {
				Row row = answer(info, true);
				waiting.add(new Waiting(info, row));
				next = space(row);
			} else if (info.seat() != stepSeat) {
				// Another player's answer: an ordinary pair.
				waiting.add(new Waiting(info, answer(info, false)));
			}
		}
		// Where the first button would end the game, the space bar is used up and does nothing: that takes a click. While
		// players point, the key is their box's.
		Press space = state.pointing() != null ? null : ahead == null ? next : ahead.ends() ? new Press.Nothing() : apply(ahead);
		NightButtons buttons = new NightButtons(toApply, own.step(), waiting, space);
		// A warning, or a win to confirm, comes first and takes a click on its own buttons: at night the helper then has
		// no first button, and the space bar is used up and does nothing.
		return night && (state.warning() != null || state.pendingWin() != null) ? buttons.noneFirst() : buttons;
	}

	/** What the mod suggests that is to be applied here: all but what the box in the middle of the table has a button for. */
	public static List<Snapshot.Suggestion> suggested(Snapshot state) {
		Snapshot.Outcome pointed = state.pointing() == null ? null : state.pointing().outcome();
		return pointed == null ? state.suggestions() : state.suggestions().stream().filter(suggestion -> suggestion.id() != pointed.suggestion()).toList();
	}

	/**
	 * Something the mod suggests, with its Apply and Dismiss.
	 *
	 * @param survivors for an explosion, who lives through it as picked so far; else null
	 */
	public record ToApply(Snapshot.Suggestion suggestion, Row row, Survivors survivors) {
	}

	/**
	 * Who lives through an explosion and who dies of it, as picked so far, in words.
	 *
	 * @param ask    what is still to click, or what is out of the ordinary in how many live; "" for neither
	 * @param live   who lives; "" for nobody yet
	 * @param die    who dies
	 * @param spared those of them something would keep alive, and what
	 * @param ready  whether as many are picked as live through it
	 */
	public record Survivors(String ask, String live, String die, List<String> spared, boolean ready) {
		public Survivors {
			spared = List.copyOf(spared);
		}
	}

	private static Survivors survivors(Snapshot state, Snapshot.Picks picks, List<Integer> picked) {
		if (picks.count() == 0) {
			return new Survivors("", "", "Nobody else dies", List.of(), true);
		}
		List<Snapshot.Seat> alive = picks.among().stream().flatMap(id -> state.seats().stream().filter(seat -> seat.id() == id)).map(Snapshot.Seat.class::cast).toList();
		List<Snapshot.Seat> live = alive.stream().filter(seat -> picked.contains(seat.id())).toList();
		List<Snapshot.Seat> die = alive.stream().filter(seat -> !picked.contains(seat.id())).toList();
		// (Travellers don't count among those who live.)
		int missing = picks.count() - (int) live.stream().filter(seat -> seat.traveller() == null).count();
		String ask = missing > 0 ? "Click who lives: " + missing + " more" : missing < 0 ? picks.count() - missing + " live, not " + picks.count() : "";
		return new Survivors(ask, live.isEmpty() ? "" : "Live: " + names(live), "Die: " + (die.isEmpty() ? "nobody" : names(die)),
			die.stream().filter(seat -> picks.spared().containsKey(seat.id())).map(seat -> seat.name() + ": " + picks.spared().get(seat.id())).toList(),
			missing == 0);
	}

	private static String names(List<Snapshot.Seat> seats) {
		return seats.stream().map(Snapshot.Seat::name).collect(Collectors.joining(", "));
	}

	/**
	 * The step the helper is on, and its buttons from top to bottom.
	 *
	 * @param answer  the answer that waits for its player, if one does
	 * @param prompt  their prompt, if the mod runs their ability and no answer waits. With neither there is only the step
	 *                itself: Minion or Demon info, or a character run by hand
	 * @param awaited whether their choice was asked of them tonight and they haven't answered
	 * @param reply   what they last answered, where their choice is asked of them and that is the last message between the
	 *                Storyteller and them; else null
	 */
	public record Step(Snapshot.SheetStep on, Snapshot.PendingInfo answer, Snapshot.Prompt prompt, boolean awaited,
	                   Snapshot.NightMessage reply, List<Row> rows) {
		public Step {
			rows = List.copyOf(rows);
		}
	}

	/** An answer that waits for a player the helper is not on, with its Send (or Show) and Other…. */
	public record Waiting(Snapshot.PendingInfo answer, Row row) {
	}

	/**
	 * Two buttons side by side, or one ({@code right} and {@code onRight} null).
	 *
	 * @param onLeft what the left one does; null: it is greyed, as it has to wait for a show
	 * @param main whether they are drawn as the first button's pair: the left one as the first button, and the two never
	 *             stacked. Never a button alone. The row the space bar presses is drawn so, and so is an Apply that would
	 *             end the game, where the key is only used up; by day, every answer; at night, while a warning or a win
	 *             waits, none
	 */
	public record Row(String left, Press onLeft, String right, Press onRight, boolean main) {
	}

	/** What pressing a button does. */
	public sealed interface Press {
		/** Sends this to the server. */
		record Send(Action action) implements Press {
		}

		/** Opens the message to these seats: begun with these cards, or with none. */
		record Message(List<Integer> seats, List<Snapshot.NightCard> begun) implements Press {
			public Message {
				seats = List.copyOf(seats);
				begun = List.copyOf(begun);
			}

			Message(int seat) {
				this(List.of(seat), List.of());
			}
		}

		/** Opens the copy of the Grimoire for this seat, to change before it is sent. */
		record Copy(int seat) implements Press {
		}

		/** Opens the box of words to tell this seat, begun with these. */
		record Words(int seat, String words) implements Press {
		}

		/** Opens the characters, to pick the one the open prompt asks for. */
		record PickCharacter() implements Press {
		}

		/** Opens the table to click who babysits: the Storyteller chooses. */
		record Babysitter() implements Press {
		}

		/** Nothing, and the key is used up: the space bar's alone. */
		record Nothing() implements Press {
		}
	}

	/** A step's buttons and, of them, its own next thing to do: the space bar's when nothing waits ahead; null if none. */
	private record Own(Step step, Press next) {
	}

	/** The step the helper is on. Dusk and dawn are none of its steps. */
	private static Snapshot.SheetStep current(Snapshot state) {
		return state.nightSheet().stream()
			.filter(step -> step.current() && step.kind() != NightStep.Kind.DUSK && step.kind() != NightStep.Kind.DAWN)
			.findFirst().orElse(null);
	}

	/** The seat of the first answer that waits in seat order, which is the circle's; -1 if none waits. */
	private static int firstWaiting(Snapshot state) {
		return state.seats().stream().mapToInt(Snapshot.Seat::id)
			.filter(seat -> state.pendingInfo().stream().anyMatch(info -> info.seat() == seat)).findFirst().orElse(-1);
	}

	/** These buttons with none drawn as the first, and the space bar used up. */
	private NightButtons noneFirst() {
		List<ToApply> plainApply = toApply.stream().map(apply -> new ToApply(apply.suggestion(), ordinary(apply.row()), apply.survivors())).toList();
		Step plainStep = step == null ? null : new Step(step.on(), step.answer(), step.prompt(), step.awaited(), step.reply(),
			step.rows().stream().map(NightButtons::ordinary).toList());
		List<Waiting> plainWaiting = waiting.stream().map(answer -> new Waiting(answer.answer(), ordinary(answer.row()))).toList();
		return new NightButtons(plainApply, plainStep, plainWaiting, new Press.Nothing());
	}

	/** The same row, not drawn as the first button's pair. */
	private static Row ordinary(Row row) {
		return new Row(row.left(), row.onLeft(), row.right(), row.onRight(), false);
	}

	/** {@code first}: nothing waits ahead of the step, so its next thing to do has the first button. */
	private static Own forStep(Snapshot state, Snapshot.SheetStep on, boolean first, List<Integer> picked, String character) {
		int seat = on.seat();
		Press skip = new Press.Send(new Action.MarkNightStep(on.key(), true));
		if (on.kind() == NightStep.Kind.MINION_INFO || on.kind() == NightStep.Kind.DEMON_INFO) {
			Snapshot.Told told = state.evilInfo().at(on.kind());
			Row alone = new Row("Skip", skip, null, null, false);
			if (!on.wakes()) {
				return new Own(new Step(on, null, null, false, null, List.of(alone)), null);
			}
			Press give = new Press.Send(on.kind() == NightStep.Kind.MINION_INFO ? new Action.MinionInfo() : new Action.DemonInfo());
			Press other = new Press.Message(told.seats(), told.cards());
			return new Own(new Step(on, null, null, false, null, List.of(new Row("Give", give, "Other…", other, first), alone)), give);
		}
		if (seat < 0) {
			// A line with no player: a Fabled's or a Loric's; or that of a character who is nobody's (Lil' Monsta), for whom
			// the Minions wake.
			String nobodys = NightStep.characterIn(on.key());
			boolean npc = state.fabled().stream().anyMatch(fabled -> fabled.id().equals(nobodys));
			List<Integer> wake = npc ? List.of() : state.evilInfo().minions().seats();
			if (wake.isEmpty()) {
				return new Own(new Step(on, null, null, false, null, List.of(new Row("Done", skip, null, null, false))), null);
			}
			return together(state, on, first, nobodys, new Press.Message(wake, List.of()), skip);
		}
		Press goTo = new Press.Send(new Action.TeleportTo(seat));
		Press message = new Press.Message(seat);
		Row goOrSkip = new Row("Go to them", goTo, "Skip", skip, false);
		Snapshot.PendingInfo info = state.pendingInfo().stream().filter(waits -> waits.seat() == seat).findFirst().orElse(null);
		if (info != null) {
			// (The space bar goes by the row as it would be with nothing ahead of it.)
			return new Own(new Step(on, info, null, false, null, List.of(answer(info, first), goOrSkip)), space(answer(info, true)));
		}
		Snapshot.Prompt prompt = state.prompt();
		if (prompt == null || prompt.seat() != seat || !prompt.automatic()) {
			// A character the Storyteller runs by hand: the mod can't know what comes next, so no first button.
			List<Row> byHand = new ArrayList<>();
			if (on.grimoire() && !shownTonight(state, seat)) {
				byHand.add(new Row("Show", new Press.Send(Action.SendMessage.to(seat, Action.Card.of(InfoCard.GRIMOIRE))), "Other…", new Press.Copy(seat), false));
			}
			byHand.add(new Row("Message…", message, "Done", skip, false));
			byHand.add(new Row("Go to them", goTo, null, null, false));
			return new Own(new Step(on, null, null, false, null, byHand), null);
		}
		if (!prompt.needsChoice()) {
			// No choice to make, yet not worked out ahead: something above waits to be applied first, or it is unusual (a
			// dead player), and so the Storyteller's to ask for.
			Press work = new Press.Send(new Action.WorkOut(seat, List.of(), List.of()));
			return new Own(new Step(on, null, prompt, false, null,
				List.of(new Row("Work it out", work, "Message…", message, first), goOrSkip)), work);
		}
		if (prompt.yesOrNo()) {
			return yesOrNo(state, on, prompt, first, message, goOrSkip);
		}
		Press work = new Press.Send(new Action.WorkOut(seat, picked, character == null ? List.of() : List.of(character)));
		int min = prompt.min();
		// (Asked of the player, unless the choice is one the Storyteller enters: what a dead player chose aloud, say.)
		boolean asks = prompt.ask();
		Press ask = new Press.Send(Action.SendMessage.to(seat, Action.Card.of(min == 0 ? InfoCard.USE_YOUR_ABILITY : InfoCard.MAKE_A_CHOICE)));
		Snapshot.NightMessage last = asks ? lastBetween(state, seat) : null;
		boolean answered = last != null && last.from() == Snapshot.NightMessage.From.PLAYER;
		boolean awaited = isAwaited(last);
		boolean ready = (prompt.max() == 0 || picked.size() >= Math.max(1, min)) && (prompt.characters() == 0 || character != null);
		String beside = min == 0 ? "Nobody" : "Message…";
		Press onBeside = min == 0 ? work : message;
		List<Row> rows = new ArrayList<>();
		Press next = null;
		if (ready) {
			rows.add(new Row("Work it out", work, asks ? "Ask" : "Message…", asks ? ask : message, first));
			next = work;
		} else if (awaited) {
			// Asked already, and not answered: no first button.
			rows.add(new Row("Ask again", ask, beside, onBeside, false));
		} else if (asks) {
			rows.add(new Row("Ask", ask, beside, onBeside, first));
			next = ask;
		} else if (min == 0) {
			// Theirs to enter, and nothing entered yet: no first button.
			rows.add(new Row("Nobody", work, "Message…", message, false));
		} else {
			rows.add(new Row("Message…", message, null, null, false));
		}
		if (prompt.characters() > 0) {
			rows.add(new Row(character == null ? "Character…" : "Another character…", new Press.PickCharacter(), null, null, false));
		}
		rows.add(goOrSkip);
		return new Own(new Step(on, null, prompt, awaited, answered ? last : null, rows), next);
	}

	/** The last message between the Storyteller and this player tonight; null for none. */
	private static Snapshot.NightMessage lastBetween(Snapshot state, int seat) {
		List<Snapshot.NightMessage> exchange = exchange(state, seat);
		return exchange.isEmpty() ? null : exchange.getLast();
	}

	/** Whether it asks them something, and they haven't answered. */
	private static boolean isAwaited(Snapshot.NightMessage last) {
		return last != null && last.from() == Snapshot.NightMessage.From.STORYTELLER
			&& last.cards().stream().anyMatch(card -> InfoCard.byId(card.card()).map(InfoCard::asks).orElse(false));
	}

	/**
	 * A step whose choice is a yes or a no (the Organ Grinder's): the question goes on the card they are asked with, and
	 * their answer is taken as it. Or the Storyteller has it from them, and clicks it.
	 */
	private static Own yesOrNo(Snapshot state, Snapshot.SheetStep on, Snapshot.Prompt prompt, boolean first, Press message, Row goOrSkip) {
		int seat = prompt.seat();
		Press ask = new Press.Send(Action.SendMessage.to(seat, Action.Card.of(InfoCard.MAKE_A_CHOICE, Action.CardItem.word(prompt.instruction()))));
		Snapshot.NightMessage last = lastBetween(state, seat);
		boolean awaited = isAwaited(last);
		Row yesOrNo = new Row("Yes", new Press.Send(new Action.WorkOut(seat, List.of(seat), List.of())),
			"No", new Press.Send(new Action.WorkOut(seat, List.of(), List.of())), false);
		boolean answered = last != null && last.from() == Snapshot.NightMessage.From.PLAYER;
		return new Own(new Step(on, null, prompt, awaited, answered ? last : null,
			List.of(new Row(awaited ? "Ask again" : "Ask", ask, "Message…", message, first && !awaited), yesOrNo, goOrSkip)), awaited ? null : ask);
	}

	/**
	 * The step of a character that is nobody's, for whom the Minions wake together: they point at who babysits it, or the
	 * Storyteller chooses. With something named over it (the Magician, the Poppy Grower) none of its buttons is the first:
	 * how it is chosen is different then. Once somebody has been chosen tonight, whatever else there is to the step is the
	 * Storyteller's own, and it is done.
	 */
	private static Own together(Snapshot state, Snapshot.SheetStep on, boolean first, String character, Press message, Press done) {
		if (state.pointing() != null) {
			return new Own(new Step(on, null, null, false, null, List.of(new Row("Message…", message, null, null, false))), null);
		}
		// (Whoever is still shown something in the square can't be asked yet: it waits.)
		Press point = state.showOn() ? null : new Press.Send(new Action.StartPointing(character, List.of()));
		boolean plain = on.caveats().isEmpty() && point != null;
		if (on.chosen()) {
			return new Own(new Step(on, null, null, false, null, List.of(new Row("Done", done, "Message…", message, first),
				new Row("Start pointing", point, "Choose…", new Press.Babysitter(), false))), done);
		}
		return new Own(new Step(on, null, null, false, null, List.of(new Row("Start pointing", point, "Choose…", new Press.Babysitter(), first && plain),
			new Row("Message…", message, "Done", done, false))), plain ? point : new Press.Nothing());
	}

	/**
	 * An answer's buttons: Send, or Show for the Grimoire itself, and Other… for something of the Storyteller's own.
	 *
	 * @param next whether it is the next thing to do. The Grimoire with something named over it (Poisoned, the Magician)
	 *             takes a click even so, on an ordinary pair: once it is shown there is no taking it back
	 */
	private static Row answer(Snapshot.PendingInfo info, boolean next) {
		int seat = info.seat();
		Press send = new Press.Send(new Action.SendInfo(seat));
		List<Snapshot.Shown> parts = info.parts();
		if (parts.stream().anyMatch(part -> part.kind() == PieceKind.GRIMOIRE)) {
			// It opens on their screen. Other… is the copy of it, to change first.
			return new Row("Show", send, "Other…", new Press.Copy(seat), next && info.caveats().isEmpty());
		}
		Press other = parts.isEmpty() ? new Press.Words(seat, info.brief())
			: new Press.Message(List.of(seat), List.of(Snapshot.NightCard.of(InfoCard.YOU_LEARN, parts)));
		return new Row("Send", send, "Other…", other, next);
	}

	/** What the space bar does with the answer that is next: it is sent, unless that takes a click. */
	private static Press space(Row answer) {
		return answer.main() ? answer.onLeft() : new Press.Nothing();
	}

	/** Whether this player was sent the Grimoire tonight. */
	public static boolean shownTonight(Snapshot state, int seat) {
		return exchange(state, seat).stream().anyMatch(message -> message.grimoire() != null);
	}

	private static Press apply(Snapshot.Suggestion suggestion) {
		return new Press.Send(new Action.ApplySuggestion(suggestion.id()));
	}

	/** Tonight's messages between the Storyteller and this player, the latest last. */
	private static List<Snapshot.NightMessage> exchange(Snapshot state, int seat) {
		for (Snapshot.Seat found : state.seats()) {
			if (found.id() == seat) {
				// (What was said by day is still with them, but not of tonight.)
				return found.exchange().stream().filter(message -> message.night() == state.night()).toList();
			}
		}
		return List.of();
	}
}
