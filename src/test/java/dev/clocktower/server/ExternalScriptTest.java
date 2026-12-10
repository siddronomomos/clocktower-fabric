package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.action.Action;
import dev.clocktower.core.CharacterType;
import dev.clocktower.core.Phase;
import dev.clocktower.core.RoleDefinition;
import dev.clocktower.core.script.Script;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A script made somewhere else (the official script tool's export, or a file someone shares) put in a running
 * server's {@code config/clocktower/scripts}: it is read on a reload, listed for the Storyteller, chosen and played.
 */
class ExternalScriptTest {
	/**
	 * A script in the shape the script tool exports: everything a {@code _meta} entry may carry, plain ids (written a
	 * few ways), an id object, and a character of the script's own with pictures and the tool's extra fields.
	 */
	private static final String EXPORTED = """
		[
		  {"id": "_meta", "author": "Sam", "name": "Night Market", "almanac": "https://example.com/almanac",
		   "logo": "https://example.com/logo.webp", "background": "https://example.com/background.webp",
		   "hideTitle": true, "isOfficial": false,
		   "bootlegger": ["The Stallholder is considered an Outsider."]},
		  "washerwoman", "librarian", "investigator", "chef", "empath", "Fortune_Teller", "undertaker", "monk",
		  "ravenkeeper", "snake-charmer", {"id": "slayer"}, "soldier", "mayor",
		  "butler", "drunk", "recluse",
		  {"id": "nightmarket-stallholder", "name": "Stallholder", "team": "outsider",
		   "image": ["https://example.com/stallholder_g.webp", "https://example.com/stallholder_e.webp"],
		   "firstNight": 45, "firstNightReminder": "Show them a character.", "otherNight": 0, "otherNightReminder": "",
		   "reminders": ["Sold"], "setup": false, "ability": "You start knowing a character that is not in play.",
		   "flavor": "Everything has a price.", "special": [{"type": "selection", "name": "bag-duplicate"}]},
		  "poisoner", "spy", "scarletwoman", "pit-hag",
		  "imp",
		  "scapegoat",
		  "doomsayer"
		]""";

	@TempDir
	Path config;

	private final FakeMessenger chat = new FakeMessenger();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);

	private void act(Controller controller, Action action) {
		controller.handleAction(host, action);
	}

	@Test
	void aScriptFilePutInTheConfigFolderIsImportedOnAReloadAndPlayed() throws IOException {
		// A server that is already running, with only what comes with the mod.
		Controller controller = new Controller(ServerData.load(config), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachServer(new Players() {
			@Override
			public List<Person> online() {
				return List.of();
			}

			@Override
			public Optional<Location> locationOf(UUID id) {
				return Optional.empty();
			}
		}, () -> ServerData.load(config));
		assertEquals(List.of("tb", "snv", "bmr"), controller.scriptKeys());

		// The file is dropped in; its name becomes the script's key.
		Files.writeString(config.resolve("scripts").resolve("Night-Market.json"), EXPORTED);
		act(controller, new Action.Reload());
		assertEquals(List.of(), chat.texts(host.id(), Line.Kind.ERROR), "nothing in it is refused");
		assertTrue(chat.received(host.id(), "4 scripts"), chat.texts(host.id())::toString);
		assertTrue(chat.received(host.id(), "Night-Market.json: Entry 1 (\"_meta\"): unknown field \"isOfficial\" was ignored."),
			"a field the mod doesn't know is only noted");
		assertEquals(List.of("tb", "snv", "bmr", "nightmarket"), controller.scriptKeys());

		// What was read: every character, the ids however they were written, and the script's own character.
		Script script = controller.data().script("Night-Market").orElseThrow();
		assertEquals("Night Market", script.name());
		assertEquals("Sam", script.author());
		assertEquals(24, script.characters().size());
		List<String> ids = script.characters().stream().map(RoleDefinition::id).toList();
		assertTrue(ids.containsAll(List.of("fortuneteller", "snakecharmer", "slayer", "pithag")), ids::toString);
		RoleDefinition own = script.characters().stream().filter(c -> c.name().equals("Stallholder")).findFirst().orElseThrow();
		assertEquals("nightmarketstallholder", own.id());
		assertEquals(CharacterType.OUTSIDER, own.type());
		assertEquals(45, own.firstNight());
		assertEquals(List.of("Sold"), own.reminders());
		assertEquals("You start knowing a character that is not in play.", own.ability());

		// The Storyteller finds it in their list, chooses it, and is shown its own rule.
		act(controller, new Action.NewGame(null));
		List<String> listed = new ArrayList<>();
		for (var s : chat.lastState(host.id()).scripts()) {
			listed.add(s.key() + "=" + s.name());
		}
		assertTrue(listed.contains("nightmarket=Night Market"), listed::toString);
		act(controller, new Action.UseScript("nightmarket"));
		assertTrue(chat.received(host.id(), "Using the script Night Market."));
		assertTrue(chat.received(host.id(), "A rule of this script: The Stallholder is considered an Outsider."));
		assertEquals("Night Market", chat.lastState(host.id()).script());
		assertEquals("doomsayer", chat.lastState(host.id()).fabled().get(0).id(),
			"the script's Fabled joins the game");

		// And a game is dealt from it and started.
		for (int i = 1; i <= 9; i++) {
			controller.addPlayer(host, UUID.randomUUID(), "Player" + i);
		}
		act(controller, new Action.Deal());
		controller.start(host);
		assertEquals(List.of(), chat.texts(host.id(), Line.Kind.ERROR));
		var state = chat.lastState(host.id());
		assertEquals(Phase.FIRST_NIGHT, state.phase());
		for (var e : state.seats()) {
			String id = e.character().id();
			assertTrue(ids.contains(id), id + " is on the script");
		}
		assertEquals(2, chat.texts(host.id()).stream().filter(t -> t.contains("A rule of this script:")).count(),
			"the rule is shown again as the game starts");
	}
}
