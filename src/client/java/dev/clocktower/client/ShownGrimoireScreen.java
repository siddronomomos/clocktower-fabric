package dev.clocktower.client;

import dev.clocktower.client.ui.CtButton;
import dev.clocktower.snapshot.Snapshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * The Grimoire, shown by the Storyteller to a player whose character looks at it (the Spy, the Widow).
 *
 * <p>It is the Storyteller's own grimoire, drawn from the copy the server sends this player while it is shown: every
 * seat's character, alignment and reminder tokens, as they are now. Nothing in it can be clicked to change anything:
 * the clicks and keys that would change something are off for that copy ({@code Gestures.lookOnly}), and its one
 * button is the way back. It closes when the Storyteller takes it away, or when day comes.
 */
final class ShownGrimoireScreen extends StorytellerScreen {
	private final Screen parent;
	private Snapshot.ShownGrimoire shown;
	private int shownVersion = -1;

	ShownGrimoireScreen(Screen parent) {
		this.parent = parent;
	}

	/** The Grimoire being shown, or null once it has been taken away. */
	@Override
	protected Snapshot.ShownGrimoire state() {
		if (shownVersion != ClientState.version() || shown == null) {
			shownVersion = ClientState.version();
			Snapshot own = ClientState.state();
			shown = own.grimoire() == null ? null : own.grimoire().seenWith(own);
		}
		return shown;
	}

	@Override
	public void tick() {
		if (state() == null) {
			minecraft.setScreenAndShow(parent instanceof ShownGrimoireScreen ? null : parent);
			return;
		}
		super.tick();
	}

	@Override
	protected void init() {
		if (state() != null) {
			super.init();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (state() != null) {
			super.extractRenderState(g, mx, my, delta);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return state() != null && super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return state() != null && super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		return state() != null && super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return state() != null && super.keyPressed(event);
	}

	@Override
	protected void leave() {
		minecraft.setScreenAndShow(parent);
	}

	@Override
	protected void buildPanel(Snapshot s) {
		heading("The Grimoire");
		text("The Storyteller is showing you the Grimoire: every player's character, alignment and reminder tokens, as they are now.", WHITE);
		text("It closes when the Storyteller takes it away, or when day comes. The Demon's bluffs aren't part of it.", GREY);
		// (Shown while the player was out in the world, there is no grimoire behind it to go back to: theirs is opened.)
		quick("Back to my grimoire", CtButton.Style.PRIMARY, () -> minecraft.setScreenAndShow(parent != null ? parent : forRole()));
	}

	/** (Short: the plate is as wide as its words, and a wider one would lie over the top-left seat.) */
	@Override
	protected String selfTitle() {
		return "Shown to you";
	}

	@Override
	String bluffsNote() {
		return "The Demon's bluffs aren't part of the Grimoire.";
	}
}
