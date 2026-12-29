package dev.clocktower.mc;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import dev.clocktower.action.Action;
import dev.clocktower.core.InfoCard;
import dev.clocktower.server.Actor;
import dev.clocktower.server.Controller;
import dev.clocktower.server.Line;
import dev.clocktower.server.Messenger;
import dev.clocktower.server.ServerData;
import dev.clocktower.snapshot.Snapshot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The words of /clocktower: every click and button a game sends is one of them, and each does what it says. */
class ChatCommandsTest {
	private final Map<UUID, List<Line>> lines = new LinkedHashMap<>();
	private final Map<UUID, Snapshot> states = new HashMap<>();
	private final List<String> opened = new ArrayList<>();
	private final Controller controller = new Controller(ServerData.builtInOnly(), new Messenger() {
		@Override
		public void send(UUID player, Line line) {
			lines.computeIfAbsent(player, k -> new ArrayList<>()).add(line);
		}

		@Override
		public void state(UUID player, Snapshot state) {
			states.put(player, state);
		}

		@Override
		public void open(UUID player, String screen, int seat) {
			opened.add(player + " " + screen + " " + seat);
		}
	}, new Random(1), (message, e) -> fail(message, e));
	private final CommandDispatcher<Actor> dispatcher = new CommandDispatcher<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final Actor outsider = new Actor(UUID.randomUUID(), "Visitor", false);
	private final List<Actor> players = new ArrayList<>();

	/** Seven players of Trouble Brewing in a placed circle, on the first night. Player2 is the Poisoner, Player4 the Imp. */
	@BeforeEach
	void setUp() {
		dispatcher.register(new ChatCommands<Actor>((c, command) -> {
			command.accept(controller, c.getSource());
			return 1;
		}).clocktower());
		controller.newGame(host, "tb");
		String[] characters = {"empath", "poisoner", "washerwoman", "imp", "investigator", "chef", "librarian"};
		for (int i = 1; i <= characters.length; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, i, characters[i - 1]);
		}
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.start(host);
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	/** What Minecraft does with a command typed or clicked: the slash off, the rest to the tree, as that person. */
	private void enter(Actor who, String command) throws CommandSyntaxException {
		lines.clear();
		dispatcher.execute(command.substring(1), who);
	}

	/** The words a command goes through, with its arguments' values; it must be read to its end and run something. */
	private String path(String command) {
		assertTrue(command.startsWith("/"), command);
		ParseResults<Actor> parse = dispatcher.parse(command.substring(1), host);
		assertFalse(parse.getReader().canRead(), command + " is read to its end: " + parse.getExceptions().values());
		assertNotNull(parse.getContext().getCommand(), command + " runs something");
		return parse.getContext().getNodes().stream().map(ParsedCommandNode::getNode)
			.map(node -> node instanceof ArgumentCommandNode<Actor, ?>
				? node.getName() + "=" + parse.getContext().getArguments().get(node.getName()).getResult() : node.getName())
			.collect(Collectors.joining(" "));
	}

	private List<String> texts(Actor who) {
		return lines.getOrDefault(who.id(), List.of()).stream().map(Line::text).toList();
	}

	/** The last line sent to someone with exactly this text. */
	private Line lineTo(Actor who, String text) {
		return lines.getOrDefault(who.id(), List.of()).reversed().stream().filter(line -> line.text().equals(text)).findFirst()
			.orElseThrow(() -> new AssertionError("No \"" + text + "\" was sent to " + who.name() + ": " + texts(who)));
	}

	private static String button(Line line, String label) {
		return line.buttons().stream().filter(b -> b.label().equals(label)).map(Line.Button::command).findFirst()
			.orElseThrow(() -> new AssertionError("No " + label + " on \"" + line.text() + "\": " + line.buttons()));
	}

	/** Someone was sent a line with exactly this text since the last command entered. */
	private void said(Actor who, String text) {
		assertTrue(texts(who).contains(text), who.name() + " was sent " + texts(who));
	}

	private Snapshot.Seat seat(int id) {
		return states.get(host.id()).seats().stream().filter(s -> s.id() == id).findFirst().orElseThrow();
	}

	private Snapshot.SheetStep step(String key) {
		return states.get(host.id()).nightSheet().stream().filter(s -> s.key().equals(key)).findFirst().orElseThrow();
	}

	@Test
	void everyClickAGameSendsIsAWholeCommand() {
		controller.handleAction(host, Action.SendMessage.to(1, Action.Card.of(InfoCard.MAKE_A_CHOICE)));
		controller.answer(p(1), List.of(Action.CardItem.word("Yes")));
		controller.info(p(1));
		controller.info(outsider);
		controller.next(host);
		controller.toggleHand(p(3));
		controller.ping(p(5), null);
		controller.nominate(host, 1, 2);
		List<String> clicks = new ArrayList<>();
		lines.values().forEach(sent -> sent.forEach(line -> {
			if (line.clickCommand() != null && !line.suggest()) {
				clicks.add(line.text() + " | click | " + path(line.clickCommand()));
			}
			line.buttons().forEach(b -> clicks.add(line.text() + " | " + b.label() + " | " + path(b.command())));
		}));
		assertTrue(clicks.containsAll(List.of(
			"[Your character and notes] | click | clocktower me",
			"[Watch this game] | click | clocktower watch",
			"✉ Player1 answers: Yes | [Message] | clocktower st message seat=1",
			"✉ Player1 answers: Yes | [TP] | clocktower st tp seat=1",
			"Minion info | [Give] | clocktower st minioninfo",
			"Demon info | [Give] | clocktower st demoninfo",
			"Poisoner (Player2) | [TP] | clocktower st tp seat=2",
			"Poisoner (Player2) | [Message] | clocktower st message seat=2",
			"Poisoner (Player2) | [Done] | clocktower st done step=character:2:poisoner",
			"✋ Player3 raised their hand. | [TP] | clocktower st tp seat=3",
			"✋ Player3 raised their hand. | [Lower] | clocktower st lower seat=3",
			"Player5 wants to talk to you. | [TP] | clocktower st tp seat=5",
			"[Raise your hand] | click | clocktower vote yes",
			"[Lower your hand] | click | clocktower vote no")), String.join("\n", clicks));
	}

