package dev.clocktower.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;

/**
 * A player's own grimoire: one seat per player, their own character filled in,
 * their private guesses and notes for everyone else, the tokens the Storyteller
 * has made public, the current vote, and what the Storyteller has told them.
 *
 * <p>Click a player to guess their character; right-click for a menu (reminder tokens, clear the guess).
 * Drag a token to move it to another player; right-click or shift-click it to remove it.
 */
final class PlayerScreen extends GrimoireScreen {
	PlayerScreen() {
		super("Your grimoire");
	}

	@Override
	protected String roleName() {
		return "player";
	}

	private static int mySeat() {
		return ClientState.integer(ClientState.state(), "seatId", -1);
	}

	/** Whether the bluffs tab has been opened for this player as the Demon (it opens by itself once). */
	private static boolean bluffsShownToDemon;

	@Override
	protected String selfTitle() {
		return ClientState.str(ClientState.state(), "storyteller", null) == null ? "" : "Storyteller";
	}

	/** The top-left corner is the Storyteller's, as in the app: their picture is ringed in orange while they talk. */
	@Override
	protected UUID cornerPlayer() {
		try {
			return UUID.fromString(ClientState.str(ClientState.state(), "storytellerId", ""));
		} catch (IllegalArgumentException e) {
			return super.cornerPlayer();
		}
	}

	@Override
	protected String cornerName() {
		String storyteller = ClientState.str(ClientState.state(), "storyteller", null);
		return storyteller == null ? super.cornerName() : storyteller;
	}

	/** The cog: the things the hotbar items do, for a player who would rather click. */
	@Override
	protected void cogMenu(CtMenu m) {
		m.add("Raise or lower my hand", () -> ClientState.act("hand"));
		m.add("Ping a player…", () -> PingScreen.open(minecraft));
		if (!ClientState.objects(ClientState.state(), "nightCards").isEmpty()) {
			m.add("Night cards", () -> minecraft.setScreenAndShow(NightCardScreen.forPlayer(this)));
		}
	}

	// A player's three bluff places are their own notes: nobody else sees them, the Storyteller included.

	@Override
	JsonObject bluffAt(int slot) {
		List<String> mine = bluffIds();
		return slot < mine.size() && mine.get(slot) != null ? Icons.characterById(mine.get(slot)) : null;
	}

	private static List<String> bluffIds() {
		List<String> ids = new ArrayList<>();
		JsonElement array = ClientState.state().get("myBluffs");
		if (array != null && array.isJsonArray()) {
			array.getAsJsonArray().forEach(e -> ids.add(e.isJsonNull() ? null : e.getAsString()));
		}
		return ids;
	}

