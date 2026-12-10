package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clocktower.action.Action;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The Storyteller's grimoire: every seat with its true character, believed
 * character, alignment and reminder tokens; the night sheet; and everything the
 * Storyteller decides (waking, cards, abilities, suggestions, votes, wins).
 *
 * <p>Mouse, on a player's token:
 * <ul>
 *   <li>left click selects them; by day, a left click on another player then records that the first
 *       nominated the second;</li>
 *   <li>left click on the top quarter puts the shroud on (kills; at night, first asks how they died) or
 *       takes it off (revives);</li>
 *   <li>left click on the middle of a dead player's shroud puts the vote token on (their ghost vote is spent), or
 *       takes it off;</li>
 *   <li>right click opens a menu of everything else; middle click follows them (they glow for you).</li>
 * </ul>
 * Drag a reminder token to another seat to move it; right-click it to make it public or private;
 * shift-click to remove it.
 */
class StorytellerScreen extends GrimoireScreen {
	private enum Mode { NORMAL, EXILE }

	private Mode mode = Mode.NORMAL;
	private Integer modeFrom;
	private final List<Integer> targets = new ArrayList<>();
	/** The character chosen for the open prompt, where it asks for one (a Gambler's guess); null if none yet. */
	private String chosenCharacter;
	/** At night: what the first button of the step the night helper is on does (the space bar does it too); null if nothing. */
	private Runnable nightMain;
	/** In {@link #nightMain}'s place when the first button is one the space bar mustn't press: it ends the game. */
	private static final Runnable CLICK_ONLY = () -> { };
	private int targetsForPromptSeat = -1;
	private final List<String> pendingBluffs = new ArrayList<>();

	StorytellerScreen() {
		super("Grimoire");
	}

	@Override
	protected Snapshot.Role role() {
		return Snapshot.Role.STORYTELLER;
	}

	/** The game's phase: setup, for a state that has none. */
	private static Phase phase() {
		return Objects.requireNonNullElse(ClientState.state().phase(), Phase.SETUP);
	}

	// ------------------------------------------------------------ panel

	@Override
	protected void buildPanel(Snapshot s) {
		Phase phase = phase();
		nightMain = null;

		Snapshot.Warning warning = s.warning();
		if (warning != null) {
			heading("Warning");
			warning.lines().forEach(line -> text(line, GOLD));
			int id = warning.id();
			buttons("Do it anyway", () -> ClientState.send(new Action.Confirm(id)), "Cancel", () -> ClientState.send(new Action.DismissWarning()));
		}

		Snapshot.Result win = s.pendingWin();
		if (win != null) {
			heading("Win condition met");
			text(capital(win.team().displayName()) + " wins? " + win.reason(), WHITE);
			buttons("Confirm win", () -> ClientState.send(new Action.ConfirmWin()), "Dismiss", () -> ClientState.send(new Action.DismissWin()));
		}
		Snapshot.Result result = s.result();
		if (result != null && phase == Phase.ENDED) {
			// The grimoire's reveal, as the app has it: a box in the middle of the table with its three buttons. Who won and
			// who was who are the Storyteller's to show, in any order; what has been done is greyed.
			boolean announced = result.announced();
			long hidden = unrevealed(s);
			long dealt = s.seats().stream().filter(seat -> seat.character() != null).count();
			// Until anything has been shown the ending can be taken back (a wrong click); after that the box closes the game.
			boolean untouched = !announced && hidden == dealt;
			revealBox("Reveal Grimoire", "Reveal the game result and each player by clicking on their token. You can mouse over the token"
				+ " to peek at their character.", "You chose: " + capital(result.team().displayName()) + " won");
			centre("Game result", CtButton.Style.PRIMARY, announced ? null : () -> ClientState.send(new Action.ShowResult()),
				announced ? "Everyone has been shown who won" : "Shows everyone who won");
			boolean turning = s.seats().stream().anyMatch(seat -> seat.revealing());
			centre("Remaining players", CtButton.Style.NORMAL, hidden == 0 ? null : () -> ClientState.send(new Action.RevealAll()),
				hidden > 0 ? "Reveals everyone who is still hidden, one after another"
					: turning ? "They are being revealed, one after another" : "Everyone has been revealed");
			if (untouched) {
				centre("Cancel", CtButton.Style.NORMAL, () -> ClientState.send(new Action.CancelReveal()), "Takes the ending back: the game goes on");
			} else {
				centre("Close", CtButton.Style.NORMAL, () -> closeReveal(announced, hidden), "Closes the game");
			}
		}

		handsSection(s);
		if (phase.isNight()) {
			// Tonight: what waits to be applied comes first (a later answer may depend on it), then the night helper.
			suggestionSection(s);
			tonightSection(s);
		} else {
			promptSection(s);
			infoSection(s);
			suggestionSection(s);
		}
		selectedSection();
		quickBar(s, phase);
	}

	/** The next step of the game, always under the circle. */
	private void quickBar(Snapshot s, Phase phase) {
		Snapshot.Vote vote = s.vote();
		if (vote != null) {
			// The vote is run from the middle of the table, as in the app: the clock with its countdown or at once,
			// then the count as it stands, or no vote at all.
			if (vote.clock() == null) {
				centre("Countdown", CtButton.Style.PRIMARY, () -> ClientState.send(new Action.StartClock(false)));
				centre("Start", CtButton.Style.NORMAL, () -> ClientState.send(new Action.StartClock(true)));
				centre("Count now", CtButton.Style.NORMAL, () -> ClientState.send(new Action.CloseVote()));
			}
			centre("Cancel vote", CtButton.Style.DANGER, () -> ClientState.send(new Action.CancelVote()));
			return;
		}
		switch (phase) {
			case SETUP -> {
				// Setup, as in the app: the seats, the edition, the Fabled and Loric, the characters; then send them out.
				// (And the town, which the app has no need of: where the circle is built, the homes and the doors.)
				quick(seatsMode ? "Seats ✔ (1)" : "Seats (1)", CtButton.Style.NORMAL, this::toggleSeatsMode);
				quick("Edition (2)", CtButton.Style.NORMAL, () -> minecraft.setScreenAndShow(new EditionScreen(this)));
				quick("Town (3)", CtButton.Style.NORMAL, () -> minecraft.setScreenAndShow(new TownScreen(this)));
				quick("NPCs (4)", CtButton.Style.NORMAL, this::pickFabled);
				quick("Characters (5)", CtButton.Style.NORMAL, () -> minecraft.setScreenAndShow(new CharactersScreen(this)));
				quick("Send characters", CtButton.Style.PRIMARY, () -> ClientState.send(new Action.Start()));
				if (s.seats().isEmpty()) {
					// An empty circle says how to fill it: whoever played the last game, as they sat; everyone who is
					// online; or seats for people to take themselves.
					int again = Objects.requireNonNullElse(s.lastCircle(), 0);
					if (again > 0) {
						centre("Same players again (" + again + ")", CtButton.Style.PRIMARY, () -> ClientState.send(new Action.SameSeatsAgain()));
					}
					centre("Add everyone online", again > 0 ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.send(new Action.AddAllOnline()));
					// (Whoever adds a seat goes on with the seats: their buttons stay where this one was.)
					centre("Add seat", CtButton.Style.NORMAL, () -> {
						seatsMode = true;
						ClientState.send(new Action.AddSeat());
					});
				} else if (seatsMode) {
					centre("Add seat", CtButton.Style.PRIMARY, () -> ClientState.send(new Action.AddSeat()));
					centre("Shuffle", CtButton.Style.NORMAL, () -> ClientState.send(new Action.ShuffleSeats()));
					centre("Clear empty", CtButton.Style.NORMAL, () -> ClientState.send(new Action.ClearSeats(false)));
					centre("Clear all", CtButton.Style.DANGER, () -> ClientState.send(new Action.ClearSeats(true)));
				}
			}
			case FIRST_NIGHT, NIGHT -> quick("Dawn", CtButton.Style.PRIMARY, () -> ClientState.send(new Action.Next()));
			case DAY -> {
				List<String> deaths = s.nightDeaths();
				List<String> revivals = s.nightRevivals();
				// The day's next step is the one that stands out: the night's deaths while they are still to be shown,
				// then the nominations while the town is still talking, then dusk.
				boolean toShow = !(deaths.isEmpty() && revivals.isEmpty()) && !s.nightDeathsShown();
				boolean talking = s.dayTimer() != null && s.dayTimer().part() == Snapshot.DayTimer.Part.DISCUSSION;
				if (toShow) {
					// Only someone back from the dead last night: the button says so.
					quick(deaths.isEmpty() ? "Show the revival" : "Show night deaths", CtButton.Style.PRIMARY, () -> ClientState.send(new Action.ShowNightDeaths()));
				}
				if (talking) {
					quick("Start nominations", toShow ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.send(new Action.StartNominations()));
				}
				int marked = Objects.requireNonNullElse(s.aboutToDie(), -1);
				quick(marked >= 0 ? "Dusk: execute " + seatName(marked) : "Dusk", toShow || talking ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY,
					() -> ClientState.send(new Action.Next()));
			}
			default -> {
				// (The reveal's buttons are in its box, in the middle of the table.)
			}
		}
	}

