package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Storyteller's grimoire: every seat with its true character, believed
 * character, alignment and reminder tokens; the night sheet; and everything the
 * Storyteller decides (waking, cards, abilities, suggestions, votes, wins).
 *
 * <p>Click a seat to select it. Drag a token to another seat to move it;
 * right-click a token to make it public or private; shift-click to remove it.
 */
final class StorytellerScreen extends GrimoireScreen {
	private enum Mode { NORMAL, NOMINATE, EXILE }

	private Mode mode = Mode.NORMAL;
	private Integer modeFrom;
	private final List<Integer> targets = new ArrayList<>();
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
		text(centerText() + (ClientState.str(s, "script", null) == null ? "" : " — " + ClientState.str(s, "script", "")), GOLD);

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
		if (result != null) {
			heading("Game over");
			text(capital(ClientState.str(result, "team", "")) + " won. " + ClientState.str(result, "reason", ""), WHITE);
		}

		promptSection(s);
		infoSection(s);
		suggestionSection(s);
		voteSection(s);
		selectedSection(s, phase);
		globalSection(s, phase);
		nightSheetRows(s);
	}

	private void promptSection(JsonObject s) {
		JsonObject prompt = ClientState.obj(s, "prompt");
		if (prompt == null) {
			targets.clear();
			targetsForPromptSeat = -1;
			return;
		}
		int seat = ClientState.integer(prompt, "seat", -1);
		if (seat != targetsForPromptSeat) {
			targets.clear();
			targetsForPromptSeat = seat;
		}
		heading(ClientState.str(prompt, "label", "Ability"));
		text(ClientState.str(prompt, "instruction", ""), WHITE);
		ClientState.strings(prompt, "warnings").forEach(w -> text("⚠ " + w, GOLD));
		int max = ClientState.integer(prompt, "max", 0);
		if (ClientState.bool(prompt, "automatic")) {
			if (max > 0) {
				int min = ClientState.integer(prompt, "min", 0);
				text("Click players in the circle to choose them (" + targets.size() + " of " + (min == max ? max : min + "-" + max) + ").", GREY);
			}
			buttons("Work it out", () -> ClientState.act("act", "seat", seat, "targets", List.copyOf(targets)),
				"Close", () -> ClientState.act("prompt.close"));
		} else {
			button("Close", () -> ClientState.act("prompt.close"));
		}
	}

	private void infoSection(JsonObject s) {
		List<JsonObject> info = ClientState.objects(s, "pendingInfo");
		if (info.isEmpty()) {
			return;
		}
		heading("True information");
		for (JsonObject item : info) {
			int seat = ClientState.integer(item, "seat", -1);
			String text = ClientState.str(item, "text", "");
			text(seatName(seat) + ": " + text, 0xFFE0B0FF);
			buttons("Send this", () -> ClientState.act("sendinfo", "seat", seat),
				"Tell other…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Tell " + seatName(seat), "What they learn", text,
					t -> ClientState.act("tell", "seat", seat, "text", t))));
		}
	}

	private void suggestionSection(JsonObject s) {
		List<JsonObject> suggestions = ClientState.objects(s, "suggestions");
		if (suggestions.isEmpty()) {
			return;
		}
		heading("Suggestions (you decide)");
		for (JsonObject suggestion : suggestions) {
			int id = ClientState.integer(suggestion, "id", 0);
			text(ClientState.str(suggestion, "text", ""), WHITE);
			buttons("Apply", () -> ClientState.act("apply", "id", id), "Dismiss", () -> ClientState.act("dismiss", "id", id));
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
		text(ClientState.ints(vote, "hands").size() + " hands up, " + ClientState.integer(s, "threshold", 0) + " needed.", GREY);
		JsonObject clock = ClientState.obj(vote, "clock");
		if (clock == null) {
			text("Start the clock: after a countdown the hand goes clockwise from the player after the nominee, "
				+ "locking in each vote as it passes.", GREY);
			button("Start the clock", () -> ClientState.act("clock"));
			buttons("Count now", () -> ClientState.act("close"), "Cancel vote", () -> ClientState.act("cancel"));
		} else {
			int countdown = ClientState.integer(clock, "countdown", 0);
			text(countdown > 0 ? "Counting down: " + countdown : "The clock is at " + seatName(ClientState.integer(clock, "to", -1)) + ".", GOLD);
			button("Cancel vote", () -> ClientState.act("cancel"));
		}
	}

	private void selectedSection(JsonObject s, String phase) {
		if (mode != Mode.NORMAL) {
			heading(mode == Mode.NOMINATE ? "Nomination" : "Exile call");
			text("Click the player " + seatName(modeFrom) + (mode == Mode.NOMINATE ? " nominates." : " wants exiled."), WHITE);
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
		text((character == null ? "No character" : ClientState.str(character, "name", "?"))
			+ (believes == null ? "" : " (believes " + ClientState.str(believes, "name", "?") + ")")
			+ (ClientState.str(seat, "team", null) == null ? "" : ", " + ClientState.str(seat, "team", "")), WHITE);
		if (character != null) {
			text(ClientState.str(character, "ability", ""), GREY);
		}
		for (JsonObject token : ClientState.objects(seat, "tokens")) {
			int tokenId = ClientState.integer(token, "id", 0);
			boolean isPublic = ClientState.bool(token, "public");
			text("Token: " + ClientState.str(token, "label", "") + (isPublic ? " (public)" : ""), 0xFFC8C8FF);
			buttons(isPublic ? "Make private" : "Make public", () -> ClientState.act("token.public", "id", tokenId, "public", !isPublic),
				"Remove", () -> ClientState.act("token.remove", "id", tokenId));
		}
		boolean setup = phase.equals("setup");
		boolean night = phase.equals("first_night") || phase.equals("night");
		boolean day = phase.equals("day");
		buttons("Character…", () -> pickCharacter("Character for " + seatName(id), c -> ClientState.act("assign", "seat", id, "character", c)),
			"Believes…", () -> pickCharacter(seatName(id) + " believes they are", c -> ClientState.act("believe", "seat", id, "character", c)));
		String team = ClientState.str(seat, "team", "good");
		button("Make " + ("evil".equals(team) ? "good" : "evil"), () -> ClientState.act("team", "seat", id, "team", "evil".equals(team) ? "good" : "evil"));
		if (setup) {
			button("Remove from game", () -> {
				ClientState.act("remove", "seat", id);
				selectedSeat = null;
			});
			return;
		}
		if (night) {
			if (ClientState.bool(seat, "awake")) {
				buttons("Put to sleep", () -> ClientState.act("sleep", "seat", id), "Show card…", () -> pickCard(id));
			} else {
				buttons("Wake", () -> ClientState.act("wake", "seat", id), "Show card…", () -> pickCard(id));
			}
			button("Their ability tonight", () -> ClientState.act("prompt", "seat", id));
		}
		if (day) {
			button("Day ability…", () -> ClientState.act("prompt", "seat", id));
			buttons("Nominates…", () -> startMode(Mode.NOMINATE, id), "Calls exile…", () -> startMode(Mode.EXILE, id));
			buttons("Execute", () -> ClientState.act("execute", "seat", id),
				"Execute (survives)", () -> ClientState.act("execute", "seat", id, "survives", true));
		}
		buttons("Tell…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Tell " + seatName(id), "Private message", "",
			t -> ClientState.act("tell", "seat", id, "text", t))), "Add token…", () -> pickToken(id));
		if (ClientState.bool(seat, "alive")) {
			button("Kill", () -> ClientState.act("kill", "seat", id));
		} else {
			button("Revive", () -> ClientState.act("revive", "seat", id));
		}
		buttons("Substitute…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Who takes " + seatName(id) + "'s seat?",
				"Their Minecraft name (they must be online)", "", n -> ClientState.act("substitute", "seat", id, "player", n))),
			"Show grimoire…", () -> showGrimoire(id));
		if (ClientState.str(seat, "traveller", null) != null) {
			button("Traveller leaves", () -> ClientState.act("leave", "seat", id));
		}
	}

	private void globalSection(JsonObject s, String phase) {
		heading("Game");
		switch (phase) {
			case "setup" -> {
				button("Choose script…", () -> {
					List<PickerScreen.Option> options = ClientState.objects(s, "scripts").stream()
						.map(o -> new PickerScreen.Option(ClientState.str(o, "key", ""), ClientState.str(o, "name", ""), null)).toList();
					minecraft.setScreenAndShow(new PickerScreen(this, "Script", options, o -> ClientState.act("script", "script", o.id())));
				});
				buttons("Add everyone", () -> ClientState.act("addall"), "Add player…", () -> minecraft.setScreenAndShow(
					new TextScreen(this, "Add a player", "Their Minecraft name", "", n -> ClientState.act("add", "player", n))));
				buttons("Deal characters", () -> ClientState.act("deal"), "Bluffs…", this::pickBluffs);
				buttons("Add Fabled…", this::pickFabled, "Add Traveller…", this::addTraveller);
				button("Start the game", () -> ClientState.act("start"));
				button("Reload config files", () -> ClientState.act("reload"));
			}
			case "first_night", "night" -> {
				if (phase.equals("first_night")) {
					buttons("Minion info", () -> ClientState.act("minioninfo"), "Demon info", () -> ClientState.act("demoninfo"));
					button("Change bluffs…", this::pickBluffs);
				}
				button("Dawn (start the day)", () -> ClientState.act("next"));
			}
			case "day" -> {
				JsonObject day = ClientState.obj(s, "dayTimer");
				boolean discussion = "discussion".equals(ClientState.str(day, "part", ""));
				text(discussion ? "Discussion: players walk around and talk, privately or publicly. When the time is up, nominations open."
					: "Nominations: everyone stays in their seat until dusk.", GREY);
				if (discussion) {
					buttons("Start nominations", () -> ClientState.act("nominations"), "Set time…", this::setTime);
				} else {
					button("Set time…", this::setTime);
				}
				int marked = ClientState.integer(s, "aboutToDie", -1);
				button(marked >= 0 ? "Dusk: execute " + seatName(marked) : "Dusk (no execution)", () -> ClientState.act("next"));
			}
			default -> {
			}
		}
		if (!phase.equals("setup")) {
			button("Announce…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Announce to everyone", "Announcement", "",
				t -> ClientState.act("announce", "text", t))));
		}
		if (!phase.equals("setup") && !phase.equals("ended")) {
			buttons("Add Traveller…", this::addTraveller, "Add Fabled…", this::pickFabled);
			button("Declare a winner…", this::declareWinner);
		}
		buttons("Build circle here", () -> ClientState.act("circle.here"), "Seat everyone", () -> ClientState.act("seat.all"));
		button(phase.equals("ended") ? "Close the game" : "End the game", () -> ClientState.act("end"));
		gap(4);
		String bluffs = names(ClientState.objects(s, "bluffs"));
		if (!bluffs.isEmpty()) {
			text("Demon bluffs: " + bluffs, GREY);
		}
		String fabled = names(ClientState.objects(s, "fabled"));
		if (!fabled.isEmpty()) {
			text("Fabled and Loric in play: " + fabled, GREY);
		}
		gap(6);
		text("Drag tokens between players. Right-click a token: public/private. Shift-click: remove.", GREY);
	}

	private void nightSheetRows(JsonObject s) {
		List<JsonObject> sheet = ClientState.objects(s, "nightSheet");
		int y = 6;
		for (JsonObject step : sheet) {
			int seat = ClientState.integer(step, "seat", -1);
			String kind = ClientState.str(step, "kind", "");
			String label = (ClientState.bool(step, "dead") ? "☠ " : "") + ClientState.str(step, "label", "");
			int color = ClientState.bool(step, "dead") ? GREY : kind.equals("character") ? WHITE : GOLD;
			Runnable click = switch (kind) {
				case "minion_info" -> () -> ClientState.act("minioninfo");
				case "demon_info" -> () -> ClientState.act("demoninfo");
				case "dawn" -> () -> ClientState.act("next");
				default -> seat >= 0 ? () -> {
					selectedSeat = seat;
					ClientState.act("prompt", "seat", seat);
				} : () -> {
				};
			};
			row(6, y, label, color, click);
			y += font.lineHeight + 2;
		}
	}

	// ----------------------------------------------------------- pickers

	private static final Set<String> ADDED_TO_GAME = Set.of("fabled", "loric");

	/** Characters a player can have: everything except Fabled and Loric. */
	private void pickCharacter(String title, java.util.function.Consumer<String> onPick) {
		pickCharacter(title, false, onPick);
	}

	private void pickCharacter(String title, boolean fabled, java.util.function.Consumer<String> onPick) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> ADDED_TO_GAME.contains(ClientState.str(c, "type", "")) == fabled)
			.map(c -> new PickerScreen.Option(ClientState.str(c, "id", ""), ClientState.str(c, "name", ""),
				capital(ClientState.str(c, "type", "")) + ": " + ClientState.str(c, "ability", "")))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, title, options, o -> onPick.accept(o.id())));
	}

	private static String names(List<JsonObject> characters) {
		return String.join(", ", characters.stream().map(c -> ClientState.str(c, "name", "?")).toList());
	}

	private void pickFabled() {
		pickCharacter("Add a Fabled or Loric", true, c -> ClientState.act("fabled", "character", c));
	}

	/** Asks for an online player, a Traveller character and an alignment, then adds them to the circle. */
	private void addTraveller() {
		List<PickerScreen.Option> travellers = ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> "traveller".equals(ClientState.str(c, "type", "")))
			.map(c -> new PickerScreen.Option(ClientState.str(c, "id", ""), ClientState.str(c, "name", ""), ClientState.str(c, "ability", "")))
			.toList();
		if (travellers.isEmpty()) {
			ClientState.log("error", "This script has no Traveller characters.");
			return;
		}
		List<PickerScreen.Option> teams = List.of(new PickerScreen.Option("good", "Good", null), new PickerScreen.Option("evil", "Evil", null));
		minecraft.setScreenAndShow(new TextScreen(this, "Add a Traveller", "Their Minecraft name (they must be online)", "",
			name -> minecraft.setScreenAndShow(new PickerScreen(this, name + " travels as", travellers,
				character -> minecraft.setScreenAndShow(new PickerScreen(this, name + " the " + character.label() + " is", teams,
					team -> ClientState.act("traveller", "player", name, "character", character.id(), "team", team.id())))))));
	}

	/** Ends the game by hand, for wins the mod can't see. */
	private void declareWinner() {
		List<PickerScreen.Option> teams = List.of(new PickerScreen.Option("good", "Good wins", "Ends the game now"),
			new PickerScreen.Option("evil", "Evil wins", "Ends the game now"));
		minecraft.setScreenAndShow(new PickerScreen(this, "Declare a winner (ends the game)", teams,
			team -> ClientState.act("win.declare", "team", team.id())));
	}

	/**
	 * Shows a player the grimoire (for characters that see it). The text starts as the true
	 * grimoire; the Storyteller can change it before it is sent as a private message.
	 */
	private void showGrimoire(int toSeat) {
		List<String> parts = new ArrayList<>();
		for (JsonObject seat : ClientState.objects(ClientState.state(), "seats")) {
			JsonObject character = ClientState.obj(seat, "char");
			JsonObject believes = ClientState.obj(seat, "believes");
			StringBuilder part = new StringBuilder(ClientState.str(seat, "name", "?")).append(": ")
				.append(character == null ? "?" : ClientState.str(character, "name", "?"));
			if (believes != null) {
				part.append(" (believes ").append(ClientState.str(believes, "name", "?")).append(')');
			}
			if (!ClientState.bool(seat, "alive")) {
				part.append(", dead");
			}
			List<String> tokens = ClientState.objects(seat, "tokens").stream().map(t -> ClientState.str(t, "label", "")).toList();
			if (!tokens.isEmpty()) {
				part.append(" [").append(String.join(", ", tokens)).append(']');
			}
			parts.add(part.toString());
		}
		minecraft.setScreenAndShow(new TextScreen(this, "Show " + seatName(toSeat) + " the grimoire (edit before sending)",
			"What they see", "The grimoire: " + String.join("; ", parts), TextScreen.LONG,
			text -> ClientState.act("tell", "seat", toSeat, "text", text)));
	}

	private void pickBluffs() {
		pendingBluffs.clear();
		pickNextBluff();
	}

	private void pickNextBluff() {
		List<PickerScreen.Option> options = new ArrayList<>(ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> Set.of("townsfolk", "outsider").contains(ClientState.str(c, "type", "")))
			.filter(c -> !pendingBluffs.contains(ClientState.str(c, "id", "")))
			.map(c -> new PickerScreen.Option(ClientState.str(c, "id", ""), ClientState.str(c, "name", ""), ClientState.str(c, "ability", "")))
			.toList());
		minecraft.setScreenAndShow(new PickerScreen(this, "Demon bluff " + (pendingBluffs.size() + 1) + " of 3", options, o -> {
			pendingBluffs.add(o.id());
			if (pendingBluffs.size() < 3) {
				pickNextBluff();
			} else {
				ClientState.act("bluffs", "characters", List.copyOf(pendingBluffs));
			}
		}));
	}

	private void pickCard(int seat) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "cards").stream()
			.map(c -> new PickerScreen.Option(ClientState.str(c, "id", ""), ClientState.str(c, "title", ""), null)).toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "Show " + seatName(seat) + " a card", options, card -> {
			boolean custom = card.id().equals("custom");
			minecraft.setScreenAndShow(new TextScreen(this, card.label(),
				custom ? "The card's text" : "Players, characters or text to show (optional)", "",
				details -> ClientState.act("cardwords", "seat", seat, "card", card.id(),
					"words", Arrays.asList(details.split("[\\s,]+")))));
		}));
	}

	private void pickToken(int seat) {
		Set<String> labels = new LinkedHashSet<>();
		for (JsonObject other : ClientState.objects(ClientState.state(), "seats")) {
			JsonObject c = ClientState.obj(other, "char");
			if (c != null) {
				labels.addAll(ClientState.strings(c, "reminders"));
			}
		}
		for (String key : List.of("fabled", "bluffs")) {
			ClientState.objects(ClientState.state(), key).forEach(c -> labels.addAll(ClientState.strings(c, "reminders")));
		}
		labels.addAll(List.of("Poisoned", "Drunk", "Protected", "Dead"));
		List<PickerScreen.Option> options = new ArrayList<>(labels.stream().map(l -> new PickerScreen.Option(l, l, null)).toList());
		options.add(new PickerScreen.Option("__custom", "Custom…", "Type your own label"));
		minecraft.setScreenAndShow(new PickerScreen(this, "Token for " + seatName(seat), options, o -> {
			if (o.id().equals("__custom")) {
				minecraft.setScreenAndShow(new TextScreen(this, "Custom token", "Label", "", l -> addToken(seat, l)));
			} else {
				addToken(seat, o.id());
			}
		}));
	}

	private static void addToken(int seat, String label) {
		String effect = switch (label.toLowerCase(java.util.Locale.ROOT)) {
			case "poisoned" -> "poisoned";
			case "drunk" -> "drunk";
			case "protected" -> "protected";
			default -> "none";
		};
		ClientState.act("token.add", "seat", seat, "label", label, "effect", effect);
	}

	/** Asks how long is left of this part of the day: "5" (minutes), "2:30", or "0" for no limit. */
	private void setTime() {
		minecraft.setScreenAndShow(new TextScreen(this, "Time left", "Minutes, e.g. 5 or 2:30 (0 = no limit)", "", text -> {
			Integer seconds = parseTime(text);
			if (seconds == null) {
				ClientState.log("error", "\"" + text + "\" isn't a time. Use minutes like 5 or 2:30.");
			} else {
				ClientState.act("timer", "seconds", seconds);
			}
		}));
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
		return ClientState.bool(seat, "awake") ? 0xFFFFFF40 : 0;
	}

	@Override
	protected String seatLabel(JsonObject seat) {
		JsonObject c = ClientState.obj(seat, "char");
		JsonObject b = ClientState.obj(seat, "believes");
		String name = c == null ? "?" : ClientState.str(c, "name", "?");
		return b == null ? name : name + " (" + ClientState.str(b, "name", "?") + ")";
	}

	@Override
	protected List<Chip> chipsFor(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		List<Chip> chips = new ArrayList<>();
		for (JsonObject t : ClientState.objects(seat, "tokens")) {
			boolean isPublic = ClientState.bool(t, "public");
			chips.add(new Chip("token", ClientState.integer(t, "id", 0), id,
				(isPublic ? "★ " : "") + ClientState.str(t, "label", ""), isPublic ? 0xFF8A6A1A : 0xFF3A3A5A));
		}
		return chips;
	}

	@Override
	protected void seatClicked(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		JsonObject prompt = ClientState.obj(ClientState.state(), "prompt");
		if (mode == Mode.NOMINATE || mode == Mode.EXILE) {
			ClientState.act(mode == Mode.NOMINATE ? "nominate" : "exile",
				mode == Mode.NOMINATE ? "nominator" : "caller", modeFrom, mode == Mode.NOMINATE ? "nominee" : "traveller", id);
			mode = Mode.NORMAL;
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
		selectedSeat = id;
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
			ClientState.act("token.public", "id", chip.id(), "public", !chip.label().startsWith("★"));
		}
	}

	private static String capital(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}
}
