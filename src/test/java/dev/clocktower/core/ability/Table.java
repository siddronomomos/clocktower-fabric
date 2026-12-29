package dev.clocktower.core.ability;

import dev.clocktower.core.Game;
import dev.clocktower.core.ReminderToken;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.Seat;
import dev.clocktower.core.TokenWords;
import dev.clocktower.core.script.CharacterRegistry;
import dev.clocktower.server.ServerData;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * A test game seated with the official characters that come with the mod, each with the behaviour the mod gives it.
 * Players are P1, P2, ... in seat ids 1, 2, ...
 */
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

	/** The same on a server that knows every official character: a token's is looked up among them. */
	static Table amongAll(String... roleIds) {
		Table t = of(roleIds);
		t.game().setKnownCharacters(PACK::find);
		return t;
	}

	/** Puts a character's reminder token beside a seat. */
	ReminderToken put(String owner, String words, int seat) {
		return game.placeReminder(owner, words, seat, TokenWords.effect(words, owner));
	}

	/**
	 * A character by id. {@code "virgin=nominationTrap"} or {@code "seamstress=sameTeam,once,false"} is that character
	 * given another behaviour (a kind, then its settings), as a server's own files may: for the kinds no character
	 * of the base editions uses.
	 */
	static RoleDefinition role(String id) {
		String[] parts = id.split("=", 2);
		RoleDefinition role = PACK.find(parts[0]).orElseThrow(() -> new IllegalArgumentException("No character " + parts[0]));
		if (parts.length == 1) {
			return role;
		}
		String[] behaviour = parts[1].split(",");
		RoleDefinition.Builder given = RoleDefinition.builder(role.id(), role.name(), role.type()).ability(role.ability())
			.firstNight(role.firstNight(), role.firstNightReminder()).otherNight(role.otherNight(), role.otherNightReminder())
			.reminders(role.reminders().toArray(String[]::new)).globalReminders(role.globalReminders().toArray(String[]::new))
			.setup(role.setup()).specials(role.specials());
		return given.behaviour(behaviour[0], Arrays.copyOfRange(behaviour, 1, behaviour.length)).build();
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