	/**
	 * The reveal's Close. In the app it only ends the reveal; here it closes the game, and whoever hasn't been revealed
	 * stays hidden for good. So it asks first while anything is still to be shown.
	 */
	private void closeReveal(boolean announced, long hidden) {
		if (announced && hidden == 0) {
			ClientState.send(new Action.EndGame());
			return;
		}
		String left = hidden == 0 ? "The game result hasn't been shown on the table"
			: (hidden == 1 ? "One player hasn't" : hidden + " players haven't") + " been revealed, and won't be";
		minecraft.setScreenAndShow(new PickerScreen(this, "Close the game?", List.of(
			new PickerScreen.Option("close", "Close the game", left),
			new PickerScreen.Option("back", "Back to the reveal", "Nothing is closed")), way -> {
				if (way.id().equals("close")) {
					ClientState.send(new Action.EndGame());
				}
			}));
	}

	/** After the game: how many players' characters haven't been shown to everyone yet. */
	private static long unrevealed(Snapshot s) {
		return s.seats().stream()
			.filter(seat -> seat.character() != null && !seat.shownToAll() && !seat.revealing()).count();
	}

	private static boolean ended() {
		return phase() == Phase.ENDED;
	}

	@Override
	protected String attention(Snapshot s) {
		StringBuilder b = new StringBuilder();
		Snapshot.Warning warning = s.warning();
		if (warning != null) {
			b.append("w").append(warning.id());
		}
		if (s.pendingWin() != null) {
			b.append("win");
		}
		if (s.result() != null) {
			b.append("over");
		}
		Snapshot.Prompt prompt = s.prompt();
		if (prompt != null) {
			b.append("p").append(prompt.seat()).append(prompt.label());
		}
		for (Snapshot.PendingInfo info : s.pendingInfo()) {
			b.append("i").append(info.seat()).append(info.text());
		}
		for (Snapshot.Suggestion suggestion : s.suggestions()) {
			b.append("s").append(suggestion.id());
		}
		// The step the night helper is on: something to do, even where the mod has nothing to work out for it.
		for (Snapshot.SheetStep step : s.nightSheet()) {
			if (step.current()) {
				b.append("n").append(step.key());
			}
		}
		// (A vote is shown in the middle of the table, so it doesn't open the panel.)
		return b.toString();
	}

	/** By day: an ability a player has announced, open to be worked out. */
	private void promptSection(Snapshot s) {
		Snapshot.Prompt prompt = s.prompt();
		if (prompt == null) {
			targets.clear();
			chosenCharacter = null;
			targetsForPromptSeat = -1;
			return;
		}
		int seat = prompt.seat();
		if (seat != targetsForPromptSeat) {
			targets.clear();
			chosenCharacter = null;
			targetsForPromptSeat = seat;
		}
		heading(prompt.label());
		List<String> warnings = prompt.warnings();
		if (!warnings.isEmpty()) {
			text(String.join(" · ", warnings), GOLD);
		}
		text(prompt.instruction(), GREY);
		int max = prompt.max();
		if (prompt.automatic()) {
			if (max > 0) {
				text((prompt.min() == 0 ? "May pick " : "Picks ") + max
					+ (targets.isEmpty() ? "" : ": " + String.join(", ", targets.stream().map(GrimoireScreen::seatName).toList())), targets.isEmpty() ? GREY : WHITE);
			}
			mainButtons("Work it out", () -> ClientState.send(new Action.WorkOut(seat, List.copyOf(targets), List.of())),
				"Close", () -> ClientState.send(new Action.ClosePrompt()));
		} else {
			button("Close", () -> ClientState.send(new Action.ClosePrompt()));
		}
	}

	/** By day: true answers that wait to be sent. */
	private void infoSection(Snapshot s) {
		for (Snapshot.PendingInfo item : s.pendingInfo()) {
			int seat = item.seat();
			heading(seatName(seat));
			answer(item, seat);
		}
	}

	private static final int ASLEEP = 0xFF707070;

	/**
	 * The night helper. On top, the step of tonight's order it is on: who, the answer or what is still needed, and
	 * the one thing to do next as its first button. Under it the whole night, a line a step, to turn to any of them.
	 * It names players and answers; it doesn't say how a character works. Nothing is told to a player, and nothing
	 * changes in the grimoire, but by a button here.
	 */
	private void tonightSection(Snapshot s) {
		List<Snapshot.SheetStep> steps = s.nightSheet().stream()
			.filter(step -> step.kind() != NightStep.Kind.DUSK && step.kind() != NightStep.Kind.DAWN).toList();
		Snapshot.Prompt prompt = s.prompt();
		int promptSeat = prompt == null ? -1 : prompt.seat();
		if (promptSeat != targetsForPromptSeat) {
			targets.clear();
			chosenCharacter = null;
			targetsForPromptSeat = promptSeat;
		}
		Snapshot.SheetStep current = steps.stream().filter(step -> step.current()).findFirst().orElse(null);
		int currentSeat = current == null ? -1 : current.seat();
		if (current != null) {
			currentStep(s, current, prompt);
		} else {
			heading("Tonight");
			text(steps.isEmpty() ? "Nobody wakes tonight." : "All done.", GREY);
		}
		// An answer worked out for someone the helper isn't on: still the Storyteller's to send, or to leave.
		for (Snapshot.PendingInfo info : s.pendingInfo()) {
			int seat = info.seat();
			if (seat != currentSeat) {
				heading(seatName(seat));
				answer(info, seat);
			}
		}
		gap(6);
		for (Snapshot.SheetStep step : steps) {
			boolean here = step.current();
			boolean done = step.done();
			boolean wakes = step.wakes();
			String why = step.why();
			String key = step.key();
			listRow((done ? "✔ " : here ? "▶ " : "· ") + step.label() + (wakes || why.isEmpty() ? "" : " · " + why),
				here ? GOLD : done ? GREY : wakes ? WHITE : ASLEEP, () -> ClientState.send(new Action.GoToNightStep(key)));
		}
	}

