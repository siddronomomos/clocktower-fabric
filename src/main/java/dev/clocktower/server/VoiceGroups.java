package dev.clocktower.server;

import java.util.Optional;
import java.util.UUID;

/**
 * Voice chat groups, for Simple Voice Chat when it is installed (see {@code mc/VoiceChat}). Kept behind this
 * interface so the controller stays plain Java and can be tested without voice chat.
 *
 * <p>Groups made by Clocktower are <em>isolated</em> (their members hear only each other, not the players near
 * them), hidden from the voice chat's group list, and have a random password, so only the Storyteller's buttons
 * put people in them.
 */
public interface VoiceGroups {
	/** No voice chat: nothing happens. */
	VoiceGroups NONE = new VoiceGroups() {
		@Override
		public boolean available() {
			return false;
		}

		@Override
		public boolean uses(UUID player) {
			return false;
		}

		@Override
		public boolean join(UUID player, String key, String name) {
			return false;
		}

		@Override
		public boolean joinGroup(UUID player, UUID group) {
			return false;
		}

		@Override
		public void leave(UUID player) {
		}

		@Override
		public Optional<UUID> groupOf(UUID player) {
			return Optional.empty();
		}

		@Override
		public void removeOwnGroups() {
		}
	};

	/** True while voice chat is running on this server. */
	boolean available();

	/** Whether a player is using voice chat. */
	boolean uses(UUID player);

	/**
	 * Puts a player into Clocktower's group for {@code key} ("home:3"), made the first time it's used.
	 *
	 * @param name the group's name, as the player's voice chat shows it
	 * @return false if the player isn't using voice chat
	 */
	boolean join(UUID player, String key, String name);

	/** Puts a player into the group with this id (any group, also one players made). False if they can't join. */
	boolean joinGroup(UUID player, UUID group);

	/** Takes a player out of their group, if they are in one. */
	void leave(UUID player);

	/** The id of the group a player is in. */
	Optional<UUID> groupOf(UUID player);

	/** Removes the groups Clocktower made (at the end of a game): everyone in them is back to talking normally. */
	void removeOwnGroups();
}
