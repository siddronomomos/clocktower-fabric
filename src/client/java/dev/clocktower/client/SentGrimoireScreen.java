package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.client.ui.Ui;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.NightMessage;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * The Grimoire as it was sent to a player whose character looks at it (a Spy, a Widow): on their own screen, where they
 * can put it into their own grimoire; or on the Storyteller's, who looks back at what they sent. It is only looked at, and
 * it closes when its message goes, at dawn.
 */
final class SentGrimoireScreen extends GrimoireCopyScreen {
	private final int message;
	/** Whom the Storyteller sent it to; null on that player's own screen. */
	private final Integer sentTo;

	private SentGrimoireScreen(Screen parent, NightMessage message, Integer sentTo) {
		super(parent, message.grimoire().seenWith(ClientState.state()));
		this.message = message.id();
		this.sentTo = sentTo;
	}

	/** The one this player was sent with a message; {@code byItself} where they didn't click to open it. */
	static SentGrimoireScreen toMe(Screen parent, NightMessage message, boolean byItself) {
		SentGrimoireScreen screen = new SentGrimoireScreen(parent, message, null);
		if (byItself) {
			screen.settling.byItself();
		}
		return screen;
	}

	/** The one the Storyteller sent a player with a message. */
	static SentGrimoireScreen to(Screen parent, int seat, NightMessage message) {
		return new SentGrimoireScreen(parent, message, seat);
	}

	@Override
	protected boolean wanted() {
		Snapshot own = ClientState.state();
		List<NightMessage> messages = sentTo == null ? own.nightMessages()
			: own.seats().stream().filter(seat -> seat.id() == sentTo).findFirst().map(Snapshot.Seat::exchange).orElse(List.of());
		return messages.stream().anyMatch(is -> is.id() == message);
	}

	@Override
	protected void buildPanel(Snapshot copy) {
		heading("The Grimoire");
		text(sentTo == null ? "As the Storyteller sent it to you." : "As you sent it to " + seatName(sentTo) + ".", WHITE);
		bluffs(copy.bluffs().stream().map(TokenButton.Token::of).toList());
		backButton("Back");
		if (sentTo == null) {
			quick("Copy to my grimoire", CtButton.Style.PRIMARY, this::copyToMine);
		}
	}

	@Override
	protected UUID cornerPlayer() {
		Snapshot.Seat whose = seatById(sentTo == null ? ClientState.state().seatId() : sentTo);
		return whose == null ? super.cornerPlayer() : ClientState.uuid(whose.uuid());
	}

	/** (Short: a wider plate would lie over the top-left seat.) */
	@Override
	protected String selfTitle() {
		return sentTo == null ? "Shown to you" : "Sent to " + seatName(sentTo);
	}

	/** Their guesses and bluffs give way to what is in the copy: with any of their own to lose, it asks first. */
	private void copyToMine() {
		Snapshot own = ClientState.state();
		if (own.guesses().isEmpty() && own.myBluffs().stream().allMatch(Objects::isNull)) {
			copyNow();
			return;
		}
		minecraft.setScreenAndShow(new PickerScreen(this, "Replace your guesses?", List.of(new PickerScreen.Option("copy", "Copy to my grimoire",
			"Your guesses and bluffs give way to these. Your own reminder tokens stay")), copy -> copyNow()));
	}

	/** Theirs opens, to see it there. */
	private void copyNow() {
		ClientState.send(new Action.CopyToMyGrimoire(message));
		minecraft.setScreenAndShow(forRole());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		if (sentTo == null && NightCardsScreen.waiting()) {
			// (It stays open: they are looking at it. The way back leads to the message.)
			String line = "✉ A new message";
			int w = font.width(line) + 12;
			g.fill((width - w) / 2, 2, (width + w) / 2, 15, 0xE0281A30);
			g.centeredText(font, line, width / 2, 5, Ui.WHITE);
		}
	}
}
