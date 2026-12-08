package dev.clocktower.snapshot;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParseException;
import dev.clocktower.core.Phase;
import dev.clocktower.core.Team;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The network's side of a state. (Every state the server tests send is read back too, by their messenger.) */
class SnapshotJsonTest {
	@Test
	void aStateWithNothingInItIsAnEmptyLobby() {
		Snapshot empty = SnapshotJson.read("{}");
		assertInstanceOf(Snapshot.Lobby.class, empty);
		assertEquals(Snapshot.Role.NONE, empty.role());
		assertNull(empty.phase());
		assertEquals(List.of(), empty.seats(), "a list it leaves out is empty");
		assertEquals(-1, empty.seatId(), "and what no role has reads as its usual nothing");
	}

	@Test
	void theRoleSaysWhichStateItIsAndEnumsAreWrittenInLowerCase() {
		Snapshot.Player player = (Snapshot.Player) SnapshotJson.read(
			"{\"role\":\"player\",\"phase\":\"first_night\",\"seatId\":2,\"me\":{\"team\":\"evil\"}}");
		assertEquals(Phase.FIRST_NIGHT, player.phase());
		assertEquals(2, player.seatId());
		assertEquals(Team.EVIL, player.me().team());
		String json = SnapshotJson.write(player);
		assertTrue(json.startsWith("{\"role\":\"player\","), json);
		assertTrue(json.contains("\"phase\":\"first_night\""), json);
		assertEquals(player, SnapshotJson.read(json));
	}

	@Test
	void whatIsntAStateIsRefused() {
		assertThrows(JsonParseException.class, () -> SnapshotJson.read("[]"));
		assertThrows(JsonParseException.class, () -> SnapshotJson.read("{\"role\":\"player\",\"phase\":\"teatime\"}"));
	}
}
