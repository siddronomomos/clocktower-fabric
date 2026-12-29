package dev.clocktower.mc;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.action.Action;
import dev.clocktower.core.Eyes;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import java.util.function.BiConsumer;

/**
 * The words under {@code /clocktower} that players type and the buttons of chat lines run; {@link ClocktowerCommands}
 * registers them with the bare command, {@code reload} and the permissions. They need only the command library, not a
 * running server, so the buttons a game sends can be tried against them.
 */
final class ChatCommands<S> {
	/** Runs a command on the controller as whoever sent it. */
	@FunctionalInterface
	interface Act<S> {
		int run(CommandContext<S> context, BiConsumer<Controller, Actor> command) throws CommandSyntaxException;
	}

	private final Act<S> act;

	ChatCommands(Act<S> act) {
		this.act = act;
	}

	LiteralArgumentBuilder<S> clocktower() {
		return literal(ClocktowerMod.MOD_ID)
			.then(literal("me").executes(c -> act.run(c, Controller::me)))
			.then(literal("circle").executes(c -> act.run(c, Controller::circle)))
			.then(literal("watch").executes(c -> act.run(c, Controller::watch)))
			.then(literal("hud")
				.executes(c -> act.run(c, (ctl, a) -> ctl.toggleHud(a, "hud")))
				.then(literal("night").executes(c -> act.run(c, (ctl, a) -> ctl.toggleHud(a, "night")))))
			.then(literal("vote")
				.then(literal("yes").executes(c -> act.run(c, (ctl, a) -> ctl.vote(a, true))))
				.then(literal("no").executes(c -> act.run(c, (ctl, a) -> ctl.vote(a, false)))))
			.then(literal("point")
				.then(literal("none").executes(c -> action(c, new Action.Point(null))))
				.then(seat().executes(c -> action(c, new Action.Point(seatOf(c))))))
			.then(literal("eyes")
				.then(literal("open").executes(c -> action(c, new Action.OpenEyes(Eyes.OPEN))))
				.then(literal("half").executes(c -> action(c, new Action.OpenEyes(Eyes.HALF))))
				.then(literal("closed").executes(c -> action(c, new Action.OpenEyes(Eyes.CLOSED)))))
			// The buttons of the Storyteller's chat lines run these. The controller refuses them from anyone else.
			.then(literal("st")
				.then(literal("tp").then(seat().executes(c -> action(c, new Action.TeleportTo(seatOf(c))))))
				.then(literal("message").then(seat().executes(c -> action(c, new Action.OpenMessage(seatOf(c))))))
				.then(literal("lower").then(seat().executes(c -> action(c, new Action.LowerHand(seatOf(c))))))
				.then(literal("done").then(argument("step", StringArgumentType.greedyString()).executes(c -> action(c,
					new Action.MarkNightStep(StringArgumentType.getString(c, "step"), true)))))
				.then(literal("minioninfo").executes(c -> action(c, new Action.MinionInfo())))
				.then(literal("demoninfo").executes(c -> action(c, new Action.DemonInfo()))));
	}

	private LiteralArgumentBuilder<S> literal(String name) {
		return LiteralArgumentBuilder.literal(name);
	}

	private <T> RequiredArgumentBuilder<S, T> argument(String name, ArgumentType<T> type) {
		return RequiredArgumentBuilder.argument(name, type);
	}

	private RequiredArgumentBuilder<S, Integer> seat() {
		return argument("seat", IntegerArgumentType.integer(-1));
	}

	private static int seatOf(CommandContext<?> c) {
		return IntegerArgumentType.getInteger(c, "seat");
	}

	/** Runs a screen's action for whoever typed (or clicked) the command. */
	private int action(CommandContext<S> c, Action action) throws CommandSyntaxException {
		return act.run(c, (controller, actor) -> controller.handleAction(actor, action));
	}
}
