package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clocktower.action.Action;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.NightStep;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.grimoire.NightButtons;
import dev.clocktower.grimoire.PointingGestures;
import dev.clocktower.grimoire.SteadyButtons;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The Storyteller's grimoire: every seat with its true character, believed
 * character, alignment and reminder tokens; the night sheet; and everything the
 * Storyteller decides (waking, cards, abilities, suggestions, votes, wins).
 *
 * <p>Mouse, on a player's token:
 * <ul>
 *   <li>left click selects them; by day, with no vote and no ability open, a left click on another player then
 *       records that the first nominated the second;</li>
 *   <li>while an ability waits for players, left click anywhere on a player picks them for it, or unpicks them;</li>
 *   <li>otherwise, left click on the top quarter puts the shroud on (kills; at night, first asks how they died) or
 *       takes it off (revives);</li>
 *   <li>left click on the middle of a dead player's shroud puts the vote token on (their ghost vote is spent), or
 *       takes it off;</li>
 *   <li>right click opens a menu of everything else; middle click follows them (they glow for you).</li>
 * </ul>
 * Drag a reminder token to another seat to move it; right-click it to make it public or private;
 * shift-click to remove it.
 */
final class StorytellerScreen extends GrimoireScreen {
	/** The player calling for an exile, while the Storyteller is to click the player they call; null if none. */
	private Integer exileBy;
	private final List<Integer> targets = new ArrayList<>();
	/** The character chosen for the open prompt, where it asks for one (a Gambler's guess); null if none yet. */
	private String chosenCharacter;
	/** What the space bar does, as the panel was last built; null when the key is not the night helper's. */
	private NightButtons.Press space;
	private int targetsForPromptSeat = -1;
	/** The warning's "Do it anyway" comes up where another button was: a double click there was meant for that one. */
	private final SteadyButtons warned = new SteadyButtons(System::currentTimeMillis);

	/**
	 * Who lives through an explosion, as clicked so far.
	 *
	 * @param suggestion the explosion it is for
	 */
	private record Living(int suggestion, List<Integer> seats) {
	}

	/**
	 * As the Storyteller last picked them, for the explosion of that number; null while they have picked nobody. It is kept
	 * while the grimoire is closed: they may look round the square meanwhile.
	 */
	private static Living picked;

	/** Each tick: once no explosion waits, whom they picked for it is forgotten (the numbers begin again with the next game). */
	static void forgetPicks() {
		if (picked != null && Gestures.asksWhoLives(ClientState.state()).filter(waits -> waits.id() == picked.suggestion()).isEmpty()) {
			picked = null;
		}
	}

	/** Who lives through the explosion that waits, as picked so far: whom they picked for it, or whom it begins with. Null while none waits. */
	private Living living() {
		return Gestures.asksWhoLives(state()).map(waits -> {
			Snapshot.Picks picks = waits.toCome().picks();
			List<Integer> live = picked != null && picked.suggestion() == waits.id() ? picked.seats() : picks.picked();
			// (Whoever has left since isn't among them any more.)
			return new Living(waits.id(), live.stream().filter(picks.among()::contains).toList());
		}).orElse(null);
	}

	StorytellerScreen() {
		super("Grimoire");
	}

	@Override
	protected Snapshot.Role role() {
		return Snapshot.Role.STORYTELLER;
	}

	/** The game's phase: setup, for a state that has none. */
	private Phase phase() {
		return Objects.requireNonNullElse(state().phase(), Phase.SETUP);
	}

	// ------------------------------------------------------------ panel

