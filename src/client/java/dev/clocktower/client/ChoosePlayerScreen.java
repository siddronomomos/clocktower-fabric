package dev.clocktower.client;

import dev.clocktower.client.ui.CtButton;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;

/**
 * The table, there only to click a player in: whom a card is about. It is whoever's grimoire they have, with its
 * characters or its guesses; but its tabs are away, and a click on a player picks them and does nothing else. Any player
 * can be picked: the one looking, the dead, someone who is away.
 */
final class ChoosePlayerScreen extends GrimoireScreen {
	private final Screen opener;
	/** Whether the screen it goes back to still needs a player. */
	private final BooleanSupplier wanted;
	private final Consumer<Snapshot.Seat> then;

	private ChoosePlayerScreen(Screen opener, BooleanSupplier wanted, Consumer<Snapshot.Seat> then) {
		super("Click a player", new EdgeTabs.Open());
		this.opener = opener;
		this.wanted = wanted;
		this.then = then;
	}

	/** One player: the first click is the answer. */
	static ChoosePlayerScreen one(Screen opener, BooleanSupplier wanted, Consumer<Snapshot.Seat> then) {
		return new ChoosePlayerScreen(opener, wanted, then);
	}

	@Override
	protected Snapshot.Role role() {
		return ClientState.role();
	}

	@Override
	protected SeatLook look(Snapshot.Seat seat) {
		Snapshot state = state();
		return state.role() == Snapshot.Role.STORYTELLER ? SeatLook.inTheGrimoire(state, seat) : SeatLook.inTheirOwn(state, seat);
	}

	@Override
	protected String middleWords() {
		return title.getString();
	}

	@Override
	boolean tabsHidden() {
		return true;
	}

	@Override
	protected Gestures.SeatClick seatClick(Snapshot.Seat seat, double x, double y, boolean shift) {
		return Gestures.choosing(seat, List.of());
	}

	@Override
	protected List<Gestures.Entry> seatMenu(Snapshot.Seat seat) {
		return List.of();
	}

	@Override
	protected void perform(Gestures.Does does) {
		if (does instanceof Gestures.Does.Picks(var seats)) {
			leave();
			then.accept(ClientState.seat(seats.getFirst()));
		}
	}

	@Override
	protected void buildPanel(Snapshot state) {
		quick("Cancel", CtButton.Style.NORMAL, this::leave);
	}

	@Override
	public void tick() {
		if (!wanted.getAsBoolean()) {
			leave();
			return;
		}
		super.tick();
	}

	/** Esc, the grimoire's key and "Cancel" alike: back, with nobody picked. */
	@Override
	protected void leave() {
		minecraft.setScreenAndShow(opener);
	}
}
