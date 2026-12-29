package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterIds;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Abilities that react on their own: setup changes, drunkenness, and reactions
 * to deaths. Apart from setup counts, they only suggest changes to the Storyteller.
 */
final class PassiveAbilities {
	private PassiveAbilities() {
	}

	static Ability believesTownsfolk(Abilities.Settings s) {
		return new Ability() {
			@Override
			public void onGameStart(AbilityContext ctx) {
				ctx.suggestToken("Drunk", ctx.owner(), TokenEffect.DRUNK, AbilityContext.Expiry.NEVER);
				if (ctx.owner().shownRole().type() != CharacterType.TOWNSFOLK) {
					ctx.game().tellStoryteller(ctx.owner().name() + " is the " + ctx.role().name()
						+ " and should believe they are a Townsfolk: show them a \"You are\" card.");
				}
			}
		};
	}

	static Ability executionLoses(Abilities.Settings s) {
		return new Ability() {
			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id() && cause == DeathCause.EXECUTION && !ctx.broken()) {
					Team winner = ctx.owner().team() == Team.GOOD ? Team.EVIL : Team.GOOD;
					String reason = "The " + ctx.role().name() + " was executed.";
					ctx.suggest(winner.displayName() + " wins: " + reason, new Suggestion.DeclareWin(winner, reason));
				}
			}
		};
	}

	static Ability noGhostVote(Abilities.Settings s) {
		return new Ability() {
			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id() && !ctx.broken()) {
					ctx.suggest("Take away " + ctx.owner().name() + "'s ghost vote (" + ctx.role().name() + ")",
						new Suggestion.RemoveGhostVote(ctx.owner().id()));
				}
			}
		};
	}

	/**
	 * Scarlet Woman: if the Demon dies with at least {@code minAlive} players alive (counting the Demon, not
	 * Travellers), she becomes that Demon: before any other Minion, an Imp's own choice included. Telling her is the
	 * next suggestion (by day, it waits for the night).
	 */
	static Ability inheritDemon(Abilities.Settings s) {
		int minAlive = s.integer("minAlive");
		return new Ability() {
			@Override
			public boolean takesOverFrom(AbilityContext ctx, Seat dead) {
				if (!dead.hasRole() || dead.trueRole().type() != CharacterType.DEMON || dead.id() == ctx.owner().id()
					|| !ctx.owner().isAlive() || ctx.broken() || ctx.runner().mayLiveOn(dead)) {
					return false;
				}
				// Count as the Demon died: the players alive now plus the Demon.
				long aliveAtDeath = ctx.game().seats().stream().filter(seat -> seat.isAlive() && !seat.isTraveller()).count() + 1;
				return !ctx.game().demonAlive() && aliveAtDeath >= minAlive;
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (takesOverFrom(ctx, dead)) {
					ctx.suggest(ctx.owner().name() + " (" + ctx.role().name() + ") becomes the " + dead.trueRole().name(),
						new Suggestion.ChangeCharacter(ctx.owner().id(), dead.trueRole(), true, true));
				}
			}
		};
	}

	/** Soldier: the Demon's kill on them is flagged. */
	static Ability safeFromDemon(Abilities.Settings s) {
		return new Ability() {
			@Override
			public Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
				return byDemon && victim.id() == ctx.owner().id() ? Optional.of(ctx.role().name()) : Optional.empty();
			}
		};
	}

	/**
	 * Vizier: whatever would kill them by day, an execution too, is flagged. By their jinxes also when the Preacher or the
	 * Courtier has taken their ability; but not their execution while they are the Demon (Lil' Monsta's babysitter).
	 */
	static Ability safeByDay(Abilities.Settings s) {
		Set<String> jinxed = Set.of(CharacterIds.PREACHER, CharacterIds.COURTIER);
		return new Ability() {
			@Override
			public Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
				boolean dies = cause == DeathCause.EXECUTION && ctx.game().isTheDemon(ctx.owner());
				return ctx.game().phase() == Phase.DAY && victim.id() == ctx.owner().id() && !dies ? Optional.of(ctx.role().name()) : Optional.empty();
			}

			@Override
			public boolean sparesThoughBroken(AbilityContext ctx) {
				return ctx.game().remindersOn(ctx.owner().id()).stream()
					.anyMatch(token -> token.effect().breaksAbility() && jinxed.contains(token.sourceRoleId()) && ctx.game().doesWhatItSays(token));
			}

			@Override
			public boolean onlyFlags() {
				return true;
			}
		};
	}

	/**
	 * Mayor: a day that ends with no execution and only so many players alive wins the game for their team, suggested
	 * as night falls. With {@code bounce}, a kill on them at night is flagged: who dies is the Storyteller's call.
	 */
	static Ability noExecutionWins(Abilities.Settings s) {
		int alive = s.integer("alive");
		boolean bounce = s.bool("bounce");
		return new Ability() {
			@Override
			public void onNightfall(AbilityContext ctx) {
				if (!ctx.owner().isAlive() || ctx.broken() || ctx.game().executedToday()) {
					return;
				}
				// Travellers count: they are players too.
				long living = ctx.game().seats().stream().filter(Seat::isAlive).count();
				if (living == alive) {
					Team winner = ctx.owner().team();
					String reason = "No execution with " + alive + " players alive (" + ctx.role().name() + ").";
					ctx.suggest(winner.displayName() + " wins: " + reason, new Suggestion.DeclareWin(winner, reason));
				}
			}

			@Override
			public Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
				return bounce && cause == DeathCause.NIGHT_KILL && victim.id() == ctx.owner().id()
					? Optional.of(ctx.role().name()) : Optional.empty();
			}
		};
	}

	/** Tea Lady: while both their living neighbours are good, a kill or an execution of either is flagged. */
	static Ability neighboursCantDie(Abilities.Settings s) {
		return new Ability() {
			@Override
			public Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
				List<Seat> neighbours = ctx.game().livingNeighbours(ctx.owner().id());
				boolean guarded = neighbours.stream().anyMatch(n -> n.id() == victim.id())
					&& neighbours.stream().allMatch(n -> n.team() == Team.GOOD);
				return guarded ? Optional.of(ctx.role().name()) : Optional.empty();
			}
		};
	}

	/**
	 * Fool: the first death is flagged, and beside the kill is the token that says the ability is spent ("No Ability"):
	 * with it beside them, they die like anyone.
	 */
	static Ability survivesOnce(Abilities.Settings s) {
		String token = s.text("token");
		return new Ability() {
			@Override
			public Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
				return victim.id() == ctx.owner().id() && !ctx.hasToken(ctx.owner(), token) ? Optional.of(ctx.role().name()) : Optional.empty();
			}

			@Override
			public Optional<Suggestion> instead(AbilityContext ctx, Seat victim) {
				return Optional.of(ctx.suggestToken(token, ctx.owner(), TokenEffect.NONE, AbilityContext.Expiry.NEVER));
			}

			@Override
			public void onExecution(AbilityContext ctx, Seat executed, boolean dies) {
				// Executed, and the Storyteller had them live: that was their one time.
				if (executed.id() == ctx.owner().id() && !dies && ctx.owner().isAlive() && !ctx.broken() && !ctx.hasToken(ctx.owner(), token)) {
					ctx.suggestToken(token, ctx.owner(), TokenEffect.NONE, AbilityContext.Expiry.NEVER);
				}
			}
		};
	}

	/**
	 * Minstrel: when a character of the type (a Minion) dies by execution, a token on them makes everyone else drunk
	 * until dusk the next day.
	 */
	static Ability everyoneDrunk(Abilities.Settings s) {
		CharacterType type = s.type("type");
		String token = s.text("token");
		return new Ability() {
			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id()) {
					ctx.runner().suggestRemovingTokensPlacedBy(ctx.owner(), "The " + ctx.role().name() + " died, so everyone is sober again");
				} else if (cause == DeathCause.EXECUTION && ctx.owner().isAlive() && !ctx.broken() && ctx.game().characterOf(dead).type() == type) {
					ctx.suggestTokenForDays(token, ctx.owner(), TokenEffect.OTHERS_DRUNK, 1);
				}
			}
		};
	}

	/**
	 * Mastermind: when the Demon dies by execution and no Demon is left, the game may go on for one more day. An
	 * execution on that day loses the game for the executed player's team; none at all, and good wins.
	 */
	static Ability extraDay(Abilities.Settings s) {
		return new Ability() {
			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (cause != DeathCause.EXECUTION || !ctx.game().isTheDemon(dead) || dead.id() == ctx.owner().id()
					|| !ctx.owner().isAlive() || ctx.broken() || ctx.runner().mayLiveOn(dead)) {
					return;
				}
				if (!ctx.game().demonAlive()) {
					ctx.suggest("Play one more day (" + ctx.role().name() + ")", new Suggestion.PlayOn(ctx.owner().id()));
				}
			}

			@Override
			public void onExecution(AbilityContext ctx, Seat executed, boolean dies) {
				if (ctx.runner().isExtraDayOf(ctx.owner()) && ctx.owner().isAlive() && !ctx.broken()) {
					boolean good = executed.team() == Team.GOOD;
					Team winner = good ? Team.EVIL : Team.GOOD;
					String reason = (good ? "A good" : "An evil") + " player was executed on the " + ctx.role().name() + "'s day.";
					ctx.suggest(winner.displayName() + " wins: " + reason, new Suggestion.DeclareWin(winner, reason));
				}
			}

			@Override
			public void onNightfall(AbilityContext ctx) {
				if (!ctx.runner().isExtraDayOf(ctx.owner())) {
					return;
				}
				ctx.runner().endExtraDay();
				if (ctx.owner().isAlive() && !ctx.broken() && !ctx.game().executedToday()) {
					String reason = "Nobody was executed on the " + ctx.role().name() + "'s day.";
					ctx.suggest(Team.GOOD.displayName() + " wins: " + reason, new Suggestion.DeclareWin(Team.GOOD, reason));
				}
			}
		};
	}

	static Ability setup(Abilities.Settings s) {
		int outsiders = s.integer("outsiders");
		return new Ability() {
			@Override
			public int outsidersAdded() {
				return outsiders;
			}
		};
	}
}
