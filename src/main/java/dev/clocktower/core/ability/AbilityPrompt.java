package dev.clocktower.core.ability;

/**
 * What the Storyteller needs to run an ability right now.
 *
 * @param roleId      the character whose ability this is
 * @param label       e.g. "Monk (P3)"
 * @param instruction what to ask the player, or what to do
 * @param minTargets  fewest players the player must choose
 * @param maxTargets  most players the player may choose
 * @param allowSelf   whether the player may choose themselves
 * @param livingOnly  whether only living players may be chosen
 */
public record AbilityPrompt(String roleId, String label, String instruction, int minTargets, int maxTargets,
                            boolean allowSelf, boolean livingOnly) {
}
