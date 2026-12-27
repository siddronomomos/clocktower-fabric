package dev.clocktower.core;

import java.util.List;

/**
 * One player's own view of themselves ({@link TownView}: what the whole town sees), with the tokens everyone may see.
 *
 * @param character    the character the player believes they have; null until the game starts
 * @param toldTeam     the alignment the player has been told, or null if only implied by their character
 * @param inbox        private messages this player has received
 * @param publicTokens reminder tokens the Storyteller has made public
 */
public record PlayerView(
	RoleDefinition character,
	Team toldTeam,
	List<Message> inbox,
	List<ReminderToken> publicTokens
) {
}
