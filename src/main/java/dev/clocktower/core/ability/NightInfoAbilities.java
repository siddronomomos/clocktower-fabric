package dev.clocktower.core.ability;

import dev.clocktower.core.ability.AbilityResult.Part;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * More information abilities, for the official characters of the base editions (mapped in
 * {@code clocktower/official-behaviours.json}). Like {@link InfoAbilities}, each works out the true answer from each
 * player's true character and alignment; whether a Spy or a Recluse registers as something else, or the answer must
 * be false (the Vortox), is the Storyteller's call, and the night helper reminds them of it.
 */
final class NightInfoAbilities {
	private NightInfoAbilities() {
	}

	/** What the Demon is called: by their character; or "Demon", where it is someone else's token they have (Lil' Monsta's). */
	private static String demonName(Seat demon) {
		return demon.trueRole().type() == CharacterType.DEMON ? demon.trueRole().name() : "Demon";
	}

	private static boolean isMinion(AbilityContext ctx, Seat seat) {
		return seat.hasRole() && ctx.game().characterOf(seat).type() == CharacterType.MINION;
	}

	/** Fortune Teller: two players; yes if either is the Demon, or carries the Red Herring. */
	static Ability demonCheck(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 2, 2, true, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				List<String> why = new ArrayList<>();
				for (Seat target : targets) {
					if (ctx.game().isTheDemon(target)) {
						why.add(target.name() + " is the " + demonName(target));
					} else if (ctx.game().remindersOn(target.id()).stream().anyMatch(t -> t.label().equalsIgnoreCase("Red Herring"))) {
						why.add(target.name() + " is the Red Herring");
					}
				}
				return ctx.info(why.isEmpty() ? "No: neither " + targets.get(0).name() + " nor " + targets.get(1).name() + " is the Demon."
					: "Yes (" + String.join(", ", why) + ").", Part.yes(!why.isEmpty()));
			}
		};
	}

	/** Undertaker: the character of the player executed today, if they died of it. */
	static Ability executedCharacter(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				Optional<Seat> executed = ctx.diedByExecutionToday();
				if (!nights.includes(firstNight) || executed.isEmpty() || executed.get().isAlive()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "", 0, 0, false, false));
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat executed = ctx.diedByExecutionToday().orElseThrow();
				return ctx.info("The player executed today, " + executed.name() + ", is the " + ctx.game().characterOf(executed).name() + ".",
					Part.character(ctx.game().characterOf(executed)));
			}
		};
	}

	/** Ravenkeeper: if they died tonight, they wake and choose a player to learn their character. */
	static Ability deathCharacter(Abilities.Settings s) {
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!ctx.game().diedTonight().contains(ctx.owner().id())) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Died tonight", 1, 1, true, false));
			}

			@Override
			public boolean worksWhileDead() {
				return true;
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				return ctx.info(target.name() + " is the " + ctx.game().characterOf(target).name() + ".", Part.character(ctx.game().characterOf(target)));
			}
		};
	}

	/** Clockmaker: steps from the Demon to its nearest Minion, around the circle. */
	static Ability demonMinionDistance(Abilities.Settings s) {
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
				int n = circle.size();
				int best = Integer.MAX_VALUE;
				for (int d = 0; d < n; d++) {
					if (!ctx.game().isTheDemon(circle.get(d))) {
						continue;
					}
					for (int m = 0; m < n; m++) {
						// (Another one: whoever babysits Lil' Monsta is a Minion too.)
						if (m != d && isMinion(ctx, circle.get(m))) {
							int steps = Math.abs(d - m);
							best = Math.min(best, Math.min(steps, n - steps));
						}
					}
				}
				return best == Integer.MAX_VALUE ? ctx.info("There is no Demon or no Minion in play, so the answer is 0.", Part.number(0))
					: ctx.info("The Demon is " + best + " step" + (best == 1 ? "" : "s") + " from its nearest Minion.", Part.number(best));
			}
		};
	}

	/** Dreamer: a player's true character, and a character of the other alignment from the script. */
	static Ability goodOrEvilCharacter(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "",
						1, 1, false, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				RoleDefinition truth = ctx.game().characterOf(target);
				boolean good = truth.type() == CharacterType.TOWNSFOLK || truth.type() == CharacterType.OUTSIDER;
				List<RoleDefinition> other = ctx.game().script().map(sc -> sc.characters()).orElse(List.of()).stream()
					.filter(r -> good ? r.type() == CharacterType.MINION || r.type() == CharacterType.DEMON
						: r.type() == CharacterType.TOWNSFOLK || r.type() == CharacterType.OUTSIDER)
					.toList();
				if (other.isEmpty()) {
					return ctx.info(target.name() + " is the " + truth.name() + " (choose a " + (good ? "evil" : "good") + " character to show with it).", Part.character(truth));
				}
				RoleDefinition decoy = other.get(ctx.random().nextInt(other.size()));
				boolean truthFirst = ctx.random().nextBoolean();
				return ctx.info(target.name() + " is the " + (truthFirst ? truth.name() : decoy.name()) + " or the "
					+ (truthFirst ? decoy.name() : truth.name()) + " (really the " + truth.name() + ").",
					Part.character(truthFirst ? truth : decoy), Part.character(truthFirst ? decoy : truth));
			}
		};
	}

	/** Snake Charmer: whether the chosen living player is the Demon (if so, they swap: the Storyteller does it). */
	static Ability isDemon(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 1, 1, false, true))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				return ctx.info(ctx.game().isTheDemon(target)
					? target.name() + " is the Demon (" + target.trueRole().name() + "): they swap characters and alignments, "
						+ "and the new Demon is poisoned. Change them in the grimoire."
					: target.name() + " is not the Demon.");
			}
		};
	}

	/** Oracle: how many dead players are evil. */
	static Ability deadEvil(Abilities.Settings s) {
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
				long evil = ctx.game().seats().stream().filter(seat -> !seat.isAlive() && seat.team() == Team.EVIL).count();
				return ctx.info(evil + " dead player" + (evil == 1 ? " is" : "s are") + " evil.", Part.number(evil));
			}
		};
	}

	/** Sage: if killed by the Demon tonight, two players, one of whom is the Demon. */
	static Ability demonAmongTwo(Abilities.Settings s) {
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!ctx.game().diedTonight().contains(ctx.owner().id())) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Died tonight (if the Demon killed them)",
					0, 0, false, false));
			}

			@Override
			public boolean worksWhileDead() {
				return true;
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				List<Seat> demons = ctx.game().seats().stream().filter(ctx.game()::isTheDemon).toList();
				if (demons.isEmpty()) {
					return ctx.note("There is no Demon in play.");
				}
				Seat demon = demons.get(ctx.random().nextInt(demons.size()));
				List<Seat> others = ctx.game().seats().stream()
					.filter(seat -> seat.id() != demon.id() && seat.id() != ctx.owner().id()).toList();
				if (others.isEmpty()) {
					return ctx.info(demon.name() + " is the Demon.", Part.player(demon));
				}
				Seat decoy = others.get(ctx.random().nextInt(others.size()));
				boolean demonFirst = ctx.random().nextBoolean();
				return ctx.info("One of " + (demonFirst ? demon : decoy).name() + " and " + (demonFirst ? decoy : demon).name()
					+ " is the Demon (" + demon.name() + ").", Part.player(demonFirst ? demon : decoy), Part.player(demonFirst ? decoy : demon));
			}
		};
	}

	/** Today's nominations: a call for an exile is none, and the hands up for one are no votes. */
	private static List<Nomination> forExecutionToday(AbilityContext ctx) {
		return ctx.game().nominationsToday().stream().filter(nomination -> nomination.kind() == Nomination.Kind.EXECUTION).toList();
	}

	/** Flowergirl: whether a Demon voted today. */
	static Ability demonVoted(Abilities.Settings s) {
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
				List<String> voters = new ArrayList<>();
				for (Nomination nomination : forExecutionToday(ctx)) {
					for (int voter : nomination.demonsVotes()) {
						ctx.game().findSeat(voter).ifPresent(seat -> {
							if (!voters.contains(seat.name())) {
								voters.add(seat.name());
							}
						});
					}
				}
				return ctx.info(voters.isEmpty() ? "No: the Demon didn't vote today." : "Yes: the Demon voted today (" + String.join(", ", voters) + ").",
					Part.yes(!voters.isEmpty()));
			}
		};
	}

	/** Town Crier: whether a Minion nominated today. */
	static Ability minionNominated(Abilities.Settings s) {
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
				List<String> nominators = new ArrayList<>();
				for (Nomination nomination : forExecutionToday(ctx)) {
					ctx.game().findSeat(nomination.nominatorSeatId()).filter(seat -> isMinion(ctx, seat)).ifPresent(seat -> {
						if (!nominators.contains(seat.name())) {
							nominators.add(seat.name());
						}
					});
				}
				return ctx.info(nominators.isEmpty() ? "No: no Minion nominated today."
					: "Yes: a Minion nominated today (" + String.join(", ", nominators) + ").", Part.yes(!nominators.isEmpty()));
			}
		};
	}

	/** Grandmother: a good player and their character. */
	static Ability goodPlayerCharacter(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		String token = s.text("token");
		boolean diesIfDemonKills = s.bool("diesIfDemonKills");
		return new Ability() {
			/** Good players with a Townsfolk or an Outsider, other than themselves. */
			private List<Seat> good(AbilityContext ctx) {
				return ctx.game().seats().stream().filter(seat -> seat.id() != ctx.owner().id() && seat.hasRole() && seat.team() == Team.GOOD
					&& (ctx.game().characterOf(seat).type() == CharacterType.TOWNSFOLK || ctx.game().characterOf(seat).type() == CharacterType.OUTSIDER))
					.toList();
			}

			/** The player with this character's token beside them (the Grandchild), wherever the Storyteller put it. */
			private Optional<Seat> marked(AbilityContext ctx) {
				return token.isBlank() ? Optional.empty()
					: ctx.game().seats().stream().filter(seat -> seat.id() != ctx.owner().id() && ctx.hasToken(seat, token)).findFirst();
			}

			/** With a token: one player is suggested for it as the game starts. Who it goes on is the Storyteller's choice. */
			@Override
			public void onGameStart(AbilityContext ctx) {
				List<Seat> good = good(ctx);
				if (!token.isBlank() && !ctx.broken() && marked(ctx).isEmpty() && !good.isEmpty()) {
					ctx.suggestToken(token, good.get(ctx.random().nextInt(good.size())), TokenEffect.NONE, AbilityContext.Expiry.NEVER);
				}
			}

			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 0, 0, false, false))
					: Optional.empty();
			}

			/** The player with the token, if one has it; else a good player at random. */
			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				List<Seat> good = good(ctx);
				Optional<Seat> mark = marked(ctx);
				if (mark.isEmpty() && good.isEmpty()) {
					return ctx.info("There is no other good player.");
				}
				Seat grandchild = mark.orElseGet(() -> good.get(ctx.random().nextInt(good.size())));
				return ctx.info(grandchild.name() + " is the " + ctx.game().characterOf(grandchild).name() + ".", Part.player(grandchild),
					Part.character(ctx.game().characterOf(grandchild)));
			}

			/** With {@code diesIfDemonKills}: the Demon's kill on the player with the token is followed by this player's death. */
			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (diesIfDemonKills && !token.isBlank() && dead.id() != ctx.owner().id() && ctx.killedByDemon() && ctx.owner().isAlive()
					&& !ctx.broken() && ctx.hasToken(dead, token)) {
					ctx.suggestKillUnlessSpared(ctx.owner(), DeathCause.NIGHT_KILL, false, ctx.role().name());
				}
			}
		};
	}

	/** Chambermaid: of two living players, how many woke tonight because of their ability (as worked out with the mod). */
	static Ability wokeTonight(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 2, 2, false, true))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				long woke = targets.stream().filter(seat -> ctx.runner().actedTonight(seat.id())).count();
				return ctx.info(woke + " of " + targets.get(0).name() + " and " + targets.get(1).name() + " woke tonight"
					+ " (counting the abilities worked out in the grimoire so far).", Part.number(woke));
			}
		};
	}

	/**
	 * Mathematician, Juggler: how many of this character's reminder tokens with that label the Storyteller has placed
	 * ("Abnormal" for each ability that went wrong, "Correct" for each right guess): the tally the tokens are for.
	 * With {@code onlyNight}, on that night alone (the Juggler's second). At dawn their removal is suggested.
	 */
	static Ability countTokens(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		String token = s.text("token");
		int onlyNight = s.integer("onlyNight");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight) && (onlyNight == 0 || ctx.game().night() == onlyNight)
					? Optional.of(Ability.prompt(ctx, "", 0, 0, false, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				int count = ctx.tokens(token).size();
				return ctx.info(count + " \"" + token + "\" token" + (count == 1 ? "" : "s") + " in the grimoire.", Part.number(count));
			}

			@Override
			public void onDawn(AbilityContext ctx) {
				List<ReminderToken> spent = ctx.tokens(token);
				if (!spent.isEmpty()) {
					ctx.suggest("It's dawn: remove the " + ctx.role().name() + "'s \"" + token + "\" token" + (spent.size() == 1 ? "" : "s"),
						new Suggestion.RemoveTokens(spent.stream().map(ReminderToken::id).toList()));
				}
			}
		};
	}

	/** Spy: the Grimoire itself. Sent, it opens on their screen. */
	static Ability seeGrimoire(Abilities.Settings s) {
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
				return ctx.info("The Grimoire.", Part.grimoire());
			}
		};
	}

	/**
	 * Godfather (Outsiders): which characters of a type are in play. With {@code killIfDiedToday}, on the other nights
	 * they choose a player to die when a character of that type died during the day.
	 */
	static Ability charactersOfType(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		CharacterType type = s.type("type");
		boolean killIfDiedToday = s.bool("killIfDiedToday");
		if (type == null) {
			throw new GameRuleException("charactersOfType needs a type.");
		}
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (nights.includes(firstNight)) {
					return Optional.of(Ability.prompt(ctx, "", 0, 0, false, false));
				}
				return killIfDiedToday && !firstNight && ctx.diedToday(type)
					? Optional.of(Ability.prompt(ctx, "", 1, 1, true, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (!targets.isEmpty()) {
					Seat target = targets.getFirst();
					if (ctx.broken()) {
						return ctx.effect("");
					}
					if (!target.isAlive()) {
						return ctx.effect(target.name() + " is already dead; nothing would happen.");
					}
					return ctx.effect(ctx.suggestNightKill(target, false));
				}
				List<RoleDefinition> roles = ctx.game().seats().stream().filter(seat -> seat.hasRole() && ctx.game().characterOf(seat).type() == type)
					.map(seat -> ctx.game().characterOf(seat)).distinct().toList();
				List<String> names = roles.stream().map(RoleDefinition::name).distinct().toList();
				return ctx.info(names.isEmpty() ? "No " + type.displayName() + " characters are in play."
					: type.displayName() + " characters in play: " + String.join(", ", names) + ".",
					roles.isEmpty() ? new Part[] {Part.number(0)} : roles.stream().map(Part::character).toArray(Part[]::new));
			}
		};
	}
}
