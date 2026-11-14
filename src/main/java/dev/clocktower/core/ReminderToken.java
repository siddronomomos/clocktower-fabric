package dev.clocktower.core;

/**
 * A reminder token the Storyteller has placed next to a seat in the grimoire.
 * Tokens are Storyteller-only information and are never shown to players.
 *
 * @param id           unique id within the game, used to remove the token
 * @param label        text on the token, e.g. "Poisoned"
 * @param sourceRoleId the character the token belongs to, or empty for a general token
 * @param seatId       the seat it sits next to
 * @param effect       what the engine should treat the token as meaning
 */
public record ReminderToken(int id, String label, String sourceRoleId, int seatId, TokenEffect effect) {
}
