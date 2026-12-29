package dev.clocktower.core.ability;

import dev.clocktower.core.CharacterType;
import dev.clocktower.core.DeathCause;
import dev.clocktower.core.Game;
import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import dev.clocktower.core.Nomination;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.Team;
import dev.clocktower.core.TokenEffect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Abilities that change the game: protection, poison, kills, and triggered
 * effects. They only ever suggest the change; the Storyteller applies it.
 */
final class ActionAbilities {
	/** By their jinx, the Pit-Hag can always make one more. */
	private static final String VILLAGE_IDIOT = "villageidiot";

	private ActionAbilities() {
	}

	/**
	 * Monk, Innkeeper: the chosen players can't be killed tonight, by the Demon or (with {@code all}) by anyone. With
	 * {@code drunk}, one of them is drunk until dusk: which is the Storyteller's choice.
	 */
	static Ability protect(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		String token = s.text("token");
		int players = s.integer("players");
		boolean self = s.bool("self");
		boolean all = s.bool("all");
		boolean drunk = s.bool("drunk");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", players, players, self, false))
					: Optional.empty();
			}

			@Override
			public boolean protectsFromEveryone() {
				return all;
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				String who = names(targets);
				if (!ctx.broken()) {
					targets.forEach(target -> ctx.suggestToken(token, target, TokenEffect.PROTECTED, AbilityContext.Expiry.DAWN));
					if (drunk) {
						ctx.suggestTokenOnOneOf("Drunk", targets, TokenEffect.DRUNK, AbilityContext.Expiry.DUSK);
					}
				}
				return ctx.effect(who + " would be protected " + (all ? "tonight" : "from the Demon tonight")
					+ (drunk ? ", and one of them drunk until dusk." : "."));
			}
		};
	}

	/** Sailor: they or the living player they choose is drunk until dusk (the Storyteller's choice), and they can't die. */
	static Ability drinkWith(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 1, 1, true, true))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (target.id() == ctx.owner().id()) {
					ctx.suggestToken("Drunk", target, TokenEffect.DRUNK, AbilityContext.Expiry.DUSK);
					return ctx.effect(target.name() + " would be drunk until dusk.");
				}
				// The one a Storyteller usually makes drunk comes first: a Townsfolk they chose, or else themselves.
				boolean townsfolk = ctx.game().characterOf(target).type() == CharacterType.TOWNSFOLK;
				ctx.suggestTokenOnOneOf("Drunk", townsfolk ? List.of(target, ctx.owner()) : List.of(ctx.owner(), target),
					TokenEffect.DRUNK, AbilityContext.Expiry.DUSK);
				return ctx.effect(ctx.owner().name() + " or " + target.name() + " would be drunk until dusk.");
			}

			@Override
			public Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
				return victim.id() == ctx.owner().id() ? Optional.of(ctx.role().name()) : Optional.empty();
			}
		};
	}

	/** Professor: once, a dead player comes back to life if their character is of the type (Townsfolk). */
	static Ability resurrect(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		CharacterType type = s.type("type");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || ctx.used()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Once per game", 0, 1, false, false).ofTheDead());
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (targets.isEmpty()) {
					return ctx.notUsed();
				}
				ctx.markUsed();
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (target.isAlive()) {
					return ctx.effect(target.name() + " is alive; nothing would happen. The ability is used up.");
				}
				RoleDefinition character = ctx.game().characterOf(target);
				if (character.type() != type) {
					return ctx.effect(target.name() + " is the " + character.name() + ", not a " + type.displayName()
						+ "; nothing would happen. The ability is used up.");
				}
				ctx.suggest("Revive " + target.name(), new Suggestion.Revive(target.id()));
				return ctx.effect(target.name() + " would come back to life.");
			}
		};
	}

	private static String names(List<Seat> seats) {
		return String.join(" and ", seats.stream().map(Seat::name).toList());
	}

	static Ability poison(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 1, 1, true, false))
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

	/** Organ Grinder: a yes or a no, each night, to being drunk until dusk. */
	static Ability drunkByChoice(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight) ? Optional.of(AbilityPrompt.yesOrNo(ctx.role().id(), ctx.label(), "Drunk until dusk?")) : Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (targets.isEmpty()) {
					return ctx.note("no.");
				}
				if (!ctx.broken()) {
					ctx.suggestToken("Drunk", ctx.owner(), TokenEffect.DRUNK, AbilityContext.Expiry.DUSK);
				}
				return ctx.effect(ctx.owner().name() + " would be drunk until dusk.");
			}
		};
	}

	/**
	 * The Demon's kill. One player a night, or {@code players} of them (the Shabaloth's two); with {@code optional}
	 * they may choose nobody, and with {@code threeAfterNone} up to three the next time they choose (the Po); with
	 * {@code ifNobodyDiedToday} only after a day without a death (the Zombuul).
	 */
	static Ability demonKill(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		boolean poisonNeighbours = s.bool("poisonNeighbours");
		int outsiders = s.integer("outsiders");
		int players = s.integer("players");
		boolean optional = s.bool("optional");
		boolean threeAfterNone = s.bool("threeAfterNone");
		boolean ifNobodyDiedToday = s.bool("ifNobodyDiedToday");
		boolean looksDeadOnce = s.bool("looksDeadOnce");
		boolean selfKillPasses = s.bool("selfKillPasses");
		return new Ability() {
			/** The Zombuul's first death, while its ability works: it lives on, dead to everyone's eyes. */
			@Override
			public boolean cheatsDeath(AbilityContext ctx) {
				return looksDeadOnce && ctx.firstDeath() && !ctx.broken();
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() != ctx.owner().id()) {
					return;
				}
				if (cheatsDeath(ctx)) {
					ctx.suggest(ctx.owner().name() + " (" + ctx.role().name() + ") lives on, looking dead", new Suggestion.LivesOn(ctx.owner().id()));
					return;
				}
				if (poisonNeighbours) {
					// The No Dashii's poison ends with it.
					ctx.rememberSeats("poisoned", List.of());
					ctx.runner().suggestRemovingTokens(ctx.tokens("Poisoned").stream().map(ReminderToken::id).toList(),
						"The " + ctx.role().name() + " died, so their poison ends");
				}
				if (selfKillPasses && cause == DeathCause.NIGHT_KILL && !ctx.broken() && ctx.choseTonight().contains(ctx.owner().id())
					&& !ctx.runner().someoneTakesOver(dead)) {
					passToAMinion(ctx);
				}
			}

			/**
			 * The Imp chose themself and died: a living Minion becomes the Imp. Which one is the Storyteller's choice: one
			 * suggestion each, applying one takes the others away, and telling them is the next. (A Scarlet Woman who
			 * takes over makes her own suggestion, and then no other Minion is offered.)
			 */
			private void passToAMinion(AbilityContext ctx) {
				List<String> texts = new ArrayList<>();
				List<Suggestion.Effect> effects = new ArrayList<>();
				for (Seat minion : ctx.game().seats()) {
					if (minion.isAlive() && minion.hasRole() && ctx.game().characterOf(minion).type() == CharacterType.MINION) {
						texts.add(minion.name() + " (" + ctx.game().characterOf(minion).name() + ") becomes the " + ctx.role().name());
						effects.add(new Suggestion.ChangeCharacter(minion.id(), ctx.role(), true, true));
					}
				}
				ctx.suggestEither(texts, effects);
			}

			/** The No Dashii's 2 Townsfolk neighbours: the nearest Townsfolk each way round the circle, alive or dead. */
			private List<Integer> townsfolkNeighbours(AbilityContext ctx) {
				List<Seat> circle = ctx.game().seats();
				int at = circle.indexOf(ctx.owner());
				int n = circle.size();
				List<Integer> found = new ArrayList<>();
				for (int way : new int[] {-1, 1}) {
					for (int step = 1; step < n; step++) {
						Seat seat = circle.get(Math.floorMod(at + way * step, n));
						if (seat.hasRole() && ctx.game().characterOf(seat).type() == CharacterType.TOWNSFOLK) {
							if (!found.contains(seat.id())) {
								found.add(seat.id());
							}
							break;
						}
					}
				}
				return found.stream().sorted().toList();
			}

			/**
			 * The No Dashii's poison goes on its Townsfolk neighbours while it lives and its ability works. Suggested at
			 * the start; and at a dawn after who they are has changed (a character changed, a new No Dashii, the No
			 * Dashii drunk or sober again), suggested where it is to go and where it is to come off. Asked again only
			 * after such a change, so a suggestion the Storyteller dismissed isn't made every day.
			 */
			private void poisonTheNeighbours(AbilityContext ctx) {
				List<Integer> wanted = ctx.owner().isAlive() && !ctx.broken() ? townsfolkNeighbours(ctx) : List.of();
				if (wanted.equals(ctx.recallSeats("poisoned"))) {
					return;
				}
				ctx.rememberSeats("poisoned", wanted);
				List<ReminderToken> placed = ctx.tokens("Poisoned");
				placed.stream().filter(token -> !wanted.contains(token.seatId())).forEach(ctx::suggestRemoving);
				for (int seatId : wanted) {
					if (placed.stream().noneMatch(token -> token.seatId() == seatId)) {
						ctx.suggestToken("Poisoned", ctx.game().seat(seatId), TokenEffect.POISONED, AbilityContext.Expiry.NEVER);
					}
				}
			}

			@Override
			public void onGameStart(AbilityContext ctx) {
				if (poisonNeighbours) {
					poisonTheNeighbours(ctx);
				}
			}

			@Override
			public void onDawn(AbilityContext ctx) {
				if (poisonNeighbours) {
					poisonTheNeighbours(ctx);
				}
			}

			/** Some Demons change the setup too (Fang Gu +1 Outsider, Vigormortis -1). */
			@Override
			public int outsidersAdded() {
				return outsiders;
			}

			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || ifNobodyDiedToday && ctx.someoneDiedToday() || ctx.becameDemonTonight()) {
					return Optional.empty();
				}
				int most = threeAfterNone && ctx.lastChoseNobody() ? 3 : players;
				return Optional.of(Ability.prompt(ctx, "", optional ? 0 : most, most, true, false));
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				// (Remembered even if it does nothing tonight: a drunk Po who chose nobody still has three the next time.)
				ctx.rememberChoice(targets);
				if (targets.isEmpty()) {
					return ctx.note("chose nobody tonight.");
				}
				if (ctx.broken()) {
					return ctx.effect("");
				}
				List<String> notes = new ArrayList<>();
				for (Seat target : targets) {
					if (!target.isAlive()) {
						notes.add(target.name() + " is already dead; nothing would happen.");
						continue;
					}
					// Protected, or with an ability that stands in the way (a Soldier, a Mayor): suggested all the same, and flagged.
					notes.add(ctx.suggestNightKill(target, true));
				}
				return ctx.effect(String.join(" ", notes));
			}
		};
	}

	/**
	 * Pukka: the chosen player is poisoned, and stays so until the next choice. Whoever carries this character's
	 * poison from before dies, then is healthy again.
	 */
	static Ability poisonKill(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight) && !ctx.becameDemonTonight()
					? Optional.of(Ability.prompt(ctx, "", 1, 1, true, false))
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				List<String> notes = new ArrayList<>();
				// The poison of an earlier night is this character's token, wherever the Storyteller has it now. (Tonight's
				// own, put down for a choice that is made again, only comes off.)
				for (ReminderToken old : ctx.game().reminders()) {
					if (!old.sourceRoleId().equals(ctx.role().id()) || old.effect() != TokenEffect.POISONED) {
						continue;
					}
					Seat victim = ctx.game().seat(old.seatId());
					if (victim.isAlive() && !ctx.runner().putDownTonight(old)) {
						notes.add(ctx.suggestNightKill(victim, true));
					}
					ctx.suggestRemoving(old);
				}
				ctx.suggestToken("Poisoned", target, TokenEffect.POISONED, AbilityContext.Expiry.NEVER);
				notes.add(target.name() + " would be poisoned.");
				return ctx.effect(String.join(" ", notes));
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id()) {
					ctx.runner().suggestRemovingTokensPlacedBy(ctx.owner(), "The " + ctx.role().name() + " died, so their poison ends");
				}
			}
		};
	}

	/**
	 * The character a player hands on when two swap: who they truly are (a Philosopher, not the character they gained). But
	 * someone who isn't to know that they are the Drunk, or the Marionette, hands on the one they hold.
	 */
	private static RoleDefinition handedOn(Game game, Seat seat) {
		return game.isSecretlySomeoneElse(seat) ? seat.trueRole() : game.characterOf(seat);
	}

	/**
	 * Moonchild, Sweetheart, Barber: once, after they die, the Storyteller enters players. The Moonchild's, chosen
	 * aloud by day, dies that night if good; with {@code drunk}, the Sweetheart's (the Storyteller's own choice) is
	 * drunk from then on; with {@code swap}, the two the Demon chose swap characters (the Barber's). Their step of
	 * the night shows only then.
	 */
	static Ability afterDeath(Abilities.Settings s) {
		boolean drunk = s.bool("drunk");
		boolean swap = s.bool("swap");
		return new Ability() {
			@Override
			public boolean worksWhileDead() {
				return true;
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id()) {
					// The night it is seen to: the next one, for a Moonchild who chooses by day; else the one that is on, if it is night.
					boolean thisNight = (drunk || swap) && ctx.game().phase().isNight();
					ctx.remember("night", ctx.game().night() + (thisNight ? 0 : 1));
				}
			}

			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				int night = ctx.recall("night");
				// (That night alone; but a drunkenness not yet seen to still waits.)
				boolean due = night >= 0 && (drunk ? ctx.game().night() >= night : ctx.game().night() == night);
				if (ctx.used() || ctx.owner().isAlive() || !due) {
					return Optional.empty();
				}
				return Optional.of((swap ? Ability.prompt(ctx, "", 0, 2, true, false) : Ability.prompt(ctx, "", 0, 1, drunk, !drunk)).forStoryteller());
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (swap && targets.size() == 1) {
					throw new GameRuleException(ctx.label() + ": two players swap, or none.");
				}
				ctx.markUsed();
				if (targets.isEmpty()) {
					return ctx.note("nobody.");
				}
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (swap) {
					Seat other = targets.get(1);
					RoleDefinition first = handedOn(ctx.game(), target);
					RoleDefinition second = handedOn(ctx.game(), other);
					ctx.suggest(target.name() + " becomes the " + second.name(), new Suggestion.ChangeCharacter(target.id(), second, false, true));
					ctx.suggest(other.name() + " becomes the " + first.name(), new Suggestion.ChangeCharacter(other.id(), first, false, true));
					return ctx.effect(target.name() + " and " + other.name() + " would swap characters.");
				}
				if (drunk) {
					ctx.suggestToken("Drunk", target, TokenEffect.DRUNK, AbilityContext.Expiry.NEVER);
					return ctx.effect(target.name() + " would be drunk from now on.");
				}
				if (target.team() != Team.GOOD) {
					return ctx.effect(target.name() + " is evil; nothing would happen.");
				}
				if (!target.isAlive()) {
					return ctx.effect(target.name() + " is already dead; nothing would happen.");
				}
				return ctx.effect(ctx.suggestNightKill(target, false));
			}
		};
	}

	/** Klutz: once dead, they choose a living player aloud by day; an evil one loses the game for the Klutz's team. */
	static Ability losingChoice(Abilities.Settings s) {
		return new Ability() {
			@Override
			public boolean worksWhileDead() {
				return true;
			}

			@Override
			public Optional<AbilityPrompt> dayPrompt(AbilityContext ctx) {
				return ctx.owner().isAlive() || ctx.used() ? Optional.empty() : Optional.of(Ability.prompt(ctx, "", 1, 1, false, true));
			}

			@Override
			public AbilityResult day(AbilityContext ctx, List<Seat> targets) {
				ctx.markUsed();
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (target.team() != Team.EVIL) {
					return ctx.effect(target.name() + " is good; nothing would happen.");
				}
				Team winner = ctx.owner().team() == Team.GOOD ? Team.EVIL : Team.GOOD;
				String reason = "The " + ctx.role().name() + " chose an evil player.";
				ctx.suggest(winner.displayName() + " wins: " + reason, new Suggestion.DeclareWin(winner, reason));
				return ctx.effect(target.name() + " is evil: " + ctx.owner().team().displayName() + " would lose.");
			}
		};
	}

	/** Gambler: a player and a guess at their character; a wrong guess, and the guesser dies. */
	static Ability guessCharacter(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 1, 1, true, false).withCharacter())
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets, List<RoleDefinition> characters) {
				if (characters.isEmpty()) {
					throw new GameRuleException(ctx.label() + " guesses a character too.");
				}
				Seat target = targets.getFirst();
				RoleDefinition guess = characters.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				RoleDefinition truth = ctx.game().characterOf(target);
				if (truth.id().equals(guess.id())) {
					return ctx.effect(target.name() + " is the " + truth.name() + ": right.");
				}
				return ctx.effect(target.name() + " is the " + truth.name() + ", not the " + guess.name() + ": " + ctx.suggestNightKill(ctx.owner(), false));
			}
		};
	}

	/** Courtier: once, a character is named; whoever has it is drunk for so many days (three nights and three days). */
	static Ability drunkCharacter(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		int days = s.integer("days");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || ctx.used()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Once per game", 0, 0, false, false).withCharacter());
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets, List<RoleDefinition> characters) {
				if (characters.isEmpty()) {
					return ctx.notUsed();
				}
				ctx.markUsed();
				RoleDefinition chosen = characters.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				List<Seat> holders = ctx.game().seats().stream()
					.filter(seat -> seat.hasRole() && ctx.game().characterOf(seat).id().equals(chosen.id())).toList();
				if (holders.isEmpty()) {
					return ctx.effect("The " + chosen.name() + " isn't in play; nothing would happen. The ability is used up.");
				}
				holders.forEach(holder -> ctx.suggestTokenForDays("Drunk", holder, TokenEffect.DRUNK, days));
				return ctx.effect(names(holders) + " (" + chosen.name() + ") would be drunk for " + days + " nights and " + days + " days.");
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (dead.id() == ctx.owner().id()) {
					ctx.runner().suggestRemovingTokensPlacedBy(ctx.owner(), "The " + ctx.role().name() + " died, so their drunkenness ends");
				}
			}
		};
	}

	private static boolean isGood(RoleDefinition role) {
		return role.type() == CharacterType.TOWNSFOLK || role.type() == CharacterType.OUTSIDER;
	}

	/**
	 * Philosopher: once, a good character is named, and they become it; whoever had it already is drunk. Their own
	 * reminder token ({@code token}) says who they were.
	 */
	static Ability gainAbility(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		String token = s.text("token");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || ctx.used()) {
					return Optional.empty();
				}
				return Optional.of(Ability.prompt(ctx, "Once per game", 0, 0, false, false).withCharacter());
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets, List<RoleDefinition> characters) {
				if (characters.isEmpty()) {
					return ctx.notUsed();
				}
				RoleDefinition chosen = characters.getFirst();
				if (!isGood(chosen)) {
					throw new GameRuleException(ctx.label() + " chooses a good character; the " + chosen.name() + " isn't one.");
				}
				ctx.markUsed();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				List<Seat> holders = ctx.game().seats().stream().filter(seat -> seat.id() != ctx.owner().id() && seat.hasRole()
					&& ctx.game().characterOf(seat).id().equals(chosen.id())).toList();
				ctx.suggest(ctx.owner().name() + " (" + ctx.role().name() + ") becomes the " + chosen.name(),
					new Suggestion.ChangeCharacter(ctx.owner().id(), chosen, false, true));
				if (!token.isBlank()) {
					ctx.suggestToken(token, ctx.owner(), TokenEffect.NONE, AbilityContext.Expiry.NEVER);
				}
				holders.forEach(holder -> ctx.suggestToken("Drunk", holder, TokenEffect.DRUNK, AbilityContext.Expiry.NEVER));
				return ctx.effect(ctx.owner().name() + " would become the " + chosen.name()
					+ (holders.isEmpty() ? "." : ", and " + names(holders) + " be drunk."));
			}
		};
	}

	/** Cerenovus: a player and a good character they must seem to be tomorrow. The player is shown who chose them, and which. */
	static Ability madness(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		String token = s.text("token");
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 1, 1, true, false).withCharacter())
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets, List<RoleDefinition> characters) {
				if (characters.isEmpty()) {
					throw new GameRuleException(ctx.label() + " chooses a character too.");
				}
				RoleDefinition chosen = characters.getFirst();
				if (!isGood(chosen)) {
					throw new GameRuleException(ctx.label() + " chooses a good character; the " + chosen.name() + " isn't one.");
				}
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				ctx.suggestToken(token, target, TokenEffect.NONE, AbilityContext.Expiry.DUSK);
				ctx.suggest("Show " + target.name() + ": This character selected you, " + ctx.role().name() + ", " + chosen.name(),
					new Suggestion.ShowCard(target.id(), InfoCard.THIS_CHARACTER_SELECTED_YOU,
						List.of(AbilityResult.Part.character(ctx.role()), AbilityResult.Part.character(chosen))));
				return ctx.effect(target.name() + " would be \"" + token + "\" as the " + chosen.name() + " tomorrow.");
			}
		};
	}

	/** Pit-Hag: a player becomes a character that isn't in play (or a Village Idiot). Telling them is the next suggestion. */
	static Ability transform(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		return new Ability() {
			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return nights.includes(firstNight)
					? Optional.of(Ability.prompt(ctx, "", 1, 1, true, false).withCharacter())
					: Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets, List<RoleDefinition> characters) {
				if (characters.isEmpty()) {
					throw new GameRuleException(ctx.label() + " chooses a character too.");
				}
				RoleDefinition chosen = characters.getFirst();
				if (!chosen.type().isSeatable()) {
					throw new GameRuleException("The " + chosen.name() + " isn't a character a player can become.");
				}
				Seat target = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				boolean inPlay = Stream.concat(ctx.game().seats().stream().filter(Seat::hasRole).map(ctx.game()::characterOf), ctx.game().nobodys().stream())
					.anyMatch(role -> role.id().equals(chosen.id()));
				if (inPlay && !chosen.id().equals(VILLAGE_IDIOT)) {
					return ctx.effect("The " + chosen.name() + " is in play; nothing would happen.");
				}
				ctx.suggest(target.name() + " becomes the " + chosen.name(), new Suggestion.ChangeCharacter(target.id(), chosen, false, true));
				return ctx.effect(target.name() + " would become the " + chosen.name() + "."
					+ (chosen.type() == CharacterType.DEMON ? " A Demon is made: who dies tonight is yours to choose." : ""));
			}
		};
	}

	/**
	 * Evil Twin: on the first night the Storyteller enters their twin; each is shown the other. While both live, good's
	 * win isn't proposed; the twin's execution is suggested as a win for the Evil Twin's team.
	 */
	static Ability twin(Abilities.Settings s) {
		String token = s.text("token");
		return new Ability() {
			private boolean twinLives(AbilityContext ctx) {
				return ctx.game().seats().stream().anyMatch(seat -> seat.id() != ctx.owner().id() && seat.isAlive() && ctx.hasToken(seat, token));
			}

			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				return firstNight ? Optional.of(Ability.prompt(ctx, "", 1, 1, false, false).forStoryteller()) : Optional.empty();
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat twin = targets.getFirst();
				if (ctx.broken()) {
					return ctx.effect("");
				}
				if (!ctx.hasToken(twin, token)) {
					ctx.suggestToken(token, twin, TokenEffect.NONE, AbilityContext.Expiry.NEVER);
				}
				RoleDefinition theirs = ctx.game().characterOf(twin);
				ctx.suggest("Show " + ctx.owner().name() + ": This player is, " + twin.name() + ", " + theirs.name(),
					new Suggestion.ShowCard(ctx.owner().id(), InfoCard.THIS_PLAYER_IS,
						List.of(AbilityResult.Part.player(twin), AbilityResult.Part.character(theirs))));
				ctx.suggest("Show " + twin.name() + ": This player is, " + ctx.owner().name() + ", " + ctx.role().name(),
					new Suggestion.ShowCard(twin.id(), InfoCard.THIS_PLAYER_IS,
						List.of(AbilityResult.Part.player(ctx.owner()), AbilityResult.Part.character(ctx.role()))));
				return ctx.effect(ctx.owner().name() + " and " + twin.name() + " would learn of each other.");
			}

			@Override
			public void onExecution(AbilityContext ctx, Seat executed, boolean dies) {
				if (ctx.owner().isAlive() && !ctx.broken() && executed.id() != ctx.owner().id() && ctx.hasToken(executed, token)
					&& executed.team() != ctx.owner().team()) {
					Team winner = ctx.owner().team();
					String reason = "The " + ctx.role().name() + "'s twin was executed.";
					ctx.suggest(winner.displayName() + " wins: " + reason, new Suggestion.DeclareWin(winner, reason));
				}
			}

			@Override
			public boolean holdsGoodsWin(AbilityContext ctx) {
				return twinLives(ctx);
			}

			@Override
			public void onDeath(AbilityContext ctx, Seat dead, DeathCause cause) {
				if (ctx.game().wasTheLastDemon(dead) && ctx.owner().isAlive() && !ctx.broken() && twinLives(ctx) && !ctx.runner().mayLiveOn(dead)) {
					ctx.game().tellStoryteller(ctx.label() + ": good can't win while both twins live.");
				}
			}
		};
	}

	/**
	 * Butler, Devil's Advocate, Exorcist: a player is chosen and gets this character's reminder token. The token does
	 * nothing by itself; while it lies beside a player and its character's ability works, it can flag that player's
	 * execution ({@code savesFromExecution}), or keep the Demon asleep and tell them who chose them ({@code stopsDemon}).
	 */
	static Ability mark(Abilities.Settings s) {
		Abilities.Nights nights = s.nights();
		String token = s.text("token");
		AbilityContext.Expiry until = s.expiry("until");
		boolean self = s.bool("self");
		boolean living = s.bool("living");
		boolean notAgain = s.bool("notAgain");
		boolean savesFromExecution = s.bool("savesFromExecution");
		boolean stopsDemon = s.bool("stopsDemon");
		boolean killsNominator = s.bool("killsNominator");
		int unlessAlive = s.integer("unlessAlive");
		return new Ability() {
			/** The Witch's: no ability at all once so few players live. */
			private boolean lost(AbilityContext ctx) {
				return unlessAlive > 0 && ctx.game().seats().stream().filter(Seat::isAlive).count() <= unlessAlive;
			}

			@Override
			public Optional<AbilityPrompt> nightPrompt(AbilityContext ctx, boolean firstNight) {
				if (!nights.includes(firstNight) || lost(ctx)) {
					return Optional.empty();
				}
				AbilityPrompt prompt = Ability.prompt(ctx, "", 1, 1, self, living);
				return Optional.of(notAgain ? prompt.notAgain(ctx.chosenLastNight()) : prompt);
			}

			@Override
			public void onNomination(AbilityContext ctx, Nomination nomination) {
				Seat nominator = ctx.game().seat(nomination.nominatorSeatId());
				if (killsNominator && nomination.kind() == Nomination.Kind.EXECUTION && ctx.owner().isAlive() && !ctx.broken() && !lost(ctx)
					&& nominator.isAlive() && ctx.hasToken(nominator, token)) {
					ctx.suggestKillUnlessSpared(nominator, DeathCause.DAY_KILL, false, token);
				}
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				Seat target = targets.getFirst();
				ctx.rememberChoice(targets);
				if (ctx.broken()) {
					return ctx.effect("");
				}
				ctx.suggestToken(token, target, TokenEffect.NONE, until);
				if (stopsDemon && target.trueRole().type() == CharacterType.DEMON) {
					ctx.suggest("Show " + target.name() + ": This character selected you, " + ctx.role().name() + ", " + ctx.owner().name(),
						new Suggestion.ShowCard(target.id(), InfoCard.THIS_CHARACTER_SELECTED_YOU,
							List.of(AbilityResult.Part.character(ctx.role()), AbilityResult.Part.player(ctx.owner()))));
					return ctx.effect("\"" + token + "\" would go on " + target.name() + ", the Demon: they wouldn't wake tonight.");
				}
				return ctx.effect("\"" + token + "\" would go on " + target.name() + ".");
			}

			@Override
			public Optional<String> spares(AbilityContext ctx, Seat victim, DeathCause cause, boolean byDemon) {
				return savesFromExecution && cause == DeathCause.EXECUTION && ctx.hasToken(victim, token)
					? Optional.of(ctx.role().name()) : Optional.empty();
			}

			@Override
			public boolean keepsAsleep(AbilityContext ctx, Seat sleeper) {
				return stopsDemon && sleeper.hasRole() && sleeper.trueRole().type() == CharacterType.DEMON && ctx.hasToken(sleeper, token);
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
				return Optional.of(Ability.prompt(ctx, "Once per game",
					0, 1, true, false));
			}

			@Override
			public AbilityResult night(AbilityContext ctx, List<Seat> targets) {
				if (targets.isEmpty()) {
					return ctx.notUsed();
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
				return Optional.of(Ability.prompt(ctx, "Once per game",
					1, 1, true, false));
			}

			@Override
			public AbilityResult day(AbilityContext ctx, List<Seat> targets) {
				ctx.markUsed();
				Seat target = targets.getFirst();
				boolean hit = !ctx.broken() && ctx.game().reallyAlive(target) && ctx.game().isTheDemon(target);
				if (hit) {
					ctx.suggestKillUnlessSpared(target, DeathCause.DAY_KILL, false, "they are the Demon");
					return ctx.effect(target.name() + " is the Demon and would die.");
				}
				return ctx.effect(target.name() + " is not the Demon; nothing would happen.");
			}
		};
	}

	/**
	 * The first nomination of this player springs it, once: on an evil nominator, or (with a type: the Virgin's is
	 * Townsfolk) on one whose character is of that type. They die, or (the Virgin) are executed there and then.
	 */
	static Ability nominationTrap(Abilities.Settings s) {
		CharacterType type = s.type("type");
		boolean executed = s.bool("executed");
		return new Ability() {
			@Override
			public void onNomination(AbilityContext ctx, Nomination nomination) {
				if (nomination.kind() != Nomination.Kind.EXECUTION || nomination.nomineeSeatId() != ctx.owner().id()
					|| !ctx.owner().isAlive() || ctx.used()) {
					return;
				}
				ctx.markUsed();
				Seat nominator = ctx.game().seat(nomination.nominatorSeatId());
				boolean caught = type == null ? nominator.team() == Team.EVIL : ctx.game().characterOf(nominator).type() == type;
				if (ctx.broken()) {
					ctx.game().tellStoryteller(ctx.label() + " was nominated for the first time, but their ability isn't working.");
				} else if (caught && nominator.isAlive()) {
					String why = (type == null ? "evil player" : type.displayName()) + " nominated the " + ctx.role().name();
					if (executed) {
						ctx.suggest("Execute " + nominator.name() + " (" + why + ")", new Suggestion.Execute(nominator.id(), nomination.id()));
					} else {
						ctx.suggestKillUnlessSpared(nominator, DeathCause.DAY_KILL, false, why);
					}
				} else if (type == null) {
					ctx.game().tellStoryteller(ctx.label() + " was nominated for the first time by a good player; nothing happens.");
				} else {
					// (Whose character it was is said: a Spy's, say, is the Storyteller's to rule on.)
					ctx.game().tellStoryteller(ctx.label() + " was nominated for the first time by " + nominator.name() + " ("
						+ ctx.game().characterOf(nominator).name() + "); nothing happens.");
				}
			}
		};
	}

	/** Boomdandy: executed, they explode, whether or not they die of it. */
	static Ability explodes(Abilities.Settings s) {
		int alive = s.integer("alive");
		return new Ability() {
			@Override
			public void onExecution(AbilityContext ctx, Seat executed, boolean dies) {
				if (executed.id() != ctx.owner().id() || !executed.isAlive() || ctx.broken()) {
					return;
				}
				ctx.runner().blastAndPointing().suggestExplosion(executed, alive);
			}
		};
	}
}
