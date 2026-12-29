package dev.clocktower.client;

import dev.clocktower.client.ui.CtButton;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.GrimoireCopy;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;

/**
 * A copy of the Grimoire on a screen: every seat with its character, alignment and reminder tokens, as the Storyteller's
 * own grimoire has them. All of it is drawn from the copy, not from the game ({@link #state}). Nothing in it can change the
 * game: what the Storyteller's grimoire does on a click or a key isn't there in it.
 *
 * <p>It is opened from another screen and goes back there, with its INFO panel open whatever was open before.
 */
abstract class GrimoireCopyScreen extends GrimoireScreen {
	private final Screen parent;
	private GrimoireCopy copy;

	GrimoireCopyScreen(Screen parent, GrimoireCopy copy) {
		super("The Grimoire", EdgeTabs.Open.withInfo());
		this.parent = parent;
		this.copy = copy;
	}

	protected final GrimoireCopy copy() {
		return copy;
	}

	protected final void copy(GrimoireCopy changed) {
		copy = changed;
	}

	/** Whether there is still a reason for it to be open. */
	protected abstract boolean wanted();

	@Override
	protected final Snapshot state() {
		return copy;
	}

	@Override
	protected final Snapshot.Role role() {
		return copy.role();
	}

	@Override
	protected final SeatLook look(Snapshot.Seat seat) {
		return SeatLook.inTheGrimoire(copy, seat);
	}

	/** What was said to someone and what they mean to claim are no part of the Grimoire. */
	@Override
	protected final boolean hasLeftSheets() {
		return false;
	}

	/** Whose copy it is has their picture in the corner; the words under it say what it is to them. */
	@Override
	protected final String cornerName() {
		return "";
	}

	@Override
	protected abstract String selfTitle();

	/** (Never what the grimoires do, which goes to the game.) */
	@Override
	protected void perform(Gestures.Does does) {
	}

	/** The Demon's bluffs in the panel: these places, or that there are none in this copy. */
	protected final void bluffs(List<TokenButton.Token> places) {
		heading("The Demon's bluffs");
		if (places.isEmpty()) {
			text("None in this Grimoire.", GREY);
		} else {
			tokens(places);
		}
	}

	/** The way back to the screen it was opened from. */
	@Override
	protected final void leave() {
		minecraft.setScreenAndShow(parent);
	}

	protected final void backButton(String label) {
		quick(label, CtButton.Style.NORMAL, this::leave);
	}

	@Override
	public final void tick() {
		if (wanted()) {
			super.tick();
		} else {
			leave();
		}
	}
}
