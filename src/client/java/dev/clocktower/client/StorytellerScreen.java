package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;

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
	protected String roleName() {
		return "storyteller";
	}

	// ------------------------------------------------------------ panel

	@Override
	protected void buildPanel(JsonObject s) {
		String phase = ClientState.str(s, "phase", "setup");
		nightMain = null;

		JsonObject warning = ClientState.obj(s, "warning");
		if (warning != null) {
			heading("Warning");
			ClientState.strings(warning, "lines").forEach(line -> text(line, GOLD));
			int id = ClientState.integer(warning, "id", 0);
			buttons("Do it anyway", () -> ClientState.act("confirm", "id", id), "Cancel", () -> ClientState.act("warning.dismiss"));
		}

		JsonObject win = ClientState.obj(s, "pendingWin");
		if (win != null) {
			heading("Win condition met");
			text(capital(ClientState.str(win, "team", "")) + " wins? " + ClientState.str(win, "reason", ""), WHITE);
			buttons("Confirm win", () -> ClientState.act("win.confirm"), "Dismiss", () -> ClientState.act("win.dismiss"));
		}
		JsonObject result = ClientState.obj(s, "result");
		if (result != null && phase.equals("ended")) {
			// The grimoire's reveal, as the app has it: a box in the middle of the table with its three buttons. Who won and
			// who was who are the Storyteller's to show, in any order; what has been done is greyed.
			boolean announced = ClientState.bool(result, "announced");
			long hidden = unrevealed(s);
			long dealt = ClientState.objects(s, "seats").stream().filter(seat -> ClientState.obj(seat, "char") != null).count();
			// Until anything has been shown the ending can be taken back (a wrong click); after that the box closes the game.
			boolean untouched = !announced && hidden == dealt;
			revealBox("Reveal Grimoire", "Reveal the game result and each player by clicking on their token. You can mouse over the token"
				+ " to peek at their character.", "You chose: " + capital(ClientState.str(result, "team", "")) + " won");
			centre("Game result", CtButton.Style.PRIMARY, announced ? null : () -> ClientState.act("show.result"),
				announced ? "Everyone has been shown who won" : "Shows everyone who won");
			boolean turning = ClientState.objects(s, "seats").stream().anyMatch(seat -> ClientState.bool(seat, "revealing"));
			centre("Remaining players", CtButton.Style.NORMAL, hidden == 0 ? null : () -> ClientState.act("show.characters"),
				hidden > 0 ? "Reveals everyone who is still hidden, one after another"
					: turning ? "They are being revealed, one after another" : "Everyone has been revealed");
			if (untouched) {
				centre("Cancel", CtButton.Style.NORMAL, () -> ClientState.act("show.cancel"), "Takes the ending back: the game goes on");
			} else {
				centre("Close", CtButton.Style.NORMAL, () -> closeReveal(announced, hidden), "Closes the game");
			}
		}

		handsSection(s);
		if (phase.equals("first_night") || phase.equals("night")) {
			// Tonight: what waits to be applied comes first (a later answer may depend on it), then the night helper.
			suggestionSection(s);
			tonightSection(s);
		} else {
			promptSection(s);
			infoSection(s);
			suggestionSection(s);
		}
		selectedSection(s, phase);
		quickBar(s, phase);
	}

	/** The next step of the game, always under the circle. */
	private void quickBar(JsonObject s, String phase) {
		JsonObject vote = ClientState.obj(s, "vote");
		if (vote != null) {
			// The vote is run from the middle of the table, as in the app: the clock with its countdown or at once,
			// then the count as it stands, or no vote at all.
			if (ClientState.obj(vote, "clock") == null) {
				centre("Countdown", CtButton.Style.PRIMARY, () -> ClientState.act("clock"));
				centre("Start", CtButton.Style.NORMAL, () -> ClientState.act("clock", "now", true));
				centre("Count now", CtButton.Style.NORMAL, () -> ClientState.act("close"));
			}
			centre("Cancel", CtButton.Style.DANGER, () -> ClientState.act("cancel"));
			return;
		}
		switch (phase) {
			case "setup" -> {
				// Setup, as in the app: the seats, the edition, the Fabled and Loric, the characters; then send them out.
				// (And the town, which the app has no need of: where the circle is built, the homes and the doors.)
				quick(seatsMode ? "Seats ✔ (1)" : "Seats (1)", CtButton.Style.NORMAL, this::toggleSeatsMode);
				quick("Edition (2)", CtButton.Style.NORMAL, () -> minecraft.setScreenAndShow(new EditionScreen(this)));
				quick("Town (3)", CtButton.Style.NORMAL, () -> minecraft.setScreenAndShow(new TownScreen(this)));
				quick("NPCs (4)", CtButton.Style.NORMAL, this::pickFabled);
				quick("Characters (5)", CtButton.Style.NORMAL, () -> minecraft.setScreenAndShow(new CharactersScreen(this)));
				quick("Send characters", CtButton.Style.PRIMARY, () -> ClientState.act("start"));
				if (ClientState.objects(s, "seats").isEmpty()) {
					// An empty circle says how to fill it: whoever played the last game, as they sat; everyone who is
					// online; or seats for people to take themselves.
					int again = ClientState.integer(s, "lastCircle", 0);
					if (again > 0) {
						centre("Same players again (" + again + ")", CtButton.Style.PRIMARY, () -> ClientState.act("seat.again"));
					}
					centre("Add everyone online", again > 0 ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.act("addall"));
					// (Whoever adds a seat goes on with the seats: their buttons stay where this one was.)
					centre("Add Seat", CtButton.Style.NORMAL, () -> {
						seatsMode = true;
						ClientState.act("seat.add");
					});
				} else if (seatsMode) {
					centre("Add Seat", CtButton.Style.PRIMARY, () -> ClientState.act("seat.add"));
					centre("Shuffle Seats", CtButton.Style.NORMAL, () -> ClientState.act("seat.shuffle"));
					centre("Clear Empty", CtButton.Style.NORMAL, () -> ClientState.act("seat.clear"));
					centre("Clear All", CtButton.Style.DANGER, () -> ClientState.act("seat.clear", "all", true));
				}
			}
			case "first_night", "night" -> quick("Dawn", CtButton.Style.PRIMARY, () -> ClientState.act("next"));
			case "day" -> {
				List<String> deaths = ClientState.strings(s, "nightDeaths");
				List<String> revivals = ClientState.strings(s, "nightRevivals");
				// The day's next step is the one that stands out: the night's deaths while they are still to be shown,
				// then the nominations while the town is still talking, then dusk.
				boolean toShow = !(deaths.isEmpty() && revivals.isEmpty()) && !ClientState.bool(s, "nightDeathsShown");
				boolean talking = "discussion".equals(ClientState.str(ClientState.obj(s, "dayTimer"), "part", ""));
				if (toShow) {
					// Only someone back from the dead last night: the button says so.
					quick(deaths.isEmpty() ? "Show the revival" : "Show night deaths", CtButton.Style.PRIMARY, () -> ClientState.act("nightdeaths.show"));
				}
				if (talking) {
					quick("Start nominations", toShow ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.act("nominations"));
				}
				int marked = ClientState.integer(s, "aboutToDie", -1);
				quick(marked >= 0 ? "Dusk: execute " + seatName(marked) : "Dusk", toShow || talking ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY,
					() -> ClientState.act("next"));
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
			ClientState.act("end");
			return;
		}
		String left = hidden == 0 ? "The game result hasn't been shown on the table"
			: (hidden == 1 ? "One player hasn't" : hidden + " players haven't") + " been revealed, and won't be";
		minecraft.setScreenAndShow(new PickerScreen(this, "Close the game?", List.of(
			new PickerScreen.Option("close", "Close the game", left),
			new PickerScreen.Option("back", "Back to the reveal", "Nothing is closed")), way -> {
				if (way.id().equals("close")) {
					ClientState.act("end");
				}
			}));
	}

	/** After the game: how many players' characters haven't been shown to everyone yet. */
	private static long unrevealed(JsonObject s) {
		return ClientState.objects(s, "seats").stream()
			.filter(seat -> ClientState.obj(seat, "char") != null && !ClientState.bool(seat, "shownToAll") && !ClientState.bool(seat, "revealing")).count();
	}

	private static boolean ended() {
		return "ended".equals(ClientState.str(ClientState.state(), "phase", ""));
	}

	@Override
	protected String attention(JsonObject s) {
		StringBuilder b = new StringBuilder();
		JsonObject warning = ClientState.obj(s, "warning");
		if (warning != null) {
			b.append("w").append(ClientState.integer(warning, "id", 0));
		}
		if (ClientState.obj(s, "pendingWin") != null) {
			b.append("win");
		}
		if (ClientState.obj(s, "result") != null) {
			b.append("over");
		}
		JsonObject prompt = ClientState.obj(s, "prompt");
		if (prompt != null) {
			b.append("p").append(ClientState.integer(prompt, "seat", -1)).append(ClientState.str(prompt, "label", ""));
		}
		for (JsonObject info : ClientState.objects(s, "pendingInfo")) {
			b.append("i").append(ClientState.integer(info, "seat", -1)).append(ClientState.str(info, "text", ""));
		}
		for (JsonObject suggestion : ClientState.objects(s, "suggestions")) {
			b.append("s").append(ClientState.integer(suggestion, "id", 0));
		}
		// The step the night helper is on: something to do, even where the mod has nothing to work out for it.
		for (JsonObject step : ClientState.objects(s, "nightSheet")) {
			if (ClientState.bool(step, "current")) {
				b.append("n").append(ClientState.str(step, "key", ""));
			}
		}
		// (A vote is shown in the middle of the table, so it doesn't open the panel.)
		return b.toString();
	}

	/** By day: an ability a player has announced, open to be worked out. */
	private void promptSection(JsonObject s) {
		JsonObject prompt = ClientState.obj(s, "prompt");
		if (prompt == null) {
			targets.clear();
			chosenCharacter = null;
			targetsForPromptSeat = -1;
			return;
		}
		int seat = ClientState.integer(prompt, "seat", -1);
		if (seat != targetsForPromptSeat) {
			targets.clear();
			chosenCharacter = null;
			targetsForPromptSeat = seat;
		}
		heading(ClientState.str(prompt, "label", "Ability"));
		List<String> warnings = ClientState.strings(prompt, "warnings");
		if (!warnings.isEmpty()) {
			text(String.join(" · ", warnings), GOLD);
		}
		text(ClientState.str(prompt, "instruction", ""), GREY);
		int max = ClientState.integer(prompt, "max", 0);
		if (ClientState.bool(prompt, "automatic")) {
			if (max > 0) {
				text((ClientState.integer(prompt, "min", 0) == 0 ? "May pick " : "Picks ") + max
					+ (targets.isEmpty() ? "" : ": " + String.join(", ", targets.stream().map(GrimoireScreen::seatName).toList())), targets.isEmpty() ? GREY : WHITE);
			}
			mainButtons("Work it out", () -> ClientState.act("act", "seat", seat, "targets", List.copyOf(targets)),
				"Close", () -> ClientState.act("prompt.close"));
		} else {
			button("Close", () -> ClientState.act("prompt.close"));
		}
	}

	/** By day: true answers that wait to be sent. */
	private void infoSection(JsonObject s) {
		for (JsonObject item : ClientState.objects(s, "pendingInfo")) {
			int seat = ClientState.integer(item, "seat", -1);
			heading(seatName(seat));
			answer(item, seat);
		}
	}

	private static final int ANSWER = 0xFFE0B0FF;
	private static final int ASLEEP = 0xFF707070;

	/**
	 * The night helper. On top, the step of tonight's order it is on: who, the answer or what is still needed, and
	 * the one thing to do next as its first button. Under it the whole night, a line a step, to turn to any of them.
	 * It names players and answers; it doesn't say how a character works. Nothing is told to a player, and nothing
	 * changes in the grimoire, but by a button here.
	 */
	private void tonightSection(JsonObject s) {
		List<JsonObject> steps = ClientState.objects(s, "nightSheet").stream()
			.filter(step -> !Set.of("dusk", "dawn").contains(ClientState.str(step, "kind", ""))).toList();
		JsonObject prompt = ClientState.obj(s, "prompt");
		int promptSeat = prompt == null ? -1 : ClientState.integer(prompt, "seat", -1);
		if (promptSeat != targetsForPromptSeat) {
			targets.clear();
			chosenCharacter = null;
			targetsForPromptSeat = promptSeat;
		}
		JsonObject current = steps.stream().filter(step -> ClientState.bool(step, "current")).findFirst().orElse(null);
		int currentSeat = current == null ? -1 : ClientState.integer(current, "seat", -1);
		if (current != null) {
			currentStep(s, current, prompt);
		} else {
			heading("Tonight");
			text(steps.isEmpty() ? "Nobody wakes tonight." : "Everyone has been seen to.", GREY);
		}
		// An answer worked out for someone the helper isn't on: still the Storyteller's to send, or to leave.
		for (JsonObject info : ClientState.objects(s, "pendingInfo")) {
			int seat = ClientState.integer(info, "seat", -1);
			if (seat != currentSeat) {
				heading(seatName(seat));
				answer(info, seat);
			}
		}
		gap(6);
		for (JsonObject step : steps) {
			boolean here = ClientState.bool(step, "current");
			boolean done = ClientState.bool(step, "done");
			boolean wakes = ClientState.bool(step, "wakes");
			String why = ClientState.str(step, "why", "");
			String key = ClientState.str(step, "key", "");
			listRow((done ? "✓ " : here ? "▶ " : "· ") + ClientState.str(step, "label", "") + (wakes || why.isEmpty() ? "" : " · " + why),
				here ? GOLD : done ? GREY : wakes ? WHITE : ASLEEP, () -> ClientState.act("night.go", "key", key));
		}
		if (nightMain != null && nightMain != CLICK_ONLY) {
			gap(2);
			text("Space: the first button", ASLEEP);
		}
	}

	/** The step the night helper is on. */
	private void currentStep(JsonObject s, JsonObject step, JsonObject prompt) {
		String kind = ClientState.str(step, "kind", "");
		String key = ClientState.str(step, "key", "");
		int seat = ClientState.integer(step, "seat", -1);
		Runnable skip = () -> ClientState.act("night.done", "key", key, "done", true);
		heading("▶ " + ClientState.str(step, "label", ""));
		if (kind.equals("minion_info") || kind.equals("demon_info")) {
			stepButtons("Give", () -> ClientState.act(kind.equals("minion_info") ? "minioninfo" : "demoninfo"), "Skip", skip);
			return;
		}
		JsonObject info = ClientState.objects(s, "pendingInfo").stream().filter(i -> ClientState.integer(i, "seat", -1) == seat).findFirst().orElse(null);
		boolean mine = prompt != null && ClientState.integer(prompt, "seat", -1) == seat && ClientState.bool(prompt, "automatic");
		if (info != null) {
			boolean first = nightMain == null;
			if (first) {
				nightMain = () -> ClientState.act("sendinfo", "seat", seat);
			}
			answer(info, seat, first);
		} else if (mine) {
			List<String> warnings = ClientState.strings(prompt, "warnings");
			if (!warnings.isEmpty()) {
				text(String.join(" · ", warnings), GOLD);
			}
			text(ClientState.str(prompt, "instruction", ""), GREY);
			int min = ClientState.integer(prompt, "min", 0);
			int max = ClientState.integer(prompt, "max", 0);
			int characters = ClientState.integer(prompt, "characters", 0);
			// (Asked of the player, unless the choice is one the Storyteller enters: what a dead player chose aloud, say.)
			boolean asks = !prompt.has("ask") || ClientState.bool(prompt, "ask");
			if (max > 0 || characters > 0) {
				// Their choice: what they answer with on their card is taken as it; or click the players in the circle.
				List<String> chosen = new ArrayList<>(targets.stream().map(GrimoireScreen::seatName).toList());
				if (chosenCharacter != null) {
					chosen.add(characterName(chosenCharacter));
				}
				text(choiceLine(min, max, characters, asks) + (chosen.isEmpty() ? "" : ": " + String.join(", ", chosen)), chosen.isEmpty() ? GREY : WHITE);
				Runnable ask = () -> ClientState.act("card", "seat", seat, "card", min == 0 ? "use_your_ability" : "make_a_choice", "items", new com.google.gson.JsonArray());
				Runnable work = () -> ClientState.act("act", "seat", seat, "targets", List.copyOf(targets), "characters", chosenCharacters());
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
				stepButtons("Work it out", () -> ClientState.act("act", "seat", seat, "targets", List.of()), "Card…", () -> openCard(seat));
			}
		} else {
			// A character the Storyteller runs by hand.
			mainButtons("Card…", () -> openCard(seat), "Done", skip);
			button("Go to them", () -> ClientState.act("tp", "seat", seat));
			return;
		}
		buttons("Go to them", () -> ClientState.act("tp", "seat", seat), "Skip", skip);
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

	/** The cards that ask a player for a choice. */
	private static final Set<String> ASKING_CARDS = Set.of("make_a_choice", "use_your_ability");

	/** Whether the last card between the Storyteller and this player tonight is a question they haven't answered. */
	private boolean waitingForAnswer(int seat) {
		List<JsonObject> exchange = ClientState.objects(seatJson(seat), "exchange");
		if (exchange.isEmpty()) {
			return false;
		}
		JsonObject last = exchange.getLast();
		return !"player".equals(ClientState.str(last, "from", "")) && ASKING_CARDS.contains(ClientState.str(last, "card", ""));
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
		for (JsonObject c : ClientState.objects(ClientState.state(), "characters")) {
			if (id.equals(ClientState.str(c, "id", ""))) {
				return ClientState.str(c, "name", id);
			}
		}
		return id;
	}

	/** Whether they have been asked tonight, and what they last answered: under their choice, while it is awaited. */
	private void asked(int seat) {
		List<JsonObject> exchange = ClientState.objects(seatJson(seat), "exchange");
		if (exchange.isEmpty()) {
			return;
		}
		JsonObject last = exchange.getLast();
		if ("player".equals(ClientState.str(last, "from", ""))) {
			text("Answered: " + String.join(", ", ClientState.objects(last, "items").stream().map(i -> ClientState.str(i, "label", "")).toList()), WHITE);
		} else if (waitingForAnswer(seat)) {
			text("Asked, no answer yet", GREY);
		}
	}

	/** A true answer that waits to be sent: what may change it in a few words, the answer, and Send (or something else). */
	private void answer(JsonObject info, int seat) {
		answer(info, seat, true);
	}

	/** {@code first}: its Send is the first button (the one the space bar presses); otherwise an ordinary one. */
	private void answer(JsonObject info, int seat, boolean first) {
		List<String> caveats = ClientState.strings(info, "caveats");
		if (!caveats.isEmpty()) {
			text(String.join(" · ", caveats), GOLD);
		}
		String brief = ClientState.str(info, "brief", ClientState.str(info, "text", ""));
		// The answer is the thing to read: large, unless it is a sentence (more than two lines of it, written large).
		if (font.width(brief) <= panelWidth()) {
			bigText(brief, ANSWER);
		} else {
			text(brief, ANSWER);
		}
		List<JsonObject> parts = ClientState.objects(info, "parts");
		if (parts.stream().anyMatch(part -> "grimoire".equals(ClientState.str(part, "kind", "")))) {
			// The Grimoire itself (the Spy): it opens on their screen. Anything else is a night card of the Storyteller's own.
			mainButtons("Show", () -> ClientState.act("sendinfo", "seat", seat), "Other…", () -> openCard(seat));
			return;
		}
		Runnable other = () -> minecraft.setScreenAndShow(parts.isEmpty()
			? new TextScreen(this, "Tell " + seatName(seat), "What they learn", brief, t -> ClientState.act("tell", "seat", seat, "text", t))
			: NightCardScreen.forStoryteller(this, seat, "you_learn", parts));
		if (first) {
			mainButtons("Send", () -> ClientState.act("sendinfo", "seat", seat), "Other…", other);
		} else {
			buttons("Send", () -> ClientState.act("sendinfo", "seat", seat), "Other…", other);
		}
	}

	private void suggestionSection(JsonObject s) {
		List<JsonObject> suggestions = ClientState.objects(s, "suggestions");
		if (suggestions.isEmpty()) {
			return;
		}
		heading("To apply");
		String phase = ClientState.str(s, "phase", "");
		boolean night = phase.equals("night") || phase.equals("first_night");
		for (JsonObject suggestion : suggestions) {
			int id = ClientState.integer(suggestion, "id", 0);
			text(capital(ClientState.str(suggestion, "text", "")), WHITE);
			Runnable apply = () -> ClientState.act("apply", "id", id);
			if (night && nightMain == null) {
				// In the night this comes before the step below it (a later answer may depend on it): it is the first
				// button, and the space bar's. Unless it ends the game: that is too much for a key pressed once too
				// often, so the space bar waits there until it has been clicked, or dismissed.
				boolean ends = ClientState.bool(suggestion, "ends");
				nightMain = ends ? CLICK_ONLY : apply;
				mainButtons("Apply", apply, "Dismiss", () -> ClientState.act("dismiss", "id", id));
				if (ends) {
					text("Space won't end the game: click Apply", ASLEEP);
				}
			} else {
				buttons("Apply", apply, "Dismiss", () -> ClientState.act("dismiss", "id", id));
			}
		}
	}

	private void voteSection(JsonObject s) {
		JsonObject vote = ClientState.obj(s, "vote");
		if (vote == null) {
			return;
		}
		boolean exile = "exile".equals(ClientState.str(vote, "kind", ""));
		heading(exile ? "Exile vote" : "Vote");
		text(seatName(ClientState.integer(vote, "nominator", -1)) + (exile ? " calls for the exile of " : " nominated ")
			+ seatName(ClientState.integer(vote, "nominee", -1)) + ".", WHITE);
		text(handsUp(ClientState.ints(vote, "hands").size()) + ", " + ClientState.integer(s, "threshold", 0) + " needed.", GREY);
		JsonObject clock = ClientState.obj(vote, "clock");

		if (clock != null) {
			int countdown = ClientState.integer(clock, "countdown", 0);
			text(countdown > 0 ? "Counting down: " + countdown : "The clock is at " + seatName(ClientState.integer(clock, "to", -1)) + ".", GOLD);
		}
	}

	private void selectedSection(JsonObject s, String phase) {
		if (mode == Mode.EXILE) {
			heading("Exile call");
			text("Click the player " + seatName(modeFrom) + " wants exiled.", WHITE);
			button("Cancel", () -> {
				mode = Mode.NORMAL;
				rebuildWidgets();
			});
			return;
		}
		if (selectedSeat == null || seatJson(selectedSeat) == null) {
			return;
		}
		int id = selectedSeat;
		JsonObject seat = seatJson(id);
		JsonObject character = ClientState.obj(seat, "char");
		JsonObject believes = ClientState.obj(seat, "believes");
		heading(ClientState.str(seat, "name", "?"));
		icon(character, ClientState.str(seat, "team", null));
		text((character == null ? "No character" : ClientState.str(character, "name", "?"))
			+ (believes == null ? "" : " (believes " + ClientState.str(believes, "name", "?") + ")")
			+ (ClientState.str(seat, "team", null) == null ? "" : ", " + ClientState.str(seat, "team", "")), WHITE);
		if (character != null) {
			text(ClientState.str(character, "ability", ""), GREY);
		}
		// A change the Storyteller made that the player hasn't been told of.
		String thinks = ClientState.str(seat, "thinksTeam", null);
		if (believes != null || (thinks != null && !thinks.equals(ClientState.str(seat, "team", thinks)))) {
			text("Not told yet" + (thinks == null || thinks.equals(ClientState.str(seat, "team", thinks)) ? "" : ": they think they are " + thinks) + ".", GOLD);
			button("Tell them who they are", () -> ClientState.act("reveal", "seat", id));
		}
		// Their seat's home (where whoever sits there is sent) and its door (walking through it at night is its private
		// voice group). They are the seat's, by its number: the Town screen sets them.
		int number = ClientState.objects(ClientState.state(), "seats").indexOf(seat) + 1;
		text("Seat " + number + "'s home: " + (ClientState.bool(seat, "home") ? "set" : "not set") + ".  Door: "
			+ (ClientState.bool(seat, "door") ? "set" : "not set") + ".", GREY);
		String inside = ClientState.str(seat, "inside", null);
		if (inside != null) {
			text("Inside " + placeName(inside) + ".", 0xFFC8C8FF);
		}
		if (ClientState.bool(seat, "hand")) {
			text("✋ Their hand is up.", GOLD);
			button("Lower their hand", () -> ClientState.act("hand.lower", "seat", id));
		}
		for (JsonObject token : ClientState.objects(seat, "tokens")) {
			int tokenId = ClientState.integer(token, "id", 0);
			boolean isPublic = ClientState.bool(token, "public");
			text("Token: " + ClientState.str(token, "label", "") + (isPublic ? " (public)" : ""), 0xFFC8C8FF);
			buttons(isPublic ? "Make private" : "Make public", () -> ClientState.act("token.public", "id", tokenId, "public", !isPublic),
				"Remove", () -> ClientState.act("token.remove", "id", tokenId));
		}
	}

	/** Who has a hand up to speak (outside a vote): the Storyteller sees it at the top of the drawer. */
	private void handsSection(JsonObject s) {
		List<String> up = ClientState.objects(s, "seats").stream().filter(seat -> ClientState.bool(seat, "hand"))
			.map(seat -> ClientState.str(seat, "name", "?")).toList();
		if (!up.isEmpty()) {
			text("✋ Hand up: " + String.join(", ", up), GOLD);
		}
	}

	/** By day with no vote open, a second click on another player records a nomination. */
	private static boolean canNominate(String phase) {
		return phase.equals("day") && ClientState.obj(ClientState.state(), "vote") == null;
	}

	// ------------------------------------------------------------ the seat menu

	@Override
	protected void seatMenu(JsonObject seat, CtMenu m) {
		int id = ClientState.integer(seat, "id", -1);
		String phase = ClientState.str(ClientState.state(), "phase", "setup");
		boolean setup = phase.equals("setup");
		boolean night = phase.equals("first_night") || phase.equals("night");
		boolean day = phase.equals("day");
		boolean alive = ClientState.bool(seat, "alive");
		String team = ClientState.str(seat, "team", "good");

		if (ClientState.bool(seat, "empty")) {
			// Nobody sits here: only what can be done with a seat. (There is nobody to follow, tell or go to.)
			m.heading("Empty seat");
			m.add("Seat a player here…", () -> pickNewcomer("Who takes " + seatName(id) + "?",
				n -> ClientState.act("substitute", "seat", id, "player", n)));
			if (setup) {
				m.add("Change character…", () -> pickCharacter("Character for " + seatName(id), c -> ClientState.act("assign", "seat", id, "character", c)));
			}
			m.add("Town: seats, homes, doors… (3)", () -> minecraft.setScreenAndShow(new TownScreen(this)));
			if (setup) {
				m.danger("Remove from game", () -> {
					ClientState.act("remove", "seat", id);
					selectedSeat = null;
				});
			}
			return;
		}

		m.heading("Character");
		m.add("Change character…", () -> pickCharacter("Character for " + seatName(id), c -> ClientState.act("assign", "seat", id, "character", c)));
		m.add("Make " + ("evil".equals(team) ? "good" : "evil"),
			() -> ClientState.act("team", "seat", id, "team", "evil".equals(team) ? "good" : "evil"));
		if (!setup) {
			m.heading(night ? "Tonight" : day ? "Today" : "Game");
			if (night) {
				if (ClientState.bool(seat, "awake")) {
					m.add("Put to sleep", () -> ClientState.act("sleep", "seat", id));
				} else {
					m.add("Wake", () -> ClientState.act("wake", "seat", id));
				}
				m.add("Their ability tonight", () -> ClientState.act("prompt", "seat", id));
			}
			m.add("Night card…", () -> openCard(id));
			if (day) {
				m.add("Day ability…", () -> ClientState.act("prompt", "seat", id));
				m.add("Nominates themselves", () -> ClientState.act("nominate", "nominator", id, "nominee", id));
				m.add("Calls for an exile…", () -> startMode(Mode.EXILE, id));
			}
			if (day) {
				// The count of a vote marks by the rules; this is for when you decide otherwise.
				if (ClientState.integer(ClientState.state(), "aboutToDie", -1) == id) {
					m.add("Clear the mark", () -> ClientState.act("mark"));
				} else {
					m.add("Mark for execution", () -> ClientState.act("mark", "seat", id));
				}
			}
			m.danger("Execute (dies)", () -> ClientState.act("execute", "seat", id));
			m.add("Execute (survives)", () -> ClientState.act("execute", "seat", id, "survives", true));
			if (alive) {
				m.danger("Kill", () -> killFromMenu(id, night));
			} else {
				m.add("Revive", () -> ClientState.act("revive", "seat", id));
				if (ClientState.bool(seat, "ghost")) {
					m.add("Remove vote token", () -> ClientState.act("ghostvote.take", "seat", id));
				} else {
					m.add("Give back vote token", () -> ClientState.act("ghostvote.give", "seat", id));
				}
			}
		}
		m.heading("Player");
		m.add(ClientState.integer(ClientState.state(), "following", -1) == id ? "Stop following" : "Follow",
			() -> ClientState.act("follow", "seat", id));
		m.add("Tell…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Tell " + seatName(id), "Private message", "",
			t -> ClientState.act("tell", "seat", id, "text", t))));
		grimoireItem(seat, m);
		m.add("Teleport to them", () -> ClientState.act("tp", "seat", id));
		// The seat's place, home spot and door belong to the seat (by its number), not to who sits in it: the Town screen.
		m.add("Town: seats, homes, doors… (3)", () -> minecraft.setScreenAndShow(new TownScreen(this)));
		if (ClientState.bool(ClientState.state(), "voice")) {
			m.add("Join their voice group", () -> ClientState.act("voice.join", "seat", id));
			m.add("Let someone into their group…", () -> pickVisitor(id));
		}
		m.add("Substitute…", () -> pickNewcomer("Who takes " + seatName(id) + "'s seat?",
			n -> ClientState.act("substitute", "seat", id, "player", n)));
		if (ClientState.str(seat, "traveller", null) != null && !setup) {
			m.add("Traveller leaves", () -> ClientState.act("leave", "seat", id));
		}
		if (setup) {
			m.danger("Remove from game", () -> {
				ClientState.act("remove", "seat", id);
				selectedSeat = null;
			});
		}
	}

	/** Chooses a player to put into {@code host}'s voice group (a visit at night, say). */
	private void pickVisitor(int host) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "seats").stream()
			.filter(seat -> ClientState.integer(seat, "id", -1) != host)
			.map(seat -> new PickerScreen.Option(String.valueOf(ClientState.integer(seat, "id", -1)), ClientState.str(seat, "name", "?"),
				"Puts them in " + seatName(host) + "'s voice group", ClientState.obj(seat, "char")))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "Who joins " + seatName(host) + "'s voice group?", options,
			o -> ClientState.act("voice.bring", "seat", Integer.parseInt(o.id()), "to", host)));
	}

	private void killFromMenu(int id, boolean night) {
		if (night) {
			pickDeath(id);
		} else {
			ClientState.act("kill", "seat", id);
		}
	}

	/** Words in a reminder token that say how someone died: "Dead", "Killed", "Died today"... */
	private static final java.util.regex.Pattern DEATH = java.util.regex.Pattern.compile("(?i)\\b(dead|died|dies|kill|killed|death)\\b");

	/**
	 * At night, putting the shroud on asks how the player died: the "dead" and "killed" reminder tokens of the
	 * characters in play (an Imp's "Dead", a Gossip's "Dead"...). The token is placed and the player killed.
	 * The Storyteller can also kill without a token.
	 */
	private void pickDeath(int seat) {
		List<PickerScreen.Option> options = new ArrayList<>();
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (JsonObject c : charactersInPlay()) {
			String source = ClientState.str(c, "id", "");
			for (String label : ClientState.strings(c, "reminders")) {
				if (DEATH.matcher(label).find() && seen.add(source + "|" + label)) {
					options.add(new PickerScreen.Option(source + "|" + label, label,
						"From the " + ClientState.str(c, "name", source), null, source));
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
			ClientState.act("kill", "seat", seat);
		}));
	}

	/** Every seat's true and believed character, and the Fabled and Loric in play. */
	private static List<JsonObject> charactersInPlay() {
		JsonObject s = ClientState.state();
		List<JsonObject> inPlay = new ArrayList<>();
		for (JsonObject other : ClientState.objects(s, "seats")) {
			for (String key : List.of("char", "believes")) {
				JsonObject c = ClientState.obj(other, key);
				if (c != null) {
					inPlay.add(c);
				}
			}
		}
		inPlay.addAll(ClientState.objects(s, "fabled"));
		return inPlay;
	}

	/**
	 * The cog's menu: everything about the game as a whole. (What needs doing right now, and the selected player, are in
	 * the INFO panel.)
	 */
	@Override
	protected void cogMenu(CtMenu m) {
		JsonObject s = ClientState.state();
		String phase = ClientState.str(s, "phase", "setup");
		boolean setup = phase.equals("setup");
		boolean playing = !setup && !phase.equals("ended");
		// Three pages, as the app's menu: a new game, during the game, and the app (here, the server's settings).
		m.page("New game", "+");
		if (setup) {
			m.add("Gather your players", "1", this::toggleSeatsMode);
			m.add("Select edition", "2", () -> minecraft.setScreenAndShow(new EditionScreen(this)));
		}
		// The circle, each seat's place, home spot and door, and the public places: all in one screen, kept with the world.
		m.add("The town: seats, homes, doors…", "3", () -> minecraft.setScreenAndShow(new TownScreen(this)));
		if (!phase.equals("ended")) {
			m.add("Add Fabled or Loric", "4", this::pickFabled);
		}
		if (setup) {
			m.add("Select characters", "5", () -> minecraft.setScreenAndShow(new CharactersScreen(this)));
			m.add("Choose script…", () -> {
				List<PickerScreen.Option> options = ClientState.objects(s, "scripts").stream()
					.map(o -> new PickerScreen.Option(ClientState.str(o, "key", ""), ClientState.str(o, "name", ""), null)).toList();
				minecraft.setScreenAndShow(new PickerScreen(this, "Script", options, o -> ClientState.act("script", "script", o.id())));
			});
			m.add("Add everyone online", () -> ClientState.act("addall"));
			m.add("Add player…", () -> pickNewcomer("Add a player", n -> ClientState.act("add", "player", n)));
			m.add("Deal characters", () -> ClientState.act("deal"));
			m.add("Demon bluffs…", this::pickBluffs);
		}
		if (setup || playing) {
			m.add("Add Traveller…", this::addTraveller);
		}
		if (playing) {
			// As in the app: ending a game is revealing its grimoire, and that asks who won.
			m.add("Reveal Grimoire", this::endGame);
		}
		m.danger("Close the game", phase.equals("ended") || setup ? () -> ClientState.act("end") : this::closeGame);

		m.page("During game", "☾");
		if (phase.equals("day") || phase.equals("night") || phase.equals("first_night")) {
			m.add(phase.equals("day") ? "Go to the night" : "Go to the day", "N", () -> ClientState.act("next"));
		}
		m.add("Character sheet", "C", () -> openSheet("characters"));
		m.add("Night order sheet", "O", () -> openSheet(phase.equals("first_night") || setup ? "first" : "other"));
		if (phase.equals("first_night")) {
			m.add("Give Minion info", () -> ClientState.act("minioninfo"));
			m.add("Give Demon info", () -> ClientState.act("demoninfo"));
			m.add("Demon bluffs…", this::pickBluffs);
		}
		if (phase.equals("first_night") || phase.equals("night")) {
			m.add("Night order to chat", () -> ClientState.act("night.chat"));
		}
		if (phase.equals("day")) {
			m.add("Set timer…", "Z", this::setTime);
			m.add("Timer name…", () -> minecraft.setScreenAndShow(new TextScreen(this,
				"The timer's name (blank for the usual one)", "Shown over the timer at the top of the screen", "",
				name -> ClientState.act("timer.name", "name", name))));
			if (!ClientState.strings(s, "nightDeaths").isEmpty()) {
				m.add("Show night deaths again", () -> ClientState.act("nightdeaths.show"));
			} else if (!ClientState.strings(s, "nightRevivals").isEmpty()) {
				m.add("Show the revival again", () -> ClientState.act("nightdeaths.show"));
			}
		}
		if (!setup) {
			m.add("Announce…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Announce to everyone", "Announcement", "",
				t -> ClientState.act("announce", "text", t))));
		}
		m.add("Recall to the town square", "R", () -> ClientState.act("everyone.square"));
		m.add("Everyone home", () -> ClientState.act("everyone.home"));
		m.add("Seats on circle", () -> ClientState.act("place.auto"));

		m.page("Server", "⚙");
		m.add("Settings", "Q", () -> SettingsScreen.open(this));
		m.add("Reload config files", () -> ClientState.act("reload"));
		if (ClientState.bool(s, "voice")) {
			m.add("Leave my voice group", () -> ClientState.act("voice.leave"));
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
				ClientState.act("win.declare", "team", way.id());
			}
		}));
	}

	/** Closing a game that is being played, with no winner and no reveal: it asks first. */
	private void closeGame() {
		minecraft.setScreenAndShow(new PickerScreen(this, "Close the game?", List.of(
			new PickerScreen.Option("close", "Close the game", "No winner, and nobody is revealed"),
			new PickerScreen.Option("back", "Cancel", "The game goes on")), way -> {
				if (way.id().equals("close")) {
					ClientState.act("end");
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
		JsonObject seat = seatJson(seatId);
		if (seat != null) {
			selectedSeat = seatId;
			openShortMenu(seat, ClientState.str(ClientState.state(), "phase", "setup"));
		}
	}

	private void toggleSeatsMode() {
		seatsMode = !seatsMode;
		rebuildWidgets();
	}

	private static boolean inSetup() {
		return "setup".equals(ClientState.str(ClientState.state(), "phase", "setup"));
	}

	@Override
	protected boolean canMoveSeats() {
		return seatsMode && inSetup();
	}

	@Override
	protected void seatMoved(int seatId, int toIndex) {
		ClientState.act("seat.move", "seat", seatId, "index", toIndex);
	}

	@Override
	protected void seatRemoved(int seatId) {
		ClientState.act("remove", "seat", seatId);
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
		String phase = ClientState.str(ClientState.state(), "phase", "setup");
		boolean setup = phase.equals("setup");
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_SPACE && nightMain != null && (phase.equals("night") || phase.equals("first_night"))) {
			// The space bar is the first button of the step the night helper is on: Send, Ask, Work it out, Give.
			// (Nothing, while what waits first would end the game.)
			nightMain.run();
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_C) {
			if (EdgeTabs.rightOpen().equals("characters")) {
				EdgeTabs.closeRight();
				rebuildWidgets();
			} else {
				openSheet("characters");
			}
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_O) {
			// The first night's order before and during it; every other time, the other nights' (as the cog menu has it).
			String night = phase.equals("first_night") || setup ? "first" : "other";
			if (EdgeTabs.rightOpen().equals(night)) {
				EdgeTabs.closeRight();
				rebuildWidgets();
			} else {
				openSheet(night);
			}
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_Q) {
			SettingsScreen.open(this);
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_R) {
			ClientState.act("everyone.square");
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_Z && phase.equals("day")) {
			setTime();
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_4 && !phase.equals("ended")) {
			pickFabled();
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_3) {
			// The town: the circle, each seat's place, home spot and door, and the public places.
			minecraft.setScreenAndShow(new TownScreen(this));
			return true;
		}
		if (setup && key == com.mojang.blaze3d.platform.InputConstants.KEY_1) {
			toggleSeatsMode();
			return true;
		}
		if (setup && key == com.mojang.blaze3d.platform.InputConstants.KEY_2) {
			minecraft.setScreenAndShow(new EditionScreen(this));
			return true;
		}
		if (setup && key == com.mojang.blaze3d.platform.InputConstants.KEY_5) {
			minecraft.setScreenAndShow(new CharactersScreen(this));
			return true;
		}
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_N && (phase.equals("day") || phase.equals("night") || phase.equals("first_night"))
			&& ClientState.obj(ClientState.state(), "vote") == null) {
			ClientState.act("next");
			return true;
		}
		return false;
	}

	// ----------------------------------------------------------- what the edge tabs ask

	@Override
	boolean canAddNpc() {
		return !"ended".equals(ClientState.str(ClientState.state(), "phase", ""));
	}

	@Override
	void addNpc() {
		pickFabled();
	}

	@Override
	void npcClicked(JsonObject npc) {
		String name = ClientState.str(npc, "name", "?");
		dev.clocktower.client.ui.CtMenu m = new dev.clocktower.client.ui.CtMenu(name);
		m.danger("Remove from the game", () -> ClientState.act("fabled.remove", "character", ClientState.str(npc, "id", "")));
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
	JsonObject bluffAt(int slot) {
		List<JsonObject> bluffs = ClientState.objects(ClientState.state(), "bluffs");
		return slot < bluffs.size() ? bluffs.get(slot) : null;
	}

	/** A bluff place was clicked: choose a good character for it, or (right click) take it out. */
	@Override
	void bluffClicked(int slot, boolean clear) {
		List<String> now = new ArrayList<>(ClientState.objects(ClientState.state(), "bluffs").stream().map(c -> ClientState.str(c, "id", "")).toList());
		if (clear) {
			if (slot < now.size()) {
				now.remove(slot);
				ClientState.act("bluffs", "characters", now);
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
			ClientState.act("bluffs", "characters", now);
		}));
	}

	/** A line of tonight's order was clicked: what can be done for its players, or for Minion and Demon info. */
	@Override
	void nightRowMenu(List<JsonObject> steps, CtMenu m) {
		for (JsonObject step : steps) {
			String kind = ClientState.str(step, "kind", "");
			int seat = ClientState.integer(step, "seat", -1);
			boolean done = ClientState.bool(step, "done");
			String key = kind + ":" + seat;
			if (kind.equals("character") && seat >= 0) {
				m.heading(seatName(seat));
				m.add("Night card…", () -> openCard(seat));
				m.add("Their ability tonight", () -> ClientState.act("prompt", "seat", seat));
				m.add("Teleport to them", () -> ClientState.act("tp", "seat", seat));
			} else if (kind.equals("minion_info")) {
				m.add("Give Minion info", () -> ClientState.act("minioninfo"));
			} else if (kind.equals("demon_info")) {
				m.add("Give Demon info", () -> ClientState.act("demoninfo"));
			}
			m.add(done ? "Not done yet" : "Done", () -> ClientState.act("night.done", "key", key, "done", !done));
		}
	}

	// ----------------------------------------------------------- pickers

	private static final Set<String> ADDED_TO_GAME = Set.of("fabled", "loric");

	/**
	 * Characters a player can have: everything except Fabled and Loric. The Travellers are in a tab of their own,
	 * apart from the characters that are dealt.
	 */
	void pickCharacter(String title, java.util.function.Consumer<String> onPick) {
		pickCharacter(title, false, onPick);
	}

	/** {@code fabled}: the characters that are added to the game instead, the Fabled in one tab and the Loric in another. */
	private void pickCharacter(String title, boolean fabled, java.util.function.Consumer<String> onPick) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> ADDED_TO_GAME.contains(ClientState.str(c, "type", "")) == fabled)
			.map(c -> PickerScreen.Option.character(c, capital(ClientState.str(c, "type", "")) + ": " + ClientState.str(c, "ability", "")))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, title, options, o -> onPick.accept(o.id())));
	}

	private static String names(List<JsonObject> characters) {
		return String.join(", ", characters.stream().map(c -> ClientState.str(c, "name", "?")).toList());
	}

	void pickFabled() {
		pickCharacter("Add a Fabled or Loric", true, c -> ClientState.act("fabled", "character", c));
	}

	/** Asks for an online player, a Traveller character and an alignment, then adds them to the circle. */
	private void addTraveller() {
		List<PickerScreen.Option> travellers = ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> "traveller".equals(ClientState.str(c, "type", "")))
			.map(c -> new PickerScreen.Option(ClientState.str(c, "id", ""), ClientState.str(c, "name", ""), ClientState.str(c, "ability", ""), c))
			.toList();
		if (travellers.isEmpty()) {
			ClientState.log("error", "This script has no Traveller characters.");
			return;
		}
		List<PickerScreen.Option> teams = List.of(new PickerScreen.Option("good", "Good", null), new PickerScreen.Option("evil", "Evil", null));
		pickNewcomer("Add a Traveller",
			name -> minecraft.setScreenAndShow(new PickerScreen(this, name + " travels as", travellers,
				character -> minecraft.setScreenAndShow(new PickerScreen(this, name + " the " + character.label() + " is", teams,
					team -> ClientState.act("traveller", "player", name, "character", character.id(), "team", team.id()))))));
	}

	/**
	 * Asks for a player who isn't in the game yet. Whoever is online without a seat is offered to choose from, with
	 * "Someone else…" to type a name; with nobody to offer, the name is typed.
	 */
	private void pickNewcomer(String title, java.util.function.Consumer<String> then) {
		Set<String> taken = new java.util.HashSet<>();
		if (minecraft.player != null) {
			taken.add(minecraft.player.getGameProfile().name().toLowerCase(java.util.Locale.ROOT));
		}
		for (JsonObject seat : ClientState.objects(ClientState.state(), "seats")) {
			if (!ClientState.bool(seat, "empty")) {
				taken.add(ClientState.str(seat, "name", "").toLowerCase(java.util.Locale.ROOT));
			}
		}
		List<PickerScreen.Option> options = new ArrayList<>();
		if (minecraft.getConnection() != null) {
			minecraft.getConnection().getOnlinePlayers().stream().map(info -> info.getProfile().name())
				.filter(name -> !taken.contains(name.toLowerCase(java.util.Locale.ROOT))).sorted(String.CASE_INSENSITIVE_ORDER)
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
	private static List<PickerScreen.Option> bluffOptions(java.util.Collection<String> chosen) {
		JsonObject s = ClientState.state();
		Set<String> inPlay = new java.util.HashSet<>();
		for (JsonObject seat : ClientState.objects(s, "seats")) {
			JsonObject character = ClientState.obj(seat, "char");
			if (character != null) {
				inPlay.add(ClientState.str(character, "id", ""));
			}
		}
		List<PickerScreen.Option> free = new ArrayList<>();
		List<PickerScreen.Option> played = new ArrayList<>();
		for (JsonObject c : ClientState.objects(s, "characters")) {
			String id = ClientState.str(c, "id", "");
			if (!Set.of("townsfolk", "outsider").contains(ClientState.str(c, "type", "")) || chosen.contains(id)) {
				continue;
			}
			boolean taken = inPlay.contains(id);
			(taken ? played : free).add(new PickerScreen.Option(id, ClientState.str(c, "name", ""), ClientState.str(c, "ability", ""), c, null,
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
				ClientState.act("bluffs", "characters", List.copyOf(pendingBluffs));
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
		JsonObject s = ClientState.state();
		List<JsonObject> everyone = new ArrayList<>(ClientState.objects(s, "bluffs"));
		everyone.addAll(ClientState.objects(s, "characters"));
		TokenPicker.open(this, "Token for " + seatName(seat), charactersInPlay(), everyone, (source, label) -> addToken(seat, source, label));
	}

	private static void addToken(int seat, String source, String label) {
		String effect = switch (label.toLowerCase(java.util.Locale.ROOT)) {
			case "poisoned" -> "poisoned";
			// (The Courtier's count down: "Drunk 3", "Drunk 2", "Drunk 1".)
			case "drunk", "drunk 3", "drunk 2", "drunk 1" -> "drunk";
			case "protected", "safe" -> "protected";
			// The Minstrel's: everyone else is drunk while it lies there.
			case "everyone is drunk" -> "others_drunk";
			default -> "none";
		};
		ClientState.act("token.add", "seat", seat, "label", label, "effect", effect, "source", source);
	}

	/** Asks how long is left of this part of the day: "5" (minutes), "2:30", or "0" for no limit. */
	private void setTime() {
		// Discussion has no timer until one is set here: the settings' discussion time is offered to begin with.
		JsonObject state = ClientState.state();
		boolean untimed = "discussion".equals(ClientState.str(ClientState.obj(state, "dayTimer"), "part", ""))
			&& ClientState.integer(ClientState.obj(state, "dayTimer"), "seconds", -1) < 0;
		int usual = ClientState.integer(ClientState.obj(ClientState.obj(state, "settings"), "day"), "discussionMinutes", -1);
		String offered = untimed && usual > 0 ? String.valueOf(usual) : "";
		minecraft.setScreenAndShow(new TextScreen(this, "Time left", "Minutes, e.g. 5 or 2:30 (0 = no limit)", offered, text -> {
			Integer seconds = parseTime(text);
			if (seconds == null) {
				ClientState.log("error", "\"" + text + "\" isn't a time. Use minutes like 5 or 2:30.");
			} else {
				ClientState.act("timer", "seconds", seconds);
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
	protected int seatColor(JsonObject seat) {
		String team = ClientState.str(seat, "team", null);
		return "good".equals(team) ? GOOD : "evil".equals(team) ? EVIL : NEUTRAL;
	}

	@Override
	protected int seatOutline(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		if (targets.contains(id)) {
			return 0xFF40FF40;
		}
		// A hand up to speak: a gold ring, until the Storyteller lowers it or a vote opens.
		if (ClientState.bool(seat, "hand")) {
			return 0xFFFFB020;
		}
		if (ended()) {
			return 0;
		}
		return ClientState.bool(seat, "awake") ? 0xFFFFFF40 : 0;
	}

	/** During the reveal a token lies face down until it has been shown to everyone, as in the app. */
	@Override
	protected boolean faceDown(JsonObject seat) {
		return ended() && ClientState.obj(seat, "char") != null && !ClientState.bool(seat, "shownToAll");
	}

	/** The Storyteller's mouse over a face-down token shows what it is. */
	@Override
	protected boolean peeks() {
		return true;
	}

	@Override
	protected String shownResult() {
		JsonObject result = ClientState.obj(ClientState.state(), "result");
		return result != null && ClientState.bool(result, "announced") ? ClientState.str(result, "team", null) : null;
	}

	@Override
	protected boolean hasSettingsGear() {
		return true;
	}

	@Override
	protected boolean canShroud() {
		String phase = ClientState.str(ClientState.state(), "phase", "setup");
		return !phase.equals("setup") && !phase.equals("ended");
	}

	/** Clicking a dead player's vote token takes it, or gives it back. */
	@Override
	protected boolean voteTokenClicked(JsonObject seat) {
		if (!canShroud()) {
			return false;
		}
		ClientState.act(ClientState.bool(seat, "ghost") ? "ghostvote.take" : "ghostvote.give", "seat", ClientState.integer(seat, "id", -1));
		return true;
	}

	@Override
	protected JsonObject seatCharacter(JsonObject seat) {
		return ClientState.obj(seat, "char");
	}

	@Override
	protected JsonObject seatSecondCharacter(JsonObject seat) {
		return ClientState.obj(seat, "believes");
	}

	@Override
	protected String seatTeam(JsonObject seat) {
		return ClientState.str(seat, "team", null);
	}

	@Override
	protected String seatLabel(JsonObject seat) {
		JsonObject c = ClientState.obj(seat, "char");
		JsonObject b = ClientState.obj(seat, "believes");
		String name = c == null ? "?" : ClientState.str(c, "name", "?");
		return b == null ? name : name + " (believes " + ClientState.str(b, "name", "?") + ")";
	}

	@Override
	protected List<String> seatHints(JsonObject seat, boolean onTop) {
		String phase = ClientState.str(ClientState.state(), "phase", "setup");
		int id = ClientState.integer(seat, "id", -1);
		List<String> hints = new ArrayList<>();
		if (ended()) {
			return List.of(ClientState.bool(seat, "shownToAll") ? "Everyone has been shown their character"
				: ClientState.bool(seat, "revealing") ? "Being revealed…" : "Click: reveal them to everyone");
		}
		if (pointedAt(seat)) {
			hints.add("Click: " + seatName(selectedSeat) + " nominates " + ClientState.str(seat, "name", "?"));
		} else if (onTop && canShroud()) {
			hints.add(ClientState.bool(seat, "alive") ? (phase.equals("day") ? "Click: shroud (kill)" : "Click: shroud (choose how they died)")
				: "Click: remove the shroud (revive)");
			hints.add("Shift-click: the same, silently (no show, nothing said)");
		} else {
			hints.add(phase.equals("day") ? "Click: character, alignment, nominate" : "Click: character and alignment" + (phase.equals("setup") ? "" : ", night card"));
		}
		hints.add("Right-click: everything else. Middle-click: follow");
		return hints;
	}

	@Override
	protected List<Chip> chipsFor(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		List<Chip> chips = new ArrayList<>();
		for (JsonObject t : ClientState.objects(seat, "tokens")) {
			boolean isPublic = ClientState.bool(t, "public");
			chips.add(new Chip("token", ClientState.integer(t, "id", 0), id, ClientState.str(t, "label", ""),
				isPublic ? 0xFF8A6A1A : 0xFF3A3A5A, ClientState.str(t, "source", ""), isPublic));
		}
		return chips;
	}

	@Override
	protected void seatClicked(JsonObject seat, boolean onTop) {
		int id = ClientState.integer(seat, "id", -1);
		JsonObject state = ClientState.state();
		String phase = ClientState.str(state, "phase", "setup");
		JsonObject prompt = ClientState.obj(state, "prompt");
		if (mode == Mode.EXILE) {
			ClientState.act("exile", "caller", modeFrom, "traveller", id);
			mode = Mode.NORMAL;
			return;
		}
		if (phase.equals("ended")) {
			// After the game a click on a player shows everyone who they were.
			if (!ClientState.bool(seat, "shownToAll") && !ClientState.bool(seat, "revealing")) {
				ClientState.act("show.character", "seat", id);
			}
			return;
		}
		if (pointedAt(seat)) {
			// Someone is picked up and this player carries the pointing hand: wherever on their token the click lands,
			// they are nominated (never shrouded by mistake).
			ClientState.act("nominate", "nominator", selectedSeat, "nominee", id);
			selectedSeat = null;
			return;
		}
		if (onTop && canShroud()) {
			// With Shift it is a correction: no show, nothing said to the town (and no question about how they died).
			if (!ClientState.bool(seat, "alive")) {
				ClientState.act("revive", "seat", id, "quiet", shiftHeld);
			} else if (shiftHeld) {
				ClientState.act("kill", "seat", id, "quiet", true);
			} else {
				killFromMenu(id, !phase.equals("day"));
			}
			return;
		}
		if (prompt != null && ClientState.bool(prompt, "automatic") && ClientState.integer(prompt, "max", 0) > 0) {
			if (targets.contains(id)) {
				targets.remove(Integer.valueOf(id));
			} else if (targets.size() < ClientState.integer(prompt, "max", 0)) {
				targets.add(id);
			}
			return;
		}
		if (selectedSeat != null && selectedSeat != id && canNominate(phase)) {
			ClientState.act("nominate", "nominator", selectedSeat, "nominee", id);
			selectedSeat = null;
			return;
		}
		selectedSeat = selectedSeat != null && selectedSeat == id ? null : id;
		if (selectedSeat != null) {
			openShortMenu(seat, phase);
		}
	}

	/**
	 * What a click on a player offers, as in the app: by day their character, their alignment and "Nominate Self"
	 * (clicking another player instead makes this one nominate them); at night their night card. A dead player's vote
	 * token can be taken or given back. Everything else about a player is on the right-click menu.
	 */
	private void openShortMenu(JsonObject seat, String phase) {
		int id = ClientState.integer(seat, "id", -1);
		String team = ClientState.str(seat, "team", "good");
		boolean night = phase.equals("first_night") || phase.equals("night");
		dev.clocktower.client.ui.CtMenu m = new dev.clocktower.client.ui.CtMenu(ClientState.str(seat, "name", "?"));
		if (night) {
			m.add("Night card…", () -> openCard(id));
		}
		m.add("Change Character", () -> pickCharacter("Character for " + seatName(id), c -> ClientState.act("assign", "seat", id, "character", c)));
		m.add("Change Alignment", () -> ClientState.act("team", "seat", id, "team", "evil".equals(team) ? "good" : "evil"));
		grimoireItem(seat, m);
		if (canNominate(phase)) {
			m.add("Nominate Self", () -> {
				ClientState.act("nominate", "nominator", id, "nominee", id);
				selectedSeat = null;
			});
		}
		if (!phase.equals("setup") && !ClientState.bool(seat, "alive")) {
			boolean ghost = ClientState.bool(seat, "ghost");
			m.add(ghost ? "Remove vote token" : "Give back vote token", () -> ClientState.act(ghost ? "ghostvote.take" : "ghostvote.give", "seat", id));
		}
		openMenuInTheMiddle(m);
	}

	/**
	 * Showing the Grimoire: only for a player whose character looks at it (the Spy, the Widow). They see it on their
	 * screen, as it is, until it is taken away or day comes.
	 */
	private static void grimoireItem(JsonObject seat, dev.clocktower.client.ui.CtMenu m) {
		int id = ClientState.integer(seat, "id", -1);
		if (ClientState.bool(seat, "grimoireShown")) {
			m.add("Take the Grimoire away", () -> ClientState.act("grimoire.show", "seat", id, "off", true));
		} else if (ClientState.bool(seat, "seesGrimoire") && !"setup".equals(ClientState.str(ClientState.state(), "phase", ""))) {
			m.add("Show the Grimoire", () -> ClientState.act("grimoire.show", "seat", id));
		}
	}

	/** Reminder tokens are added from the faint purple token on the inner side of a player's token. */
	@Override
	protected boolean canAddTokens(JsonObject seat) {
		return true;
	}

	@Override
	protected void addTokenClicked(JsonObject seat) {
		pickToken(ClientState.integer(seat, "id", -1));
	}

	/** While a player is picked up by day, the others carry a pointing hand: click one, and they are nominated. */
	@Override
	protected boolean pointedAt(JsonObject seat) {
		String phase = ClientState.str(ClientState.state(), "phase", "setup");
		return mode == Mode.NORMAL && selectedSeat != null && selectedSeat != ClientState.integer(seat, "id", -1) && canNominate(phase)
			&& ClientState.obj(ClientState.state(), "prompt") == null;
	}

	@Override
	protected void seatMiddleClicked(JsonObject seat) {
		ClientState.act("follow", "seat", ClientState.integer(seat, "id", -1));
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
		ClientState.act("token.move", "id", chip.id(), "seat", toSeat);
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
		if (shift) {
			ClientState.act("token.remove", "id", chip.id());
		} else {
			ClientState.act("token.public", "id", chip.id(), "public", !chip.isPublic());
		}
	}
}
