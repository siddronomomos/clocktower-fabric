package dev.clocktower.client;

import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;

/**
 * What a seat's token shows in someone's grimoire. In the Grimoire, and in a copy of it, that is who the player truly is;
 * in a player's own, what they know of themself and guess of the others; to someone outside the game, only who has been
 * revealed.
 *
 * @param character the character whose icon is on it; null for none
 * @param second    a second, smaller icon: the character they believe they are, or held while they were really another;
 *                  null for none
 * @param team      which of the icon's colours it has: the good one's, the evil one's or (null) neither's
 * @param ring      the colour of the ring round the token, or 0 for none
 * @param label     the character in words: for the tooltip, and on the token where there is no icon; "" for nothing known
 * @param chips     the reminder tokens and notes beside it
 * @param faceDown  whether it lies face down: while the Grimoire is revealed, until the Storyteller turns it over
 */
record SeatLook(Snapshot.Character character, Snapshot.Character second, Team team, int ring, String label, List<Chip> chips,
                boolean faceDown) {
	private static final int GOOD = 0xFF3A7ADE;
	private static final int EVIL = 0xFFD83A32;
	private static final int NONE = 0;
	private static final int PUBLIC_TOKEN = 0xFF8A6A1A;
	private static final int PRIVATE_TOKEN = 0xFF3A3A5A;
	private static final int OWN_NOTE = 0xFF2F5F3F;

	/**
	 * Something beside a seat: a reminder token, shown as the icon of the character it belongs to; or a custom one, or a
	 * note, shown as its words.
	 *
	 * @param colour what is behind the words
	 * @param source the character it belongs to; null or "" for a custom one
	 * @param marked whether it is marked as one everyone sees
	 * @param theirs whether whoever's grimoire this is may move it, or take it off: a public one in a player's own is the
	 *               Storyteller's
	 */
	record Chip(int id, int seatId, String label, int colour, String source, boolean marked, boolean theirs) {
		/** Whether it belongs to a character: it is drawn as that one's icon. */
		boolean hasIcon() {
			return source != null && !source.isBlank();
		}
	}

	/** As the Grimoire has it: who they truly are, and every reminder token. */
	static SeatLook inTheGrimoire(Snapshot state, Snapshot.Seat seat) {
		Snapshot.Character character = seat.character();
		List<Chip> chips = seat.tokens().stream().map(token -> new Chip(token.id(), seat.id(), token.label(),
			token.isPublic() ? PUBLIC_TOKEN : PRIVATE_TOKEN, token.source(), token.isPublic(), true)).toList();
		boolean faceDown = state.phase() == Phase.ENDED && character != null && !seat.shownToAll();
		return new SeatLook(character, seat.believes(), seat.team(), ring(seat.team()), names(state, seat), chips, faceDown);
	}

	/**
	 * Who a player is in the Grimoire, in words, and who they believe they are where that is another: "Empath (believes
	 * Monk)"; once the game is over, who they had been taken for: "Drunk (Chef)". "" for a seat with no character.
	 */
	static String names(Snapshot state, Snapshot.Seat seat) {
		if (seat.character() == null) {
			return "";
		}
		String other = state.phase() == Phase.ENDED ? " (" : " (believes ";
		return seat.character().name() + (seat.believes() == null ? "" : other + seat.believes().name() + ")");
	}

	/** As a player's own grimoire has it: their own character, their guesses, the public tokens and their own. */
	static SeatLook inTheirOwn(Snapshot state, Snapshot.Seat seat) {
		int id = seat.id();
		List<Chip> chips = new ArrayList<>();
		state.publicTokens().stream().filter(token -> token.seat() == id).forEach(token ->
			chips.add(new Chip(token.id(), id, token.label(), PUBLIC_TOKEN, token.source(), true, false)));
		state.notes().stream().filter(note -> note.seat() == id).forEach(note ->
			chips.add(new Chip(note.id(), id, note.label(), OWN_NOTE, note.source(), false, true)));
		if (seat.revealed() != null) {
			return revealed(seat.revealed(), chips);
		}
		boolean faceDown = state.phase() == Phase.ENDED && !seat.empty();
		if (id == state.seatId()) {
			// (In the colours of the alignment they were told, or else of their character's usual one.)
			Snapshot.Character own = state.me() == null ? null : state.me().character();
			Team told = state.me() == null ? null : state.me().team();
			Team team = told != null ? told : Icons.usualTeam(own);
			return new SeatLook(own, null, team, ring(team == null ? Team.GOOD : team), own == null ? "You" : own.name(), chips, faceDown);
		}
		Snapshot.Guess guess = state.guesses().get(id);
		if (guess == null) {
			return new SeatLook(null, null, null, NONE, "", chips, faceDown);
		}
		// (A guess says nothing of their side, unless it came with a copy of the Grimoire.)
		String label = guess.character().name() + (guess.team() == null ? "" : ", " + guess.team().displayName()) + "?";
		return new SeatLook(guess.character(), null, guess.team(), ring(guess.team()), label, chips, faceDown);
	}

	/** As anyone may see it: nothing, until the Storyteller has revealed them. */
	static SeatLook toOnlookers(Snapshot.Seat seat) {
		return seat.revealed() == null ? new SeatLook(null, null, null, NONE, "", List.of(), false) : revealed(seat.revealed(), List.of());
	}

	/** Who a revealed player was: their character, their alignment, and the reminder tokens that were beside them. */
	private static SeatLook revealed(Snapshot.Revealed was, List<Chip> chips) {
		String who = was.character().name() + (was.held() == null ? "" : " (" + was.held().name() + ")") + ", " + was.team().displayName();
		return new SeatLook(was.character(), was.held(), was.team(), ring(was.team()),
			was.tokens().isEmpty() ? who : who + " [" + String.join(", ", was.tokens()) + "]", chips, false);
	}

	private static int ring(Team team) {
		return team == Team.GOOD ? GOOD : team == Team.EVIL ? EVIL : NONE;
	}
}
