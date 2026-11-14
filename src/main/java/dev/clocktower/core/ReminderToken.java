package dev.clocktower.core;

/**
 * A reminder token the Storyteller has placed next to a seat in the grimoire.
 * Tokens are private (Storyteller-only) unless the Storyteller makes them public,
 * in which case every player sees them in their own grimoire.
 *
 * @param id           unique id within the game, used to remove the token
 * @param label        text on the token, e.g. "Poisoned"
 * @param sourceRoleId the character the token belongs to, or empty for a general token
 * @param seatId       the seat it sits next to
 * @param effect       what the engine should treat the token as meaning
 * @param isPublic     whether every player can see it
 */
public record ReminderToken(int id, String label, String sourceRoleId, int seatId, TokenEffect effect, boolean isPublic) {
}