	@Test
	void theStorytellersButtonsDoWhatTheySay() throws CommandSyntaxException {
		Line poisoner = lineTo(host, "Poisoner (Player2)");
		Line minionInfo = lineTo(host, "Minion info");
		Line demonInfo = lineTo(host, "Demon info");
		enter(host, button(poisoner, "[Message]"));
		assertEquals(host.id() + " message 2", opened.getLast());
		enter(host, button(poisoner, "[Done]"));
		assertTrue(step("character:2:poisoner").done());
		enter(host, button(minionInfo, "[Give]"));
		said(host, "Minion info sent to Player2.");
		controller.bluffs(host, List.of("soldier", "mayor", "monk"));
		enter(host, button(demonInfo, "[Give]"));
		said(host, "Demon info sent to Player4.");
		// Nobody is online here, and the circle is placed.
		enter(host, button(poisoner, "[TP]"));
		said(host, "Player2 is offline: you're at their seat.");
		controller.next(host);
		controller.toggleHand(p(3));
		assertTrue(seat(3).hand());
		enter(host, button(lineTo(host, "✋ Player3 raised their hand."), "[Lower]"));
		assertFalse(seat(3).hand());
	}

	@Test
	void thePlayersWordsDoWhatTheySay() throws CommandSyntaxException {
		enter(p(1), "/clocktower me");
		said(p(1), "Your character");
		enter(p(1), "/clocktower circle");
		assertTrue(texts(p(1)).stream().anyMatch(text -> text.startsWith("The circle (")), String.valueOf(texts(p(1))));
		enter(p(1), "/clocktower hud");
		said(p(1), "The timer and count are hidden.");
		enter(host, "/clocktower hud night");
		said(host, "The night row is hidden.");
		enter(outsider, "/clocktower watch");
		said(outsider, "You are watching. You'll hear public announcements.");
		for (String command : List.of("/clocktower hud", "/clocktower hud night", "/clocktower vote yes",
			"/clocktower vote no")) {
			enter(outsider, command);
		}
		assertNull(states.get(outsider.id()), "typed in the chat, these open no screen: no state is sent for them");
		controller.next(host);
		controller.nominate(host, 1, 2);
		enter(p(3), "/clocktower vote no");
		assertEquals(List.of(), states.get(host.id()).vote().hands(), "a hand that is down stays down");
		enter(p(3), "/clocktower vote yes");
		said(p(5), "Player3 raises their hand.");
		enter(p(3), "/clocktower vote yes");
		assertEquals(List.of(3), states.get(host.id()).vote().hands(), "a hand that is up stays up");
		enter(p(3), "/clocktower vote no");
		said(p(5), "Player3 lowers their hand.");
	}

	/**
	 * An st word from someone who isn't the Storyteller is refused, and, as for any screen's action, they are sent the
	 * lobby's state.
	 */
	@Test
	void theStWordsOfSomeoneElseAreRefusedAsTheScreensActionsAre() throws CommandSyntaxException {
		for (String command : List.of("/clocktower st tp 1", "/clocktower st message 1", "/clocktower st lower 1",
			"/clocktower st done character:1:empath", "/clocktower st minioninfo", "/clocktower st demoninfo")) {
			Actor visitor = new Actor(UUID.randomUUID(), "Visitor", false);
			enter(visitor, command);
			said(visitor, "Only the Storyteller (Host) can do that.");
			assertInstanceOf(Snapshot.Lobby.class, states.get(visitor.id()), command);
		}
	}

	@Test
	void theWordsAndArgumentsAreTheseInThisOrder() {
		assertEquals(List.of("clocktower me", "clocktower circle", "clocktower watch", "clocktower hud", "clocktower hud night",
				"clocktower vote yes", "clocktower vote no", "clocktower point none", "clocktower point <seat>",
				"clocktower eyes open", "clocktower eyes half", "clocktower eyes closed", "clocktower st tp <seat>", "clocktower st message <seat>",
				"clocktower st lower <seat>", "clocktower st done <step>", "clocktower st minioninfo", "clocktower st demoninfo"),
			List.of(dispatcher.getAllUsage(dispatcher.getRoot(), host, false)));
		assertEquals("clocktower st tp seat=-1", path("/clocktower st tp -1"));
		assertTrue(dispatcher.parse("clocktower st tp -2", host).getReader().canRead(), "a seat is -1 or more");
		assertEquals("clocktower st tp seat=21", path("/clocktower st tp 21"),
			"seat ids are not reused, so a circle of 20 can have seat 21");
		assertEquals("clocktower st done step=character:1:empath", path("/clocktower st done character:1:empath"),
			"a step is the rest of the line");
	}
}