	@Override
	protected void buildPanel(Snapshot s) {
		Phase phase = phase();

		Snapshot.Warning warning = s.warning();
		warned.show(warning == null ? List.of() : List.of("Do it anyway " + warning.id()));
		if (warning != null) {
			heading("Warning");
			warning.lines().forEach(line -> text(line, GOLD));
			int id = warning.id();
			buttons("Do it anyway", () -> {
				if (warned.takes(0)) {
					ClientState.send(new Action.Confirm(id));
				}
			}, "Cancel", () -> ClientState.send(new Action.DismissWarning()));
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
			// Until anything is clicked the ending can be taken back (a wrong click); after that the box closes the game.
			boolean untouched = !announced && hidden == dealt;
			revealBox("Reveal Grimoire", "Reveal the game result and each player by clicking on their token. You can mouse over the token"
				+ " to peek at their character.", "You chose: " + capital(result.team().displayName()) + " won");
			centre("Game result", CtButton.Style.PRIMARY, announced ? null : () -> ClientState.send(new Action.ShowResult()),
				announced ? "You have chosen to show who won" : "Shows everyone who won");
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
		NightButtons helper;
		if (phase.isNight()) {
			// Tonight: what waits to be applied comes first (a later answer may depend on it), then the night helper.
			helper = nightButtons(s);
			suggestionSection(helper);
			tonightSection(s, helper);
		} else {
			promptSection(s);
			Living living = living();
			helper = NightButtons.of(s, living == null ? targets : living.seats(), chosenCharacter);
			infoSection(helper);
			suggestionSection(helper);
		}
		space = helper.space();
		selectedSection();
		quickBar(s, phase);
	}

	/** Why a button is greyed that has to wait for a show. */
	private static final String ONCE_SEEN = "Once the show is over";

	/** The next step of the game, always under the circle. */
	private void quickBar(Snapshot s, Phase phase) {
		if (deciding()) {
			// A vote, or players pointing: it is run from the middle of the table, as in the app.
			return;
		}
		switch (phase) {
			case SETUP -> {
				// Setup, as in the app: the seats, the edition, the Fabled and Loric, the characters; then send them out.
				// (And the town, which the app has no need of: where the circle is built, the homes and the doors.)
				keyedButtons(s, CtButton.Style.NORMAL);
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
			case FIRST_NIGHT, NIGHT -> keyedButtons(s, CtButton.Style.PRIMARY);
			case DAY -> {
				List<String> deaths = s.nightDeaths();
				List<String> revivals = s.nightRevivals();
				// The day's next step is the one that stands out: the night's deaths while they are still to be shown,
				// then the nominations while the town is still talking, then what is still to come of the day's execution, then dusk.
				boolean toShow = !(deaths.isEmpty() && revivals.isEmpty()) && !s.nightDeathsShown();
				boolean talking = s.dayTimer() != null && s.dayTimer().part() == Snapshot.DayTimer.Part.DISCUSSION;
				Snapshot.ToCome toCome = Gestures.toCome(s).map(Snapshot.Suggestion::toCome).orElse(null);
				if (toShow) {
					// Only someone back from the dead last night: the button says so.
					quick(deaths.isEmpty() ? "Show the revival" : "Show night deaths", CtButton.Style.PRIMARY, () -> ClientState.send(new Action.ShowNightDeaths()));
				}
				if (talking) {
					quick("Start nominations", toShow ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.send(new Action.StartNominations()));
				}
				if (toCome != null) {
					CtButton.Style style = toShow || talking ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY;
					if (toCome.picks() != null) {
						// Who lives is clicked first: that is in the panel, with the button that sets it off.
						quick(toCome.button() + "…", style, () -> {
							tabs.openRight(EdgeTabs.INFO);
							rebuildWidgets();
						});
					} else {
						int id = Gestures.toCome(s).orElseThrow().id();
						quick(toCome.button(), style, s.showOn() ? null : () -> ClientState.send(new Action.ApplySuggestion(id)), s.showOn() ? ONCE_SEEN : null);
					}
				}
				keyedButtons(s, toShow || talking || toCome != null ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY);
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

	private boolean ended() {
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
		for (Snapshot.Suggestion suggestion : NightButtons.suggested(s)) {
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
		caveats(prompt.warnings());
		text(prompt.instruction(), GREY);
		int max = prompt.max();
		if (prompt.automatic()) {
			if (max > 0) {
				text((prompt.min() == 0 ? "May pick " : "Picks ") + max
					+ (targets.isEmpty() ? "" : ": " + String.join(", ", targets.stream().map(this::seatName).toList())), targets.isEmpty() ? GREY : WHITE);
			}
			mainButtons("Work it out", () -> ClientState.send(new Action.WorkOut(seat, List.copyOf(targets), List.of())),
				"Close", () -> ClientState.send(new Action.ClosePrompt()));
		} else {
			button("Close", () -> ClientState.send(new Action.ClosePrompt()));
		}
	}

	/** True answers that wait to be sent: by day all of them, at night those of players the night helper isn't on. */
	private void infoSection(NightButtons helper) {
		for (NightButtons.Waiting waiting : helper.waiting()) {
			heading(seatName(waiting.answer().seat()));
			answerTexts(waiting.answer());
			buttonRow(waiting.row());
		}
	}

	/**
	 * The night helper's buttons for this state. The players picked are for the prompt that is open: those picked for
	 * another player's are dropped first, so that nothing is worked out with them.
	 */
	private NightButtons nightButtons(Snapshot s) {
		Snapshot.Prompt prompt = s.prompt();
		int promptSeat = prompt == null ? -1 : prompt.seat();
		if (promptSeat != targetsForPromptSeat) {
			targets.clear();
			chosenCharacter = null;
			targetsForPromptSeat = promptSeat;
		}
		return NightButtons.of(s, targets, chosenCharacter);
	}

	private static final int ASLEEP = 0xFF707070;

	/**
	 * The night helper. On top, the step of tonight's order it is on: who, the answer or what is still needed, and
	 * its buttons. Under it the whole night, a line a step, to turn to any of them.
	 * It names players and answers; it doesn't say how a character works. Nothing is told to a player, and nothing
	 * changes in the grimoire, but by a button here. Which buttons there are, and which is the first,
	 * {@link NightButtons} works out.
	 */
	private void tonightSection(Snapshot s, NightButtons helper) {
		List<Snapshot.SheetStep> steps = s.nightSheet().stream()
			.filter(step -> step.kind() != NightStep.Kind.DUSK && step.kind() != NightStep.Kind.DAWN).toList();
		NightButtons.Step current = helper.step();
		if (current != null) {
			stepTexts(current);
			current.rows().forEach(this::buttonRow);
		} else {
			heading("Tonight");
			text(steps.isEmpty() ? "Nobody wakes tonight." : "All done.", GREY);
		}
		// An answer worked out for someone the helper isn't on: still the Storyteller's to send, or to leave.
		infoSection(helper);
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

	/** The step the night helper is on: who, and the answer or what is still needed. */
	private void stepTexts(NightButtons.Step step) {
		heading("▶ " + step.on().label());
		caveats(step.on().caveats());
		Snapshot.Prompt prompt = step.prompt();
		if (step.answer() != null) {
			answerTexts(step.answer());
		} else if (prompt == null) {
			byHandTexts(step.on());
		} else {
			caveats(prompt.warnings());
			text(prompt.instruction(), GREY);
			if (prompt.needsChoice()) {
				// Their choice: what they answer with on their card is taken as it; or click the players in the circle.
				List<String> chosen = new ArrayList<>(targets.stream().map(this::seatName).toList());
				if (chosenCharacter != null) {
					chosen.add(characterName(chosenCharacter));
				}
				if (!prompt.yesOrNo()) {
					text(choiceLine(prompt.min(), prompt.max(), prompt.characters(), prompt.ask())
						+ (chosen.isEmpty() ? "" : ": " + String.join(", ", chosen)), chosen.isEmpty() ? GREY : WHITE);
				}
				if (step.reply() != null) {
					text("Answered: " + step.reply().words(), WHITE);
				} else if (step.awaited()) {
					text("Asked", GREY);
				}
			}
		}
	}

	/** A step the mod has nothing to work out for: what may change what they are told, and whether they were shown the Grimoire. */
	private void byHandTexts(Snapshot.SheetStep on) {
		Snapshot.Seat seat = seatById(on.seat());
		if (seat != null) {
			caveats(seat.caveats());
			if (on.grimoire() && NightButtons.shownTonight(state(), on.seat())) {
				text("Shown", GREY);
			}
		} else if (on.kind() != NightStep.Kind.CHARACTER && state().evilInfo().at(on.kind()).seats().isEmpty()) {
			text("Nobody to tell", GREY);
		}
	}

	/** What is out of the ordinary, in gold: in a few words each. */
	private void caveats(List<String> words) {
		text(String.join(" · ", words), GOLD);
	}

	/** What a prompt asks for, in a few words: "Picks 2", "May pick 1", "Picks 1 and a character", "Pick 1" (the Storyteller's own). */
	private static String choiceLine(int min, int max, int characters, boolean asks) {
		String verb = !asks ? "Pick " : min == 0 ? "May pick " : "Picks ";
		if (max == 0) {
			return verb + "a character";
		}
		return verb + max + (characters > 0 ? " and a character" : "");
	}

	private String characterName(String id) {
		for (Snapshot.Character c : state().characters()) {
			if (id.equals(c.id())) {
				return c.name();
			}
		}
		return id;
	}

	/** A true answer that waits to be sent: what may change it in a few words, and the answer. */
	private void answerTexts(Snapshot.PendingInfo info) {
		caveats(info.caveats());
		String brief = info.brief();
		// The answer is the thing to read: large, unless it is a sentence (more than two lines of it, written large).
		if (font.width(brief) <= panelWidth()) {
			bigText(brief, PRIVATE);
		} else {
			text(brief, PRIVATE);
		}
	}

	private void suggestionSection(NightButtons helper) {
		if (helper.toApply().isEmpty()) {
			return;
		}
		heading("To apply");
		for (NightButtons.ToApply item : helper.toApply()) {
			text(capital(item.suggestion().text()), WHITE);
			NightButtons.Survivors survivors = item.survivors();
			if (survivors == null) {
				buttonRow(item.row());
				continue;
			}
			text(survivors.ask(), GOLD);
			text(survivors.live(), WHITE);
			text(survivors.die(), RED);
			survivors.spared().forEach(line -> text(line, GOLD));
			NightButtons.Row row = item.row();
			// (In red once as many are picked as live: until then it is no more than there.)
			buttons(row.left(), row.onLeft() == null ? null : () -> press(row.onLeft()), survivors.ready() ? CtButton.Style.DANGER : CtButton.Style.NORMAL,
				row.right(), () -> press(row.onRight())).tooltip(row.onLeft() == null ? ONCE_SEEN : null);
		}
	}

	/** A row of the night helper's buttons: one alone, a pair with the first button, or an ordinary pair. */
	private void buttonRow(NightButtons.Row row) {
		Runnable left = row.onLeft() == null ? null : () -> press(row.onLeft());
		if (row.right() == null) {
			button(row.left(), left);
		} else if (row.main()) {
			mainButtons(row.left(), left, row.right(), () -> press(row.onRight()));
		} else {
			buttons(row.left(), left, row.right(), () -> press(row.onRight())).tooltip(left == null ? ONCE_SEEN : null);
		}
	}

	/**
	 * Others are picked now. A warning was about those picked before, and "Do it anyway" would do it with them: it goes, and
	 * so does one that is still on its way.
	 */
	private static void picksChanged() {
		ClientState.send(new Action.DismissWarning());
	}

	/** Does what a button of the night helper does, or the space bar. */
	private void press(NightButtons.Press press) {
		switch (press) {
			case NightButtons.Press.Send(var action) -> ClientState.send(action);
			case NightButtons.Press.Message(var seats, var begun) -> minecraft.setScreenAndShow(new MessageScreen(this, seats, begun));
			case NightButtons.Press.Copy(var seat) -> openCopy(seat);
			case NightButtons.Press.Words(var seat, var words) -> minecraft.setScreenAndShow(
				new TextScreen(this, "Tell " + seatName(seat), "What they learn", words, t -> ClientState.send(new Action.Tell(seat, t))));
			case NightButtons.Press.PickCharacter() -> pickCharacter("The character they choose", id -> {
				chosenCharacter = id;
				picksChanged();
				rebuildWidgets();
			});
			case NightButtons.Press.Babysitter() -> chooseBabysitter();
			case NightButtons.Press.Nothing() -> {
				// (The space bar's, where the first button would end the game or a warning or a win waits: that takes
				// a click.)
			}
		}
	}

	private void selectedSection() {
		if (exileBy != null) {
			heading("Exile call");
			text("Click the player " + seatName(exileBy) + " wants exiled.", WHITE);
			button("Cancel", () -> {
				exileBy = null;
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
		text((character == null ? "No character" : SeatLook.names(state(), seat))
			+ (team == null ? "" : ", " + team.displayName()), WHITE);
		if (character != null) {
			text(character.ability(), GREY);
		}
		// A change the Storyteller made that the player hasn't been told of.
		Team thinks = seat.thinksTeam();
		boolean misled = thinks != null && thinks != seat.sideToTell();
		if (phase() != Phase.ENDED && (believes != null || misled)) {
			text("Not told yet" + (misled ? ": they think they are " + thinks.displayName() : "") + ".", GOLD);
			button("Tell them who they are", () -> ClientState.send(new Action.TellWhoTheyAre(id)));
		}
		// Their seat's home (where whoever sits there is sent) and its door (walking through it at night is its private
		// voice group). They are the seat's, by its number: the Town screen sets them.
		int number = state().seats().indexOf(seat) + 1;
		text("Seat " + number + "'s home: " + (seat.home() ? "set" : "not set") + ". Door: "
			+ (seat.door() ? "set" : "not set") + ".", GREY);
		String inside = seat.inside();
		if (inside != null) {
			text("Inside " + Houses.placeName(state(), inside) + ".", 0xFFC8C8FF);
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

	// ------------------------------------------------------------ the seat menu's pickers

	/** Chooses a player to put into {@code host}'s voice group (a visit at night, say). */
	private void pickVisitor(int host) {
		List<PickerScreen.Option> options = state().seats().stream()
			.filter(seat -> seat.id() != host)
			.map(seat -> new PickerScreen.Option(String.valueOf(seat.id()), seat.name(),
				"Puts them in " + seatName(host) + "'s voice group", seat.character()))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "Who joins " + seatName(host) + "'s voice group?", options,
			o -> ClientState.send(new Action.BringIntoVoiceGroup(Integer.parseInt(o.id()), host))));
	}

	/**
	 * At night, putting the shroud on asks how the player died: a reminder token of the characters in play
	 * ({@link Gestures#deathTokens}), or none. The token is placed and the player killed.
	 */
	private void pickDeath(int seat) {
		List<PickerScreen.Option> options = new ArrayList<>();
		for (Gestures.TokenOf token : Gestures.deathTokens(state())) {
			String source = token.character().id();
			options.add(new PickerScreen.Option(source + "|" + token.words(), token.words(),
				"From the " + token.character().name(), null, source));
		}
		options.add(new PickerScreen.Option("|", "No token, just kill", "Kills the player without a reminder token"));
		minecraft.setScreenAndShow(new PickerScreen(this, "How did " + seatName(seat) + " die?", options, o -> {
			int bar = o.id().indexOf('|');
			String source = o.id().substring(0, bar);
			String label = o.id().substring(bar + 1);
			if (!label.isEmpty()) {
				ClientState.send(new Action.AddToken(seat, label, source));
			}
			ClientState.send(new Action.Kill(seat, false));
		}));
	}

	/**
	 * The cog's menu: everything about the game as a whole. (What needs doing right now, and the selected player, are in
	 * the INFO panel.)
	 */
	@Override
	protected void cogMenu(CtMenu m) {
		Snapshot s = state();
		Phase phase = phase();
		boolean setup = phase == Phase.SETUP;
		boolean playing = !setup && phase != Phase.ENDED;
		List<Gestures.Key> keys = Gestures.keys(s, seatsMode);
		// Three pages, as the app's menu: a new game, during the game, and the app (here, the server's settings).
		m.page("New game", "+");
		keyedRows(m, keys, "1", "2", "3", "4", "5");
		if (setup) {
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
		keyedRows(m, keys, "N", "C", "O");
		if (phase == Phase.FIRST_NIGHT) {
			m.add(Gestures.giving(s, NightStep.Kind.MINION_INFO), () -> ClientState.send(new Action.MinionInfo()));
			m.add(Gestures.giving(s, NightStep.Kind.DEMON_INFO), () -> ClientState.send(new Action.DemonInfo()));
			m.add("Demon bluffs…", this::pickBluffs);
		}
		if (phase.isNight()) {
			m.add("Night order to chat", () -> ClientState.send(new Action.NightOrderToChat()));
		}
		keyedRows(m, keys, "Z");
		if (phase == Phase.DAY) {
			m.add("Timer name…", () -> minecraft.setScreenAndShow(new TextScreen(this,
				"The timer's name (blank for the usual one)", "Shown over the timer at the top of the screen", "",
				name -> ClientState.send(new Action.NameTimer(name)))));
			Gestures.ghostVotesBack(s).ifPresent(entry -> m.add(entry.words(), () -> perform(entry.does())));
			PointingGestures.start(s).forEach(entry -> m.add(entry.words(), () -> perform(entry.does())));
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
		keyedRows(m, keys, "R");
		if (s.seats().stream().anyMatch(Snapshot.Seat::home)) {
			m.add("Everyone home", () -> ClientState.send(new Action.EveryoneHome()));
		}
		m.add("Seats on circle", () -> ClientState.send(new Action.SeatsOnCircle()));

		m.page("Server", "⚙");
		keyedRows(m, keys, "Q");
		m.add("Reload config files", () -> ClientState.send(new Action.Reload()));
		if (s.voice()) {
			m.add("Leave my voice group", () -> ClientState.send(new Action.LeaveVoiceGroup()));
		}
	}

	@Override
	protected int cogDefaultPage() {
		return inSetup() ? 0 : 1;
	}

	/**
	 * "Reveal Grimoire", as the app has it: it warns that this ends the game, and asks who won. Then the result and the
	 * characters are shown a click at a time (and until any is clicked, the reveal's Cancel takes the ending back).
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

	/** Picks a player up, with the menu that brings. */
	void pickUp(int seatId) {
		Snapshot.Seat seat = seatById(seatId);
		if (seat != null) {
			selectedSeat = seatId;
			openMenuInTheMiddle(menuOf(seat.name(), Gestures.shortMenu(state(), seat)));
		}
	}

	private void toggleSeatsMode() {
		seatsMode = !seatsMode;
		rebuildWidgets();
	}

	private boolean inSetup() {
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

	/** The names of the Storyteller's keys ({@link Gestures#keys}), by the codes the keyboard gives them. */
	private static final Map<Integer, String> KEY_NAMES = Map.ofEntries(Map.entry(InputConstants.KEY_1, "1"),
		Map.entry(InputConstants.KEY_2, "2"), Map.entry(InputConstants.KEY_3, "3"), Map.entry(InputConstants.KEY_4, "4"),
		Map.entry(InputConstants.KEY_5, "5"), Map.entry(InputConstants.KEY_N, "N"), Map.entry(InputConstants.KEY_C, "C"),
		Map.entry(InputConstants.KEY_O, "O"), Map.entry(InputConstants.KEY_Z, "Z"), Map.entry(InputConstants.KEY_R, "R"),
		Map.entry(InputConstants.KEY_Q, "Q"));

	/** While the town decides something together, what the box in the middle says; at night, the night helper's first button. */
	@Override
	protected Runnable spaceBar() {
		Runnable box = super.spaceBar();
		return box != null || space == null || !phase().isNight() ? box : () -> press(space);
	}

	/** The app's keys, as {@link Gestures#keys} has them (3 is the town here, where the app has its rules). */
	@Override
	protected boolean hotkey(int key) {
		Gestures.Key pressed = key(KEY_NAMES.get(key));
		if (pressed == null) {
			return false;
		}
		perform(pressed.does());
		return true;
	}

	/** The key of that name in the grimoire's state; null if it has none. */
	private Gestures.Key key(String name) {
		for (Gestures.Key key : Gestures.keys(state(), seatsMode)) {
			if (key.name().equals(name)) {
				return key;
			}
		}
		return null;
	}

	/** The cog's rows of these keys, those the grimoire has, in their order. */
	private void keyedRows(CtMenu m, List<Gestures.Key> keys, String... names) {
		for (Gestures.Key key : keys) {
			if (List.of(names).contains(key.name())) {
				m.add(key.row(), key.name(), () -> perform(key.does()));
			}
		}
	}

	/** The buttons under the table of the keys that have one, in their order. */
	private void keyedButtons(Snapshot s, CtButton.Style style) {
		for (Gestures.Key key : Gestures.keys(s, seatsMode)) {
			if (key.bar() != null) {
				quick(key.bar(), style, () -> perform(key.does()));
			}
		}
	}

	/** Does what a click does, a key or an entry of a menu. */
	@Override
	protected void perform(Gestures.Does does) {
		switch (does) {
			case Gestures.Does.Send(var action) -> ClientState.send(action);
			case Gestures.Does.SendAndPutDown(var action) -> {
				ClientState.send(action);
				selectedSeat = null;
			}
			case Gestures.Does.CallForExile(var seat) -> {
				exileBy = seat;
				rebuildWidgets();
			}
			case Gestures.Does.SendExileCall(var action) -> {
				ClientState.send(action);
				exileBy = null;
			}
			case Gestures.Does.Picks(var seats) -> {
				Optional<Snapshot.Suggestion> explosion = Gestures.explosion(state());
				if (explosion.isPresent()) {
					picked = new Living(explosion.get().id(), seats);
				} else {
					targets.clear();
					targets.addAll(seats);
				}
				picksChanged();
			}
			case Gestures.Does.PickUp(var seat) -> pickUp(seat);
			case Gestures.Does.PutDown() -> selectedSeat = null;
			case Gestures.Does.Nothing() -> {
			}
			case Gestures.Does.SeatsMode() -> toggleSeatsMode();
			case Gestures.Does.Edition() -> minecraft.setScreenAndShow(new EditionScreen(this));
			case Gestures.Does.Town() -> minecraft.setScreenAndShow(new TownScreen(this));
			case Gestures.Does.AddNpc() -> pickFabled();
			case Gestures.Does.Characters() -> minecraft.setScreenAndShow(new CharactersScreen(this));
			case Gestures.Does.Timer() -> setTime();
			case Gestures.Does.Settings() -> SettingsScreen.open(this);
			case Gestures.Does.Sheet(var id) -> {
				if (tabs.rightOpen().equals(id)) {
					tabs.closeRight();
				} else {
					tabs.openRight(id);
				}
				rebuildWidgets();
			}
			case Gestures.Does.Ask(var seat) -> pickDeath(seat);
			case Gestures.Does.ChangeCharacter(var seat) -> pickCharacter("Character for " + seatName(seat),
				c -> ClientState.send(new Action.Assign(seat, c)));
			case Gestures.Does.SeatSomeone(var seat) -> pickNewcomer("Who takes " + seatName(seat) + "?",
				n -> ClientState.send(new Action.Substitute(seat, n)));
			case Gestures.Does.Substitute(var seat) -> pickNewcomer("Who takes " + seatName(seat) + "'s seat?",
				n -> ClientState.send(new Action.Substitute(seat, n)));
			case Gestures.Does.Message(var seat) -> openMessage(seat);
			case Gestures.Does.ShowGrimoire(var seat) -> openCopy(seat);
			case Gestures.Does.Tell(var seat) -> minecraft.setScreenAndShow(new TextScreen(this, "Tell " + seatName(seat),
				"Private message", "", t -> ClientState.send(new Action.Tell(seat, t))));
			case Gestures.Does.LetIntoGroup(var seat) -> pickVisitor(seat);
			case Gestures.Does.AddToken(var seat) -> pickToken(seat);
			case Gestures.Does.ChooseTwo(var character) -> {
				List<Integer> theDemon = state() instanceof Snapshot.Storyteller mine && mine.theDemon() != null ? List.of(mine.theDemon()) : List.of();
				minecraft.setScreenAndShow(ChoosePlayerScreen.two(this, () -> PointingGestures.canChooseTwo(state(), character), theDemon, two -> {
					// (The NPCS panel, where this began, would lie over some of those who point.)
					tabs.closeSheets();
					ClientState.send(new Action.StartPointing(character, two));
				}));
			}
			case Gestures.Does.ChooseBabysitter() -> chooseBabysitter();
			case Gestures.Does.TakeCharacterOff _, Gestures.Does.TurnSide _, Gestures.Does.TakeTokenOff _ -> {
				// (Only in a copy of the Grimoire: see GrimoireEditScreen.)
			}
		}
	}

	/** The Storyteller clicks who babysits the Demon that is nobody's: its token goes beside them. */
	private void chooseBabysitter() {
		minecraft.setScreenAndShow(ChoosePlayerScreen.one(this, () -> phase().isNight(), seat -> ClientState.send(new Action.Babysits(seat.id()))));
	}

	// ----------------------------------------------------------- what the edge tabs ask

	@Override
	boolean canAddNpc() {
		// Whenever key 4 adds one.
		return key("4") != null;
	}

	@Override
	void npcClicked(Snapshot.Character npc) {
		openMenuInTheMiddle(menuOf(npc.name(), Gestures.npcMenu(state(), npc)));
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
		List<Snapshot.Character> bluffs = state().bluffs();
		return slot < bluffs.size() ? bluffs.get(slot) : null;
	}

	/** A bluff place was clicked: choose a good character for it, or (right click) take it out. */
	@Override
	void bluffClicked(int slot, boolean clear) {
		List<Snapshot.Character> now = state().bluffs();
		if (!clear) {
			minecraft.setScreenAndShow(PickerScreen.bluff(this, state(), now, slot, StorytellerScreen::sendBluffs));
		} else if (slot < now.size()) {
			List<Snapshot.Character> left = new ArrayList<>(now);
			left.remove(slot);
			sendBluffs(left);
		}
	}

	private static void sendBluffs(List<Snapshot.Character> bluffs) {
		ClientState.send(new Action.Bluffs(bluffs.stream().map(Snapshot.Character::id).toList()));
	}

	// ----------------------------------------------------------- pickers

	void pickCharacter(String title, Consumer<String> onPick) {
		minecraft.setScreenAndShow(new PickerScreen(this, title, PickerScreen.playersCharacters(state()), o -> onPick.accept(o.id())));
	}

	void pickFabled() {
		minecraft.setScreenAndShow(new PickerScreen(this, "Add a Fabled or Loric", PickerScreen.npcs(state()),
			o -> ClientState.send(new Action.AddFabled(o.id()))));
	}

	/** Asks for an online player, a Traveller character and an alignment, then adds them to the circle. */
	private void addTraveller() {
		List<PickerScreen.Option> travellers = state().characters().stream()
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
		for (Snapshot.Seat seat : state().seats()) {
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

	/** Chooses the Demon's bluffs anew, one after another. */
	private void pickBluffs() {
		pickBluffsAfter(List.of());
	}

	private void pickBluffsAfter(List<Snapshot.Character> chosen) {
		minecraft.setScreenAndShow(PickerScreen.bluff(this, state(), chosen, chosen.size(), now -> {
			if (now.size() < PickerScreen.BLUFFS) {
				pickBluffsAfter(now);
			} else {
				sendBluffs(now);
			}
		}));
	}

	/** Opens the message to a player, with nothing in it yet. */
	void openMessage(int seat) {
		minecraft.setScreenAndShow(new MessageScreen(this, List.of(seat), List.of()));
	}

	/** Opens the copy of the Grimoire a player is to be sent, to change before it goes. */
	void openCopy(int seat) {
		minecraft.setScreenAndShow(GrimoireEditScreen.toShow(this, seat));
	}

	void pickToken(int seat) {
		TokenPicker.ofTheGrimoire(this, "Token for " + seatName(seat), state(), (source, label) -> ClientState.send(new Action.AddToken(seat, label, source)));
	}

	/** Asks how long is left of this part of the day: "5" (minutes), "2:30", or "0" for no limit. */
	private void setTime() {
		// Discussion has no timer until one is set here: the settings' discussion time is offered to begin with.
		Snapshot state = state();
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

	// ------------------------------------------------------------ circle

	@Override
	protected SeatLook look(Snapshot.Seat seat) {
		return SeatLook.inTheGrimoire(state(), seat);
	}

	@Override
	protected int seatOutline(Snapshot.Seat seat) {
		int id = seat.id();
		if (held().picks().contains(id)) {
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

	/** The Storyteller's mouse over a face-down token shows what it is. */
	@Override
	protected boolean peeks() {
		return true;
	}

	@Override
	protected Team shownResult() {
		Snapshot.Result result = state().result();
		return result != null && result.announced() ? result.team() : null;
	}

	@Override
	protected Gestures.Held held() {
		return new Gestures.Held(selectedSeat, exileBy, Gestures.explosion(state()).isPresent() ? living().seats() : targets);
	}

	@Override
	protected boolean wouldDie(Snapshot.Seat seat) {
		return Gestures.explosion(state()).isPresent() && Gestures.wouldDie(state(), seat, living().seats());
	}

	/** Reminder tokens are added from the faint purple token on the inner side of a player's token. */
	@Override
	protected boolean changesTokens() {
		return true;
	}

	@Override
	protected void seatMiddleClicked(Snapshot.Seat seat) {
		ClientState.send(new Action.Follow(seat.id()));
	}

	@Override
	protected void chipMoved(SeatLook.Chip chip, int toSeat) {
		ClientState.send(new Action.MoveToken(chip.id(), toSeat));
	}

	@Override
	protected void chipAltClicked(SeatLook.Chip chip, boolean shift) {
		if (shift) {
			ClientState.send(new Action.RemoveToken(chip.id()));
		} else {
			ClientState.send(new Action.SetTokenPublic(chip.id(), !chip.marked()));
		}
	}
}
