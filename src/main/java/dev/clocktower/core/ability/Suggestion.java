package dev.clocktower.core.ability;

import dev.clocktower.core.DeathCause;
import dev.clocktower.core.InfoCard;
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
	public sealed interface Effect permits PlaceToken, RemoveTokens, Kill, Execute, Revive, ShowCard, RemoveGhostVote, ChangeCharacter,
		TellCharacter, LivesOn, PlayOn, DeclareWin, Explode, StartPointing {
	}

	/**
	 * An explosion: everyone dies but as many as may live, and who they are is the Storyteller's to pick as they apply it
	 * ({@link AbilityRunner#apply(int, List, boolean)}). Until then the day goes on.
	 *
	 * @param seatId whose chair blows up (they may be dead by now, or have been spared)
	 * @param alive  how many live, not counting Travellers
	 * @param picked who is picked to begin with (the Demon)
	 */
	public record Explode(int seatId, int alive, List<Integer> picked) implements Effect {
		public Explode {
			picked = List.copyOf(picked);
		}
	}

	/** Everyone starts pointing, as this character has them do. */
	public record StartPointing(String roleId) implements Effect {
	}

	/**
	 * A Demon that has just died lives on, dead to everyone's eyes only (the Zombuul's first death). A win that waits
	 * because the Demon died is dismissed.
	 */
	public record LivesOn(int seatId) implements Effect {
	}

	/**
	 * The game is played for one more day though the Demon is dead (the Mastermind). A win that waits because the
	 * Demon died is dismissed.
	 */
	public record PlayOn(int ownerSeatId) implements Effect {
	}

	/**
	 * Place a reminder token, removed again (by suggestion) at the given expiry.
	 *
	 * @param days for a token that lasts until a later day's dusk: how many days after the one it was suggested on
	 */
	public record PlaceToken(String sourceRoleId, String label, int seatId, TokenEffect tokenEffect,
	                         AbilityContext.Expiry expiry, int ownerSeatId, int days) implements Effect {
	}

	public record RemoveTokens(List<Integer> tokenIds) implements Effect {
		public RemoveTokens {
			tokenIds = List.copyOf(tokenIds);
		}
	}

	/**
	 * Kill a player.
	 *
	 * @param byDemon true for the Demon's own kill: abilities that hear of the death know whose doing it was (the
	 *                Grandmother's)
	 */
	public record Kill(int seatId, DeathCause cause, boolean byDemon) implements Effect {
	}

	/**
	 * Execute a player at once: today's execution. The nomination it came from ends there, its vote uncounted.
	 *
	 * @param nominationId the nomination that set it off, or -1
	 */
	public record Execute(int seatId, int nominationId) implements Effect {
	}

	/** Bring a dead player back to life. */
	public record Revive(int seatId) implements Effect {
	}

	/**
	 * Show a player a night card: what another player's ability tells them (the Demon, who the Exorcist is).
	 *
	 * @param parts what is on it, in order
	 */
	public record ShowCard(int seatId, InfoCard card, List<AbilityResult.Part> parts) implements Effect {
		public ShowCard {
			parts = List.copyOf(parts);
		}
	}

	public record RemoveGhostVote(int seatId) implements Effect {
	}

	/**
	 * @param replacesDeadDemon true if this makes a new Demon after the old one died, so a waiting
	 *                          "the Demon is dead" win is dismissed when it's applied
	 * @param thenTell          true if the player is woken to be told at once (a Pit-Hag's doing): once it is
	 *                          applied, telling them who they are is the next suggestion
	 */
	public record ChangeCharacter(int seatId, RoleDefinition role, boolean replacesDeadDemon, boolean thenTell) implements Effect {
	}

	/** Tell a player who they are now: a "You are" card with their character and alignment, as the grimoire has them. */
	public record TellCharacter(int seatId) implements Effect {
	}

	public record DeclareWin(Team team, String reason) implements Effect {
	}
}
