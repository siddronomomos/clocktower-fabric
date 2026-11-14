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
 */
public record AbilityResult(boolean worked, String storytellerNote, String suggestedInfo, List<Suggestion> suggestions) {
	public AbilityResult {
		suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
	}

	public AbilityResult(boolean worked, String storytellerNote, String suggestedInfo) {
		this(worked, storytellerNote, suggestedInfo, List.of());
	}

	public boolean hasInfo() {
		return suggestedInfo != null;
	}

	AbilityResult withSuggestions(List<Suggestion> made) {
		return new AbilityResult(worked, storytellerNote, suggestedInfo, made);
	}
}
