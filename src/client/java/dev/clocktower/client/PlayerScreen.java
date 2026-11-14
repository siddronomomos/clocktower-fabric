package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * A player's own grimoire: one seat per player, their own character filled in,
 * their private guesses and notes for everyone else, the tokens the Storyteller
 * has made public, the current vote, and what the Storyteller has told them.
 *
 * <p>Drag a note to move it to another player; right-click or shift-click to remove it.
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

	@Override
	protected void buildPanel(JsonObject s) {
		text(centerText(), GOLD);
		JsonObject me = ClientState.obj(s, "me");
		JsonObject character = ClientState.obj(me, "char");
		heading("You");
		if (character == null) {
			text("You haven't been given a character yet.", GREY);
		} else {
			String team = ClientState.str(me, "team", null);
			text("You are the " + ClientState.str(character, "name", "?") + (team == null ? "" : " (" + team + ")") + ".", WHITE);
			text(ClientState.str(character, "ability", ""), GREY);
		}

		JsonObject day = ClientState.obj(s, "dayTimer");
		if (day != null) {
			heading("discussion".equals(ClientState.str(day, "part", "")) ? "Discussion" : "Nominations");
			text("discussion".equals(ClientState.str(day, "part", ""))
				? "Talk to anyone, privately or publicly. Nominations open when the time is up."
				: "Stay in your seat. The Storyteller records nominations; vote here.", GREY);
		}

		JsonObject result = ClientState.obj(s, "result");
		if (result != null) {
			heading("Game over");
			text(ClientState.str(result, "team", "") + " won. " + ClientState.str(result, "reason", ""), WHITE);
		}

		JsonObject vote = ClientState.obj(s, "vote");
		if (vote != null) {
			boolean exile = "exile".equals(ClientState.str(vote, "kind", ""));
			heading(exile ? "Exile vote" : "Vote");
			text(seatName(ClientState.integer(vote, "nominator", -1)) + (exile ? " calls for the exile of " : " nominated ")
				+ seatName(ClientState.integer(vote, "nominee", -1)) + ". " + ClientState.ints(vote, "hands").size() + " hands up, "
				+ ClientState.integer(s, "threshold", 0) + " needed.", WHITE);
			JsonObject clock = ClientState.obj(vote, "clock");
			if (clock != null) {
				int countdown = ClientState.integer(clock, "countdown", 0);
				text(countdown > 0 ? "The clock starts in " + countdown + "…" : "The clock is at " + seatName(ClientState.integer(clock, "to", -1))
					+ ". Your hand counts when the clock reaches you.", GOLD);
			}
			if (ClientState.bool(vote, "myVoteLocked")) {
				text(ClientState.bool(vote, "myHand") ? "Your vote counted." : "The clock has passed you: you didn't vote.", GREY);
			} else if (ClientState.bool(vote, "canVote")) {
				if (ClientState.bool(vote, "myHand")) {
					button("Lower my hand", () -> ClientState.act("vote", "raised", false));
				} else {
					button("Raise my hand", () -> ClientState.act("vote", "raised", true));
				}
			} else {
				text("You have no vote left.", GREY);
			}
		}

		if (selectedSeat != null && seatJson(selectedSeat) != null && selectedSeat != mySeat()) {
			int id = selectedSeat;
			heading(seatName(id));
			String guess = guessName(id);
			text(guess == null ? "No guess yet." : "Your guess: " + guess, WHITE);
			buttons("Guess…", () -> pickGuess(id), "Clear guess", () -> ClientState.act("guess", "seat", id, "character", null));
			button("Add a note…", () -> minecraft.setScreenAndShow(new TextScreen(this, "Note for " + seatName(id),
				"e.g. claims Ravenkeeper, voted for X", "", label -> ClientState.act("note.add", "seat", id, "label", label))));
		} else {
			gap(4);
			text("Click a player to guess their character or add a note. Only you can see these.", GREY);
		}

		List<String> inbox = ClientState.strings(s, "inbox");
		if (!inbox.isEmpty()) {
			heading("What you've been told");
			for (String line : inbox.subList(Math.max(0, inbox.size() - 8), inbox.size())) {
				text(line, 0xFFE0B0FF);
			}
		}
	}

	private void pickGuess(int seat) {
		List<PickerScreen.Option> options = ClientState.objects(ClientState.state(), "characters").stream()
			.filter(c -> !java.util.Set.of("fabled", "loric").contains(ClientState.str(c, "type", "")))
			.map(c -> new PickerScreen.Option(ClientState.str(c, "id", ""), ClientState.str(c, "name", ""), ClientState.str(c, "ability", "")))
			.toList();
		minecraft.setScreenAndShow(new PickerScreen(this, "What is " + seatName(seat) + "?", options,
			o -> ClientState.act("guess", "seat", seat, "character", o.id())));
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
		if (id == mySeat()) {
			String team = ClientState.str(ClientState.obj(ClientState.state(), "me"), "team", null);
			return "evil".equals(team) ? EVIL : GOOD;
		}
		return NEUTRAL;
	}

	@Override
	protected String seatLabel(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		if (id == mySeat()) {
			JsonObject c = ClientState.obj(ClientState.obj(ClientState.state(), "me"), "char");
			return c == null ? "You" : ClientState.str(c, "name", "You");
		}
		String guess = guessName(id);
		return guess == null ? "" : guess + "?";
	}

	@Override
	protected List<Chip> chipsFor(JsonObject seat) {
		int id = ClientState.integer(seat, "id", -1);
		List<Chip> chips = new ArrayList<>();
		for (JsonObject t : ClientState.objects(ClientState.state(), "publicTokens")) {
			if (ClientState.integer(t, "seat", -2) == id) {
				chips.add(new Chip("public", ClientState.integer(t, "id", 0), id, "★ " + ClientState.str(t, "label", ""), 0xFF8A6A1A));
			}
		}
		for (JsonObject n : ClientState.objects(ClientState.state(), "notes")) {
			if (ClientState.integer(n, "seat", -2) == id) {
				chips.add(new Chip("note", ClientState.integer(n, "id", 0), id, ClientState.str(n, "label", ""), 0xFF2F5F3F));
			}
		}
		return chips;
	}

	@Override
	protected void seatClicked(JsonObject seat) {
		selectedSeat = ClientState.integer(seat, "id", -1);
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
