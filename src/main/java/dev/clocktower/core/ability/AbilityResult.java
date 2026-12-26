package dev.clocktower.core.ability;

import java.util.List;
import dev.clocktower.core.PieceKind;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;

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
	/** A piece of an answer: what it is, and the seat's id, the character's id or the word (nothing for the Grimoire). */
	public record Part(PieceKind kind, String value) {
		public static Part grimoire() {
			return new Part(PieceKind.GRIMOIRE, "");
		}

		public static Part player(Seat seat) {
			return new Part(PieceKind.PLAYER, String.valueOf(seat.id()));
		}

		public static Part character(RoleDefinition role) {
			return new Part(PieceKind.CHARACTER, role.id());
		}

		public static Part word(String word) {
			return new Part(PieceKind.WORD, word);
		}

		public static Part number(long number) {
			return new Part(PieceKind.WORD, String.valueOf(number));
		}

		public static Part yes(boolean yes) {
			return new Part(PieceKind.WORD, yes ? "Yes" : "No");
		}
	}

	public AbilityResult {
		suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
		answer = answer == null ? List.of() : List.copyOf(answer);
	}

	/** A result as an ability gives it: its suggestions and its answer are put in afterwards. */
	AbilityResult(boolean worked, String storytellerNote, String suggestedInfo) {
		this(worked, storytellerNote, suggestedInfo, List.of(), List.of());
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
