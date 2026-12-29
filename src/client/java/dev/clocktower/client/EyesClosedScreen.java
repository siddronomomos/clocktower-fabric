package dev.clocktower.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clocktower.action.Action;
import dev.clocktower.client.ui.ClickButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.grimoire.SteadyButtons;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * A player's eyes are closed: in a secret vote, from when its clock starts until it is over. All there is in the dark is
 * their own hand, to raise or to lower.
 *
 * <p>It is there whenever nothing else is: over the world and over their grimoire, which comes back afterwards. What they
 * are typing, and the game's own menu, which Esc opens as ever, are left alone.
 */
final class EyesClosedScreen extends Screen {
	private static final Identifier HAND = Identifier.fromNamespaceAndPath("clocktower", "textures/item/ui_hand.png");
	private static final int HAND_SIZE = 64;
	/** How long the dark takes to fall, in milliseconds. */
	private static final int FALLS = 300;

	/** What was open when it fell, to go back to; null for the world. */
	private static Screen under;

	private final Settling settling = new Settling();
	private final SpaceBar spaceBar = new SpaceBar();
	/** Which hand they have: the second half of a double click was meant for the one before, and doesn't undo the first. */
	private final SteadyButtons steady = new SteadyButtons(System::currentTimeMillis);
	private final long since = System.currentTimeMillis();
	/** Whether it falls over what is there: only the first time, and not each time another screen goes. */
	private final boolean falls;
	private int seenVersion = -1;

	EyesClosedScreen(boolean falls) {
		super(Component.literal("Secret vote"));
		this.falls = falls;
		settling.byItself();
	}

	/** Whether this player's eyes are closed now. */
	private static boolean areClosed() {
		Snapshot state = ClientState.state();
		return state.role() == Snapshot.Role.PLAYER && state.vote() != null && state.vote().secret() && state.vote().clock() != null;
	}

	/** Whether the dark has fallen for the vote that is on. */
	private static boolean fallen;

	/** Each tick: it comes and goes with the vote. */
	static void tick(Minecraft client) {
		Screen open = client.gui.screen();
		if (!areClosed()) {
			if (open instanceof EyesClosedScreen) {
				client.setScreenAndShow(under);
			}
			under = null;
			fallen = false;
			return;
		}
		boolean covers = open instanceof GrimoireScreen || open instanceof BoxScreen && !(open instanceof TextScreen);
		if (open == null || covers) {
			if (covers) {
				under = open;
			}
			client.setScreenAndShow(new EyesClosedScreen(!fallen));
			fallen = true;
		}
	}

	// ------------------------------------------------------------ the hand

	/** Whether they can raise or lower it still: they have a vote, and the clock hasn't come to them. */
	private static boolean isFree(Snapshot.Vote vote) {
		return vote.canVote() && !vote.myVoteLocked();
	}

	private void raiseOrLower() {
		if (takesAPress()) {
			ClientState.send(new Action.Vote(!ClientState.state().vote().myHand()));
		}
	}

	private boolean takesAPress() {
		Snapshot.Vote vote = ClientState.state().vote();
		if (vote == null || !isFree(vote) || !settling.isOver()) {
			return false;
		}
		// (As it is at this press: the server's answer to the last one may have come since the screen was built.)
		steady.show(hand(vote));
		return steady.takes(0);
	}

	private static List<String> hand(Snapshot.Vote vote) {
		return List.of(vote.myHand() ? "up" : "down");
	}

	@Override
	protected void init() {
		seenVersion = ClientState.version();
		Snapshot.Vote vote = ClientState.state().vote();
		if (vote != null && (vote.canVote() || vote.myVoteLocked())) {
			steady.show(hand(vote));
			addRenderableWidget(new Hand((width - HAND_SIZE) / 2, (height - HAND_SIZE) / 2, vote.myHand(), isFree(vote) ? this::raiseOrLower : null));
		}
	}

	/** Their hand: in full colour while it is up, and dark and lower while it is down. */
	private static final class Hand extends ClickButton {
		private final boolean up;

		Hand(int x, int y, boolean up, Runnable onPress) {
			super(x, y, HAND_SIZE, HAND_SIZE, up ? "Your hand is up" : "Your hand is down", onPress);
			this.up = up;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
			boolean lit = active && isHovered();
			int y = up ? getY() : getY() + HAND_SIZE / 8;
			g.blit(RenderPipelines.GUI_TEXTURED, HAND, getX(), y, 0f, 0f, HAND_SIZE, HAND_SIZE, 1, 1, 1, 1,
				up ? active ? Ui.WHITE : 0xFFB0B0B0 : lit ? 0xFF8C8C8C : 0xFF585858);
		}
	}

	// ------------------------------------------------------------ the screen

	@Override
	public void added() {
		super.added();
		settling.shown();
		spaceBar.shown();
	}

	@Override
	public void tick() {
		if (ClientState.version() != seenVersion) {
			rebuildWidgets();
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		long passed = System.currentTimeMillis() - since;
		int alpha = falls && passed < FALLS ? (int) (255 * passed / FALLS) : 255;
		g.fill(0, 0, width, height, alpha << 24);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		Snapshot state = ClientState.state();
		Snapshot.Vote vote = state.vote();
		if (vote == null) {
			return;
		}
		int middle = width / 2;
		int top = (height - HAND_SIZE) / 2;
		Ui.centred(g, "Secret vote", middle, top - 38, 1.5f, Ui.GOLD, false);
		Ui.centred(g, ClientState.seatName(vote.nominator()) + " nominated " + ClientState.seatName(vote.nominee()), middle, top - 20, 1f, Ui.TEXT, false);
		int y = top + HAND_SIZE + 14;
		for (Said line : said(state, vote)) {
			Ui.centred(g, line.words(), middle, y, 1f, line.colour(), false);
			y += 12;
		}
	}

	private record Said(String words, int colour) {
	}

	/** What is written under the hand. */
	private static List<Said> said(Snapshot state, Snapshot.Vote vote) {
		if (vote.myVoteLocked()) {
			return List.of(new Said(vote.myHand() ? "Your hand was up." : "The clock has passed you: you didn't vote.", Ui.TEXT));
		}
		if (!vote.canVote()) {
			return List.of(new Said("You have no vote left.", Ui.GREY));
		}
		Said now = new Said(vote.myHand() ? "Your hand is up" : "Your hand is down", Ui.TEXT);
		Said how = new Said(vote.myHand() ? "Click it to lower it" : "Click it to raise it", Ui.GREY);
		boolean dead = state.seats().stream().anyMatch(seat -> seat.id() == state.seatId() && !seat.alive());
		return dead ? List.of(now, how, new Said("This is your one vote.", Ui.GOLD)) : List.of(now, how);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return !settling.isOver() || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.input() == InputConstants.KEY_SPACE) {
			if (spaceBar.presses(ClientState.state(), takesAPress())) {
				raiseOrLower();
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		spaceBar.released(event);
		return super.keyReleased(event);
	}

	/** Esc: the game's own menu, as in the world. Once that is closed it is dark again. */
	@Override
	public void onClose() {
		minecraft.setScreenAndShow(new PauseScreen(true));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
