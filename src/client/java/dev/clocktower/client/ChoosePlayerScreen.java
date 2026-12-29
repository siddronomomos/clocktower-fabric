package dev.clocktower.client;

import dev.clocktower.client.ui.CtButton;
import dev.clocktower.grimoire.Gestures;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;

/**
 * The table, there only to click a player in: whom a card is about, or who gets a message. It is whoever's grimoire they
 * have, with its characters or its guesses; but its tabs are away, and a click on a player picks them and does nothing
 * else. Any player can be picked: the one looking, the dead, someone who is away.
 */
final class ChoosePlayerScreen extends GrimoireScreen {
	private static final int PICKED = 0xFF40FF40;

	private final Screen opener;
	/** Whether the screen it goes back to still needs a player. */
	private final BooleanSupplier wanted;
	private final HowMany howMany;
	private final Consumer<List<Integer>> then;
	private List<Integer> picked;

	private enum HowMany {
		/** The first click is the answer. */
		ONE("Click a player"),
		/** One player or more, and then Done. */
		SEVERAL("Click the players"),
		/** Two, and then Done: a third takes the place of the one clicked last. */
		TWO("Click the two players");

		private final String words;

		HowMany(String words) {
			this.words = words;
		}
	}

	private ChoosePlayerScreen(Screen opener, BooleanSupplier wanted, HowMany howMany, List<Integer> picked, Consumer<List<Integer>> then) {
		super(howMany.words, new EdgeTabs.Open());
		this.opener = opener;
		this.wanted = wanted;
		this.howMany = howMany;
		this.picked = List.copyOf(picked);
		this.then = then;
	}

	/** One player: the first click is the answer. */
	static ChoosePlayerScreen one(Screen opener, BooleanSupplier wanted, Consumer<Snapshot.Seat> then) {
		return new ChoosePlayerScreen(opener, wanted, HowMany.ONE, List.of(), picked -> then.accept(ClientState.seat(picked.getFirst())));
	}

	/** One player or more, with those already picked. */
	static ChoosePlayerScreen several(Screen opener, BooleanSupplier wanted, List<Integer> picked, Consumer<List<Integer>> then) {
		return new ChoosePlayerScreen(opener, wanted, HowMany.SEVERAL, picked, then);
	}

	/** Two players, with one of them picked to begin with, perhaps. */
	static ChoosePlayerScreen two(Screen opener, BooleanSupplier wanted, List<Integer> picked, Consumer<List<Integer>> then) {
		return new ChoosePlayerScreen(opener, wanted, HowMany.TWO, picked, then);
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
	protected int seatOutline(Snapshot.Seat seat) {
		return picked.contains(seat.id()) ? PICKED : 0;
	}

	@Override
	protected Gestures.SeatClick seatClick(Snapshot.Seat seat, double x, double y, boolean shift) {
		return Gestures.choosing(seat, picked);
	}

	@Override
	protected List<Gestures.Entry> seatMenu(Snapshot.Seat seat) {
		return List.of();
	}

	@Override
	protected void perform(Gestures.Does does) {
		if (does instanceof Gestures.Does.Picks(var seats)) {
			picked = howMany == HowMany.TWO && seats.size() > 2 ? List.of(seats.getFirst(), seats.getLast()) : seats;
			if (howMany == HowMany.ONE) {
				finish();
			}
		}
	}

	@Override
	protected void buildPanel(Snapshot state) {
		if (howMany == HowMany.SEVERAL) {
			quick("Everyone", CtButton.Style.NORMAL, () -> {
				picked = state().seats().stream().filter(seat -> !seat.empty()).map(Snapshot.Seat::id).toList();
				rebuildWidgets();
			});
		}
		if (howMany != HowMany.ONE) {
			quick("Done", CtButton.Style.PRIMARY, picked.isEmpty() || howMany == HowMany.TWO && picked.size() < 2 ? null : this::finish);
		}
		quick("Cancel", CtButton.Style.NORMAL, this::leave);
	}

	private void finish() {
		List<Integer> answer = picked;
		leave();
		then.accept(answer);
	}

	@Override
	public void tick() {
		if (!wanted.getAsBoolean()) {
			leave();
			return;
		}
		List<Integer> there = new ArrayList<>(picked);
		there.removeIf(id -> seatById(id) == null || seatById(id).empty());
		if (there.size() < picked.size()) {
			picked = there;
			rebuildWidgets();
		}
		super.tick();
	}

	/** Esc, the grimoire's key and "Cancel" alike: back, with nobody picked. */
	@Override
	protected void leave() {
		minecraft.setScreenAndShow(opener);
	}
}
