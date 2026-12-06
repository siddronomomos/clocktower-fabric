package dev.clocktower.client;

import com.google.gson.JsonObject;
import java.util.List;
import dev.clocktower.client.ui.CtMenu;

/**
 * For people outside the game: hosts can start one; while one runs, anyone can watch it, see who sits
 * where, and follow a player (click them: they glow for you).
 */
final class LobbyScreen extends GrimoireScreen {
	LobbyScreen() {
		super("Clocktower");
		// A sheet left open in the last game has nothing on it here.
		if (EdgeTabs.closeSheets()) {
			EdgeTabs.openRight(EdgeTabs.INFO);
		}
	}

	/** With no seat in a game there is nothing for the sheets to show: only INFO. */
	@Override
	protected boolean hasSheets() {
		return false;
	}

	@Override
	protected String roleName() {
		return "none";
	}

	/** There is only the INFO panel to read here, so it opens by itself. */
	@Override
	protected String attention(JsonObject state) {
		return "lobby" + (ClientState.obj(state, "game") == null ? "" : ":game");
	}

	@Override
	protected void cogMenu(dev.clocktower.client.ui.CtMenu m) {
		if (ClientState.bool(ClientState.state(), "canHost")) {
			m.add("Settings…", () -> SettingsScreen.open(this));
		}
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
		text("You aren't in it. Click an empty seat to take it, or ask the Storyteller to add you.", GREY);
		boolean watching = ClientState.bool(state, "watching");
		button(watching ? "Stop watching" : "Watch this game", () -> ClientState.act("watch"));
		text(watching ? "You hear the public announcements, here and in chat."
			: "Watching lets you hear the public announcements.", GREY);
		text("Click a player in the circle to follow them: they glow for you.", GREY);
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

	@Override
	protected boolean hasSettingsGear() {
		return ClientState.bool(ClientState.state(), "canHost");
	}

	private void newGameButton() {
		button("Start a new game", () -> ClientState.act("new", "script", "tb"));
		text("You become the Storyteller. Choose a different script from your grimoire afterwards.", GREY);
	}

	@Override
	protected int seatColor(JsonObject seat) {
		JsonObject revealed = ClientState.obj(seat, "revealed");
		return revealed == null ? NEUTRAL : "evil".equals(ClientState.str(revealed, "team", "")) ? EVIL : GOOD;
	}

	@Override
	protected String seatLabel(JsonObject seat) {
		JsonObject revealed = ClientState.obj(seat, "revealed");
		return revealed == null ? "" : PlayerScreen.revealedText(revealed);
	}

	/** After the game, people watching see who was who too, as the Storyteller reveals them. */
	@Override
	protected JsonObject seatCharacter(JsonObject seat) {
		return ClientState.obj(ClientState.obj(seat, "revealed"), "char");
	}

	@Override
	protected String seatTeam(JsonObject seat) {
		return ClientState.str(ClientState.obj(seat, "revealed"), "team", null);
	}

	@Override
	protected List<Chip> chipsFor(JsonObject seat) {
		return List.of();
	}

	@Override
	protected void seatClicked(JsonObject seat, boolean onTop) {
		if (ClientState.bool(seat, "empty")) {
			// An empty seat is anyone's to take.
			ClientState.act("seat.claim", "seat", ClientState.integer(seat, "id", -1));
			return;
		}
		ClientState.act("follow", "seat", ClientState.integer(seat, "id", -1));
	}

	@Override
	protected void seatMiddleClicked(JsonObject seat) {
		seatClicked(seat, false);
	}

	@Override
	protected void seatMenu(JsonObject seat, CtMenu m) {
		int id = ClientState.integer(seat, "id", -1);
		if (ClientState.bool(seat, "empty")) {
			// Nobody to follow: the seat is there to be taken.
			m.add("Take this seat", () -> ClientState.act("seat.claim", "seat", id));
			return;
		}
		m.add(ClientState.integer(ClientState.state(), "following", -1) == id ? "Stop following" : "Follow",
			() -> ClientState.act("follow", "seat", id));
	}

	@Override
	protected List<String> seatHints(JsonObject seat, boolean onTop) {
		if (ClientState.bool(seat, "empty")) {
			return List.of("Click: take this seat");
		}
		return List.of(ClientState.integer(ClientState.state(), "following", -1) == ClientState.integer(seat, "id", -1)
			? "Click: stop following" : "Click: follow (they glow for you)");
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
	}
}
