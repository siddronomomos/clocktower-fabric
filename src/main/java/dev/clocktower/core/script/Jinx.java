package dev.clocktower.core.script;

/**
 * A special rule for when two characters are on the same script.
 *
 * @param characterId the character the jinx is written on
 * @param otherId     the character it interacts with
 * @param reason      how the interaction works, for the Storyteller
 */
public record Jinx(String characterId, String otherId, String reason) {
}
