package dev.clocktower.mc;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * The {@code /clocktower} command tree. Every command maps straight onto a
 * {@link Controller} method; the controller does all rule and permission checks.
 *
 * <p>Only the single top-level {@code /clocktower} command is registered, so it
 * can't clash with other mods' commands. Permission nodes (work with any Fabric
 * permission mod, falling back to vanilla op levels):
 * <ul>
 *   <li>{@code clocktower:play} - play and watch (everyone by default)</li>
 *   <li>{@code clocktower:storyteller} - run games, reload (op level 2 by default)</li>
 * </ul>
 */
public final class ClocktowerCommands {
	public static final Identifier PLAY = ClocktowerMod.id("play");
	public static final Identifier STORYTELLER = ClocktowerMod.id("storyteller");

	private ClocktowerCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		SuggestionProvider<CommandSourceStack> seats = (ctx, b) -> SharedSuggestionProvider.suggest(withController(Controller::seatNames), b);
		SuggestionProvider<CommandSourceStack> characters = (ctx, b) -> SharedSuggestionProvider.suggest(withController(Controller::characterNames), b);
		SuggestionProvider<CommandSourceStack> scripts = (ctx, b) -> SharedSuggestionProvider.suggest(withController(Controller::scriptKeys), b);
		SuggestionProvider<CommandSourceStack> online = (ctx, b) -> SharedSuggestionProvider.suggest(ctx.getSource().getOnlinePlayerNames(), b);
		SuggestionProvider<CommandSourceStack> teams = (ctx, b) -> SharedSuggestionProvider.suggest(List.of("good", "evil"), b);
		SuggestionProvider<CommandSourceStack> effects = (ctx, b) -> SharedSuggestionProvider.suggest(List.of("none", "poisoned", "drunk", "protected"), b);
		SuggestionProvider<CommandSourceStack> cards = (ctx, b) -> SharedSuggestionProvider.suggest(
			Arrays.stream(dev.clocktower.server.InfoCard.values()).map(dev.clocktower.server.InfoCard::id).toList(), b);