	@Override
	void bluffClicked(int slot, boolean clear) {
		if (clear) {
			ClientState.act("mybluff", "slot", slot, "character", null);
			return;
		}
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "characters").stream()
			.map(c -> PickerScreen.Option.character(c, ClientState.str(c, "ability", ""))).toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "Bluff " + (slot + 1) + " of 3", options,
			o -> ClientState.act("mybluff", "slot", slot, "character", o.id())));
	}

	@Override
	String bluffsNote() {
		return "Only you see these: characters you were shown as not in play, or mean to claim.";
	}

	@Override
	protected void buildPanel(JsonObject s) {
		text(centerText(), GOLD);
		JsonObject me = ClientState.obj(s, "me");
		JsonObject character = ClientState.obj(me, "char");
		// The Demon is shown three bluffs: their bluffs tab opens by itself, once, so they have somewhere to put them.
		boolean demon = character != null && "demon".equals(ClientState.str(character, "type", ""));
		if (demon && !bluffsShownToDemon) {
			EdgeTabs.openLeft("bluffs");
		}
		bluffsShownToDemon = demon;
		heading("You");
		if (character == null) {
			text("You haven't been given a character yet.", GREY);
		} else {
			String team = ClientState.str(me, "team", null);
			icon(character, team != null ? team : Icons.usualTeam(character));
			text("You are the " + ClientState.str(character, "name", "?") + (team == null ? "" : " (" + team + ")") + ".", WHITE);
			text(ClientState.str(character, "ability", ""), GREY);
		}

		JsonObject day = ClientState.obj(s, "dayTimer");
		if (day != null) {
			heading("discussion".equals(ClientState.str(day, "part", "")) ? "Discussion" : "Nominations");
			text("discussion".equals(ClientState.str(day, "part", ""))
				? "Talk to anyone, privately or publicly. Nominations open when "
					+ (ClientState.daySecondsLeft() < 0 ? "the Storyteller says." : "the time is up.")
				: "Stay in your seat. The Storyteller records nominations; vote here.", GREY);
		}

		JsonObject result = ClientState.obj(s, "result");
		if (result != null) {
			heading("Game over");
			text(capital(ClientState.str(result, "team", "")) + " won. " + ClientState.str(result, "reason", ""), WHITE);
		} else if ("ended".equals(ClientState.str(s, "phase", ""))) {
			// Who won is the Storyteller's to show, as who was who is.
			heading("Game over");
			text("The Storyteller is opening the grimoire: who won, and who was who.", GREY);
		}

		if (ClientState.obj(s, "grimoire") != null) {
			// The Storyteller is showing them the Grimoire (a Spy, a Widow): it can be opened again while they do.
			quick("See the Grimoire", CtButton.Style.PRIMARY, () -> minecraft.setScreenAndShow(new ShownGrimoireScreen(this)));
		}

		// Tonight's cards from the Storyteller (and the answers sent back) can be looked at again until day comes.
		int nightCards = ClientState.objects(s, "nightCards").size();
		if (nightCards > 0) {
			quick("Night cards (" + nightCards + ")", CtButton.Style.PRIMARY, () -> minecraft.setScreenAndShow(NightCardScreen.forPlayer(this)));
		}

		JsonObject vote = ClientState.obj(s, "vote");
		if (vote != null) {
			boolean exile = "exile".equals(ClientState.str(vote, "kind", ""));
			heading(exile ? "Exile vote" : "Vote");
			text(seatName(ClientState.integer(vote, "nominator", -1)) + (exile ? " calls for the exile of " : " nominated ")
				+ seatName(ClientState.integer(vote, "nominee", -1)) + ". " + handsUp(ClientState.ints(vote, "hands").size()) + ", "
				+ ClientState.integer(s, "threshold", 0) + " needed.", WHITE);
			JsonObject clock = ClientState.obj(vote, "clock");
			boolean locked = ClientState.bool(vote, "myVoteLocked");
			boolean canVote = !locked && ClientState.bool(vote, "canVote");
			if (clock != null) {
				int countdown = ClientState.integer(clock, "countdown", 0);
				text(countdown > 0 ? "The clock starts in " + countdown + "…" : "The clock is at " + seatName(ClientState.integer(clock, "to", -1))
					+ "." + (canVote ? " Your hand counts when the clock reaches you." : ""), GOLD);
			}
			if (locked) {
				text(ClientState.bool(vote, "myHand") ? "Your vote counted." : "The clock has passed you: you didn't vote.", GREY);
			} else if (canVote) {
				// The two hands in the middle of the table, as in the app: the one that is yours now stands out.
				boolean up = ClientState.bool(vote, "myHand");
				centre("✋ Down", up ? CtButton.Style.NORMAL : CtButton.Style.PRIMARY, () -> ClientState.act("vote", "raised", false));
				centre("✋ Up", up ? CtButton.Style.PRIMARY : CtButton.Style.NORMAL, () -> ClientState.act("vote", "raised", true));
				text("Raise or lower your hand with the two ✋ buttons by the table (or your hand item).", GREY);
				boolean dead = ClientState.objects(s, "seats").stream()
					.anyMatch(seat -> ClientState.integer(seat, "id", -1) == mySeat() && !ClientState.bool(seat, "alive"));
				if (dead && !exile) {
					text("You are dead: this is your one vote. It is spent if your hand is up when the clock reaches you.", GOLD);
				}
			} else {
				text("You have no vote left.", GREY);
			}
		}

		gap(4);
		text("Click a player to guess their character; right-click for your own reminder tokens. Only you can see these.", GREY);

		List<String> inbox = ClientState.strings(s, "inbox");
		if (!inbox.isEmpty()) {
			heading("What you've been told");
			for (String line : inbox.subList(Math.max(0, inbox.size() - 8), inbox.size())) {
				text(line, PRIVATE);
			}
		}
	}

	private void pickGuess(int seat) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> !Set.of("fabled", "loric").contains(ClientState.str(c, "type", "")))
			.map(c -> PickerScreen.Option.character(c, ClientState.str(c, "ability", "")))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "What is " + seatName(seat) + "?", options,
			o -> ClientState.act("guess", "seat", seat, "character", o.id())));
	}

	/** The character this player guessed for a seat, from the script's list, or null. */
	private static JsonObject guessCharacter(int seatId) {
		String id = ClientState.str(ClientState.obj(ClientState.state(), "guesses"), String.valueOf(seatId), null);
		if (id == null) {
			return null;
		}
		for (JsonObject c : ClientState.objects(ClientState.state(), "characters")) {
			if (id.equals(ClientState.str(c, "id", ""))) {
				return c;
			}
		}
		return null;
	}

	/** During the reveal every token lies face down, your own too, until the Storyteller turns it over. */
	@Override
	protected boolean faceDown(JsonObject seat) {
		return revealing() && ClientState.obj(seat, "revealed") == null && !ClientState.bool(seat, "empty");
	}

	/** Who won, once the Storyteller has shown it (until then this grimoire isn't told). */
	@Override
	protected String shownResult() {
		JsonObject result = ClientState.obj(ClientState.state(), "result");
		return result == null ? null : ClientState.str(result, "team", null);
	}

	@Override
	protected JsonObject seatCharacter(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		JsonObject revealed = ClientState.obj(seat, "revealed");
		if (revealed != null) {
			// After the game: the Storyteller has shown everyone who this player was.
			return ClientState.obj(revealed, "char");
		}
		return id == mySeat() ? ClientState.obj(ClientState.obj(ClientState.state(), "me"), "char") : guessCharacter(id);
	}

	/** Your own icon is in your alignment's colour; guesses are neutral, since a guess says nothing about alignment. */
	@Override
	protected String seatTeam(JsonObject seat) {
		JsonObject revealed = ClientState.obj(seat, "revealed");
		if (revealed != null) {
			return ClientState.str(revealed, "team", null);
		}
		if (ClientState.integer(seat, "id", -1) != mySeat()) {
			return null;
		}
		JsonObject me = ClientState.obj(ClientState.state(), "me");
		String team = ClientState.str(me, "team", null);
		return team != null ? team : Icons.usualTeam(ClientState.obj(me, "char"));
	}

	/**
	 * Chooses a reminder token for your own grimoire: those of the characters in it (yours and the
	 * ones you've guessed), then "Other…" for every other character on the script, then "Custom…"
	 * for any text. Only you see them.
	 */
	void pickToken(int seat) {
		JsonObject s = ClientState.state();
		List<JsonObject> inMyGrimoire = new ArrayList<>();
		JsonObject mine = ClientState.obj(ClientState.obj(s, "me"), "char");
		if (mine != null) {
			inMyGrimoire.add(mine);
		}
		for (JsonObject seat2 : ClientState.objects(s, "seats")) {
			JsonObject guess = guessCharacter(ClientState.integer(seat2, "id", -1));
			if (guess != null) {
				inMyGrimoire.add(guess);
			}
		}
		TokenPicker.open(this, "Token for " + seatName(seat), inMyGrimoire, ClientState.objects(s, "characters"),
			(source, label) -> ClientState.act("note.add", "seat", seat, "label", label, "source", source));
	}

	private static String guessName(int seatId) {
		JsonObject guesses = ClientState.obj(ClientState.state(), "guesses");
		String id = ClientState.str(guesses, String.valueOf(seatId), null);
		if (id == null) {
			return null;
		}
		for (JsonObject c : ClientState.objects(ClientState.state(), "characters")) {
			if (id.equals(ClientState.str(c, "id", ""))) {
				return ClientState.str(c, "name", id);
			}
		}
		return id;
	}

	// ------------------------------------------------------------ circle

	@Override
	protected int seatColor(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		JsonObject revealed = ClientState.obj(seat, "revealed");
		if (revealed != null) {
			return "evil".equals(ClientState.str(revealed, "team", "")) ? EVIL : GOOD;
		}
		if (id == mySeat()) {
			// (As the icon on it is: the alignment they were told, or else their character's usual one.)
			return "evil".equals(seatTeam(seat)) ? EVIL : GOOD;
		}
		return NEUTRAL;
	}

	@Override
	protected String seatLabel(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		JsonObject revealed = ClientState.obj(seat, "revealed");
		if (revealed != null) {
			return revealedText(revealed);
		}
		if (id == mySeat()) {
			JsonObject c = ClientState.obj(ClientState.obj(ClientState.state(), "me"), "char");
			return c == null ? "You" : ClientState.str(c, "name", "You");
		}
		String guess = guessName(id);
		return guess == null ? "" : guess + "?";
	}

	/** Who a revealed player was: their character, their alignment, and the reminder tokens that were beside them. */
	static String revealedText(JsonObject revealed) {
		String text = ClientState.str(ClientState.obj(revealed, "char"), "name", "?") + " (" + ClientState.str(revealed, "team", "?") + ")";
		List<String> tokens = ClientState.strings(revealed, "tokens");
		return tokens.isEmpty() ? text : text + " [" + String.join(", ", tokens) + "]";
	}

	@Override
	protected List<Chip> chipsFor(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		List<Chip> chips = new ArrayList<>();
		for (JsonObject t : ClientState.objects(ClientState.state(), "publicTokens")) {
			if (ClientState.integer(t, "seat", -2) == id) {
				// A public token shows its character's icon, as the physical token would on the table.
				chips.add(new Chip("public", ClientState.integer(t, "id", 0), id, ClientState.str(t, "label", ""), 0xFF8A6A1A,
					ClientState.str(t, "source", null), true));
			}
		}
		for (JsonObject n : ClientState.objects(ClientState.state(), "notes")) {
			if (ClientState.integer(n, "seat", -2) == id) {
				// Your own tokens: their character's icon, or text for a custom one.
				chips.add(new Chip("note", ClientState.integer(n, "id", 0), id, ClientState.str(n, "label", ""), 0xFF2F5F3F,
					ClientState.str(n, "source", null), false));
			}
		}
		return chips;
	}

	@Override
	protected void seatClicked(JsonObject seat, boolean onTop) {
		int id = ClientState.integer(seat, "id", -1);
		if (id != mySeat()) {
			pickGuess(id);
		}
	}

	@Override
	protected void seatMenu(JsonObject seat, CtMenu m) {
		int id = ClientState.integer(seat, "id", -1);
		if (id != mySeat()) {
			m.add("Guess their character…", () -> pickGuess(id));
			if (guessName(id) != null) {
				m.add("Clear guess", () -> ClientState.act("guess", "seat", id, "character", null));
			}
		}
		// (The same as the faint purple token on the inner side of theirs.)
		m.add("Add a reminder token…", () -> pickToken(id));
	}

	/** A player's own reminder tokens are added from the faint purple token on the inner side of a player's token. */
	@Override
	protected boolean canAddTokens(JsonObject seat) {
		return true;
	}

	@Override
	protected void addTokenClicked(JsonObject seat) {
		pickToken(ClientState.integer(seat, "id", -1));
	}

	@Override
	protected List<String> seatHints(JsonObject seat, boolean onTop) {
		if (ClientState.obj(seat, "revealed") != null) {
			return List.of("Revealed by the Storyteller");
		}
		if (revealing()) {
			return List.of("Face down until the Storyteller reveals it");
		}
		return ClientState.integer(seat, "id", -1) == mySeat() ? List.of("The purple token beside it: add a reminder token")
			: List.of("Click: guess their character", "The purple token beside it: add a reminder token");
	}

	@Override
	protected String attention(JsonObject s) {
		JsonObject vote = ClientState.obj(s, "vote");
		String v = vote == null ? "" : "v" + ClientState.integer(vote, "nominator", -1) + ">" + ClientState.integer(vote, "nominee", -1);
		return v + (ClientState.obj(s, "result") != null ? "over" : "");
	}

	@Override
	protected String news(JsonObject s) {
		List<String> inbox = ClientState.strings(s, "inbox");
		return inbox.isEmpty() ? "" : inbox.size() + inbox.getLast();
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
		if (chip.kind().equals("note")) {
			ClientState.act("note.move", "id", chip.id(), "seat", toSeat);
		}
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
		if (chip.kind().equals("note")) {
			ClientState.act("note.remove", "id", chip.id());
		}
	}
}
