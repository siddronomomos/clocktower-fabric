package dev.clocktower.core.ability;

import dev.clocktower.core.Game;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.server.ServerData;
import dev.clocktower.core.script.CharacterRegistry;
import java.util.List;
import java.util.Random;

/** A test game seated with the characters that come with the mod. Players are P1, P2, ... in seat ids 1, 2, ... */
record Table(Game game, AbilityRunner runner) {
	static final CharacterRegistry PACK = ServerData.builtInOnly().registry();

	static Table of(String... roleIds) {
		Game game = new Game();
		for (int i = 0; i < roleIds.length; i++) {
			Seat seat = game.addPlayer("uuid-" + (i + 1), "P" + (i + 1));
			game.assignCharacter(seat.id(), role(roleIds[i]));
		}
		return new Table(game, new AbilityRunner(game, new Random(42)));
	}

	static RoleDefinition role(String id) {
		return PACK.find(id).orElseThrow(() -> new IllegalArgumentException("No character " + id));
	}

	/** Starts the game (first night). */
	Table start() {
		game.start();
		return this;
	}

	/** Moves on one phase. */
	Table next() {
		game.advancePhase();
		return this;
	}

	/** From setup to night 2. */
	Table toNightTwo() {
		return start().next().next();
	}

	AbilityResult night(int seatId, Integer... targets) {
		return runner.resolveNight(seatId, List.of(targets));
	}

	AbilityResult day(int seatId, Integer... targets) {
		return runner.resolveDay(seatId, List.of(targets));
	}

	/** Resolves a night action and applies everything it suggests, as a Storyteller who agrees would. */
	AbilityResult nightApplied(int seatId, Integer... targets) {
		AbilityResult result = night(seatId, targets);
		result.suggestions().forEach(s -> runner.apply(s.id()));
		return result;
	}

	/** Applies every waiting suggestion. */
	Table applyAll() {
		runner.pendingSuggestions().forEach(s -> runner.apply(s.id()));
		return this;
	}

	Seat seat(int id) {
		return game.seat(id);
	}
}
