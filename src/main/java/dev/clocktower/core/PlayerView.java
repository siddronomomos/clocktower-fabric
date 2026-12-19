package dev.clocktower.core;

import java.util.List;

/**
 * One player's own view of themselves, and of the circle as the whole town sees it ({@link Game#publicSeat}).
 *
 * @param character    the character the player believes they have; null until the game starts
 * @param toldTeam     the alignment the player has been told, or null if only implied by their character
 * @param circle       public facts about everyone in the circle, in seat order
 * @param inbox        private messages this player has received
 * @param publicTokens reminder tokens the Storyteller has made public
 */
public record PlayerView(
	RoleDefinition character,
	Team toldTeam,
	List<PublicSeat> circle,
	List<Message> inbox,
	List<ReminderToken> publicTokens
) {
	/**
	 * What everyone can see about a seat. Traveller characters are public;
	 * everyone else's character is not.
	 */
	public record PublicSeat(
		int seatId,
		String name,
		boolean alive,
		boolean hasGhostVote,
		String travellerCharacter,
		boolean connected
	) {
	}
}
