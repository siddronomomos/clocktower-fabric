package dev.clocktower.client;

import dev.clocktower.client.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * A screen opened from another, to choose something or to put something together: closed, it goes back there. The game
 * goes on behind it, and in its first moment it takes no click ({@link Settling}).
 */
abstract class BoxScreen extends Screen {
	/** Where it goes back to; null for the world. */
	protected final Screen parent;
	protected final Settling settling = new Settling();

	BoxScreen(Screen parent, String title) {
		super(Component.literal(title));
		this.parent = parent;
	}

	/** Whether it is a box over the grimoire it was opened from; else it has the usual background. */
	protected boolean isOverTheGrimoire() {
		return true;
	}

	/** A click that was on none of its buttons; whether it did something. */
	protected boolean clicked(MouseButtonEvent event) {
		return false;
	}

	@Override
	public void added() {
		super.added();
		settling.shown();
	}

	@Override
	public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return !settling.isOver() || super.mouseClicked(event, doubleClick) || clicked(event);
	}

	@Override
	public final void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (!isOverTheGrimoire() || !Ui.backdrop(g, parent, width, height, delta)) {
			super.extractBackground(g, mx, my, delta);
		}
	}

	@Override
	public final boolean isPauseScreen() {
		return false;
	}

	@Override
	public final void onClose() {
		minecraft.setScreenAndShow(parent);
	}
}
