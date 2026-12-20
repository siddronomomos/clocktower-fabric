package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Trouble Brewing for five, seated but not begun: Player1 to Player5 in seats 1 to 5 with the characters below, and
 * Host as the Storyteller. It plays on a circle whose commands are kept, saves no settings, and fails the test at any
 * error the controller logs.
 */
record FivePlayerGame(Controller controller, FakeMessenger chat, Commands commands, Actor host, List<Actor> players) {
	/** Player1's character to Player5's. */
	static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	static FivePlayerGame seated() {
		Commands commands = new Commands();
		Actor host = new Actor(UUID.randomUUID(), "Host", true);
		List<Actor> players = new ArrayList<>();
		FakeMessenger chat = new FakeMessenger();
		Controller controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new RecordingStage(controller.settings(), commands));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, chat.seat(p.name()), CHARACTERS[i - 1]);
		}
		return new FivePlayerGame(controller, chat, commands, host, players);
	}
}
