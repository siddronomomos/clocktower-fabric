package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.Phase;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the clicks and keys in a grimoire may do, decided from the state it is drawn from, whose grimoire it is and what
 * it holds: whether it is only looked at, and what a left click on a seat does with what its tooltip says and what it
 * shows the mouse.
 */
public final class Gestures {
	/** The last line of the Storyteller's tooltip on a seat. */
	private static final String REST = "Right-click: everything else. Middle-click: follow";
	/** A player's line for the faint purple token by a seat. */
	private static final String ADD_TOKEN = "The purple token beside it: add a reminder token";

	private Gestures() {
	}

	/**
	 * Whether this grimoire is only looked at: the Grimoire the Storyteller is showing a player whose character looks
	 * at it. It is drawn as the Storyteller's own is, but nothing in it answers a click or a key that would change the
	 * game.
	 */
	public static boolean lookOnly(Snapshot state) {
		return state instanceof Snapshot.ShownGrimoire;
	}

	/**
	 * What a grimoire holds that a click on a seat reads.
	 *
	 * @param pickedUp the player picked up; null if none
	 * @param exileBy  the player whose exile call is being made, while the Storyteller is to click the Traveller; null
	 *                 if none
	 * @param picks    the players clicked for the open prompt, in the order they were clicked
	 */
	public record Held(Integer pickedUp, Integer exileBy, List<Integer> picks) {
		public Held {
			picks = List.copyOf(picks);
		}
	}

	/** What a left click on a seat does. */
	public sealed interface Click {
		/** Sends it to the game. */
		record Send(Action action) implements Click {
		}

		/** Sends the nomination, and the player picked up is put down. */
		record Nominate(Action.Nominate action) implements Click {
		}

		/** Sends the call, and the exile call being made is over. */
		record CallForExile(Action.CallForExile action) implements Click {
		}

		/** A picker first: the Storyteller's, how the player died; a player's, what they guess the player is. */
		record Ask(int seat) implements Click {
		}

		/** The players clicked for the open prompt become these. */
		record Picks(List<Integer> seats) implements Click {
			public Picks {
				seats = List.copyOf(seats);
			}
		}

		/** Picks the player up, with their short menu. */
		record PickUp(int seat) implements Click {
		}

		/** Puts the player picked up down. */
		record PutDown() implements Click {
		}

		record Nothing() implements Click {
		}
	}

	/** What a seat shows the mouse: the shroud or the vote token faintly where a click puts it, or a pointing hand. */
	public enum Offer {
		NONE, SHROUD, VOTE_TOKEN, HAND
	}

	/**
	 * A left click on a seat, the lines that end its tooltip, and what it shows the mouse.
	 *
	 * @param hints what the mouse buttons do there, as the tooltip's last lines; empty where nothing is said
	 * @param offer the hand wherever the mouse is; the shroud and the vote token only for the mouse there
	 */
	public record SeatClick(Click click, List<String> hints, Offer offer) {
		public SeatClick {
			hints = List.copyOf(hints);
		}
	}

	/**
	 * What a left click on this seat does in a viewer's grimoire drawn from this state, with what the grimoire holds.
	 *
	 * @param viewer    whose grimoire it is, and so whose rules the click follows: the Storyteller's, a player's or an
	 *                  onlooker's
	 * @param top       whether the mouse is on the top quarter of the token, where the shroud goes
	 * @param voteToken whether it is on the vote token's place in the middle of the shroud
	 * @param shift     whether Shift is held; only the click reads it (the tooltip's words and what the seat shows are the
	 *                  same either way)
	 */
	public static SeatClick seatClick(Snapshot state, Snapshot.Role viewer, Snapshot.Seat seat, Held held, boolean top,
		boolean voteToken, boolean shift) {
		if (lookOnly(state)) {
			return new SeatClick(new Click.Nothing(), List.of(), Offer.NONE);
		}
		return switch (viewer) {
			case NONE -> onlooker(state, seat);
			case PLAYER -> player(state, seat);
			case STORYTELLER -> storyteller(state, seat, held, top, voteToken, shift);
		};
	}

	/** Someone outside the game: an empty seat is anyone's to take; a player is followed, or no more. */
	private static SeatClick onlooker(Snapshot state, Snapshot.Seat seat) {
		if (seat.empty()) {
			return new SeatClick(new Click.Send(new Action.ClaimSeat(seat.id())), List.of("Click: take this seat"), Offer.NONE);
		}
		boolean following = Objects.equals(state.following(), seat.id());
		return new SeatClick(new Click.Send(new Action.Follow(seat.id())),
			List.of(following ? "Click: stop following" : "Click: follow (they glow for you)"), Offer.NONE);
	}

	/** A player guesses the others' characters. */
	private static SeatClick player(Snapshot state, Snapshot.Seat seat) {
		boolean own = seat.id() == state.seatId();
		Click click = own ? new Click.Nothing() : new Click.Ask(seat.id());
		List<String> hints;
		if (seat.revealed() != null) {
			hints = List.of("Revealed by the Storyteller");
		} else if (state.phase() == Phase.ENDED) {
			hints = List.of("Face down until the Storyteller reveals it");
		} else {
			hints = own ? List.of(ADD_TOKEN) : List.of("Click: guess their character", ADD_TOKEN);
		}
		return new SeatClick(click, hints, Offer.NONE);
	}

