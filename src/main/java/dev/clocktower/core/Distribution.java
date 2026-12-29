package dev.clocktower.core;

/**
 * How many of each character type a game uses for a given number of
 * (non-Traveller) players, before any setup-changing characters adjust it.
 * Games run from 5 to 15 such players; anyone beyond that joins as a Traveller.
 */
public record Distribution(int townsfolk, int outsiders, int minions, int demons) {
	public static final int MIN_PLAYERS = 5;
	public static final int MAX_PLAYERS = 15;

	/** Whether a game can have this many players (not counting Travellers). */
	public static boolean isFor(int players) {
		return players >= MIN_PLAYERS && players <= MAX_PLAYERS;
	}

	public static Distribution forPlayerCount(int players) {
		if (!isFor(players)) {
			throw new GameRuleException("A game needs " + MIN_PLAYERS + " to " + MAX_PLAYERS
				+ " players (not counting Travellers), but there are " + players + ".");
		}
		return switch (players) {
			case 5 -> new Distribution(3, 0, 1, 1);
			case 6 -> new Distribution(3, 1, 1, 1);
			case 7 -> new Distribution(5, 0, 1, 1);
			case 8 -> new Distribution(5, 1, 1, 1);
			case 9 -> new Distribution(5, 2, 1, 1);
			case 10 -> new Distribution(7, 0, 2, 1);
			case 11 -> new Distribution(7, 1, 2, 1);
			case 12 -> new Distribution(7, 2, 2, 1);
			case 13 -> new Distribution(9, 0, 3, 1);
			case 14 -> new Distribution(9, 1, 3, 1);
			default -> new Distribution(9, 2, 3, 1);
		};
	}

	public int countOf(CharacterType type) {
		return switch (type) {
			case TOWNSFOLK -> townsfolk;
			case OUTSIDER -> outsiders;
			case MINION -> minions;
			case DEMON -> demons;
			default -> 0;
		};
	}

	/** The same table with this many more Outsiders in place of as many Townsfolk (below 0: fewer), as far as there are any. */
	public Distribution withOutsiders(int added) {
		int changed = Math.clamp(outsiders + added, 0, townsfolk + outsiders);
		return new Distribution(townsfolk + outsiders - changed, changed, minions, demons);
	}

	public int total() {
		return townsfolk + outsiders + minions + demons;
	}
}
