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
final class StorytellerScreen extends GrimoireScreen {
	private enum Mode { NORMAL, EXILE }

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
		quickBar(s, phase);
	}

	/** The next step of the game, always under the circle. */
	private void quickBar(JsonObject s, String phase) {
		JsonObject vote = ClientState.obj(s, "vote");
		if (vote != null) {
			if (ClientState.obj(vote, "clock") == null) {
				quick("Start the clock", CtButton.Style.PRIMARY, () -> ClientState.act("clock"));
				quick("Count now", CtButton.Style.NORMAL, () -> ClientState.act("close"));
			}
			quick("Cancel vote", CtButton.Style.NORMAL, () -> ClientState.act("cancel"));
			return;
		}
		switch (phase) {
			case "setup" -> quick("Start the game", CtButton.Style.PRIMARY, () -> ClientState.act("start"));
			case "first_night", "night" -> quick("Dawn", CtButton.Style.PRIMARY, () -> ClientState.act("next"));
			case "day" -> {
				List<String> deaths = ClientState.strings(s, "nightDeaths");
				if (!deaths.isEmpty() && !ClientState.bool(s, "nightDeathsShown")) {
					quick("Show night deaths", CtButton.Style.NORMAL, () -> ClientState.act("nightdeaths.show"));
				}
				if ("discussion".equals(ClientState.str(ClientState.obj(s, "dayTimer"), "part", ""))) {
					quick("Start nominations", CtButton.Style.NORMAL, () -> ClientState.act("nominations"));
				}
				int marked = ClientState.integer(s, "aboutToDie", -1);
				quick(marked >= 0 ? "Dusk: execute " + seatName(marked) : "Dusk", CtButton.Style.PRIMARY, () -> ClientState.act("next"));
			}
			default -> {
			}
		}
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
		JsonObject vote = ClientState.obj(s, "vote");
		if (vote != null) {
			b.append("v").append(ClientState.integer(vote, "nominator", -1)).append('>').append(ClientState.integer(vote, "nominee", -1));
		}
		return b.toString();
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
			List<String> caveats = ClientState.strings(item, "caveats");
			if (caveats.isEmpty()) {
				// Nothing bends it: the night helper says what to tell them.
				text(seatName(seat) + ", you should say: " + text, 0xFFE0B0FF);
			} else {
				text(seatName(seat) + ", the true answer: " + text, 0xFFE0B0FF);
				text("Things that may change this:", GOLD);
				caveats.forEach(c -> text("• " + c, GOLD));
			}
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
			text("Start the clock: after a countdown the long hand goes clockwise from the player after the nominee, "
				+ "stopping at each player to lock in their vote.", GREY);
			text("Use the buttons under the circle: Start the clock, Count now or Cancel vote.", GREY);
		} else {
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
			gap(4);
			text("Click a player to select them; right-click for everything you can do with them; middle-click to follow them.", GREY);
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
		for (JsonObject token : ClientState.objects(seat, "tokens")) {
			int tokenId = ClientState.integer(token, "id", 0);
			boolean isPublic = ClientState.bool(token, "public");
			text("Token: " + ClientState.str(token, "label", "") + (isPublic ? " (public)" : ""), 0xFFC8C8FF);
			buttons(isPublic ? "Make private" : "Make public", () -> ClientState.act("token.public", "id", tokenId, "public", !isPublic),
				"Remove", () -> ClientState.act("token.remove", "id", tokenId));
		}
		if (canNominate(phase)) {
			text("Click another player: " + seatName(id) + " nominates them.", GOLD);
		}
		text("Right-click " + seatName(id) + " for everything else.", GREY);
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

		m.heading("Character");
		m.add("Change character…", () -> pickCharacter("Character for " + seatName(id), c -> ClientState.act("assign", "seat", id, "character", c)));
		m.add("Believes they are…", () -> pickCharacter(seatName(id) + " believes they are",
			c -> ClientState.act("believe", "seat", id, "character", c)));
		m.add("Make " + ("evil".equals(team) ? "good" : "evil"),
			() -> ClientState.act("team", "seat", id, "team", "evil".equals(team) ? "good" : "evil"));
		m.add("Add reminder token…", () -> pickToken(id));
		if (!setup) {
			m.heading(night ? "Tonight" : day ? "Today" : "Game");
			if (night) {
				if (ClientState.bool(seat, "awake")) {
					m.add("Put to sleep", () -> ClientState.act("sleep", "seat", id));
				} else {
					m.add("Wake", () -> ClientState.act("wake", "seat", id));
				}
				m.add("Their ability tonight", () -> ClientState.act("prompt", "seat", id));
				m.add("Show card…", () -> pickCard(id));
			}
			if (day) {
				m.add("Day ability…", () -> ClientState.act("prompt", "seat", id));
				m.add("Nominates themselves", () -> ClientState.act("nominate", "nominator", id, "nominee", id));
				m.add("Calls for an exile…", () -> startMode(Mode.EXILE, id));
			}
			m.danger("Execute (dies)", () -> ClientState.act("execute", "seat", id));
			m.add("Execute (survives)", () -> ClientState.act("execute", "seat", id, "survives", true));
			if (alive) {
				m.danger("Kill", () -> killFromMenu(id, night));
			} else {
				m.add("Revive", () -> ClientState.act("revive", "seat", id));
				if (!ClientState.bool(seat, "ghost")) {
					m.add("Give back ghost vote", () -> ClientState.act("ghostvote.give", "seat", id));
				}
			}
		}
		m.heading("Player");
		m.add(ClientState.integer(ClientState.state(), "following", -1) == id ? "Stop following" : "Follow",
			() -> ClientState.act("follow", "seat", id));
		m.add("Tell…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Tell " + seatName(id), "Private message", "",
			t -> ClientState.act("tell", "seat", id, "text", t))));
		m.add("Show grimoire…", () -> showGrimoire(id));
		m.add("Teleport to them", () -> ClientState.act("tp", "seat", id));
		m.add("Set seat here", () -> ClientState.act("place.seat", "seat", id));
		m.add("Set home here", () -> ClientState.act("place.home", "seat", id));
		if (ClientState.bool(ClientState.state(), "voice")) {
			m.add("Join their voice group", () -> ClientState.act("voice.join", "seat", id));
			m.add("Let someone into their group…", () -> pickVisitor(id));
		}
		m.add("Substitute…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Who takes " + seatName(id) + "'s seat?",
			"Their Minecraft name (they must be online)", "", n -> ClientState.act("substitute", "seat", id, "player", n))));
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
				button("Reload config files", () -> ClientState.act("reload"));
			}
			case "first_night", "night" -> {
				if (phase.equals("first_night")) {
					buttons("Minion info", () -> ClientState.act("minioninfo"), "Demon info", () -> ClientState.act("demoninfo"));
					button("Change bluffs…", this::pickBluffs);
				}
			}
			case "day" -> {
				JsonObject day = ClientState.obj(s, "dayTimer");
				boolean discussion = "discussion".equals(ClientState.str(day, "part", ""));
				text(discussion ? "Discussion: players walk around and talk, privately or publicly. When the time is up, nominations open."
					: "Nominations: everyone stays in their seat until dusk.", GREY);
				buttons("Set time…", this::setTime, "Timer name…", () -> minecraft.setScreenAndShow(new TextScreen(this,
					"The timer's name (blank for the usual one)", "Shown over the timer at the top of the screen", "",
					name -> ClientState.act("timer.name", "name", name))));
				List<String> deaths = ClientState.strings(s, "nightDeaths");
				if (!deaths.isEmpty()) {
					text("Died last night: " + String.join(", ", deaths) + ".", GREY);
					if (ClientState.bool(s, "nightDeathsShown")) {
						button("Show night deaths again", () -> ClientState.act("nightdeaths.show"));
					}
				}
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
		buttons("Everyone home", () -> ClientState.act("everyone.home"), "Town square", () -> ClientState.act("everyone.square"));
		if (ClientState.bool(s, "voice")) {
			button("Leave my voice group", () -> ClientState.act("voice.leave"));
		}
		buttons("Build circle here", () -> ClientState.act("place.centre"), "Seats on circle", () -> ClientState.act("place.auto"));
		dangerButton(phase.equals("ended") ? "Close the game" : "End the game", () -> ClientState.act("end"));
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
		text("Drag reminder tokens between players. Right-click a token: public/private. Shift-click: remove.", GREY);
	}

	private void nightSheetRows(JsonObject s) {
		List<JsonObject> sheet = ClientState.objects(s, "nightSheet");
		int y = 6;
		for (JsonObject step : sheet) {
			int seat = ClientState.integer(step, "seat", -1);
			String kind = ClientState.str(step, "kind", "");
			boolean done = ClientState.bool(step, "done");
			// The night helper: a player who won't wake tonight is greyed, with the reason, but can still be clicked.
			boolean asleep = step.has("wakes") && !ClientState.bool(step, "wakes");
			String why = ClientState.str(step, "why", "");
			String label = (done ? "✔ " : "") + (ClientState.bool(step, "dead") ? "☠ " : "") + ClientState.str(step, "label", "")
				+ (asleep && !why.isEmpty() ? " (" + why + ")" : "");
			int color = done ? 0xFF6A8A6A : asleep ? 0xFF5A5A5A : ClientState.bool(step, "dead") ? GREY : kind.equals("character") ? WHITE : GOLD;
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
			String key = ClientState.str(step, "key", null);
			Runnable tick = key == null || kind.equals("dusk") || kind.equals("dawn") ? null
				: () -> ClientState.act("night.done", "key", key, "done", !done);
			if (seat >= 0 && kind.equals("character")) {
				row(4, y, "TP", 0xFF7FC8D8, () -> ClientState.act("tp", "seat", seat));
			}
			row(22, y, label, color, click, tick);
			y += font.lineHeight + 2;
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
			.map(c -> new PickerScreen.Option(ClientState.str(c, "id", ""), ClientState.str(c, "name", ""), ClientState.str(c, "ability", ""), c))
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
			case "drunk" -> "drunk";
			case "protected", "safe" -> "protected";
			default -> "none";
		};
		ClientState.act("token.add", "seat", seat, "label", label, "effect", effect, "source", source);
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
	protected boolean hasSettingsGear() {
		return true;
	}

	@Override
	protected boolean canShroud() {
		return !"setup".equals(ClientState.str(ClientState.state(), "phase", "setup"));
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
		if (onTop && canShroud()) {
			hints.add(ClientState.bool(seat, "alive") ? (phase.equals("day") ? "Click: shroud (kill)" : "Click: shroud (choose how they died)")
				: "Click: remove the shroud (revive)");
		} else if (selectedSeat != null && selectedSeat != id && canNominate(phase)) {
			hints.add("Click: " + seatName(selectedSeat) + " nominates " + ClientState.str(seat, "name", "?"));
		} else {
			hints.add("Click: select");
		}
		hints.add("Right-click: menu. Middle-click: follow");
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
		if (onTop && canShroud()) {
			if (!ClientState.bool(seat, "alive")) {
				ClientState.act("revive", "seat", id);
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

	private static String capital(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}
}
