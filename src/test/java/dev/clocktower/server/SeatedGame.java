package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.fail;

import dev.clocktower.action.Action;
import dev.clocktower.core.NightStep;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** A game with its players in seats 1, 2, ..., and a messenger that keeps what each of them was sent. */
record SeatedGame(Controller controller, FakeMessenger chat, Actor host, List<Actor> players) {
	/** Their names, by seat: short ones, long ones, and as long as a name can be. */
	static final List<String> NAMES = List.of("Notch", "TheOneAndOnly", "Papa", "jeb_", "Dinnerbone", "ABCDEFGHIJKLMNOP",
		"Grumm", "Alex", "Steve", "xXDragonSlayerXx", "Moo", "Kat", "Lily", "Bo", "TheChosenOne");

	/** A game on that script, started (the first night), with these characters in order. */
	static SeatedGame of(String script, String... characters) {
		return of(ServerData.builtInOnly(), script, characters);
	}

	static SeatedGame of(ServerData data, String script, String... characters) {
		SeatedGame game = inSetup(data, script, characters.length);
		for (int i = 0; i < characters.length; i++) {
			game.act(new Action.Assign(i + 1, characters[i]));
		}
		game.controller.start(game.host);
		return game;
	}

	/** A circle of this many players, with no characters yet. */
	static SeatedGame inSetup(ServerData data, String script, int size) {
		FakeMessenger chat = new FakeMessenger();
		Controller controller = new Controller(data, chat, new Random(3), (m, e) -> fail(m, e));
		Actor host = new Actor(UUID.randomUUID(), "Storyteller", true);
		controller.newGame(host, script);
		List<Actor> players = new ArrayList<>();
		for (String name : NAMES.subList(0, size)) {
			Actor player = new Actor(UUID.randomUUID(), name, false);
			players.add(player);
			controller.addPlayer(host, player.id(), name);
		}
		return new SeatedGame(controller, chat, host, players);
	}

	/** The Storyteller does this. */
	void act(Action action) {
		controller.handleAction(host, action);
	}

	void next() {
		controller.next(host);
	}

	void ticks(int n) {
		for (int i = 0; i < n; i++) {
			controller.tick();
		}
	}

	/** The Storyteller's state. */
	Snapshot.Storyteller state() {
		return (Snapshot.Storyteller) chat.lastState(host.id());
	}

	UUID player(int seat) {
		return players.get(seat - 1).id();
	}

	/** The state of the player in that seat. */
	Snapshot stateOf(int seat) {
		return chat.lastState(player(seat));
	}

	/** That seat in the Storyteller's grimoire. */
	Snapshot.Seat seat(int id) {
		return state().seats().stream().filter(seat -> seat.id() == id).findFirst().orElseThrow();
	}

	Snapshot.SheetStep step(NightStep.Kind kind) {
		return state().nightSheet().stream().filter(step -> step.kind() == kind).findFirst().orElseThrow();
	}

	/** A player's step of tonight's. */
	Snapshot.SheetStep step(int seat) {
		return state().nightSheet().stream().filter(step -> step.seat() == seat).findFirst().orElseThrow();
	}

	/** The night helper is turned to this step. */
	void turnTo(Snapshot.SheetStep step) {
		act(new Action.GoToNightStep(step.key()));
	}

	List<String> errors() {
		return chat.texts(host.id(), Line.Kind.ERROR);
	}
}
