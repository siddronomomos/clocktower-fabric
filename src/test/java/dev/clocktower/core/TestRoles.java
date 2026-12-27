package dev.clocktower.core;

import java.util.List;

/**
 * Stand-ins for tests, with the ids and names of official characters. Their abilities are irrelevant here: only type
 * and night order matter, and the night numbers are the tests' own.
 */
final class TestRoles {
	static final RoleDefinition EMPATH = RoleDefinition.builder("empath", "Empath", CharacterType.TOWNSFOLK)
		.ability("Each night, learn something.").firstNight(30, "Show a number.").otherNight(40, "Show a number.").build();
	static final RoleDefinition WASHERWOMAN = RoleDefinition.builder("washerwoman", "Washerwoman", CharacterType.TOWNSFOLK)
		.firstNight(20, "Show a player.").build();
	static final RoleDefinition MONK = RoleDefinition.builder("monk", "Monk", CharacterType.TOWNSFOLK)
		.otherNight(10, "Choose a player.").build();
	static final RoleDefinition LIBRARIAN = RoleDefinition.builder("librarian", "Librarian", CharacterType.TOWNSFOLK).build();
	static final RoleDefinition INVESTIGATOR = RoleDefinition.builder("investigator", "Investigator", CharacterType.TOWNSFOLK).build();
	static final RoleDefinition CHEF = RoleDefinition.builder("chef", "Chef", CharacterType.TOWNSFOLK).build();
	static final RoleDefinition SLAYER = RoleDefinition.builder("slayer", "Slayer", CharacterType.TOWNSFOLK).build();
	static final RoleDefinition SOLDIER = RoleDefinition.builder("soldier", "Soldier", CharacterType.TOWNSFOLK).build();
	static final RoleDefinition MAYOR = RoleDefinition.builder("mayor", "Mayor", CharacterType.TOWNSFOLK).build();

	static final RoleDefinition DRUNK = RoleDefinition.builder("drunk", "Drunk", CharacterType.OUTSIDER).build();
	static final RoleDefinition RECLUSE = RoleDefinition.builder("recluse", "Recluse", CharacterType.OUTSIDER).build();

	static final RoleDefinition POISONER = RoleDefinition.builder("poisoner", "Poisoner", CharacterType.MINION)
		.firstNight(15, "Choose a player to poison.").otherNight(15, "Choose a player to poison.").reminders("Poisoned").build();
	static final RoleDefinition SPY = RoleDefinition.builder("spy", "Spy", CharacterType.MINION).build();
	static final RoleDefinition BARON = RoleDefinition.builder("baron", "Baron", CharacterType.MINION).build();

	static final RoleDefinition IMP = RoleDefinition.builder("imp", "Imp", CharacterType.DEMON)
		.otherNight(25, "Choose a player to kill.").reminders("Dead").build();

	static final RoleDefinition SCAPEGOAT = RoleDefinition.builder("scapegoat", "Scapegoat", CharacterType.TRAVELLER)
		.otherNight(12, "Choose a player.").build();
	static final RoleDefinition DOOMSAYER = RoleDefinition.builder("doomsayer", "Doomsayer", CharacterType.FABLED)
		.firstNight(1, "Remind everyone.").build();
	// A Fabled that shares the Empath's first-night number.
	static final RoleDefinition TOYMAKER = RoleDefinition.builder("toymaker", "Toymaker", CharacterType.FABLED)
		.firstNight(30, "Remind everyone.").otherNight(50, "Remind the Demon.").build();

	private static final List<RoleDefinition> TOWNSFOLK =
		List.of(EMPATH, WASHERWOMAN, MONK, LIBRARIAN, INVESTIGATOR, CHEF, SLAYER, SOLDIER, MAYOR);
	private static final List<RoleDefinition> OUTSIDERS = List.of(DRUNK, RECLUSE);
	private static final List<RoleDefinition> MINIONS = List.of(POISONER, SPY, BARON);

	private TestRoles() {
	}

	/**
	 * A game in setup with {@code players} seated and characters assigned by the
	 * standard numbers. Seat order: Townsfolk, then Outsiders, then Minions, then
	 * the Demon last. Players are named P1, P2, ... and seat ids are 1, 2, ...
	 */
	static Game seatedGame(int players) {
		Distribution d = Distribution.forPlayerCount(players);
		Game game = new Game();
		int n = 0;
		for (int i = 0; i < d.townsfolk(); i++) {
			assign(game, ++n, TOWNSFOLK.get(i));
		}
		for (int i = 0; i < d.outsiders(); i++) {
			assign(game, ++n, OUTSIDERS.get(i));
		}
		for (int i = 0; i < d.minions(); i++) {
			assign(game, ++n, MINIONS.get(i));
		}
		assign(game, ++n, IMP);
		return game;
	}

	/** {@link #seatedGame} that has been started (it is now the first night). */
	static Game startedGame(int players) {
		Game game = seatedGame(players);
		game.start();
		game.drainOutbox();
		return game;
	}

	/** {@link #startedGame} advanced to day 1. */
	static Game dayOne(int players) {
		Game game = startedGame(players);
		game.advancePhase();
		game.drainOutbox();
		return game;
	}

	/** A seat as the whole town sees it. */
	static TownView.PublicSeat town(Game game, int seatId) {
		return game.townView().seat(seatId).orElseThrow();
	}

	private static void assign(Game game, int n, RoleDefinition role) {
		Seat seat = game.addPlayer("uuid-" + n, "P" + n);
		game.assignCharacter(seat.id(), role);
	}
}
