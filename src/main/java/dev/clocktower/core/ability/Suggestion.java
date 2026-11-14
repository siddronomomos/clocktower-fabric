package dev.clocktower.core.ability;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;

/**
 * A change an ability would make, waiting for the Storyteller. Nothing happens
 * until the Storyteller applies it ({@link AbilityRunner#apply}); they can also
 * dismiss it or do something else entirely.
 *
 * @param id     unique within the game
 * @param text   what it does, e.g. "Place Poisoned on P1 (until dusk)"
 * @param effect the change itself
 */
public record Suggestion(int id, String text, Effect effect) {
	public sealed interface Effect permits PlaceToken, RemoveTokens, Kill, RemoveGhostVote, ChangeCharacter, DeclareWin {
	}

	/** Place a reminder token, removed again (by suggestion) at the given expiry. */
	public record PlaceToken(String sourceRoleId, String label, int seatId, TokenEffect tokenEffect,
	                         AbilityContext.Expiry expiry, int ownerSeatId) implements Effect {
	}

	public record RemoveTokens(List<Integer> tokenIds) implements Effect {
		public RemoveTokens {
			tokenIds = List.copyOf(tokenIds);
		}
	}

	public record Kill(int seatId, DeathCause cause) implements Effect {
	}

	public record RemoveGhostVote(int seatId) implements Effect {
	}

	/**
	 * @param replacesDeadDemon true if this makes a new Demon after the old one died, so a waiting
	 *                          "the Demon is dead" win is dismissed when it's applied
	 */
	public record ChangeCharacter(int seatId, RoleDefinition role, boolean replacesDeadDemon) implements Effect {
	}

	public record DeclareWin(Team team, String reason) implements Effect {
	}
}
