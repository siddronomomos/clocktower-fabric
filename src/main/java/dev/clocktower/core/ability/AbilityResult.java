package dev.clocktower.core.ability;

import java.util.List;

/**
 * What happened when the Storyteller ran an ability.
 *
 * @param worked          false if the ability doesn't work because the player is poisoned, drunk,
 *                        or only believes they have this character
 * @param storytellerNote what the ability would do, for the Storyteller
 * @param suggestedInfo   for information abilities, the true answer, or null. The Storyteller
 *                        decides what the player is actually told.
 * @param suggestions     changes waiting for the Storyteller to apply (none if the ability didn't work)
 * @param answer          the true answer as it goes on a night card, piece by piece (a number, yes or no, players,
 *                        characters); empty if there are only the words of {@code suggestedInfo}
 */
public record AbilityResult(boolean worked, String storytellerNote, String suggestedInfo, List<Suggestion> suggestions, List<Part> answer) {
	/**
	 * A piece of an answer: a "player" (their seat's id), a "character" (its id), a "word", or the "grimoire" itself
	 * (for a character that looks at it).
	 */
	public record Part(String kind, String value) {
		public static Part grimoire() {
			return new Part("grimoire", "");
		}

		public static Part player(dev.clocktower.core.Seat seat) {
			return new Part("player", String.valueOf(seat.id()));
		}

		public static Part character(dev.clocktower.core.RoleDefinition role) {
			return new Part("character", role.id());
		}

		public static Part word(String word) {
			return new Part("word", word);
		}

		public static Part number(long number) {
			return new Part("word", String.valueOf(number));
		}

		public static Part yes(boolean yes) {
			return new Part("word", yes ? "Yes" : "No");
		}
	}

	public AbilityResult {
		suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
		answer = answer == null ? List.of() : List.copyOf(answer);
	}

	public AbilityResult(boolean worked, String storytellerNote, String suggestedInfo, List<Suggestion> suggestions) {
		this(worked, storytellerNote, suggestedInfo, suggestions, List.of());
	}

	public AbilityResult(boolean worked, String storytellerNote, String suggestedInfo) {
		this(worked, storytellerNote, suggestedInfo, List.of());
	}

	public boolean hasInfo() {
		return suggestedInfo != null;
	}

	AbilityResult withSuggestions(List<Suggestion> made) {
		return new AbilityResult(worked, storytellerNote, suggestedInfo, made, answer);
	}

	AbilityResult withAnswer(List<Part> parts) {
		return new AbilityResult(worked, storytellerNote, suggestedInfo, suggestions, parts);
	}
}
