package dev.clocktower.mc;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * The {@code /clocktower} command. The game is run from the grimoire screens
 * (press G), so only a few commands remain:
 * <ul>
 *   <li>{@code /clocktower}: opens the grimoire (or, without the client mod, says what's going on)</li>
 *   <li>{@code /clocktower me | circle | watch | vote yes|no}: for players without the client mod</li>
 *   <li>{@code /clocktower reload}: rereads the config folder; also works from the server console</li>
 *   <li>{@code /clocktower st ...}: what the buttons in the Storyteller's chat run (go to a player, open their night
 *       card, tick a night step off)</li>
 * </ul>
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
	/** Stands in for the server console, which has no player id. */
	private static final UUID CONSOLE = new UUID(0, 0);

	private ClocktowerCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(literal(ClocktowerMod.MOD_ID)
			.requires(PermissionPredicates.require(PLAY, true))
			.executes(ClocktowerCommands::open)
			.then(literal("me").executes(c -> act(c, Controller::me)))
			.then(literal("circle").executes(c -> act(c, Controller::circle)))
			.then(literal("watch").executes(c -> act(c, Controller::watch)))
			.then(literal("hud")
				.executes(c -> act(c, (ctl, a) -> ctl.toggleHud(a, "hud")))
				.then(literal("night").executes(c -> act(c, (ctl, a) -> ctl.toggleHud(a, "night")))))
			.then(literal("vote")
				.then(literal("yes").executes(c -> act(c, (ctl, a) -> ctl.vote(a, true))))
				.then(literal("no").executes(c -> act(c, (ctl, a) -> ctl.vote(a, false)))))
			// The buttons of the Storyteller's chat lines (the night order, a raised hand, a ping) run these. The controller
			// refuses them from anyone who isn't the Storyteller.
			.then(literal("st")
				.then(literal("tp").then(seat().executes(c -> action(c, "{\"a\":\"tp\",\"seat\":" + seatOf(c) + "}"))))
				.then(literal("card").then(seat().executes(c -> action(c, "{\"a\":\"card.open\",\"seat\":" + seatOf(c) + "}"))))
				.then(literal("lower").then(seat().executes(c -> action(c, "{\"a\":\"hand.lower\",\"seat\":" + seatOf(c) + "}"))))
				.then(literal("done").then(argument("kind", StringArgumentType.word()).then(seat().executes(c -> action(c,
					"{\"a\":\"night.done\",\"key\":\"" + StringArgumentType.getString(c, "kind") + ":" + seatOf(c) + "\",\"done\":true}")))))
				.then(literal("minioninfo").executes(c -> action(c, "{\"a\":\"minioninfo\"}")))
				.then(literal("demoninfo").executes(c -> action(c, "{\"a\":\"demoninfo\"}"))))
			.then(literal("reload")
				.requires(PermissionPredicates.require(STORYTELLER, PermissionLevel.GAMEMASTERS))
				.executes(ClocktowerCommands::reload)));
	}

	private static RequiredArgumentBuilder<CommandSourceStack, Integer> seat() {
		return argument("seat", IntegerArgumentType.integer(-1));
	}

	private static int seatOf(CommandContext<CommandSourceStack> c) {
		return IntegerArgumentType.getInteger(c, "seat");
	}

	/** Runs a grimoire action for whoever typed (or clicked) the command. */
	private static int action(CommandContext<CommandSourceStack> c, String json) throws CommandSyntaxException {
		return act(c, (controller, actor) -> controller.handleAction(actor, json));
	}

	/** Opens the grimoire for players with the client mod; others get a summary in chat. */
	private static int open(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		if (ClocktowerNetwork.hasClientMod(player)) {
			ServerPlayNetworking.send(player, new ClocktowerNetwork.OpenPayload("", -1));
			return 1;
		}
		return act(c, Controller::info);
	}

	private static int reload(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		Controller controller = ClocktowerServer.controller();
		if (controller == null) {
			c.getSource().sendFailure(Component.literal("Clocktower isn't ready yet."));
			return 0;
		}
		if (c.getSource().isPlayer()) {
			return act(c, Controller::reload);
		}
		controller.reload(new Actor(CONSOLE, "Console", true));
		c.getSource().sendSuccess(() -> Component.literal("Clocktower reloaded: " + controller.data().registry().size()
			+ " characters, " + controller.data().scripts().size() + " scripts. Problems, if any, are in the log above."), false);
		return 1;
	}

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
}
