package dev.clocktower.core.ability;

import dev.clocktower.core.ability.AbilityResult.Part;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Information abilities. They compute the true answer; the Storyteller decides
 * what the player is actually shown (and may show something else if the ability
 * isn't working). They use each player's true alignment and character; a
 * character that "might register as" something else is the Storyteller's call.
 */
final class InfoAbilities {
	private InfoAbilities() {
	}

	static Ability neighbourEvil(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 0, 0, false, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				long evil = ctx.game().livingNeighbours(ctx.owner().id()).stream().filter(n -> n.team() == Team.EVIL).count();
				return ctx.info(evil + " of your living neighbours " + (evil == 1 ? "is" : "are") + " evil.", Part.number(evil));
			}
		};
	}

	static Ability evilPairs(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 0, 0, false, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				List<Seat> circle = ctx.game().seats();
				int pairs = 0;
				int n = circle.size();
				for (int i = 0; i < n && n > 1; i++) {
					if (n == 2 && i == 1) {
						break;
					}
					if (circle.get(i).team() == Team.EVIL && circle.get((i + 1) % n).team() == Team.EVIL) {
						pairs++;
					}
				}
				return ctx.info("There " + (pairs == 1 ? "is 1 pair" : "are " + pairs + " pairs")
					+ " of evil players sitting next to each other.", Part.number(pairs));
			}
		};
	}

	static Ability oneOfTwo(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		CharacterType type = s.type("type");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 0, 0, false, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				List<Seat> others = ctx.game().seats().stream().filter(seat -> seat.id() != ctx.owner().id()).toList();
				List<Seat> matching = others.stream().filter(seat -> ctx.game().characterOf(seat).type() == type).toList();
				if (matching.isEmpty()) {
					return ctx.info("There are no " + typeName(type) + (type == CharacterType.TOWNSFOLK ? "" : "s")
						+ " in play (other than you).", Part.number(0));
				}
				Seat match = matching.get(ctx.random().nextInt(matching.size()));
				List<Seat> decoys = others.stream().filter(seat -> seat.id() != match.id()).toList();
				if (decoys.isEmpty()) {
					return ctx.info(match.name() + " is the " + ctx.game().characterOf(match).name() + ".", Part.player(match),
						Part.character(ctx.game().characterOf(match)));
				}
				Seat decoy = decoys.get(ctx.random().nextInt(decoys.size()));
				List<Seat> pair = new ArrayList<>(List.of(match, decoy));
				if (ctx.random().nextBoolean()) {
					pair = List.of(decoy, match);
				}
				return ctx.info("One of " + pair.get(0).name() + " and " + pair.get(1).name() + " is the "
					+ ctx.game().characterOf(match).name() + ".", Part.player(pair.get(0)), Part.player(pair.get(1)),
					Part.character(ctx.game().characterOf(match)));
			}
		};
	}

	static Ability sameTeam(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		boolean once = s.bool("once");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || once && ctx.used()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, once ? "Once per game" : "", once ? 0 : 2, 2, !once, false));
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (targets.isEmpty()) {
					return new AbilityResult(true, ctx.label() + ": chose not to use their ability tonight.", null);
				}
				if (targets.size() != 2) {
					throw new dev.clocktower.core.GameRuleException(ctx.label() + " chooses two players, or none.");
				}
				if (once) {
					ctx.markUsed();
				}
				Seat a = targets.get(0);
				Seat b = targets.get(1);
				boolean same = a.team() == b.team();
				return ctx.info(a.name() + " and " + b.name() + " are " + (same ? "" : "not ") + "on the same team.", Part.yes(same));
			}
		};
	}

	static Ability executedType(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || ctx.executedToday().isEmpty()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "", 0, 0, false, false));
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat executed = ctx.executedToday().orElseThrow();
				return ctx.info("The player executed today, " + executed.name() + ", is a "
					+ typeName(ctx.game().characterOf(executed).type()) + ".", Part.word(typeName(ctx.game().characterOf(executed).type())));
			}
		};
	}

	static Ability learnCharacter(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || ctx.used()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Once per game",
					0, 1, false, false));
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (targets.isEmpty()) {
					return new AbilityResult(true, ctx.label() + ": chose not to use their ability tonight.", null);
				}
				ctx.markUsed();
				Seat target = targets.getFirst();
				return ctx.info(target.name() + " is the " + ctx.game().characterOf(target).name() + ".", Part.character(ctx.game().characterOf(target)));
			}
		};
	}

	static String typeName(CharacterType type) {
		String lower = type.name().toLowerCase(Locale.ROOT);
		return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
	}
}
