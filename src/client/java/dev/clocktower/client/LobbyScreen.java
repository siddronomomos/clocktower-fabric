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
		text("No game is running.", WHITE);
		if (ClientState.bool(state, "canHost")) {
			button("Start a new game", () -> ClientState.act("new", "script", "tb"));
			text("You become the Storyteller. Choose a different script from your grimoire afterwards.", GREY);
		} else {
			text("Ask a Storyteller to start one.", GREY);
		}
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
