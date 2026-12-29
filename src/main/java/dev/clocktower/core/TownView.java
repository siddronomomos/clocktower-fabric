package dev.clocktower.core;

import java.util.List;
import java.util.Optional;

/**
 * What the whole town sees of the game ({@link Game#townView}). Nothing here is secret.
 *
 * @param phase       the phase the town takes the game to be in
 * @param votesNeeded the votes the vote that is open needs (an exile's, or an execution's); with none open, an execution's
 * @param vote        the vote that is open, or null
 * @param aboutToDie  the seat that is marked for execution, or null
 * @param seats       everyone in the circle, in seat order
 * @param tokens      the reminder tokens that are public
 */
public record TownView(Phase phase, int day, int night, int votesNeeded, Vote vote, Integer aboutToDie, List<PublicSeat> seats,
                       List<ReminderToken> tokens) {
	/**
	 * The vote that is open. Of a secret one nobody sees a hand, whom the clock has passed or what it has come to: whoever
	 * shows the town anything of a vote goes by this, and not by the vote itself.
	 *
	 * @param hands  the raised hands, by seat, in the order they went up
	 * @param locked whom the clock has passed, in that order
	 * @param count  what the vote has come to so far
	 */
	public record Vote(Nomination.Kind kind, int nominator, int nominee, boolean secret, List<Integer> hands, List<Integer> locked, int count) {
	}

	/**
	 * What everyone can see about a seat. Traveller characters are public;
	 * everyone else's character is not.
	 */
	public record PublicSeat(
		int seatId,
		String name,
		boolean alive,
		boolean hasGhostVote,
		String travellerCharacter,
		boolean connected
	) {
	}

	public TownView {
		seats = List.copyOf(seats);
		tokens = List.copyOf(tokens);
	}

	/** A seat of the circle; empty when there is no such seat. */
	public Optional<PublicSeat> seat(int seatId) {
		return seats.stream().filter(seat -> seat.seatId() == seatId).findFirst();
	}

	/** The votes an execution needs: half of those the town takes to be alive, rounded up. */
	public int votesToExecute() {
		return votesToExecute(seats);
	}

	static int votesToExecute(List<PublicSeat> seats) {
		int living = (int) seats.stream().filter(PublicSeat::alive).count();
		return (living + 1) / 2;
	}
}
