package dev.clocktower.client;

import com.google.gson.JsonObject;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.CtMenu;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * The Grimoire, shown by the Storyteller to a player whose character looks at it (the Spy, the Widow).
 *
 * <p>It is the Storyteller's own grimoire, drawn from the copy the server sends this player while it is shown: every
 * seat's character, alignment and reminder tokens, as they are now. Nothing in it can be clicked to change anything.
 * It closes when the Storyteller takes it away, or when day comes.
 */
final class ShownGrimoireScreen extends StorytellerScreen {
	private final Screen parent;
	private JsonObject shown;
	private int shownVersion = -1;

	ShownGrimoireScreen(Screen parent) {
		this.parent = parent;
	}

	/** The Grimoire being shown, or null once it has been taken away. */
	private JsonObject shown() {
		if (shownVersion != ClientState.version() || shown == null) {
			shownVersion = ClientState.version();
			JsonObject own = ClientState.ownState();
			shown = ClientState.obj(own, "grimoire");
			if (shown != null) {
				// What everyone has already: the script's characters and the order they wake in.
				shown.add("characters", own.get("characters"));
				shown.add("nightOrder", own.get("nightOrder"));
			}
		}
		return shown;
	}

	@Override
	public void tick() {
		if (shown() == null) {
			minecraft.setScreenAndShow(parent instanceof ShownGrimoireScreen ? null : parent);
			return;
		}
		ClientState.through(shown(), () -> {
			super.tick();
			return null;
		});
	}

	@Override
	protected void init() {
		if (shown() == null) {
			return;
		}
		ClientState.through(shown(), () -> {
			super.init();
			return null;
		});
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (shown() == null) {
			return;
		}
		ClientState.through(shown(), () -> {
			super.extractRenderState(g, mx, my, delta);
			return null;
		});
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return shown() != null && ClientState.through(shown(), () -> super.mouseClicked(event, doubleClick));
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return shown() != null && ClientState.through(shown(), () -> super.mouseReleased(event));
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		return shown() != null && ClientState.through(shown(), () -> super.mouseScrolled(x, y, scrollX, scrollY));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return shown() != null && ClientState.through(shown(), () -> super.keyPressed(event));
	}

	@Override
	public void onClose() {
		leave(false);
	}

	/**
	 * Back to where the player was. (A click or a key here is handled while this client reads the shown Grimoire in
	 * place of its own state; the screen it goes back to is this player's own, so it is opened with that put away:
	 * or it would be laid out as if the player had no character and no cards.)
	 */
	private void leave(boolean toOwnGrimoire) {
		ClientState.through(null, () -> {
			minecraft.setScreenAndShow(parent != null || !toOwnGrimoire ? parent : GrimoireScreen.forRole());
			return null;
		});
	}

	// ------------------------------------------------- looked at, never changed

	@Override
	protected void buildPanel(JsonObject s) {
		heading("The Grimoire");
		text("The Storyteller is showing you the Grimoire: every player's character, alignment and reminder tokens, as they are now.", WHITE);
		text("It closes when the Storyteller takes it away, or when day comes. The Demon's bluffs aren't part of it.", GREY);
		// (Shown while the player was out in the world, there is no grimoire behind it to go back to: theirs is opened.)
		quick("Back to my grimoire", CtButton.Style.PRIMARY, () -> leave(true));
	}

	@Override
	protected String attention(JsonObject s) {
		return "";
	}

	/** (Short: the plate is as wide as its words, and a wider one would lie over the top-left seat.) */
	@Override
	protected String selfTitle() {
		return "Shown to you";
	}

	@Override
	protected void seatClicked(JsonObject seat, boolean onTop) {
	}

	@Override
	protected void seatMenu(JsonObject seat, CtMenu m) {
	}

	@Override
	protected void seatMiddleClicked(JsonObject seat) {
	}

	@Override
	protected List<String> seatHints(JsonObject seat, boolean onTop) {
		return List.of();
	}

	@Override
	protected void chipMoved(Chip chip, int toSeat) {
	}

	@Override
	protected void chipAltClicked(Chip chip, boolean shift) {
	}

	@Override
	protected void cogMenu(CtMenu m) {
	}

	@Override
	protected boolean hasSettingsGear() {
		return false;
	}

	@Override
	protected boolean canShroud() {
		return false;
	}

	@Override
	protected boolean canMoveSeats() {
		return false;
	}

	@Override
	protected boolean canAddTokens(JsonObject seat) {
		return false;
	}

	@Override
	protected boolean pointedAt(JsonObject seat) {
		return false;
	}

	@Override
	protected boolean voteTokenClicked(JsonObject seat) {
		return false;
	}

	@Override
	protected boolean hotkey(int key) {
		return false;
	}

	@Override
	boolean canAddNpc() {
		return false;
	}

	@Override
	void bluffClicked(int slot, boolean clear) {
	}

	@Override
	String bluffsNote() {
		return "The Demon's bluffs aren't part of the Grimoire.";
	}

	@Override
	void nightRowMenu(List<JsonObject> steps, CtMenu m) {
	}
}