	/**
	 * The Storyteller: an exile call being made takes any click; after the game a click reveals; by day, with a player
	 * picked up and no vote or prompt, the others carry the hand; then a dead player's vote token, the top quarter (the
	 * shroud), the open prompt's picks; by day with no vote, a player picked up and an ability open that is run by hand
	 * or takes no player, a click on another player nominates them; else the player is picked up, or put down.
	 */
	private static SeatClick storyteller(Snapshot state, Snapshot.Seat seat, Held held, boolean top, boolean voteToken,
		boolean shift) {
		int id = seat.id();
		Phase phase = Objects.requireNonNullElse(state.phase(), Phase.SETUP);
		boolean shrouds = phase != Phase.SETUP && phase != Phase.ENDED;
		boolean onTop = top && shrouds;
		Integer up = held.pickedUp();
		Snapshot.Prompt prompt = state.prompt();
		if (held.exileBy() != null) {
			List<String> hints = phase == Phase.ENDED ? ended(seat) : onTop ? shroud(seat, phase) : menu(phase);
			return new SeatClick(new Click.CallForExile(new Action.CallForExile(held.exileBy(), id)), hints,
				onTop && seat.alive() ? Offer.SHROUD : Offer.NONE);
		}
		if (phase == Phase.ENDED) {
			// After the game a click on a player shows everyone who they were.
			Click click = seat.shownToAll() || seat.revealing() ? new Click.Nothing() : new Click.Send(new Action.RevealCharacter(id));
			return new SeatClick(click, ended(seat), Offer.NONE);
		}
		boolean nominates = up != null && up != id && phase == Phase.DAY && state.vote() == null;
		if (nominates && prompt == null) {
			// Wherever on their token the click lands, they are nominated (never shrouded by mistake).
			return new SeatClick(new Click.Nominate(new Action.Nominate(up, id)),
				List.of("Click: " + name(state, up) + " nominates " + seat.name(), REST), Offer.HAND);
		}
		// The vote token's place lies mostly in the top quarter: a click there is for the vote token, not the shroud under it.
		if (voteToken && !seat.alive() && shrouds) {
			Click click = new Click.Send(seat.ghost() ? new Action.TakeGhostVote(id) : new Action.GiveGhostVote(id));
			return new SeatClick(click, List.of(seat.ghost() ? "Click: mark their ghost vote used" : "Click: give back their ghost vote"),
				seat.ghost() ? Offer.VOTE_TOKEN : Offer.NONE);
		}
		if (onTop) {
			// With Shift it is a correction: no show, nothing said to the town (and no question about how they died).
			Click click = !seat.alive() ? new Click.Send(new Action.Revive(id, shift))
				: shift ? new Click.Send(new Action.Kill(id, true))
				: phase == Phase.DAY ? new Click.Send(new Action.Kill(id, false)) : new Click.Ask(id);
			return new SeatClick(click, shroud(seat, phase), seat.alive() ? Offer.SHROUD : Offer.NONE);
		}
		if (prompt != null && prompt.automatic() && prompt.max() > 0) {
			List<Integer> picks = new ArrayList<>(held.picks());
			Click click;
			if (picks.remove(Integer.valueOf(id))) {
				click = new Click.Picks(picks);
			} else if (picks.size() < prompt.max()) {
				picks.add(id);
				click = new Click.Picks(picks);
			} else {
				click = new Click.Nothing();
			}
			return new SeatClick(click, menu(phase), Offer.NONE);
		}
		if (nominates) {
			return new SeatClick(new Click.Nominate(new Action.Nominate(up, id)), menu(phase), Offer.NONE);
		}
		return new SeatClick(up != null && up == id ? new Click.PutDown() : new Click.PickUp(id), menu(phase), Offer.NONE);
	}

	private static List<String> ended(Snapshot.Seat seat) {
		return List.of(seat.shownToAll() ? "Everyone has been shown their character"
			: seat.revealing() ? "Being revealed…" : "Click: reveal them to everyone");
	}

	private static List<String> shroud(Snapshot.Seat seat, Phase phase) {
		return List.of(seat.alive() ? (phase == Phase.DAY ? "Click: shroud (kill)" : "Click: shroud (choose how they died)")
			: "Click: remove the shroud (revive)", "Shift-click: the same, silently (no show, nothing said)", REST);
	}

	private static List<String> menu(Phase phase) {
		return List.of(phase == Phase.DAY ? "Click: character, alignment, nominate"
			: "Click: character and alignment" + (phase == Phase.SETUP ? "" : ", night card"), REST);
	}

	private static String name(Snapshot state, int seat) {
		return state.seats().stream().filter(s -> s.id() == seat).map(Snapshot.Seat::name).findFirst().orElse("?");
	}
}
