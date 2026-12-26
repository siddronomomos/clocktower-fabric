package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.CtMenu;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;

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
	protected Snapshot.Role role() {
		return Snapshot.Role.NONE;
	}

	/** There is only the INFO panel to read here, so it opens by itself. */
	@Override
	protected String attention(Snapshot state) {
		return "lobby" + (state.game() == null ? "" : ":game");
	}

	@Override
	protected void cogMenu(CtMenu m) {
		Snapshot state = ClientState.state();
		// (During a game the settings are its Storyteller's.)
		if (state.canHost() && (state.game() == null || state.game().phase() == Phase.ENDED)) {
			m.add("Settings…", () -> SettingsScreen.open(this));
		}
	}

	@Override
	protected void buildPanel(Snapshot state) {
		heading("Clocktower");
		boolean canHost = state.canHost();
		Snapshot.RunningGame game = state.game();
		if (game == null) {
			text("No game is running.", WHITE);
			if (canHost) {
				newGameButton();
				button("Reload config files", () -> ClientState.send(new Action.Reload()));
			} else {
				text("Ask a Storyteller to start one.", GREY);
			}
			return;
		}
		String storyteller = game.storyteller();
		String script = game.script();
		String when = switch (game.phase()) {
			case SETUP -> "setting up";
			case FIRST_NIGHT, NIGHT -> "night " + game.night();
			case DAY -> "day " + game.day();
			case null, default -> "game over";
		};
		int count = game.players();
		text(storyteller + " is running a game" + (script == null ? "" : " of " + script) + ": " + when + ", "
			+ count + " player" + (count == 1 ? "" : "s") + ".", WHITE);
		text("You aren't in it. Click an empty seat to take it, or ask the Storyteller to add you.", GREY);
		boolean watching = state.watching();
		button(watching ? "Stop watching" : "Watch this game", () -> ClientState.send(new Action.Watch()));
		text(watching ? "You hear the public announcements, here and in chat."
			: "Watching lets you hear the public announcements.", GREY);
		text("Click a player in the circle to follow them: they glow for you.", GREY);
		if (canHost && !game.storytellerOnline()) {
			gap(4);
			text(storyteller + " is offline.", GOLD);
			button("Take over as Storyteller", () -> ClientState.send(new Action.TakeOver()));
		}
		if (canHost && game.phase() == Phase.ENDED) {
			gap(4);
			newGameButton();
		}
	}

	@Override
	protected String emptyText() {
		return "";
	}

	private void newGameButton() {
		button("Start a new game", () -> ClientState.send(new Action.NewGame("tb")));
		text("You become the Storyteller. Choose a different script from your grimoire afterwards.", GREY);
	}

	@Override
	protected int seatColor(Snapshot.Seat seat) {
		Snapshot.Revealed revealed = seat.revealed();
		return revealed == null ? NEUTRAL : revealed.team() == Team.EVIL ? EVIL : GOOD;
	}

	@Override
	protected String seatLabel(Snapshot.Seat seat) {
		Snapshot.Revealed revealed = seat.revealed();
		return revealed == null ? "" : PlayerScreen.revealedText(revealed);
	}

	/** After the game, people watching see who was who too, as the Storyteller reveals them. */
	@Override
	protected Snapshot.Character seatCharacter(Snapshot.Seat seat) {
		return seat.revealed() == null ? null : seat.revealed().character();
	}

	@Override
	protected Team seatTeam(Snapshot.Seat seat) {
		return seat.revealed() == null ? null : seat.revealed().team();
	}

	@Override
	protected List<Chip> chipsFor(Snapshot.Seat seat) {
		return List.of();
	}

	@Override
	protected void seatMiddleClicked(Snapshot.Seat seat) {
		perform(Gestures.seatClick(ClientState.state(), role(), seat, held(), false, false, false).does());
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
	}
}
