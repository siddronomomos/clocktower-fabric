package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.List;

/** Shown when no game is running: hosts can start one. */
final class LobbyScreen extends GrimoireScreen {
	LobbyScreen() {
		super("Clocktower");
	}

	@Override
	protected String roleName() {
		return "none";
	}

	@Override
	protected void buildPanel(JsonObject state) {
		heading("Clocktower");
		boolean canHost = ClientState.bool(state, "canHost");
		JsonObject game = ClientState.obj(state, "game");
		if (game == null) {
			text("No game is running.", WHITE);
			if (canHost) {
				newGameButton();
				button("Reload config files", () -> ClientState.act("reload"));
			} else {
				text("Ask a Storyteller to start one.", GREY);
			}
			return;
		}
		String storyteller = ClientState.str(game, "storyteller", "Someone");
		String script = ClientState.str(game, "script", null);
		String phase = ClientState.str(game, "phase", "");
		String when = switch (phase) {
			case "setup" -> "setting up";
			case "first_night", "night" -> "night " + ClientState.integer(game, "night", 0);
			case "day" -> "day " + ClientState.integer(game, "day", 0);
			default -> "game over";
		};
		int count = ClientState.integer(game, "players", 0);
		text(storyteller + " is running a game" + (script == null ? "" : " of " + script) + ": " + when + ", "
			+ count + " player" + (count == 1 ? "" : "s") + ".", WHITE);
		text("You aren't in it. The Storyteller can add you from their grimoire.", GREY);
		boolean watching = ClientState.bool(state, "watching");
		button(watching ? "Stop watching" : "Watch this game", () -> ClientState.act("watch"));
		text(watching ? "You hear the public announcements, here and in chat."
			: "Watching lets you hear the public announcements.", GREY);
		if (canHost && !ClientState.bool(game, "storytellerOnline")) {
			gap(4);
			text(storyteller + " is offline.", GOLD);
			button("Take over as Storyteller", () -> ClientState.act("takeover"));
		}
		if (canHost && phase.equals("ended")) {
			gap(4);
			newGameButton();
		}
	}

	@Override
	protected String emptyText() {
		return "";
	}

	private void newGameButton() {
		button("Start a new game", () -> ClientState.act("new", "script", "tb"));
		text("You become the Storyteller. Choose a different script from your grimoire afterwards.", GREY);
	}

	@Override
	protected int seatColor(JsonObject seat) {
		return NEUTRAL;
	}

	@Override
	protected String seatLabel(JsonObject seat) {
		return "";
	}

	@Override
	protected List<Chip> chipsFor(JsonObject seat) {
		return List.of();
	}

	@Override
	protected void seatClicked(JsonObject seat) {
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
	}
}