	/** The step the night helper is on. */
	private void currentStep(Snapshot s, Snapshot.SheetStep step, Snapshot.Prompt prompt) {
		NightStep.Kind kind = step.kind();
		String key = step.key();
		int seat = step.seat();
		Runnable skip = () -> ClientState.send(new Action.MarkNightStep(key, true));
		heading("▶ " + step.label());
		if (kind == NightStep.Kind.MINION_INFO || kind == NightStep.Kind.DEMON_INFO) {
			stepButtons("Give", () -> ClientState.send(kind == NightStep.Kind.MINION_INFO ? new Action.MinionInfo() : new Action.DemonInfo()), "Skip", skip);
			return;
		}
		Snapshot.PendingInfo info = s.pendingInfo().stream().filter(i -> i.seat() == seat).findFirst().orElse(null);
		boolean mine = prompt != null && prompt.seat() == seat && prompt.automatic();
		if (info != null) {
			boolean first = nightMain == null;
			if (first) {
				nightMain = () -> ClientState.send(new Action.SendInfo(seat));
			}
			answer(info, seat, first);
		} else if (mine) {
			List<String> warnings = prompt.warnings();
			if (!warnings.isEmpty()) {
				text(String.join(" · ", warnings), GOLD);
			}
			text(prompt.instruction(), GREY);
			int min = prompt.min();
			int max = prompt.max();
			int characters = prompt.characters();
			// (Asked of the player, unless the choice is one the Storyteller enters: what a dead player chose aloud, say.)
			boolean asks = prompt.ask();
			if (max > 0 || characters > 0) {
				// Their choice: what they answer with on their card is taken as it; or click the players in the circle.
				List<String> chosen = new ArrayList<>(targets.stream().map(GrimoireScreen::seatName).toList());
				if (chosenCharacter != null) {
					chosen.add(characterName(chosenCharacter));
				}
				text(choiceLine(min, max, characters, asks) + (chosen.isEmpty() ? "" : ": " + String.join(", ", chosen)), chosen.isEmpty() ? GREY : WHITE);
				Runnable ask = () -> ClientState.send(new Action.ShowCard(seat, min == 0 ? "use_your_ability" : "make_a_choice", List.of()));
				Runnable work = () -> ClientState.send(new Action.WorkOut(seat, List.copyOf(targets), chosenCharacters()));
				Runnable card = () -> openCard(seat);
				if (asks) {
					asked(seat);
				}
				boolean ready = (max == 0 || targets.size() >= Math.max(1, min)) && (characters == 0 || chosenCharacter != null);
				if (ready) {
					stepButtons("Work it out", work, asks ? "Ask" : "Card…", asks ? ask : card);
				} else if (asks && waitingForAnswer(seat)) {
					// Asked already: nothing to do but wait for them, so the space bar doesn't send the card a second time.
					buttons("Ask again", ask, min == 0 ? "Nobody" : "Card…", min == 0 ? work : card);
				} else if (asks) {
					stepButtons("Ask", ask, min == 0 ? "Nobody" : "Card…", min == 0 ? work : card);
				} else if (min == 0) {
					// Theirs to enter, and nothing entered yet: no first button, so the space bar can't answer "nobody" by mistake.
					buttons("Nobody", work, "Card…", card);
				} else {
					button("Card…", card);
				}
				if (characters > 0) {
					button(chosenCharacter == null ? "Character…" : "Another character…", () -> pickCharacter("The character they choose", id -> {
						chosenCharacter = id;
						rebuildWidgets();
					}));
				}
			} else {
				// No choice to make, yet not worked out ahead: something above waits to be applied first, or it is unusual
				// (a dead player), and so the Storyteller's to ask for.
				stepButtons("Work it out", () -> ClientState.send(new Action.WorkOut(seat, List.of(), List.of())), "Card…", () -> openCard(seat));
			}
		} else {
			// A character the Storyteller runs by hand.
			mainButtons("Card…", () -> openCard(seat), "Done", skip);
			button("Go to them", () -> ClientState.send(new Action.TeleportTo(seat)));
			return;
		}
		buttons("Go to them", () -> ClientState.send(new Action.TeleportTo(seat)), "Skip", skip);
	}

	/**
	 * The first button of the step the night helper is on, and the space bar's: unless something above it waits to be
	 * applied (then that is the first button, and this one an ordinary one under it).
	 */
	private void stepButtons(String left, Runnable onLeft, String right, Runnable onRight) {
		if (nightMain == null) {
			nightMain = onLeft;
			mainButtons(left, onLeft, right, onRight);
		} else {
			buttons(left, onLeft, right, onRight);
		}
	}

	/** Whether the last card between the Storyteller and this player tonight is a question they haven't answered. */
	private boolean waitingForAnswer(int seat) {
		List<Snapshot.NightCard> exchange = exchange(seat);
		if (exchange.isEmpty()) {
			return false;
		}
		Snapshot.NightCard last = exchange.getLast();
		return last.from() != Snapshot.NightCard.From.PLAYER
			&& ClientState.state().cards().stream().anyMatch(card -> card.asks() && card.id().equals(last.card()));
	}

	/** Tonight's night cards between the Storyteller and this player, the latest last. */
	private static List<Snapshot.NightCard> exchange(int seat) {
		Snapshot.Seat found = seatById(seat);
		return found == null ? List.of() : found.exchange();
	}

	/** What a prompt asks for, in a few words: "Picks 2", "May pick 1", "Picks 1 and a character", "Pick 1" (the Storyteller's own). */
	private static String choiceLine(int min, int max, int characters, boolean asks) {
		String verb = !asks ? "Pick " : min == 0 ? "May pick " : "Picks ";
		if (max == 0) {
			return verb + "a character";
		}
		return verb + max + (characters > 0 ? " and a character" : "");
	}

	/** The character chosen for the open prompt, as the action sends it: its id, or nothing. */
	private List<String> chosenCharacters() {
		return chosenCharacter == null ? List.of() : List.of(chosenCharacter);
	}

	private static String characterName(String id) {
		for (Snapshot.Character c : ClientState.state().characters()) {
			if (id.equals(c.id())) {
				return c.name();
			}
		}
		return id;
	}

	/** Whether they have been asked tonight, and what they last answered: under their choice, while it is awaited. */
	private void asked(int seat) {
		List<Snapshot.NightCard> exchange = exchange(seat);
		if (exchange.isEmpty()) {
			return;
		}
		Snapshot.NightCard last = exchange.getLast();
		if (last.from() == Snapshot.NightCard.From.PLAYER) {
			text("Answered: " + String.join(", ", last.items().stream().map(i -> i.label()).toList()), WHITE);
		} else if (waitingForAnswer(seat)) {
			text("Asked", GREY);
		}
	}

	/** A true answer that waits to be sent: what may change it in a few words, the answer, and Send (or something else). */
	private void answer(Snapshot.PendingInfo info, int seat) {
		answer(info, seat, true);
	}

	/** {@code first}: its Send is the first button (the one the space bar presses); otherwise an ordinary one. */
	private void answer(Snapshot.PendingInfo info, int seat, boolean first) {
		List<String> caveats = info.caveats();
		if (!caveats.isEmpty()) {
			text(String.join(" · ", caveats), GOLD);
		}
		String brief = info.brief();
		// The answer is the thing to read: large, unless it is a sentence (more than two lines of it, written large).
		if (font.width(brief) <= panelWidth()) {
			bigText(brief, PRIVATE);
		} else {
			text(brief, PRIVATE);
		}
		List<Snapshot.Shown> parts = info.parts();
		if (parts.stream().anyMatch(part -> "grimoire".equals(part.kind()))) {
			// The Grimoire itself (the Spy): it opens on their screen. Anything else is a night card of the Storyteller's own.
			mainButtons("Show", () -> ClientState.send(new Action.SendInfo(seat)), "Other…", () -> openCard(seat));
			return;
		}
		Runnable other = () -> minecraft.setScreenAndShow(parts.isEmpty()
			? new TextScreen(this, "Tell " + seatName(seat), "What they learn", brief, t -> ClientState.send(new Action.Tell(seat, t)))
			: NightCardScreen.forStoryteller(this, seat, "you_learn", parts));
		if (first) {
			mainButtons("Send", () -> ClientState.send(new Action.SendInfo(seat)), "Other…", other);
		} else {
			buttons("Send", () -> ClientState.send(new Action.SendInfo(seat)), "Other…", other);
		}
	}

	private void suggestionSection(Snapshot s) {
		List<Snapshot.Suggestion> suggestions = s.suggestions();
		if (suggestions.isEmpty()) {
			return;
		}
		heading("To apply");
		boolean night = phase().isNight();
		for (Snapshot.Suggestion suggestion : suggestions) {
			int id = suggestion.id();
			text(capital(suggestion.text()), WHITE);
			Runnable apply = () -> ClientState.send(new Action.ApplySuggestion(id));
			if (night && nightMain == null) {
				// In the night this comes before the step below it (a later answer may depend on it): it is the first
				// button, and the space bar's. Unless it ends the game: that is too much for a key pressed once too
				// often, so the space bar waits there until it has been clicked, or dismissed.
				nightMain = suggestion.ends() ? CLICK_ONLY : apply;
				mainButtons("Apply", apply, "Dismiss", () -> ClientState.send(new Action.DismissSuggestion(id)));
			} else {
				buttons("Apply", apply, "Dismiss", () -> ClientState.send(new Action.DismissSuggestion(id)));
			}
		}
	}

