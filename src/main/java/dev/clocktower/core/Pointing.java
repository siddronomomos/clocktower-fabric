package dev.clocktower.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Players each pointing at one player, to choose somebody together: who dies of a Boomdandy, who wins a Fiddler's contest,
 * who babysits Lil' Monsta ({@link SpecialFeature.Kind#POINTING}). They see whom the others point at, and may change
 * their mind until the Storyteller freezes it.
 */
public final class Pointing {
	/** What they decide by it, as the character has it. */
	public enum Decides {
		/** Whoever the most point at dies (the Boomdandy's). */
		WHO_DIES,
		/** Whoever of two the most point at wins, and their side with them; a tie is evil's (the Fiddler's). */
		WHO_WINS,
		/** Whom they agree on babysits, and is the Demon (Lil' Monsta's). */
		WHO_BABYSITS,
		/** Something the mod doesn't know of (a character of a script's own). */
		ANYTHING;

		/** What the players who point for this character decide. */
		public static Decides of(String characterId) {
			return switch (characterId) {
				case CharacterIds.BOOMDANDY -> WHO_DIES;
				case CharacterIds.FIDDLER -> WHO_WINS;
				case CharacterIds.LIL_MONSTA -> WHO_BABYSITS;
				default -> ANYTHING;
			};
		}

		/** Whether they point at one of two players, not at just anyone. */
		public boolean isBetweenTwo() {
			return this == WHO_WINS;
		}
	}

	/** What has just become of a pointing. */
	public enum Moment {
		/** They have been asked to point. */
		BEGUN,
		/** Nobody can change their mind any more: whom they point at stands. */
		FROZEN,
		/** It was frozen, and they may change their mind again. */
		AGAIN,
		/** It is over, whether it was frozen ({@link #isFrozen}) or called off before: everyone's hand comes down. */
		OVER
	}

	private final String characterId;
	private final Decides decides;
	private final boolean minions;
	/** The two they are to choose between; empty for anyone. */
	private final Set<Integer> between;
	private List<Integer> pointers = List.of();
	private List<Integer> among = List.of();
	/** Whom each points at, by seat, in the order they first pointed. */
	private final Map<Integer, Integer> fingers = new LinkedHashMap<>();
	private boolean frozen;

	/** @param minions whether it is the Minions who point, not everyone */
	Pointing(String characterId, Decides decides, boolean minions, Set<Integer> between) {
		this.characterId = characterId;
		this.decides = decides;
		this.minions = minions;
		this.between = Set.copyOf(between);
	}

	/**
	 * These point, at any of those here (or at one of the two of them it is between), in the order they sit. Whoever isn't
	 * among them any more points at nobody, unless whom they point at stands already; and nobody points at them.
	 *
	 * @return whether somebody was pointed at who is gone
	 */
	boolean isBy(List<Integer> whoPoint, List<Integer> here) {
		pointers = List.copyOf(whoPoint);
		among = here.stream().filter(seat -> between.isEmpty() || between.contains(seat)).toList();
		if (!frozen) {
			fingers.keySet().retainAll(pointers);
		}
		return fingers.values().removeIf(at -> !among.contains(at));
	}

	boolean isTheMinions() {
		return minions;
	}

	/** The character that brings it. */
	public String characterId() {
		return characterId;
	}

	/** What they decide by it. */
	public Decides decides() {
		return decides;
	}

	/** Who may point, in the order they sit. */
	public List<Integer> pointers() {
		return pointers;
	}

	/** Whom they may point at, in the order they sit. */
	public List<Integer> among() {
		return among;
	}

	/** Whom each points at, by seat; whoever points at nobody isn't there. */
	public Map<Integer, Integer> fingers() {
		return Collections.unmodifiableMap(new LinkedHashMap<>(fingers));
	}

	/** Whether nobody can change their mind any more. */
	public boolean isFrozen() {
		return frozen;
	}

	/** How many point at each player who is pointed at, in the order they sit. */
	public Map<Integer, Integer> count() {
		Map<Integer, Integer> count = new LinkedHashMap<>();
		for (int seat : among) {
			int at = Collections.frequency(fingers.values(), seat);
			if (at > 0) {
				count.put(seat, at);
			}
		}
		return count;
	}

	/** Whoever the most players point at: one, several with as many, or nobody. */
	public List<Integer> most() {
		Map<Integer, Integer> count = count();
		int most = count.values().stream().mapToInt(Integer::intValue).max().orElse(0);
		return count.entrySet().stream().filter(one -> one.getValue() == most).map(Map.Entry::getKey).toList();
	}

	/** Whether everyone who points at somebody points at the same player. */
	public boolean isAgreed() {
		return count().size() == 1;
	}

	/** One of them points at a player, or (null) at nobody. */
	void point(int from, Integer at) {
		if (at == null) {
			fingers.remove(from);
		} else {
			fingers.put(from, at);
		}
	}

	void freeze() {
		frozen = true;
	}

	/** They may change their mind again: those of them who are still here. */
	void thaw() {
		frozen = false;
		fingers.keySet().retainAll(pointers);
	}
}
