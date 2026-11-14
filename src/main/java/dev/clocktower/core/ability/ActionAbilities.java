package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Abilities that change the game: protection, poison, kills, and triggered effects. */
final class ActionAbilities {
	private ActionAbilities() {
	}

	static Ability protect(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "Ask them to choose another player to protect tonight.", 1, 1, false, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (!ctx.broken()) {
					ctx.placeToken("Protected", target, TokenEffect.PROTECTED, AbilityContext.Expiry.DAWN);
				}
				return ctx.effect(target.name() + " is protected tonight.");
			}
		};
	}

	static Ability poison(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "Ask them to choose a player to poison.", 1, 1, true, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (!ctx.broken()) {
					ctx.placeToken("Poisoned", target, TokenEffect.POISONED, AbilityContext.Expiry.DUSK);
				}
				return ctx.effect(target.name() + " is poisoned tonight and tomorrow.");
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id()) {
					ctx.runner().removeTokensPlacedBy(ctx.owner());
				}
			}
		};
	}

	static Ability demonKill(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		boolean poisonNeighbours = s.bool("poisonNeighbours");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "Ask them to choose a player to kill.", 1, 1, true, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (!target.isAlive()) {
					return ctx.effect(target.name() + " is already dead; nothing happens.");
				}
				if (ctx.game().hasEffect(target.id(), TokenEffect.PROTECTED)) {
					return ctx.effect(target.name() + " is protected and survives.");
				}
				ctx.game().kill(target.id(), DeathCause.NIGHT_KILL);
				List<String> poisoned = new ArrayList<>();
				if (poisonNeighbours) {
					for (Seat neighbour : ctx.game().livingNeighbours(target.id())) {
						ctx.placeToken("Poisoned", neighbour, TokenEffect.POISONED, AbilityContext.Expiry.DUSK);
						poisoned.add(neighbour.name());
					}
				}
				return ctx.effect(target.name() + " dies."
					+ (poisoned.isEmpty() ? "" : " Their neighbours " + String.join(" and ", poisoned) + " are poisoned until dusk."));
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
					return ctx.effect(target.name() + " is already dead; nothing happens. The ability is used up.");
				}
				ctx.game().kill(target.id(), DeathCause.NIGHT_KILL);
				return ctx.effect(target.name() + " dies, even if protected.");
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
				return Optional.of(Ability.prompt(ctx, "Once per game: publicly choose a player. If they are the Demon, they die.",
					1, 1, true, false));
			}

			@Override
			public AbilityResult day(AbilityContext ctx, List<Seat> targets) {
				ctx.markUsed();
				Seat target = targets.getFirst();
				ctx.game().announce(ctx.owner().name() + " uses their ability on " + target.name() + ".");
				boolean hit = !ctx.broken() && target.isAlive() && target.trueRole().type() == CharacterType.DEMON;
				if (hit) {
					ctx.game().kill(target.id(), DeathCause.DAY_KILL);
					return ctx.effect(target.name() + " is the Demon and dies.");
				}
				ctx.game().announce("Nothing happens.");
				return ctx.effect(target.name() + " is not the Demon; nothing happens.");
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
					ctx.game().kill(nominator.id(), DeathCause.DAY_KILL);
					ctx.game().tellStoryteller(ctx.label() + " was nominated by an evil player, who dies.");
				} else {
					ctx.game().tellStoryteller(ctx.label() + " was nominated for the first time by a good player; nothing happens.");
				}
			}
		};
	}
}
