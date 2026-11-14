package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Distribution;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;

/** Abilities that work on their own: setup changes, drunkenness, and reactions to deaths. */
final class PassiveAbilities {
	private PassiveAbilities() {
	}

	static Ability believesTownsfolk(Abilities.Settings s) {
		return new Ability() {
			@Override
			public void onGameStart(AbilityContext ctx) {
				ctx.placeToken("Drunk", ctx.owner(), TokenEffect.DRUNK, AbilityContext.Expiry.NEVER);
				if (ctx.owner().shownRole().type() != CharacterType.TOWNSFOLK) {
					ctx.game().tellStoryteller(ctx.owner().name() + " is the " + ctx.role().name()
						+ " and should believe they are a Townsfolk. Set their believed character.");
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
					ctx.game().proposeWinner(winner, "The " + ctx.role().name() + " was executed.");
				}
			}
		};
	}

	static Ability noGhostVote(Abilities.Settings s) {
		return new Ability() {
			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id() && !ctx.broken()) {
					ctx.game().removeGhostVote(ctx.owner().id());
				}
			}
		};
	}

	static Ability inheritDemon(Abilities.Settings s) {
		int minAlive = s.integer("minAlive");
		return new Ability() {
			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.trueRole().type() != CharacterType.DEMON || dead.id() == ctx.owner().id()
					|| !ctx.owner().isAlive() || ctx.broken()) {
					return;
				}
				boolean demonStillAlive = ctx.game().seats().stream()
					.anyMatch(seat -> seat.isAlive() && seat.trueRole().type() == CharacterType.DEMON);
				if (demonStillAlive) {
					return;
				}
				// Count as the Demon died: the players alive now plus the Demon.
				long aliveAtDeath = ctx.game().seats().stream().filter(seat -> seat.isAlive() && !seat.isTraveller()).count() + 1;
				if (aliveAtDeath >= minAlive) {
					ctx.game().changeCharacter(ctx.owner().id(), dead.trueRole(), true);
					ctx.game().tellStoryteller(ctx.label() + " becomes the " + dead.trueRole().name() + ".");
				}
			}
		};
	}

	static Ability setup(Abilities.Settings s) {
		int outsiders = s.integer("outsiders");
		return new Ability() {
			@Override
			public Distribution adjustDistribution(Distribution expected) {
				return new Distribution(expected.townsfolk() - outsiders, expected.outsiders() + outsiders,
					expected.minions(), expected.demons());
			}
		};
	}
}
