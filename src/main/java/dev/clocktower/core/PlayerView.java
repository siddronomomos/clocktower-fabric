package dev.clocktower.core;

import java.util.List;

/**
 * Exactly what one player is entitled to know. The Minecraft layer builds a
 * player's screens from this, never from {@link Game} directly, so hidden
 * information (other players' characters, reminder tokens, true roles) can't leak.
 *
 * @param seatId    the player's seat
 * @param name      the player's name
 * @param character the character the player believes they have
 * @param toldTeam  the alignment the player has been told, or null if only implied by their character
 * @param phase     current phase
 * @param day       current day number
 * @param circle       public facts about everyone in the circle, in seat order
 * @param inbox        private messages this player has received
 * @param publicTokens reminder tokens the Storyteller has made public
 */
public record PlayerView(
	int seatId,
	String name,
	RoleDefinition character,
	Team toldTeam,
	Phase phase,
	int day,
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
