package dev.clocktower.client.ui;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * A button that is clicked and takes no keyboard focus: Tab and the arrow keys pass it by, no screen focuses it when
 * it is built, and a click doesn't leave it focused. So neither Space nor Enter presses a button nobody chose.
 */
public abstract class ClickButton extends AbstractButton {
	private final Runnable onPress;

	/**
	 * @param words   what it is, in words
	 * @param onPress what a click does; null for something that is only looked at
	 */
	protected ClickButton(int x, int y, int w, int h, String words, Runnable onPress) {
		super(x, y, w, h, Component.literal(words));
		this.onPress = onPress;
		active = onPress != null;
	}

	@Override
	public final void onPress(InputWithModifiers input) {
		onPress.run();
	}

	/** What it says under the mouse. */
	protected final void tip(String words) {
		setTooltip(Tooltip.create(Component.literal(words)));
	}

	/** (The mouse stays as it is over what is only looked at: crossed out, it would say that something is not allowed.) */
	@Override
	protected void handleCursor(GuiGraphicsExtractor g) {
		if (onPress != null) {
			super.handleCursor(g);
		}
	}

	@Override
	public ComponentPath nextFocusPath(FocusNavigationEvent event) {
		return null;
	}

	@Override
	public boolean shouldTakeFocusAfterInteraction() {
		return false;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
