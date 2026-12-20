package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.Phase;
import dev.clocktower.snapshot.Snapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The five-player game several server tests start from. */
class FivePlayerGameTest {
	@TempDir
	Path config;

	private static List<String> characters(FakeMessenger chat, Actor host) {
		return chat.lastState(host.id()).seats().stream().map(seat -> seat.character().id()).toList();
	}

	@Test
	void fivePlayersSitInSeatsOneToFiveWithTheirCharactersBeforeTheGameBegins() {
		FivePlayerGame game = FivePlayerGame.seated();
		Snapshot state = game.chat().lastState(game.host().id());
		assertEquals(Snapshot.Role.STORYTELLER, state.role());
		assertEquals("Host", game.host().name());
		assertEquals("Trouble Brewing", state.script());
		assertEquals(Phase.SETUP, state.phase());
		assertEquals(List.of(1, 2, 3, 4, 5), state.seats().stream().map(Snapshot.Seat::id).toList());
		assertEquals(List.of("Player1", "Player2", "Player3", "Player4", "Player5"), state.seats().stream().map(Snapshot.Seat::name).toList());
		assertEquals(List.of("empath", "poisoner", "washerwoman", "imp", "investigator"), characters(game.chat(), game.host()));
		assertEquals(game.players().stream().map(Actor::id).toList(), state.seats().stream().map(seat -> UUID.fromString(seat.uuid())).toList(),
			"the players, in the order they sit");
		assertTrue(game.host().canHost());
		assertTrue(game.players().stream().noneMatch(Actor::canHost), "the players only play");
		assertEquals(List.of(), game.chat().texts(game.host().id(), Line.Kind.ERROR), "nothing was refused");
		assertNull(state.table(), "the script's own table");
		assertEquals(List.of(), game.commands(), "nothing is built before the circle is placed");
	}

	@Test
	void whatTheCircleRunsIsKeptWithTheTickItRanIn() {
		FivePlayerGame game = FivePlayerGame.seated();
		for (int i = 0; i < 3; i++) {
			game.controller().tick();
		}
		game.controller().setCircle(game.host(), "minecraft:overworld", 0, 64, 0);
		assertEquals(5, game.commands().matching("\"ct_cushion\"").stream().filter(c -> c.contains("summon minecraft:cushion ")).count(),
			"a cushion for each seat");
		assertEquals(3, game.commands().firstTick("\"ct_cushion\""), "built after three ticks");
	}

	@Test
	void anErrorTheControllerLogsFailsTheTest() {
		FivePlayerGame game = FivePlayerGame.seated();
		AssertionError failed = assertThrows(AssertionError.class, () -> game.controller().reload(game.host(), () -> {
			throw new IllegalStateException("disk on fire");
		}));
		assertEquals("Clocktower command failed for Host", failed.getMessage());
		assertEquals("disk on fire", assertInstanceOf(IllegalStateException.class, failed.getCause()).getMessage(), "with what went wrong");
	}

	@Test
	void anErrorTheControllerLogsWithoutACauseFailsTheTestToo() throws IOException {
		FivePlayerGame game = FivePlayerGame.seated();
		Path world = Files.writeString(config.resolve(Settings.WORLD_FILE_NAME), "[]");
		AssertionError failed = assertThrows(AssertionError.class,
			() -> game.controller().attachFiles(config.resolve(Settings.FILE_NAME), world));
		assertNull(failed.getCause(), "a world file it can't read is logged with no cause");
	}

	@Test
	void twoGamesSetUpAlikeDealAlike() {
		FivePlayerGame game = FivePlayerGame.seated();
		FivePlayerGame twin = FivePlayerGame.seated();
		game.controller().deal(game.host());
		twin.controller().deal(twin.host());
		assertTrue(game.chat().received(game.host().id(), "Characters dealt."), "the deal was made");
		assertEquals(characters(game.chat(), game.host()), characters(twin.chat(), twin.host()), "dealt alike");
	}
}
