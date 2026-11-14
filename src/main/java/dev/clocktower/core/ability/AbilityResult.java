package dev.clocktower.core.ability;

/**
 * What happened when an ability was used.
 *
 * @param worked         false if the ability had no effect because the player is poisoned, drunk,
 *                       or only believes they have this character
 * @param storytellerNote what happened, for the Storyteller
 * @param suggestedInfo  for information abilities, the true answer to show the player, or null. When
 *                       {@code worked} is false the Storyteller may show something else instead.
 */
public record AbilityResult(boolean worked, String storytellerNote, String suggestedInfo) {
	public boolean hasInfo() {
		return suggestedInfo != null;
	}
}