		LiteralArgumentBuilder<CommandSourceStack> st = literal("st")
			.requires(PermissionPredicates.require(STORYTELLER, PermissionLevel.GAMEMASTERS))
			.then(literal("new")
				.executes(c -> act(c, (ctl, a) -> ctl.newGame(a, null)))
				.then(argument("script", StringArgumentType.word()).suggests(scripts)
					.executes(c -> act(c, (ctl, a) -> ctl.newGame(a, str(c, "script"))))))
			.then(literal("end").executes(c -> act(c, Controller::endGame)))
			.then(literal("takeover").executes(c -> act(c, (ctl, a) -> ctl.takeOver(a,
				ctl.storyteller().map(ClocktowerServer::isOnline).orElse(false)))))
			.then(literal("reload").executes(c -> act(c, (ctl, a) -> ctl.reload(a, ClocktowerServer::loadData))))
			.then(literal("scripts").executes(c -> act(c, Controller::listScripts)))
			.then(literal("script").then(argument("script", StringArgumentType.word()).suggests(scripts)
				.executes(c -> act(c, (ctl, a) -> ctl.useScript(a, str(c, "script"))))))
			.then(literal("add").then(argument("player", StringArgumentType.word()).suggests(online)
				.executes(c -> addOnline(c, str(c, "player")))))
			.then(literal("addall").executes(ClocktowerCommands::addAllOnline))
			.then(literal("remove").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.removePlayer(a, str(c, "seat"))))))
			.then(literal("deal").executes(c -> act(c, Controller::deal)))
			.then(literal("assign").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.then(argument("character", StringArgumentType.word()).suggests(characters)
					.executes(c -> act(c, (ctl, a) -> ctl.assign(a, str(c, "seat"), str(c, "character")))))))
			.then(literal("believe").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.then(argument("character", StringArgumentType.word()).suggests(characters)
					.executes(c -> act(c, (ctl, a) -> ctl.believe(a, str(c, "seat"), str(c, "character")))))))
			.then(literal("team").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.then(argument("team", StringArgumentType.word()).suggests(teams)
					.executes(c -> act(c, (ctl, a) -> ctl.setTeam(a, str(c, "seat"), str(c, "team")))))))
			.then(literal("bluffs").then(argument("characters", StringArgumentType.greedyString()).suggests(characters)
				.executes(c -> act(c, (ctl, a) -> ctl.bluffs(a, words(c, "characters"))))))
			.then(literal("traveller").then(argument("player", StringArgumentType.word()).suggests(online)
				.then(argument("character", StringArgumentType.word()).suggests(characters)
					.then(argument("team", StringArgumentType.word()).suggests(teams)
						.executes(ClocktowerCommands::addTraveller)))))
			.then(literal("leave").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.travellerLeaves(a, str(c, "seat"))))))
			.then(literal("substitute").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.then(argument("player", StringArgumentType.word()).suggests(online)
					.executes(ClocktowerCommands::substitute))))
			.then(literal("fabled").then(argument("character", StringArgumentType.word()).suggests(characters)
				.executes(c -> act(c, (ctl, a) -> ctl.addFabled(a, str(c, "character"))))))
			.then(literal("start").executes(c -> act(c, Controller::start)))
			.then(literal("grimoire").executes(c -> act(c, Controller::grimoire)))
			.then(literal("night").executes(c -> act(c, Controller::nightSheet)))
			.then(literal("prompt").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.prompt(a, str(c, "seat"))))))
			.then(literal("act").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.act(a, str(c, "seat"), List.of())))
				.then(argument("targets", StringArgumentType.greedyString()).suggests(seats)
					.executes(c -> act(c, (ctl, a) -> ctl.act(a, str(c, "seat"), words(c, "targets")))))))
			.then(literal("sendinfo").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.sendInfo(a, str(c, "seat"))))))
			.then(literal("tell").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.then(argument("text", StringArgumentType.greedyString())
					.executes(c -> act(c, (ctl, a) -> ctl.tell(a, str(c, "seat"), str(c, "text")))))))
			.then(literal("announce").then(argument("text", StringArgumentType.greedyString())
				.executes(c -> act(c, (ctl, a) -> ctl.announce(a, str(c, "text"))))))
			.then(literal("minioninfo").executes(c -> act(c, Controller::minionInfo)))
			.then(literal("demoninfo").executes(c -> act(c, Controller::demonInfo)))
			.then(literal("next").executes(c -> act(c, Controller::next)))
			.then(literal("kill").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.kill(a, str(c, "seat"))))))
			.then(literal("revive").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.revive(a, str(c, "seat"))))))
			.then(literal("execute").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.execute(a, str(c, "seat"), true)))
				.then(literal("survives").executes(c -> act(c, (ctl, a) -> ctl.execute(a, str(c, "seat"), false))))))
			.then(literal("nominate").then(argument("nominator", StringArgumentType.word()).suggests(seats)
				.then(argument("nominee", StringArgumentType.word()).suggests(seats)
					.executes(c -> act(c, (ctl, a) -> ctl.nominate(a, str(c, "nominator"), str(c, "nominee")))))))
			.then(literal("exile").then(argument("caller", StringArgumentType.word()).suggests(seats)
				.then(argument("traveller", StringArgumentType.word()).suggests(seats)
					.executes(c -> act(c, (ctl, a) -> ctl.callForExile(a, str(c, "caller"), str(c, "traveller")))))))
			.then(literal("confirm").then(argument("id", IntegerArgumentType.integer(1))
				.executes(c -> act(c, (ctl, a) -> ctl.confirm(a, IntegerArgumentType.getInteger(c, "id"))))))
			.then(literal("apply").then(argument("id", IntegerArgumentType.integer(1))
				.executes(c -> act(c, (ctl, a) -> ctl.applySuggestion(a, IntegerArgumentType.getInteger(c, "id"))))))
			.then(literal("dismiss").then(argument("id", IntegerArgumentType.integer(1))
				.executes(c -> act(c, (ctl, a) -> ctl.dismissSuggestion(a, IntegerArgumentType.getInteger(c, "id"))))))
			.then(literal("suggestions").executes(c -> act(c, Controller::listSuggestions)))
			.then(literal("wake").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.wake(a, str(c, "seat"))))))
			.then(literal("sleep").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.executes(c -> act(c, (ctl, a) -> ctl.sleep(a, str(c, "seat"))))))
			.then(literal("card").then(argument("seat", StringArgumentType.word()).suggests(seats)
				.then(argument("card", StringArgumentType.word()).suggests(cards)
					.executes(c -> act(c, (ctl, a) -> ctl.showCardFromWords(a, str(c, "seat"), str(c, "card"), List.of())))
					.then(argument("details", StringArgumentType.greedyString())
						.executes(c -> act(c, (ctl, a) -> ctl.showCardFromWords(a, str(c, "seat"), str(c, "card"), words(c, "details"))))))))
			.then(literal("close").executes(c -> act(c, Controller::closeVote)))
			.then(literal("cancel").executes(c -> act(c, Controller::cancelVote)))
			.then(literal("token")
				.then(literal("add").then(argument("seat", StringArgumentType.word()).suggests(seats)
					.then(argument("label", StringArgumentType.word())
						.executes(c -> act(c, (ctl, a) -> ctl.addToken(a, str(c, "seat"), str(c, "label"), null)))
						.then(argument("effect", StringArgumentType.word()).suggests(effects)
							.executes(c -> act(c, (ctl, a) -> ctl.addToken(a, str(c, "seat"), str(c, "label"), str(c, "effect"))))))))
				.then(literal("remove").then(argument("id", IntegerArgumentType.integer(1))
					.executes(c -> act(c, (ctl, a) -> ctl.removeToken(a, IntegerArgumentType.getInteger(c, "id"))))))
				.then(literal("move").then(argument("id", IntegerArgumentType.integer(1))
					.then(argument("seat", StringArgumentType.word()).suggests(seats)
						.executes(c -> act(c, (ctl, a) -> ctl.moveToken(a, IntegerArgumentType.getInteger(c, "id"), str(c, "seat")))))))
				.then(literal("public").then(argument("id", IntegerArgumentType.integer(1))
					.executes(c -> act(c, (ctl, a) -> ctl.setTokenPublic(a, IntegerArgumentType.getInteger(c, "id"), true)))))
				.then(literal("private").then(argument("id", IntegerArgumentType.integer(1))
					.executes(c -> act(c, (ctl, a) -> ctl.setTokenPublic(a, IntegerArgumentType.getInteger(c, "id"), false))))))
			.then(literal("win")
				.then(literal("confirm").executes(c -> act(c, Controller::confirmWin)))
				.then(literal("dismiss").executes(c -> act(c, Controller::dismissWin)))
				.then(literal("declare").then(argument("team", StringArgumentType.word()).suggests(teams)
					.executes(c -> act(c, (ctl, a) -> ctl.declareWinner(a, str(c, "team"), null)))
					.then(argument("reason", StringArgumentType.greedyString())
						.executes(c -> act(c, (ctl, a) -> ctl.declareWinner(a, str(c, "team"), str(c, "reason"))))))));

		dispatcher.register(literal(ClocktowerMod.MOD_ID)
			.requires(PermissionPredicates.require(PLAY, true))
			.executes(c -> act(c, Controller::info))
			.then(literal("me").executes(c -> act(c, Controller::me)))
			.then(literal("circle").executes(c -> act(c, Controller::circle)))
			.then(literal("watch").executes(c -> act(c, Controller::watch)))
			.then(literal("vote")
				.then(literal("yes").executes(c -> act(c, (ctl, a) -> ctl.vote(a, true))))
				.then(literal("no").executes(c -> act(c, (ctl, a) -> ctl.vote(a, false)))))
			.then(st));
	}

	// ------------------------------------------------------------ helpers

	private static int act(CommandContext<CommandSourceStack> c, BiConsumer<Controller, Actor> command) throws CommandSyntaxException {
		Controller controller = ClocktowerServer.controller();
		if (controller == null) {
			c.getSource().sendFailure(Component.literal("Clocktower isn't ready yet."));
			return 0;
		}
		command.accept(controller, actor(c.getSource()));
		return 1;
	}

	private static Actor actor(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		boolean canHost = source.checkPermission(STORYTELLER, PermissionLevel.GAMEMASTERS);
		return new Actor(player.getUUID(), player.getScoreboardName(), canHost);
	}

	private static int addOnline(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
		ServerPlayer target = online(c, name);
		if (target == null) {
			return 0;
		}
		return act(c, (ctl, a) -> ctl.addPlayer(a, target.getUUID(), target.getScoreboardName()));
	}

	private static int addAllOnline(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer self = c.getSource().getPlayerOrException();
		Controller controller = ClocktowerServer.controller();
		if (controller == null) {
			return 0;
		}
		for (ServerPlayer player : c.getSource().getServer().getPlayerList().getPlayers()) {
			boolean seated = controller.seatNames().stream().anyMatch(n -> n.equalsIgnoreCase(player.getScoreboardName()));
			if (!player.getUUID().equals(self.getUUID()) && !seated) {
				act(c, (ctl, a) -> ctl.addPlayer(a, player.getUUID(), player.getScoreboardName()));
			}
		}
		return 1;
	}

	private static int addTraveller(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer target = online(c, str(c, "player"));
		if (target == null) {
			return 0;
		}
		return act(c, (ctl, a) -> ctl.addTraveller(a, target.getUUID(), target.getScoreboardName(), str(c, "character"), str(c, "team")));
	}

	private static int substitute(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer target = online(c, str(c, "player"));
		if (target == null) {
			return 0;
		}
		return act(c, (ctl, a) -> ctl.substitute(a, str(c, "seat"), target.getUUID(), target.getScoreboardName()));
	}

	private static ServerPlayer online(CommandContext<CommandSourceStack> c, String name) {
		ServerPlayer player = c.getSource().getServer().getPlayerList().getPlayerByName(name);
		if (player == null) {
			c.getSource().sendFailure(Component.literal(name + " isn't online."));
		}
		return player;
	}

	private static String str(CommandContext<CommandSourceStack> c, String name) {
		return StringArgumentType.getString(c, name);
	}

	private static List<String> words(CommandContext<CommandSourceStack> c, String name) {
		return Arrays.stream(str(c, name).trim().split("[\\s,]+")).filter(s -> !s.isEmpty()).toList();
	}

	private static List<String> withController(java.util.function.Function<Controller, List<String>> f) {
		Controller controller = ClocktowerServer.controller();
		return controller == null ? List.of() : f.apply(controller);
	}
}
