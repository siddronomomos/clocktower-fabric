package dev.clocktower.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * The grimoire's button: dark wood with a gold edge when the mouse is over it. A label that doesn't fit is
 * written smaller; one that doesn't fit even so is shortened with "…" and shown in full as a tooltip.
 */
public final class CtButton extends AbstractButton {
	/** How the button looks. */
	public enum Style {
		NORMAL("button"),
		/** The step that moves the game on (Dawn, Dusk, Start the clock). */
		PRIMARY("button_primary"),
		/** Kills, executions, ending the game. */
		DANGER("button_danger");

		final String sprite;

		Style(String sprite) {
			this.sprite = sprite;
		}
	}

	private String label;
	private final Runnable onPress;
	private Style style = Style.NORMAL;
	/** For a row of a list: no board behind it, its words at its left in this colour (0: an ordinary button). */
	private int rowColour;

	public CtButton(int x, int y, int w, int h, String label, Runnable onPress) {
		super(x, y, w, h, Component.literal(label));
		this.label = label;
		this.onPress = onPress;
		String shown = Ui.fit(label, (int) ((w - MARGIN) / SMALL));
		if (!shown.equals(label)) {
			setTooltip(Tooltip.create(Component.literal(label)));
		}
	}

	/** How much wider than its words a button has to be (both sides together) for them to be written at full size. */
	public static final int MARGIN = 6;
	/** How much smaller a label is written when it doesn't fit its button. */
	private static final float SMALL = 0.75f;

	/** Changes the label (a button that cycles through choices). */
	public void setLabel(String label) {
		this.label = label;
		setMessage(Component.literal(label));
	}

	public CtButton style(Style style) {
		this.style = style;
		return this;
	}

	/** Makes this a row of a list (the steps of the night): words only, lit when the mouse is over them. */
	public CtButton row(int colour) {
		this.rowColour = colour;
		return this;
	}

	public CtButton tooltip(String text) {
		if (text != null && !text.isEmpty()) {
			setTooltip(Tooltip.create(Component.literal(text)));
		}
		return this;
	}

	@Override
	public void onPress(InputWithModifiers input) {
		onPress.run();
	}

	/**
	 * Takes no keyboard focus: Tab and the arrow keys pass it by, and no screen focuses it when it is built, so
	 * neither Space nor Enter presses a button nobody chose.
	 */
	@Override
	public ComponentPath nextFocusPath(FocusNavigationEvent event) {
		return null;
	}

	/** Nor does a click leave it focused. */
	@Override
	public boolean shouldTakeFocusAfterInteraction() {
		return false;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
		if (rowColour != 0) {
			if (isHoveredOrFocused() && active) {
				g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0x30FFFFFF);
			}
			String words = Ui.fit(label, getWidth() - 4);
			g.text(Minecraft.getInstance().font, words, getX() + 2, getY() + (getHeight() - 8) / 2,
				isHoveredOrFocused() && active ? Ui.GOLD : rowColour, true);
			return;
		}
		String sprite = !active ? "button_disabled" : isHoveredOrFocused() ? "button_hover" : style.sprite;
		Ui.sprite(g, sprite, getX(), getY(), getWidth(), getHeight());
		if (isHoveredOrFocused() && active && style != Style.NORMAL) {
			g.outline(getX(), getY(), getWidth(), getHeight(), Ui.GOLD);
		}
		int room = getWidth() - MARGIN;
		float scale = Ui.font().width(label) <= room ? 1f : SMALL;
		String shown = Ui.fit(label, (int) (room / scale));
		int colour = !active ? Ui.TEXT_DIM : isHoveredOrFocused() ? Ui.GOLD : Ui.TEXT;
		Ui.centred(g, shown, getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2 + (scale < 1f ? 1 : 0), scale, colour, true);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
