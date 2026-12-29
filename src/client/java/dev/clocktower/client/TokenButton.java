package dev.clocktower.client;

import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;

/** A character's token to click: the square tile with its icon, and its name under it on up to two lines. */
final class TokenButton extends ClickButton {
	/** How large a token is, where there is room for it. */
	static final int SIZE = 36;
	private static final int NAME_LINE = 7;

	/**
	 * What a token is, and what it does.
	 *
	 * @param character    whose it is; null for an empty place
	 * @param name         what is written under it: the character's name, or that of the player who has it
	 * @param tip          what it says under the mouse
	 * @param onClick      null for a token that is only looked at
	 * @param onRightClick null for nothing
	 */
	record Token(Snapshot.Character character, String name, String tip, Runnable onClick, Runnable onRightClick) {
		/** A token to look at: under the mouse is its name, and what the character does. */
		static Token of(Snapshot.Character character) {
			return new Token(character, character.name(), described(character), null, null);
		}

		/** "Chef: You start knowing…" */
		static String described(Snapshot.Character character) {
			return character.ability() == null || character.ability().isEmpty() ? character.name() : character.name() + ": " + character.ability();
		}
	}

	private final Token token;
	private final int size;

	/** @param w how much room its name has; the token is in the middle of it */
	TokenButton(int x, int y, int w, int size, Token token) {
		super(x, y, w, height(size), token.name().isEmpty() ? token.tip() : token.name(), token.onClick());
		this.token = token;
		this.size = size;
		tip(token.tip());
	}

	/** How tall a token of this size is with its name. */
	static int height(int size) {
		return size + 2 + 2 * NAME_LINE;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == GrimoireScreen.RIGHT && token.onRightClick() != null && isMouseOver(event.x(), event.y())) {
			token.onRightClick().run();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
		int middle = getX() + getWidth() / 2;
		int x = middle - size / 2;
		int y = getY();
		boolean lit = active && isHoveredOrFocused();
		Snapshot.Character character = token.character();
		Ui.sprite(g, "seat", x, y, size, size, character == null ? 0xFF8A8A8A : Ui.WHITE);
		if (lit) {
			Ui.sprite(g, "seat_rim", x, y, size, size, Ui.GOLD);
		}
		if (character == null) {
			g.centeredText(Ui.font(), "+", middle, y + size / 2 - 4, 0xFF4A3A2A);
		} else {
			int icon = Icons.crispSize((int) (size * 0.66));
			Icons.draw(g, character, Icons.usualTeam(character), x + (size - icon) / 2, y + (size - icon) / 2, icon, Ui.WHITE);
		}
		// (All of the name: on two lines where it has two words and one line is too short for them.)
		List<String> name = Ui.nameLines(token.name(), (int) (getWidth() / 0.75f));
		for (int line = 0; line < name.size(); line++) {
			Ui.centred(g, name.get(line), middle, y + size + 2 + line * NAME_LINE, 0.75f, lit ? Ui.WHITE : Ui.TEXT, false);
		}
	}
}
