package dev.clocktower.grimoire;

import dev.clocktower.action.Action;
import dev.clocktower.core.Pointing;
import dev.clocktower.core.SpecialFeature;
import dev.clocktower.grimoire.Gestures.Does;
import dev.clocktower.grimoire.Gestures.Entry;
import dev.clocktower.grimoire.Gestures.Offer;
import dev.clocktower.grimoire.Gestures.SeatClick;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The part of the {@link Gestures} that is about players pointing at players: what a click does while they do, and what has them do so. */
public final class PointingGestures {
	private PointingGestures() {
	}

	/** Whether whoever's grimoire this is points at players now. */
	public static boolean points(Snapshot state) {
		Snapshot.Pointing pointing = state.pointing();
		return pointing != null && pointing.mine() && !pointing.frozen();
	}

	/**
	 * Whether a player has nothing to do with the tokens but to point, from when they are asked to until it is over: once it
	 * is frozen too, so that a click a moment too late does nothing else.
	 */
	public static boolean onlyPoints(Snapshot state) {
		return state.role() == Snapshot.Role.PLAYER && state.pointing() != null;
	}

	/** What a player's click on a seat does then: they point at whoever they click, themselves too; at the same one again, at nobody. */
	static SeatClick click(Snapshot state, Snapshot.Seat seat) {
		Snapshot.Pointing pointing = state.pointing();
		List<String> hints = new ArrayList<>(pointsAt(state, seat));
		if (!points(state) || !pointing.among().contains(seat.id())) {
			return new SeatClick(new Does.Nothing(), hints, Offer.NONE);
		}
		boolean again = Objects.equals(pointing.fingers().get(state.seatId()), seat.id());
		hints.add(again ? "Click: point at nobody" : "Click: point at them");
		return new SeatClick(new Does.Send(new Action.Point(again ? null : seat.id())), hints, Offer.NONE);
	}

	/** Whom this player points at, while players point at each other, as the first line of their tooltip: "Points at Bob". */
	static List<String> pointsAt(Snapshot state, Snapshot.Seat seat) {
		Integer at = state.pointing() == null ? null : state.pointing().fingers().get(seat.id());
		return at == null ? List.of() : List.of("Points at " + Gestures.name(state.seats(), at));
	}

	/**
	 * Having players point, as this character has them do: at its time, with nothing else open. Between two players (the
	 * Fiddler's) they are chosen first.
	 */
	static Optional<Entry> start(Snapshot state, Snapshot.Character character) {
		boolean itsTime = state.phase() != null && character.specials().stream().anyMatch(special -> special.kind() == SpecialFeature.Kind.POINTING
			&& special.time().isNow(state.phase(), state.day()));
		if (!itsTime || !Gestures.playing(state) || !Gestures.nothingOpen(state)) {
			return Optional.empty();
		}
		return Optional.of(Pointing.Decides.of(character.id()).isBetweenTwo() ? Entry.of("Start pointing…", new Does.ChooseTwo(character.id()))
			: Entry.sends("Start pointing", new Action.StartPointing(character.id(), List.of())));
	}

	/** The same for the cog's menu, of the Fabled and Loric in the game: a player's character has it in the player's own menu. */
	public static List<Entry> start(Snapshot state) {
		return state.fabled().stream().flatMap(npc -> start(state, npc).stream()).toList();
	}

	/** Whether two could be chosen now for such a contest: its character is still in the game, at its time. */
	public static boolean canChooseTwo(Snapshot state, String character) {
		return start(state).stream().anyMatch(entry -> entry.does().equals(new Does.ChooseTwo(character)));
	}
}