	private void selectedSection() {
		if (mode == Mode.EXILE) {
			heading("Exile call");
			text("Click the player " + seatName(modeFrom) + " wants exiled.", WHITE);
			button("Cancel", () -> {
				mode = Mode.NORMAL;
				rebuildWidgets();
			});
			return;
		}
		if (selectedSeat == null || seatById(selectedSeat) == null) {
			return;
		}
		int id = selectedSeat;
		Snapshot.Seat seat = seatById(id);
		Snapshot.Character character = seat.character();
		Snapshot.Character believes = seat.believes();
		Team team = seat.team();
		heading(seat.name());
		icon(character, team);
		text((character == null ? "No character" : character.name())
			+ (believes == null ? "" : " (believes " + believes.name() + ")")
			+ (team == null ? "" : ", " + team.displayName()), WHITE);
		if (character != null) {
			text(character.ability(), GREY);
		}
		// A change the Storyteller made that the player hasn't been told of.
		Team thinks = seat.thinksTeam();
		boolean misled = thinks != null && team != null && thinks != team;
		if (believes != null || misled) {
			text("Not told yet" + (misled ? ": they think they are " + thinks.displayName() : "") + ".", GOLD);
			button("Tell them who they are", () -> ClientState.send(new Action.TellWhoTheyAre(id)));
		}
		// Their seat's home (where whoever sits there is sent) and its door (walking through it at night is its private
		// voice group). They are the seat's, by its number: the Town screen sets them.
		int number = ClientState.state().seats().indexOf(seat) + 1;
		text("Seat " + number + "'s home: " + (seat.home() ? "set" : "not set") + ". Door: "
			+ (seat.door() ? "set" : "not set") + ".", GREY);
		String inside = seat.inside();
		if (inside != null) {
			text("Inside " + placeName(inside) + ".", 0xFFC8C8FF);
		}
		if (seat.hand()) {
			text("✋ Their hand is up.", GOLD);
			button("Lower their hand", () -> ClientState.send(new Action.LowerHand(id)));
		}
		for (Snapshot.Token token : seat.tokens()) {
			int tokenId = token.id();
			boolean isPublic = token.isPublic();
			text("Token: " + token.label() + (isPublic ? " (public)" : ""), 0xFFC8C8FF);
			buttons(isPublic ? "Make private" : "Make public", () -> ClientState.send(new Action.SetTokenPublic(tokenId, !isPublic)),
				"Remove", () -> ClientState.send(new Action.RemoveToken(tokenId)));
		}
	}

	/** Who has a hand up to speak (outside a vote): the Storyteller sees it at the top of the drawer. */
	private void handsSection(Snapshot s) {
		List<String> up = s.seats().stream().filter(seat -> seat.hand())
			.map(seat -> seat.name()).toList();
		if (!up.isEmpty()) {
			text("✋ Hand up: " + String.join(", ", up), GOLD);
		}
	}

	/** By day with no vote open, a second click on another player records a nomination. */
	private static boolean canNominate(Phase phase) {
		return phase == Phase.DAY && ClientState.state().vote() == null;
	}

	// ------------------------------------------------------------ the seat menu

