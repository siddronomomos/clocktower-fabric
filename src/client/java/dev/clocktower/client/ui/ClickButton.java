package dev.clocktower.client.ui;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.network.chat.Component;

/**
 * A button that is clicked and takes no keyboard focus: Tab and the arrow keys pass it by, no screen focuses it when
 * it is built, and a click doesn't leave it focused. So neither Space nor Enter presses a button nobody chose.
 */
public abstract class ClickButton extends AbstractButton {
	protected ClickButton(int x, int y, int w, int h, Component message) {
		super(x, y, w, h, message);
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
