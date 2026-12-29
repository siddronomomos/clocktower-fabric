package dev.clocktower.core;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * Something a character brings to the game's own tools: the Spy is shown the Grimoire, the Bureaucrat's token makes a
 * vote count as three. Each character's are in the official data, under "special".
 *
 * @param kind  what it is
 * @param value what goes with it, as the data writes it: a card's words, how many votes a vote counts as, whose it is to
 *              point ({@link #THE_MINIONS}); "" for nothing
 * @param time  when it can be used
 */
public record SpecialFeature(Kind kind, String value, Time time) {
	/** What the data calls the Minions, where only they point (Lil' Monsta's). */
	public static final String THE_MINIONS = "minion";

	public SpecialFeature {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(value, "value");
		Objects.requireNonNull(time, "time");
	}

	/** Every feature there is, with its type and its name in the data. */
	public enum Kind {
		/** Nobody is dealt the character: one of another type is dealt in its place. */
		NOT_IN_THE_BAG("selection", "bag-disabled"),
		/** The character can be dealt more than once. */
		MORE_THAN_ONE("selection", "bag-duplicate"),
		/** While it is in the game, any good character can be dealt more than once. */
		MORE_THAN_ONE_GOOD("selection", "good-duplicate"),
		/** While it is in the game, any evil character can be dealt more than once. */
		MORE_THAN_ONE_EVIL("selection", "evil-duplicate"),
		/** Players each point at a player, and choose one together. */
		POINTING("ability", "pointing"),
		/** The dead who have spent their vote get it back. */
		GHOST_VOTES("ability", "ghost-votes"),
		/** The characters are sent out as the Storyteller gave them. */
		SENDS_CHARACTERS("ability", "distribute-roles"),
		/** The player may open their eyes at night. */
		OPEN_EYES("player", "open-eyes"),
		/** The player can be shown the Grimoire. */
		GRIMOIRE("signal", "grimoire"),
		/** The player can be shown a card with these words. */
		CARD("signal", "card"),
		/** The player can answer with these words. */
		ANSWER("signal", "player"),
		/** The votes are secret. */
		HIDDEN_VOTE("vote", "hidden"),
		/** The vote of a player with one of its tokens counts this many times. */
		VOTE_COUNTS_AS("vote", "multiplier"),
		/** The player with its first global token beside them is really this character. */
		TAKES_THE_PLACE("reveal", "replace-character"),
		/** Everyone sees its tokens. */
		PUBLIC_TOKENS("reminder", "public");

		private final String type;
		private final String name;

		Kind(String type, String name) {
			this.type = type;
			this.name = name;
		}

		/** The kind with this type and name in the data; empty for one the mod doesn't know. */
		public static Optional<Kind> of(String type, String name) {
			return Arrays.stream(values()).filter(kind -> kind.type.equals(type) && kind.name.equals(name)).findFirst();
		}
	}

	/** When a feature can be used, with its word in the data. */
	public enum Time {
		ANY(""),
		BEFORE_THE_GAME("pregame"),
		DAY("day"),
		NIGHT("night"),
		FIRST_DAY("firstDay"),
		OTHER_DAYS("otherDay"),
		FIRST_NIGHT("firstNight"),
		OTHER_NIGHTS("otherNight");

		private final String word;

		Time(String word) {
			this.word = word;
		}

		/** The time this word names; empty for one the mod doesn't know. */
		public static Optional<Time> of(String word) {
			return Arrays.stream(values()).filter(time -> time.word.equals(word)).findFirst();
		}

		/** Whether it is that time in a game in this phase, on this day (1 for the first). */
		public boolean isNow(Phase phase, int day) {
			return switch (this) {
				case ANY -> true;
				case BEFORE_THE_GAME -> phase == Phase.SETUP;
				case DAY -> phase == Phase.DAY;
				case NIGHT -> phase.isNight();
				case FIRST_DAY -> phase == Phase.DAY && day == 1;
				case OTHER_DAYS -> phase == Phase.DAY && day > 1;
				case FIRST_NIGHT -> phase == Phase.FIRST_NIGHT;
				case OTHER_NIGHTS -> phase == Phase.NIGHT;
			};
		}
	}
}