	@Override
	protected void seatMenu(Snapshot.Seat seat, CtMenu m) {
		int id = seat.id();
		Phase phase = phase();
		boolean setup = phase == Phase.SETUP;
		boolean night = phase.isNight();
		boolean day = phase == Phase.DAY;
		boolean alive = seat.alive();

		if (seat.empty()) {
			// Nobody sits here: only what can be done with a seat. (There is nobody to follow, tell or go to.)
			m.heading("Empty seat");
			m.add("Seat a player here…", () -> pickNewcomer("Who takes " + seatName(id) + "?",
				n -> ClientState.send(new Action.Substitute(id, n))));
			if (setup) {
				m.add("Change character…", () -> pickCharacter("Character for " + seatName(id), c -> ClientState.send(new Action.Assign(id, c))));
			}
			m.add("Town: seats, homes, doors… (3)", () -> minecraft.setScreenAndShow(new TownScreen(this)));
			if (setup) {
				m.danger("Remove from game", () -> {
					ClientState.send(new Action.RemovePlayer(id));
					selectedSeat = null;
				});
			}
			return;
		}

		m.heading("Character");
		characterItems(seat, m);
		if (!setup) {
			m.heading(night ? "Tonight" : day ? "Today" : "Game");
			if (night) {
				if (seat.awake()) {
					m.add("Put to sleep", () -> ClientState.send(new Action.Sleep(id)));
				} else {
					m.add("Wake", () -> ClientState.send(new Action.Wake(id)));
				}
				m.add("Their ability tonight", () -> ClientState.send(new Action.OpenPrompt(id)));
			}
			m.add("Night card…", () -> openCard(id));
			if (day) {
				m.add("Day ability…", () -> ClientState.send(new Action.OpenPrompt(id)));
				m.add("Nominates themselves", () -> ClientState.send(new Action.Nominate(id, id)));
				m.add("Calls for an exile…", () -> startMode(Mode.EXILE, id));
			}
			if (day) {
				// The count of a vote marks by the rules; this is for when you decide otherwise.
				if (Objects.equals(ClientState.state().aboutToDie(), id)) {
					m.add("Clear the mark", () -> ClientState.send(new Action.Mark(null)));
				} else {
					m.add("Mark for execution", () -> ClientState.send(new Action.Mark(id)));
				}
			}
			m.danger("Execute (dies)", () -> ClientState.send(new Action.Execute(id, false, null)));
			m.add("Execute (survives)", () -> ClientState.send(new Action.Execute(id, true, null)));
			if (alive) {
				m.danger("Kill", () -> killFromMenu(id, night));
			} else {
				m.add("Revive", () -> ClientState.send(new Action.Revive(id, false)));
				voteTokenItem(seat, m);
			}
		}
		m.heading("Player");
		m.add(Objects.equals(ClientState.state().following(), id) ? "Stop following" : "Follow",
			() -> ClientState.send(new Action.Follow(id)));
		m.add("Tell…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Tell " + seatName(id), "Private message", "",
			t -> ClientState.send(new Action.Tell(id, t)))));
		grimoireItem(seat, m);
		m.add("Teleport to them", () -> ClientState.send(new Action.TeleportTo(id)));
		// The seat's place, home spot and door belong to the seat (by its number), not to who sits in it: the Town screen.
		m.add("Town: seats, homes, doors… (3)", () -> minecraft.setScreenAndShow(new TownScreen(this)));
		if (ClientState.state().voice()) {
			m.add("Join their voice group", () -> ClientState.send(new Action.JoinVoiceGroup(id)));
			m.add("Let someone into their group…", () -> pickVisitor(id));
		}
		m.add("Substitute…", () -> pickNewcomer("Who takes " + seatName(id) + "'s seat?",
			n -> ClientState.send(new Action.Substitute(id, n))));
		if (seat.traveller() != null && !setup) {
			m.add("Traveller leaves", () -> ClientState.send(new Action.TravellerLeaves(id)));
		}
		if (setup) {
			m.danger("Remove from game", () -> {
				ClientState.send(new Action.RemovePlayer(id));
				selectedSeat = null;
			});
		}
	}

	/** Chooses a player to put into {@code host}'s voice group (a visit at night, say). */
	private void pickVisitor(int host) {
		List<PickerScreen.Option> options = ClientState.state().seats().stream()
			.filter(seat -> seat.id() != host)
			.map(seat -> new PickerScreen.Option(String.valueOf(seat.id()), seat.name(),
				"Puts them in " + seatName(host) + "'s voice group", seat.character()))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "Who joins " + seatName(host) + "'s voice group?", options,
			o -> ClientState.send(new Action.BringIntoVoiceGroup(Integer.parseInt(o.id()), host))));
	}

	private void killFromMenu(int id, boolean night) {
		if (night) {
			pickDeath(id);
		} else {
			ClientState.send(new Action.Kill(id, false));
		}
	}

	/** Words in a reminder token that say how someone died: "Dead", "Killed", "Died today"... */
	private static final Pattern DEATH = Pattern.compile("(?i)\\b(dead|died|dies|kill|killed|death)\\b");

	/**
	 * At night, putting the shroud on asks how the player died: the "dead" and "killed" reminder tokens of the
	 * characters in play (an Imp's "Dead", a Gossip's "Dead"...). The token is placed and the player killed.
	 * The Storyteller can also kill without a token.
	 */
	private void pickDeath(int seat) {
		List<PickerScreen.Option> options = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (Snapshot.Character c : charactersInPlay()) {
			String source = c.id();
			for (String label : c.reminders()) {
				if (DEATH.matcher(label).find() && seen.add(source + "|" + label)) {
					options.add(new PickerScreen.Option(source + "|" + label, label,
						"From the " + c.name(), null, source));
				}
			}
		}
		options.add(new PickerScreen.Option("|", "No token, just kill", "Kills the player without a reminder token"));
		minecraft.setScreenAndShow(new PickerScreen(this, "How did " + seatName(seat) + " die?", options, o -> {
			int bar = o.id().indexOf('|');
			String source = o.id().substring(0, bar);
			String label = o.id().substring(bar + 1);
			if (!label.isEmpty()) {
				addToken(seat, source, label);
			}
			ClientState.send(new Action.Kill(seat, false));
		}));
	}

	/** Every seat's true and believed character, and the Fabled and Loric in play. */
	private static List<Snapshot.Character> charactersInPlay() {
		Snapshot s = ClientState.state();
		List<Snapshot.Character> inPlay = new ArrayList<>();
		for (Snapshot.Seat other : s.seats()) {
			if (other.character() != null) {
				inPlay.add(other.character());
			}
			if (other.believes() != null) {
				inPlay.add(other.believes());
			}
		}
		inPlay.addAll(s.fabled());
		return inPlay;
	}

	/**
	 * The cog's menu: everything about the game as a whole. (What needs doing right now, and the selected player, are in
	 * the INFO panel.)
	 */
	@Override
	protected void cogMenu(CtMenu m) {
		Snapshot s = ClientState.state();
		Phase phase = phase();
		boolean setup = phase == Phase.SETUP;
		boolean playing = !setup && phase != Phase.ENDED;
		// Three pages, as the app's menu: a new game, during the game, and the app (here, the server's settings).
		m.page("New game", "+");
		if (setup) {
			m.add("Gather your players", "1", this::toggleSeatsMode);
			m.add("Select edition", "2", () -> minecraft.setScreenAndShow(new EditionScreen(this)));
		}
		// The circle, each seat's place, home spot and door, and the public places: all in one screen, kept with the world.
		m.add("The town: seats, homes, doors…", "3", () -> minecraft.setScreenAndShow(new TownScreen(this)));
		if (phase != Phase.ENDED) {
			m.add("Add Fabled or Loric", "4", this::pickFabled);
		}
		if (setup) {
			m.add("Select characters", "5", () -> minecraft.setScreenAndShow(new CharactersScreen(this)));
			m.add("Choose script…", () -> {
				List<PickerScreen.Option> options = s.scripts().stream()
					.map(o -> new PickerScreen.Option(o.key(), o.name(), null)).toList();
				minecraft.setScreenAndShow(new PickerScreen(this, "Script", options, o -> ClientState.send(new Action.UseScript(o.id()))));
			});
			m.add("Add everyone online", () -> ClientState.send(new Action.AddAllOnline()));
			m.add("Add player…", () -> pickNewcomer("Add a player", n -> ClientState.send(new Action.AddOnline(n))));
			m.add("Deal characters", () -> ClientState.send(new Action.Deal()));
			m.add("Demon bluffs…", this::pickBluffs);
		}
		if (setup || playing) {
			m.add("Add Traveller…", this::addTraveller);
		}
		if (playing) {
			// As in the app: ending a game is revealing its grimoire, and that asks who won.
			m.add("Reveal Grimoire", this::endGame);
		}
		m.danger("Close the game", phase == Phase.ENDED || setup ? () -> ClientState.send(new Action.EndGame()) : this::closeGame);

		m.page("During game", "☾");
		if (phase == Phase.DAY || phase.isNight()) {
			m.add(phase == Phase.DAY ? "Go to the night" : "Go to the day", "N", () -> ClientState.send(new Action.Next()));
		}
		m.add("Character sheet", "C", () -> openSheet("characters"));
		m.add("Night order sheet", "O", () -> openSheet(phase == Phase.FIRST_NIGHT || setup ? "first" : "other"));
		if (phase == Phase.FIRST_NIGHT) {
			m.add("Give Minion info", () -> ClientState.send(new Action.MinionInfo()));
			m.add("Give Demon info", () -> ClientState.send(new Action.DemonInfo()));
			m.add("Demon bluffs…", this::pickBluffs);
		}
		if (phase.isNight()) {
			m.add("Night order to chat", () -> ClientState.send(new Action.NightOrderToChat()));
		}
		if (phase == Phase.DAY) {
			m.add("Set timer…", "Z", this::setTime);
			m.add("Timer name…", () -> minecraft.setScreenAndShow(new TextScreen(this,
				"The timer's name (blank for the usual one)", "Shown over the timer at the top of the screen", "",
				name -> ClientState.send(new Action.NameTimer(name)))));
			if (!s.nightDeaths().isEmpty()) {
				m.add("Show night deaths again", () -> ClientState.send(new Action.ShowNightDeaths()));
			} else if (!s.nightRevivals().isEmpty()) {
				m.add("Show the revival again", () -> ClientState.send(new Action.ShowNightDeaths()));
			}
		}
		if (!setup) {
			m.add("Announce…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Announce to everyone", "Announcement", "",
				t -> ClientState.send(new Action.Announce(t)))));
		}
		m.add("Recall to the town square", "R", () -> ClientState.send(new Action.SeatEveryone()));
		m.add("Everyone home", () -> ClientState.send(new Action.EveryoneHome()));
		m.add("Seats on circle", () -> ClientState.send(new Action.SeatsOnCircle()));

		m.page("Server", "⚙");
		m.add("Settings…", "Q", () -> SettingsScreen.open(this));
		m.add("Reload config files", () -> ClientState.send(new Action.Reload()));
		if (s.voice()) {
			m.add("Leave my voice group", () -> ClientState.send(new Action.LeaveVoiceGroup()));
		}
	}

	@Override
	protected int cogDefaultPage() {
		return inSetup() ? 0 : 1;
	}

	/** Opens a sheet of the right edge: "characters", "first" or "other" (the night orders). */
	private void openSheet(String id) {
		if (id.equals("characters")) {
			EdgeTabs.openRight(id);
		} else {
			EdgeTabs.openNight(id, false);
		}
		rebuildWidgets();
	}

	/**
	 * "Reveal Grimoire", as the app has it: it warns that this ends the game, and asks who won. Then the result and the
	 * characters are shown a click at a time (and until any is, the reveal's Cancel takes the ending back).
	 */
	private void endGame() {
		List<PickerScreen.Option> ways = List.of(
			new PickerScreen.Option("good", "Good won", "Ends the game and reveals the Grimoire"),
			new PickerScreen.Option("evil", "Evil won", "Ends the game and reveals the Grimoire"),
			new PickerScreen.Option("cancel", "Cancel", "The game goes on"));
		minecraft.setScreenAndShow(new PickerScreen(this, "Reveal Grimoire: this will end the game. Who won?", ways, way -> {
			if (!way.id().equals("cancel")) {
				ClientState.send(new Action.DeclareWinner(way.id(), null));
			}
		}));
	}

	/** Closing a game that is being played, with no winner and no reveal: it asks first. */
	private void closeGame() {
		minecraft.setScreenAndShow(new PickerScreen(this, "Close the game?", List.of(
			new PickerScreen.Option("close", "Close the game", "No winner, and nobody is revealed"),
			new PickerScreen.Option("back", "Cancel", "The game goes on")), way -> {
				if (way.id().equals("close")) {
					ClientState.send(new Action.EndGame());
				}
			}));
	}

	@Override
	protected String selfTitle() {
		return "Storyteller";
	}

	/** Seats mode (key 1, before the game): seats are added, dragged to another place, shuffled and removed. */
	private static boolean seatsMode;

	/** For the screenshots: seats mode on or off. */
	static void setSeatsMode(boolean on) {
		seatsMode = on;
	}

	/** For the screenshots: a player clicked, with the menu that brings. */
	void pickUp(int seatId) {
		Snapshot.Seat seat = seatById(seatId);
		if (seat != null) {
			selectedSeat = seatId;
			openShortMenu(seat, phase());
		}
	}

	private void toggleSeatsMode() {
		seatsMode = !seatsMode;
		rebuildWidgets();
	}

	private static boolean inSetup() {
		return phase() == Phase.SETUP;
	}

	@Override
	protected boolean canMoveSeats() {
		return seatsMode && inSetup();
	}

	@Override
	protected void seatMoved(int seatId, int toIndex) {
		ClientState.send(new Action.MoveSeat(seatId, toIndex));
	}

	@Override
	protected void seatRemoved(int seatId) {
		ClientState.send(new Action.RemovePlayer(seatId));
		if (selectedSeat != null && selectedSeat == seatId) {
			selectedSeat = null;
		}
	}

	@Override
	protected String emptySeatText() {
		return "Empty";
	}

	/**
	 * The keys of the app: 1 the seats, 2 the edition, 4 the Fabled and Loric, 5 the characters (those before the
	 * game); N for night and day once it has begun; C the character sheet, O the night order, Q the settings,
	 * R everyone back to the town square, Z the day's timer. (3 is the town here, where the app has its rules.)
	 */
	@Override
	protected boolean hotkey(int key) {
		Phase phase = phase();
		boolean setup = phase == Phase.SETUP;
		if (key == InputConstants.KEY_SPACE && nightMain != null && phase.isNight()) {
			// The space bar is the first button of the step the night helper is on: Send, Ask, Work it out, Give.
			// (Nothing, while what waits first would end the game.)
			nightMain.run();
			return true;
		}
		if (key == InputConstants.KEY_C) {
			if (EdgeTabs.rightOpen().equals("characters")) {
				EdgeTabs.closeRight();
				rebuildWidgets();
			} else {
				openSheet("characters");
			}
			return true;
		}
		if (key == InputConstants.KEY_O) {
			// The first night's order before and during it; every other time, the other nights' (as the cog menu has it).
			String night = phase == Phase.FIRST_NIGHT || setup ? "first" : "other";
			if (EdgeTabs.rightOpen().equals(night)) {
				EdgeTabs.closeRight();
				rebuildWidgets();
			} else {
				openSheet(night);
			}
			return true;
		}
		if (key == InputConstants.KEY_Q) {
			SettingsScreen.open(this);
			return true;
		}
		if (key == InputConstants.KEY_R) {
			ClientState.send(new Action.SeatEveryone());
			return true;
		}
		if (key == InputConstants.KEY_Z && phase == Phase.DAY) {
			setTime();
			return true;
		}
		if (key == InputConstants.KEY_4 && phase != Phase.ENDED) {
			pickFabled();
			return true;
		}
		if (key == InputConstants.KEY_3) {
			// The town: the circle, each seat's place, home spot and door, and the public places.
			minecraft.setScreenAndShow(new TownScreen(this));
			return true;
		}
		if (setup && key == InputConstants.KEY_1) {
			toggleSeatsMode();
			return true;
		}
		if (setup && key == InputConstants.KEY_2) {
			minecraft.setScreenAndShow(new EditionScreen(this));
			return true;
		}
		if (setup && key == InputConstants.KEY_5) {
			minecraft.setScreenAndShow(new CharactersScreen(this));
			return true;
		}
		if (key == InputConstants.KEY_N && (phase == Phase.DAY || phase.isNight())
			&& ClientState.state().vote() == null) {
			ClientState.send(new Action.Next());
			return true;
		}
		return false;
	}

	// ----------------------------------------------------------- what the edge tabs ask

	@Override
	boolean canAddNpc() {
		return phase() != Phase.ENDED;
	}

	@Override
	void addNpc() {
		pickFabled();
	}

	@Override
	void npcClicked(Snapshot.Character npc) {
		String name = npc.name();
		CtMenu m = new CtMenu(name);
		m.danger("Remove from the game", () -> ClientState.send(new Action.RemoveFabled(npc.id())));
		openMenuInTheMiddle(m);
	}

	@Override
	boolean marksInPlay() {
		return true;
	}

	@Override
	String bluffsTitle() {
		return "Demon bluffs";
	}

	@Override
	String bluffsNote() {
		return "Yours alone: the three good characters, not in play, that you show the Demon.";
	}

	@Override
	Snapshot.Character bluffAt(int slot) {
		List<Snapshot.Character> bluffs = ClientState.state().bluffs();
		return slot < bluffs.size() ? bluffs.get(slot) : null;
	}

	/** A bluff place was clicked: choose a good character for it, or (right click) take it out. */
	@Override
	void bluffClicked(int slot, boolean clear) {
		List<String> now = new ArrayList<>(ClientState.state().bluffs().stream().map(c -> c.id()).toList());
		if (clear) {
			if (slot < now.size()) {
				now.remove(slot);
				ClientState.send(new Action.Bluffs(now));
			}
			return;
		}
		List<String> others = new ArrayList<>(now);
		if (slot < others.size()) {
			others.remove(slot);
		}
		minecraft.setScreenAndShow(new PickerScreen(this, "Demon bluff " + (Math.min(slot, now.size()) + 1) + " of 3", bluffOptions(others), o -> {
			if (slot < now.size()) {
				now.set(slot, o.id());
			} else {
				now.add(o.id());
			}
			ClientState.send(new Action.Bluffs(now));
		}));
	}

	/** A line of tonight's order was clicked: what can be done for its players, or for Minion and Demon info. */
	@Override
	void nightRowMenu(List<Snapshot.SheetStep> steps, CtMenu m) {
		for (Snapshot.SheetStep step : steps) {
			NightStep.Kind kind = step.kind();
			int seat = step.seat();
			boolean done = step.done();
			String key = step.key();
			if (kind == NightStep.Kind.CHARACTER && seat >= 0) {
				m.heading(seatName(seat));
				m.add("Night card…", () -> openCard(seat));
				m.add("Their ability tonight", () -> ClientState.send(new Action.OpenPrompt(seat)));
				m.add("Teleport to them", () -> ClientState.send(new Action.TeleportTo(seat)));
			} else if (kind == NightStep.Kind.MINION_INFO) {
				m.add("Give Minion info", () -> ClientState.send(new Action.MinionInfo()));
			} else if (kind == NightStep.Kind.DEMON_INFO) {
				m.add("Give Demon info", () -> ClientState.send(new Action.DemonInfo()));
			}
			m.add(done ? "Not done yet" : "Done", () -> ClientState.send(new Action.MarkNightStep(key, !done)));
		}
	}

	// ----------------------------------------------------------- pickers

	private static final Set<CharacterType> ADDED_TO_GAME = EnumSet.of(CharacterType.FABLED, CharacterType.LORIC);

	/**
	 * Characters a player can have: everything except Fabled and Loric. The Travellers are in a tab of their own,
	 * apart from the characters that are dealt.
	 */
	void pickCharacter(String title, Consumer<String> onPick) {
		pickCharacter(title, false, onPick);
	}

	/** {@code fabled}: the characters that are added to the game instead, the Fabled in one tab and the Loric in another. */
	private void pickCharacter(String title, boolean fabled, Consumer<String> onPick) {
		List<PickerScreen.Option> options = ClientState.state().characters().stream()
			.filter(c -> ADDED_TO_GAME.contains(c.type()) == fabled)
			.map(c -> PickerScreen.Option.character(c, typeName(c.type()) + ": " + c.ability()))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, title, options, o -> onPick.accept(o.id())));
	}

	private static String names(List<Snapshot.Character> characters) {
		return String.join(", ", characters.stream().map(c -> c.name()).toList());
	}

	void pickFabled() {
		pickCharacter("Add a Fabled or Loric", true, c -> ClientState.send(new Action.AddFabled(c)));
	}

	/** Asks for an online player, a Traveller character and an alignment, then adds them to the circle. */
	private void addTraveller() {
		List<PickerScreen.Option> travellers = ClientState.state().characters().stream()
			.filter(c -> c.type() == CharacterType.TRAVELLER)
			.map(c -> new PickerScreen.Option(c.id(), c.name(), c.ability(), c))
			.toList();
		if (travellers.isEmpty()) {
			ClientState.log("error", "This script has no Traveller characters.");
			return;
		}
		List<PickerScreen.Option> teams = List.of(new PickerScreen.Option("good", "Good", null), new PickerScreen.Option("evil", "Evil", null));
		pickNewcomer("Add a Traveller",
			name -> minecraft.setScreenAndShow(new PickerScreen(this, name + " travels as", travellers,
				character -> minecraft.setScreenAndShow(new PickerScreen(this, name + " the " + character.label() + " is", teams,
					team -> ClientState.send(new Action.AddTraveller(name, character.id(), team.id())))))));
	}

	/**
	 * Asks for a player who isn't in the game yet. Whoever is online without a seat is offered to choose from, with
	 * "Someone else…" to type a name; with nobody to offer, the name is typed.
	 */
	private void pickNewcomer(String title, Consumer<String> then) {
		Set<String> taken = new HashSet<>();
		if (minecraft.player != null) {
			taken.add(minecraft.player.getGameProfile().name().toLowerCase(Locale.ROOT));
		}
		for (Snapshot.Seat seat : ClientState.state().seats()) {
			if (!seat.empty()) {
				taken.add(seat.name().toLowerCase(Locale.ROOT));
			}
		}
		List<PickerScreen.Option> options = new ArrayList<>();
		if (minecraft.getConnection() != null) {
			minecraft.getConnection().getOnlinePlayers().stream().map(info -> info.getProfile().name())
				.filter(name -> !taken.contains(name.toLowerCase(Locale.ROOT))).sorted(String.CASE_INSENSITIVE_ORDER)
				.forEach(name -> options.add(new PickerScreen.Option(name, name, null)));
		}
		Runnable typed = () -> minecraft.setScreenAndShow(new TextScreen(this, title, "Their Minecraft name (they must be online)", "", then::accept));
		if (options.isEmpty()) {
			typed.run();
			return;
		}
		options.add(new PickerScreen.Option("", "Someone else…", "Type their Minecraft name"));
		minecraft.setScreenAndShow(new PickerScreen(this, title, options, picked -> {
			if (picked.id().isEmpty()) {
				typed.run();
			} else {
				then.accept(picked.id());
			}
		}));
	}

	private void pickBluffs() {
		pendingBluffs.clear();
		pickNextBluff();
	}

	/**
	 * The good characters a bluff is chosen from, without those chosen already. The ones nobody has come first; the
	 * ones in play are kept apart, in a tab of their own: still there to choose, but never by mistake.
	 */
	private static List<PickerScreen.Option> bluffOptions(Collection<String> chosen) {
		Snapshot s = ClientState.state();
		Set<String> inPlay = new HashSet<>();
		for (Snapshot.Seat seat : s.seats()) {
			Snapshot.Character character = seat.character();
			if (character != null) {
				inPlay.add(character.id());
			}
		}
		List<PickerScreen.Option> free = new ArrayList<>();
		List<PickerScreen.Option> played = new ArrayList<>();
		for (Snapshot.Character c : s.characters()) {
			String id = c.id();
			if (c.type() != CharacterType.TOWNSFOLK && c.type() != CharacterType.OUTSIDER || chosen.contains(id)) {
				continue;
			}
			boolean taken = inPlay.contains(id);
			(taken ? played : free).add(new PickerScreen.Option(id, c.name(), c.ability(), c, null,
				taken ? "In play" : "Not in play"));
		}
		free.addAll(played);
		return free;
	}

	private void pickNextBluff() {
		minecraft.setScreenAndShow(new PickerScreen(this, "Demon bluff " + (pendingBluffs.size() + 1) + " of 3", bluffOptions(pendingBluffs), o -> {
			pendingBluffs.add(o.id());
			if (pendingBluffs.size() < 3) {
				pickNextBluff();
			} else {
				ClientState.send(new Action.Bluffs(List.copyOf(pendingBluffs)));
			}
		}));
	}

	/** Opens the night card for a player: what to show them, and what the night sheet says to do with them. */
	void openCard(int seat) {
		minecraft.setScreenAndShow(NightCardScreen.forStoryteller(this, seat));
	}

	/**
	 * Chooses a reminder token: those of the characters in play (every seat's true and believed
	 * character, and the Fabled and Loric in play), then "Other…" for every other character on the
	 * script (the bluffs among them), then "Custom…".
	 */
	void pickToken(int seat) {
		Snapshot s = ClientState.state();
		List<Snapshot.Character> everyone = new ArrayList<>(s.bluffs());
		everyone.addAll(s.characters());
		TokenPicker.open(this, "Token for " + seatName(seat), charactersInPlay(), everyone, (source, label) -> addToken(seat, source, label));
	}

	private static void addToken(int seat, String source, String label) {
		String effect = switch (label.toLowerCase(Locale.ROOT)) {
			case "poisoned" -> "poisoned";
			// (The Courtier's count down: "Drunk 3", "Drunk 2", "Drunk 1".)
			case "drunk", "drunk 3", "drunk 2", "drunk 1" -> "drunk";
			case "protected", "safe" -> "protected";
			// The Minstrel's: everyone else is drunk while it lies there.
			case "everyone is drunk" -> "others_drunk";
			default -> "none";
		};
		ClientState.send(new Action.AddToken(seat, label, effect, source));
	}

	/** Asks how long is left of this part of the day: "5" (minutes), "2:30", or "0" for no limit. */
	private void setTime() {
		// Discussion has no timer until one is set here: the settings' discussion time is offered to begin with.
		Snapshot state = ClientState.state();
		Snapshot.DayTimer day = state.dayTimer();
		boolean untimed = day != null && day.part() == Snapshot.DayTimer.Part.DISCUSSION && day.seconds() < 0;
		int usual = ClientState.integer(ClientState.obj(state.settings(), "day"), "discussionMinutes", -1);
		String offered = untimed && usual > 0 ? String.valueOf(usual) : "";
		minecraft.setScreenAndShow(new TextScreen(this, "Time left", "Minutes, e.g. 5 or 2:30 (0 = no limit)", offered, text -> {
			Integer seconds = parseTime(text);
			if (seconds == null) {
				ClientState.log("error", "\"" + text + "\" isn't a time. Use minutes like 5 or 2:30.");
			} else {
				ClientState.send(new Action.SetDayTimer(seconds));
			}
		}).replacing());
	}

	static Integer parseTime(String text) {
		try {
			String t = text.trim();
			if (t.contains(":")) {
				String[] parts = t.split(":", 2);
				int seconds = Integer.parseInt(parts[0].trim()) * 60 + Integer.parseInt(parts[1].trim());
				return seconds >= 0 ? seconds : null;
			}
			double minutes = Double.parseDouble(t.replace(',', '.'));
			return minutes >= 0 && minutes <= 60 ? (int) Math.round(minutes * 60) : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private void startMode(Mode newMode, int from) {
		mode = newMode;
		modeFrom = from;
		rebuildWidgets();
	}

	// ------------------------------------------------------------ circle

	@Override
	protected int seatColor(Snapshot.Seat seat) {
		Team team = seat.team();
		return team == Team.GOOD ? GOOD : team == Team.EVIL ? EVIL : NEUTRAL;
	}

	@Override
	protected int seatOutline(Snapshot.Seat seat) {
		int id = seat.id();
		if (targets.contains(id)) {
			return 0xFF40FF40;
		}
		// A hand up to speak: a gold ring, until the Storyteller lowers it or a vote opens.
		if (seat.hand()) {
			return 0xFFFFB020;
		}
		if (ended()) {
			return 0;
		}
		return seat.awake() ? 0xFFFFFF40 : 0;
	}

	/** During the reveal a token lies face down until it has been shown to everyone, as in the app. */
	@Override
	protected boolean faceDown(Snapshot.Seat seat) {
		return ended() && seat.character() != null && !seat.shownToAll();
	}

	/** The Storyteller's mouse over a face-down token shows what it is. */
	@Override
	protected boolean peeks() {
		return true;
	}

	@Override
	protected Team shownResult() {
		Snapshot.Result result = ClientState.state().result();
		return result != null && result.announced() ? result.team() : null;
	}

	@Override
	protected boolean hasSettingsGear() {
		return true;
	}

	@Override
	protected boolean canShroud() {
		Phase phase = phase();
		return phase != Phase.SETUP && phase != Phase.ENDED;
	}

	/** A click on a dead player's vote token's place: it goes on (their ghost vote is spent), or comes off (given back). */
	@Override
	protected boolean voteTokenClicked(Snapshot.Seat seat) {
		if (!voteTokenClickable(seat)) {
			return false;
		}
		toggleVoteToken(seat);
		return true;
	}

	/**
	 * Whether a click on the vote token's place is for it: not where the click on that player is for something else
	 * (nominating or exiling them), as with the shroud under it.
	 */
	private boolean voteTokenClickable(Snapshot.Seat seat) {
		return canShroud() && mode == Mode.NORMAL && !pointedAt(seat);
	}

	private static void toggleVoteToken(Snapshot.Seat seat) {
		ClientState.send(seat.ghost() ? new Action.TakeGhostVote(seat.id()) : new Action.GiveGhostVote(seat.id()));
	}

	/** A dead player's ghost vote, in both of their menus: marked used (a vote token goes on their shroud), or given back. */
	private static void voteTokenItem(Snapshot.Seat seat, CtMenu m) {
		m.add(seat.ghost() ? "Mark ghost vote used" : "Give back ghost vote", () -> toggleVoteToken(seat));
	}

	/** A player's character and alignment, in both of their menus. */
	private void characterItems(Snapshot.Seat seat, CtMenu m) {
		int id = seat.id();
		String other = seat.team() == Team.EVIL ? "good" : "evil";
		m.add("Change character…", () -> pickCharacter("Character for " + seatName(id), c -> ClientState.send(new Action.Assign(id, c))));
		m.add("Make " + other, () -> ClientState.send(new Action.SetTeam(id, other)));
	}

	@Override
	protected String voteTokenHint(Snapshot.Seat seat) {
		if (!voteTokenClickable(seat)) {
			return null;
		}
		return seat.ghost() ? "Click: mark their ghost vote used" : "Click: give back their ghost vote";
	}

	@Override
	protected Snapshot.Character seatCharacter(Snapshot.Seat seat) {
		return seat.character();
	}

	@Override
	protected Snapshot.Character seatSecondCharacter(Snapshot.Seat seat) {
		return seat.believes();
	}

	@Override
	protected Team seatTeam(Snapshot.Seat seat) {
		return seat.team();
	}

	@Override
	protected String seatLabel(Snapshot.Seat seat) {
		Snapshot.Character c = seat.character();
		Snapshot.Character b = seat.believes();
		if (c == null && b == null) {
			// No character yet: a blank token, with a blank token's faint question mark.
			return "";
		}
		String name = c == null ? "?" : c.name();
		return b == null ? name : name + " (believes " + b.name() + ")";
	}

	@Override
	protected List<String> seatHints(Snapshot.Seat seat, boolean onTop) {
		Phase phase = phase();
		int id = seat.id();
		List<String> hints = new ArrayList<>();
		if (ended()) {
			return List.of(seat.shownToAll() ? "Everyone has been shown their character"
				: seat.revealing() ? "Being revealed…" : "Click: reveal them to everyone");
		}
		if (pointedAt(seat)) {
			hints.add("Click: " + seatName(selectedSeat) + " nominates " + seat.name());
		} else if (onTop && canShroud()) {
			hints.add(seat.alive() ? (phase == Phase.DAY ? "Click: shroud (kill)" : "Click: shroud (choose how they died)")
				: "Click: remove the shroud (revive)");
			hints.add("Shift-click: the same, silently (no show, nothing said)");
		} else {
			hints.add(phase == Phase.DAY ? "Click: character, alignment, nominate" : "Click: character and alignment" + (phase == Phase.SETUP ? "" : ", night card"));
		}
		hints.add("Right-click: everything else. Middle-click: follow");
		return hints;
	}

	@Override
	protected List<Chip> chipsFor(Snapshot.Seat seat) {
		int id = seat.id();
		List<Chip> chips = new ArrayList<>();
		for (Snapshot.Token t : seat.tokens()) {
			boolean isPublic = t.isPublic();
			chips.add(new Chip("token", t.id(), id, t.label(),
				isPublic ? 0xFF8A6A1A : 0xFF3A3A5A, t.source(), isPublic));
		}
		return chips;
	}

	@Override
	protected void seatClicked(Snapshot.Seat seat, boolean onTop) {
		int id = seat.id();
		Snapshot state = ClientState.state();
		Phase phase = phase();
		Snapshot.Prompt prompt = state.prompt();
		if (mode == Mode.EXILE) {
			ClientState.send(new Action.CallForExile(modeFrom, id));
			mode = Mode.NORMAL;
			return;
		}
		if (phase == Phase.ENDED) {
			// After the game a click on a player shows everyone who they were.
			if (!seat.shownToAll() && !seat.revealing()) {
				ClientState.send(new Action.RevealCharacter(id));
			}
			return;
		}
		if (pointedAt(seat)) {
			// Someone is picked up and this player carries the pointing hand: wherever on their token the click lands,
			// they are nominated (never shrouded by mistake).
			ClientState.send(new Action.Nominate(selectedSeat, id));
			selectedSeat = null;
			return;
		}
		if (onTop && canShroud()) {
			// With Shift it is a correction: no show, nothing said to the town (and no question about how they died).
			if (!seat.alive()) {
				ClientState.send(new Action.Revive(id, shiftHeld));
			} else if (shiftHeld) {
				ClientState.send(new Action.Kill(id, true));
			} else {
				killFromMenu(id, phase != Phase.DAY);
			}
			return;
		}
		if (prompt != null && prompt.automatic() && prompt.max() > 0) {
			if (targets.contains(id)) {
				targets.remove(Integer.valueOf(id));
			} else if (targets.size() < prompt.max()) {
				targets.add(id);
			}
			return;
		}
		if (selectedSeat != null && selectedSeat != id && canNominate(phase)) {
			ClientState.send(new Action.Nominate(selectedSeat, id));
			selectedSeat = null;
			return;
		}
		selectedSeat = selectedSeat != null && selectedSeat == id ? null : id;
		if (selectedSeat != null) {
			openShortMenu(seat, phase);
		}
	}

	/**
	 * What a click on a player offers, as in the app: by day their character, their alignment and nominating themselves
	 * (clicking another player instead makes this one nominate them); at night their night card. A dead player's ghost
	 * vote can be marked used or given back. Everything else about a player is on the right-click menu, where the same
	 * things have the same names.
	 */
	private void openShortMenu(Snapshot.Seat seat, Phase phase) {
		int id = seat.id();
		boolean night = phase.isNight();
		CtMenu m = new CtMenu(seat.name());
		if (night) {
			m.add("Night card…", () -> openCard(id));
		}
		characterItems(seat, m);
		grimoireItem(seat, m);
		if (canNominate(phase)) {
			m.add("Nominates themselves", () -> {
				ClientState.send(new Action.Nominate(id, id));
				selectedSeat = null;
			});
		}
		if (phase != Phase.SETUP && !seat.alive()) {
			voteTokenItem(seat, m);
		}
		openMenuInTheMiddle(m);
	}

	/**
	 * Showing the Grimoire: only for a player whose character looks at it (the Spy, the Widow). They see it on their
	 * screen, as it is, until it is taken away or day comes.
	 */
	private static void grimoireItem(Snapshot.Seat seat, CtMenu m) {
		int id = seat.id();
		if (seat.grimoireShown()) {
			m.add("Take the Grimoire away", () -> ClientState.send(new Action.ShowGrimoire(id, true)));
		} else if (seat.seesGrimoire() && ClientState.state().phase() != Phase.SETUP) {
			m.add("Show the Grimoire", () -> ClientState.send(new Action.ShowGrimoire(id, false)));
		}
	}

	/** Reminder tokens are added from the faint purple token on the inner side of a player's token. */
	@Override
	protected boolean canAddTokens(Snapshot.Seat seat) {
		return true;
	}

	@Override
	protected void addTokenClicked(Snapshot.Seat seat) {
		pickToken(seat.id());
	}

	/** While a player is picked up by day, the others carry a pointing hand: click one, and they are nominated. */
	@Override
	protected boolean pointedAt(Snapshot.Seat seat) {
		Phase phase = phase();
		return mode == Mode.NORMAL && selectedSeat != null && selectedSeat != seat.id() && canNominate(phase)
			&& ClientState.state().prompt() == null;
	}

	@Override
	protected void seatMiddleClicked(Snapshot.Seat seat) {
		ClientState.send(new Action.Follow(seat.id()));
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
		ClientState.send(new Action.MoveToken(chip.id(), toSeat));
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
		if (shift) {
			ClientState.send(new Action.RemoveToken(chip.id()));
		} else {
			ClientState.send(new Action.SetTokenPublic(chip.id(), !chip.isPublic()));
		}
	}
}
