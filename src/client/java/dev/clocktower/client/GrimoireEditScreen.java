package dev.clocktower.client;

import dev.clocktower.action.Action;
import dev.clocktower.client.ui.CtButton;
import dev.clocktower.core.InfoCard;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.grimoire.GrimoireCopies;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.Snapshot.GrimoireCopy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;

/**
 * The copy of the Grimoire a player is to be sent, while the Storyteller makes it: other characters, or none; the other
 * side; reminder tokens added, moved and taken off; and other bluffs, or none. Every click here changes the copy alone.
 * Nothing reaches the player before the first button is pressed.
 */
final class GrimoireEditScreen extends GrimoireCopyScreen {
	private final List<Integer> to;
	private final String doneWords;
	private final Consumer<GrimoireCopy> done;

	private GrimoireEditScreen(Screen parent, List<Integer> to, GrimoireCopy copy, String doneWords, Consumer<GrimoireCopy> done) {
		super(parent, copy);
		this.to = List.copyOf(to);
		this.doneWords = doneWords;
		this.done = done;
	}

	/** A copy to show a player at once: it is all of the message. */
	static GrimoireEditScreen toShow(Screen parent, int seat) {
		return new GrimoireEditScreen(parent, List.of(seat), fresh(), "Show it to " + ClientState.seatName(seat), copy -> ClientState.send(
			new Action.SendMessage(List.of(seat), List.of(Action.Card.of(InfoCard.GRIMOIRE)), GrimoireCopies.toSend(copy))));
	}

	/** A copy to go in a message to these players: as it was left, or a new one where there is none (null). */
	static GrimoireEditScreen forMessage(Screen parent, List<Integer> to, GrimoireCopy left, Consumer<GrimoireCopy> put) {
		return new GrimoireEditScreen(parent, to, left == null ? fresh() : left, "Put it in the message", put);
	}

	/** The Grimoire as it is now. */
	private static GrimoireCopy fresh() {
		return GrimoireCopies.of(ClientState.state());
	}

	/** While whoever it is for is there, and the Grimoire is this player's to show. */
	@Override
	protected boolean wanted() {
		Snapshot own = ClientState.state();
		return own.role() == Snapshot.Role.STORYTELLER && to.stream().allMatch(seat -> own.seats().stream()
			.anyMatch(at -> at.id() == seat && !at.empty()));
	}

	private void change(GrimoireCopy changed) {
		copy(changed);
		rebuildWidgets();
	}

	// ------------------------------------------------------------ the panel

	@Override
	protected void buildPanel(Snapshot state) {
		heading(selfTitle());
		text(String.join(" · ", ClientState.state().seats().stream().filter(seat -> to.contains(seat.id()))
			.flatMap(seat -> seat.caveats().stream()).distinct().toList()), GOLD);
		GrimoireCopies.withoutDemonAndMagician(copy()).ifPresent(without ->
			button("Take out the Demon and the Magician", () -> change(without)));
		List<Snapshot.Character> bluffs = copy().bluffs();
		List<TokenButton.Token> places = new ArrayList<>();
		for (int i = 0; i < Math.min(PickerScreen.BLUFFS, bluffs.size() + 1); i++) {
			places.add(bluffPlace(i, bluffs));
		}
		bluffs(places);
		if (!bluffs.isEmpty()) {
			button("Take the bluffs out", () -> change(copy().withBluffs(List.of())));
		}
		quick(doneWords, CtButton.Style.PRIMARY, () -> {
			leave();
			done.accept(copy());
		});
		quick("Start again", CtButton.Style.NORMAL, () -> change(fresh()));
		backButton("Cancel");
	}

	private TokenButton.Token bluffPlace(int place, List<Snapshot.Character> bluffs) {
		if (place == bluffs.size()) {
			return new TokenButton.Token(null, "", "Add a bluff", () -> pickBluff(place), null);
		}
		Snapshot.Character bluff = bluffs.get(place);
		return new TokenButton.Token(bluff, bluff.name(), TokenButton.Token.described(bluff) + "\nClick: another\nRight-click: take it out",
			() -> pickBluff(place), () -> {
				List<Snapshot.Character> left = new ArrayList<>(copy().bluffs());
				left.remove(place);
				change(copy().withBluffs(left));
			});
	}

	private void pickBluff(int place) {
		minecraft.setScreenAndShow(PickerScreen.bluff(this, ClientState.state(), copy().bluffs(), place, now -> change(copy().withBluffs(now))));
	}

	@Override
	protected UUID cornerPlayer() {
		return ClientState.uuid(seatById(to.getFirst()).uuid());
	}

	@Override
	protected String selfTitle() {
		return "For " + ClientState.seatNames(to);
	}

	// ------------------------------------------------------------ the table

	@Override
	protected Gestures.SeatClick seatClick(Snapshot.Seat seat, double x, double y, boolean shift) {
		return Gestures.copyClick(seat);
	}

	@Override
	protected List<Gestures.Entry> seatMenu(Snapshot.Seat seat) {
		return Gestures.copyMenu(seat);
	}

	@Override
	protected boolean changesTokens() {
		return true;
	}

	@Override
	protected void perform(Gestures.Does does) {
		switch (does) {
			case Gestures.Does.ChangeCharacter(var seat) -> minecraft.setScreenAndShow(new PickerScreen(this, "Character for " + seatName(seat),
				PickerScreen.playersCharacters(ClientState.state()), picked -> change(GrimoireCopies.withCharacter(copy(), seat, picked.character()))));
			case Gestures.Does.TakeCharacterOff(var seat) -> change(GrimoireCopies.withCharacter(copy(), seat, null));
			case Gestures.Does.TurnSide(var seat) -> change(GrimoireCopies.turned(copy(), seat));
			case Gestures.Does.AddToken(var seat) -> TokenPicker.ofTheGrimoire(this, "Token for " + seatName(seat), ClientState.state(),
				(source, words) -> change(GrimoireCopies.withToken(copy(), seat, words, source)));
			case Gestures.Does.TakeTokenOff(var token) -> change(GrimoireCopies.withoutToken(copy(), token));
			default -> {
				// (Nothing else is offered here.)
			}
		}
	}

	@Override
	protected void chipMoved(SeatLook.Chip chip, int toSeat) {
		change(GrimoireCopies.withTokenMoved(copy(), chip.id(), toSeat));
	}

	@Override
	protected void chipAltClicked(SeatLook.Chip chip, boolean shift) {
		change(GrimoireCopies.withoutToken(copy(), chip.id()));
	}
}
