package dev.clocktower.core.ability;

import java.util.List;

/**
 * What the Storyteller needs to run an ability right now.
 *
 * @param roleId        the character whose ability this is
 * @param label         e.g. "Monk (P3)"
 * @param instruction   what to ask the player, or what to do
 * @param minTargets    fewest players the player must choose
 * @param maxTargets    most players the player may choose
 * @param allowSelf     whether the player may choose themselves
 * @param livingOnly    whether only living players may be chosen
 * @param deadOnly      whether only dead players may be chosen
 * @param notAgain      the seats chosen last night, which may not be chosen again tonight
 * @param characters    how many characters are chosen as well as the players (0 or 1)
 * @param byStoryteller true if the choice isn't asked of the player tonight: the Storyteller enters it (what a dead
 *                      player chose aloud by day, or a choice that is the Storyteller's own)
 * @param yesOrNo       whether the choice is a yes or a no: the player themself for a yes, nobody for a no
 */
public record AbilityPrompt(String roleId, String label, String instruction, int minTargets, int maxTargets,
                            boolean allowSelf, boolean livingOnly, boolean deadOnly, List<Integer> notAgain, int characters,
                            boolean byStoryteller, boolean yesOrNo) {
	public AbilityPrompt {
		notAgain = notAgain == null ? List.of() : List.copyOf(notAgain);
	}

	public AbilityPrompt(String roleId, String label, String instruction, int minTargets, int maxTargets,
	                     boolean allowSelf, boolean livingOnly) {
		this(roleId, label, instruction, minTargets, maxTargets, allowSelf, livingOnly, false, List.of(), 0, false, false);
	}

	/** Whether there is anything to choose: players, or a character. */
	public boolean needsChoice() {
		return maxTargets > 0 || characters > 0;
	}

	/** This prompt, for dead players only. */
	public AbilityPrompt ofTheDead() {
		return new AbilityPrompt(roleId, label, instruction, minTargets, maxTargets, allowSelf, false, true, notAgain, characters, byStoryteller, yesOrNo);
	}

	/** This prompt, without the players chosen last night. */
	public AbilityPrompt notAgain(List<Integer> seatIds) {
		return new AbilityPrompt(roleId, label, instruction, minTargets, maxTargets, allowSelf, livingOnly, deadOnly, seatIds, characters, byStoryteller, yesOrNo);
	}

	/** This prompt, with a character to choose as well. */
	public AbilityPrompt withCharacter() {
		return new AbilityPrompt(roleId, label, instruction, minTargets, maxTargets, allowSelf, livingOnly, deadOnly, notAgain, 1, byStoryteller, yesOrNo);
	}

	/** This prompt, for the Storyteller to fill in: the player isn't asked. */
	public AbilityPrompt forStoryteller() {
		return new AbilityPrompt(roleId, label, instruction, minTargets, maxTargets, allowSelf, livingOnly, deadOnly, notAgain, characters, true, yesOrNo);
	}

	/** A yes or a no to this question. */
	public static AbilityPrompt yesOrNo(String roleId, String label, String question) {
		return new AbilityPrompt(roleId, label, question, 0, 1, true, false, false, List.of(), 0, false, true);
	}
}
