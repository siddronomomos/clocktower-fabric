package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.List;
import java.util.Optional;

/**
 * Abilities that change the game: protection, poison, kills, and triggered
 * effects. They only ever suggest the change; the Storyteller applies it.
 */
final class ActionAbilities {
	private ActionAbilities() {
	}

	static Ability protect(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		String token = s.text("token");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "They choose another player to protect tonight.", 1, 1, false, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (!ctx.broken()) {
					ctx.suggestToken(token, target, TokenEffect.PROTECTED, AbilityContext.Expiry.DAWN);
				}
				return ctx.effect(target.name() + " would be protected from the Demon tonight.");
			}
		};
	}

	static Ability poison(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "They choose a player to poison.", 1, 1, true, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (!ctx.broken()) {
					ctx.suggestToken("Poisoned", target, TokenEffect.POISONED, AbilityContext.Expiry.DUSK);
				}
				return ctx.effect(target.name() + " would be poisoned tonight and tomorrow.");
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id()) {
					ctx.runner().suggestRemovingTokensPlacedBy(ctx.owner(), "The " + ctx.role().name() + " died, so their poison ends");
				}
			}
		};
	}

	static Ability demonKill(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		boolean poisonNeighbours = s.bool("poisonNeighbours");
		int outsiders = s.integer("outsiders");
		return new Ability() {
			/** Some Demons change the setup too (Fang Gu +1 Outsider, Vigormortis -1). */
			@Override
			public dev.clocktower.core.Distribution adjustDistribution(dev.clocktower.core.Distribution expected) {
				return outsiders == 0 ? expected : new dev.clocktower.core.Distribution(expected.townsfolk() - outsiders,
					expected.outsiders() + outsiders, expected.minions(), expected.demons());
			}

			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "They choose a player to kill.", 1, 1, true, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (!target.isAlive()) {
					return ctx.effect(target.name() + " is already dead; nothing would happen.");
				}
				boolean isProtected = ctx.game().hasEffect(target.id(), TokenEffect.PROTECTED);
				ctx.suggestKill(target, DeathCause.NIGHT_KILL, isProtected ? "they are protected!" : "");
				if (poisonNeighbours) {
					for (Seat neighbour : ctx.game().livingNeighbours(target.id())) {
						ctx.suggestToken("Poisoned", neighbour, TokenEffect.POISONED, AbilityContext.Expiry.DUSK);
					}
				}
				return ctx.effect(isProtected
					? target.name() + " is protected, so they would normally survive."
					: target.name() + " would die." + (poisonNeighbours ? " Their living neighbours would be poisoned until dusk." : ""));
			}
		};
	}

	static Ability killOnce(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || ctx.used()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Once per game: they may choose a player to kill (ignores protection).",
					0, 1, true, false));
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (targets.isEmpty()) {
					return new AbilityResult(true, ctx.label() + ": chose not to use their ability tonight.", null);
				}
				ctx.markUsed();
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (!target.isAlive()) {
					return ctx.effect(target.name() + " is already dead; nothing would happen. The ability is used up.");
				}
				ctx.suggestKill(target, DeathCause.NIGHT_KILL, "even if protected");
				return ctx.effect(target.name() + " would die, even if protected.");
			}
		};
	}

	static Ability dayShot(Abilities.Settings s) {
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> dayPrompt(AbilityContext ctx) {
				if (ctx.used()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Once per game: they publicly choose a player. If that player is the Demon, they die.",
					1, 1, true, false));
			}

			@Override
			public AbilityResult day(AbilityContext ctx, List<Seat> targets) {
				ctx.markUsed();
				Seat target = targets.getFirst();
				boolean hit = !ctx.broken() && target.isAlive() && target.trueRole().type() == CharacterType.DEMON;
				if (hit) {
					ctx.suggestKill(target, DeathCause.DAY_KILL, "they are the Demon");
					return ctx.effect(target.name() + " is the Demon and would die.");
				}
				return ctx.effect(target.name() + " is not the Demon; nothing would happen.");
			}
		};
	}

	static Ability nominationTrap(Abilities.Settings s) {
		return new Ability() {
			@Override
			public void onNomination(AbilityContext ctx, Nomination nomination) {
				if (nomination.kind() != Nomination.Kind.EXECUTION || nomination.nomineeSeatId() != ctx.owner().id()
					|| !ctx.owner().isAlive() || ctx.used()) {
					return;
				}
				ctx.markUsed();
				Seat nominator = ctx.game().seat(nomination.nominatorSeatId());
				if (ctx.broken()) {
					ctx.game().tellStoryteller(ctx.label() + " was nominated for the first time, but their ability isn't working.");
				} else if (nominator.team() == Team.EVIL && nominator.isAlive()) {
					ctx.suggestKill(nominator, DeathCause.DAY_KILL, "evil player nominated the " + ctx.role().name());
				} else {
					ctx.game().tellStoryteller(ctx.label() + " was nominated for the first time by a good player; nothing happens.");
				}
			}
		};
	}
}
