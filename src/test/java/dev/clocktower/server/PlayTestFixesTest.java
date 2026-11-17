package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the first play-test asked for: changes the Storyteller makes are quiet until they tell the player, the night
 * order comes in chat with buttons, a hand can be raised to speak, players can ping each other, and everyone carries
 * the shortcut items.
 */
class PlayTestFixesTest {
	private FakeMessenger chat;
	private Controller controller;
	private final List<String> commands = new ArrayList<>();
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();
	private static final String[] CHARACTERS = {"empath", "poisoner", "washerwoman", "imp", "investigator"};

	@TempDir
	Path config;

	@BeforeEach
	void setUp() {
		chat = new FakeMessenger();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.attachStage(new CircleStage(controller.settings(), commands::add), config.resolve(Settings.FILE_NAME));
		controller.newGame(host, "tb");
		for (int i = 1; i <= 5; i++) {
			Actor p = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(p);
			controller.addPlayer(host, p.id(), p.name());
			controller.assign(host, p.name(), CHARACTERS[i - 1]);
		}
		controller.start(host);
	}

	private Actor p(int n) {
		return players.get(n - 1);
	}

	private JsonObject me(int n) {
		return chat.lastState(p(n).id()).getAsJsonObject("me");
	}

	private JsonObject seatForHost(int id) {
		for (var seat : chat.lastState(host.id()).getAsJsonArray("seats")) {
			if (seat.getAsJsonObject().get("id").getAsInt() == id) {
				return seat.getAsJsonObject();
			}
		}
		throw new AssertionError("no seat " + id);
	}

	@Test
	void aChangedCharacterOrAlignmentIsNotToldUntilTheStorytellerShowsACard() {
		int heard = chat.lines(p(1).id()).size();
		controller.handleAction(host, "{\"a\":\"assign\",\"seat\":1,\"character\":\"investigator\"}");
		assertEquals(heard, chat.lines(p(1).id()).size(), "the player hears nothing");
		assertEquals("empath", me(1).getAsJsonObject("char").get("id").getAsString(), "and their own screen still shows what they knew");
		assertEquals("investigator", seatForHost(1).getAsJsonObject("char").get("id").getAsString(), "the grimoire has changed");
		assertEquals("empath", seatForHost(1).getAsJsonObject("believes").get("id").getAsString(), "and shows what they still believe");
		assertTrue(chat.texts(host.id()).getLast().contains("haven't been told"));

		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"you_are\",\"players\":[],\"characters\":[\"investigator\"]}");
		assertEquals("investigator", me(1).getAsJsonObject("char").get("id").getAsString(), "the card told them");
		assertTrue(seatForHost(1).get("believes").isJsonNull());
		assertTrue(chat.lines(p(1).id()).stream().anyMatch(l -> l.kind() == Line.Kind.CARD && l.text().equals("You are") && l.detail().equals("Investigator")));

		// A changed alignment, too, is quiet until a card says it.
		heard = chat.lines(p(1).id()).size();
		controller.handleAction(host, "{\"a\":\"team\",\"seat\":1,\"team\":\"evil\"}");
		assertEquals(heard, chat.lines(p(1).id()).size(), "the player hears nothing");
		assertTrue(me(1).get("team").isJsonNull(), "their screen shows no alignment: a Empath thinks they are good");
		assertEquals("evil", seatForHost(1).get("team").getAsString());
		assertEquals("good", seatForHost(1).get("thinksTeam").getAsString(), "the grimoire knows they haven't been told");

		controller.handleAction(host, "{\"a\":\"card\",\"seat\":1,\"card\":\"your_alignment\",\"players\":[],\"characters\":[],\"text\":\"Evil\"}");
		assertEquals("evil", me(1).get("team").getAsString());
		assertEquals("evil", seatForHost(1).get("thinksTeam").getAsString());

		// "Tell them who they are" does both at once, with a card.
		controller.handleAction(host, "{\"a\":\"assign\",\"seat\":2,\"character\":\"washerwoman\"}");
		controller.handleAction(host, "{\"a\":\"reveal\",\"seat\":2}");
		assertEquals("washerwoman", me(2).getAsJsonObject("char").get("id").getAsString());
		Line card = chat.lines(p(2).id()).stream().filter(l -> l.kind() == Line.Kind.CARD).reduce((a, b) -> b).orElseThrow();
		assertEquals("You are", card.text());
		assertEquals("Washerwoman, evil", card.detail(), "Player2 was the evil Poisoner: a new character does not change their alignment");
	}

	@Test
	void theNightOrderComesInChatWithButtonsForEachPlayer() {
		List<Line> lines = chat.lines(host.id());
		int header = -1;
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).kind() == Line.Kind.HEADER && lines.get(i).text().equals("Night 1: the night order")) {
				header = i;
			}
		}
		assertTrue(header >= 0, "sent when the night begins");
		Line step = lines.subList(header, lines.size()).stream().filter(l -> l.buttons().size() == 3).findFirst().orElseThrow();
		assertEquals(List.of("[TP]", "[Card]", "[Done]"), step.buttons().stream().map(Line.Button::label).toList());
		String seat = step.buttons().getFirst().command().substring("/clocktower st tp ".length());
		assertEquals("/clocktower st card " + seat, step.buttons().get(1).command());
		assertEquals("/clocktower st done character " + seat, step.buttons().get(2).command());

		// [Card] opens the night card for that player on the Storyteller's screen; only the Storyteller may.
		controller.handleAction(host, "{\"a\":\"card.open\",\"seat\":" + seat + "}");
		assertEquals(host.id() + " card " + seat, chat.opened.getLast());
		controller.handleAction(p(1), "{\"a\":\"card.open\",\"seat\":" + seat + "}");
		assertEquals(1, chat.opened.size());

		// The next night's order is sent when that night begins.
		controller.next(host);
		controller.next(host);
		assertTrue(chat.lines(host.id()).stream().anyMatch(l -> l.text().equals("Night 2: the night order")));
		chat.clear();
		controller.handleAction(host, "{\"a\":\"night.chat\"}");
		assertEquals("Night 2: the night order", chat.lines(host.id()).getFirst().text(), "and again when asked");
	}

	@Test
	void aHandRaisedOutsideAVoteAsksToSpeakAndTheStorytellerSeesIt() {
		controller.setCircle(host, "minecraft:overworld", 0, 64, 0);
		controller.next(host); // day
		commands.clear();
		controller.handleAction(p(3), "{\"a\":\"hand\"}");
		assertTrue(seatForHost(3).get("hand").getAsBoolean(), "highlighted in the Storyteller's grimoire");
		assertFalse(seatForHost(2).get("hand").getAsBoolean());
		assertTrue(commands.stream().anyMatch(c -> c.contains("ct_label,tag=ct_s3") && c.contains("Hand raised")), "and over their seat");
		Line told = chat.lines(host.id()).stream().filter(l -> l.text().contains("Player3 raised their hand")).findFirst().orElseThrow();
		assertEquals("/clocktower st tp 3", told.buttons().getFirst().command());

		// The Storyteller can lower it; so can they; and a nomination lowers every hand: from then on a hand is a vote.
		controller.handleAction(host, "{\"a\":\"hand.lower\",\"seat\":3}");
		assertFalse(seatForHost(3).get("hand").getAsBoolean());
		controller.handleAction(p(3), "{\"a\":\"hand\"}");
		controller.handleAction(p(4), "{\"a\":\"hand\"}");
		controller.nominate(host, "Player1", "Player2");
		assertFalse(seatForHost(3).get("hand").getAsBoolean());
		assertEquals(0, chat.lastState(host.id()).getAsJsonObject("vote").getAsJsonArray("hands").size(), "nobody has voted yet");
		controller.handleAction(p(4), "{\"a\":\"hand\"}");
		assertEquals("[4]", chat.lastState(host.id()).getAsJsonObject("vote").getAsJsonArray("hands").toString(), "now the same item votes");
	}

	@Test
	void aPlayerCanPingAnotherOrTheStorytellerButNotAllTheTime() {
		controller.handleAction(p(1), "{\"a\":\"ping\",\"seat\":2}");
		assertEquals("Player1 wants to talk to you.", chat.lines(p(2).id()).getLast().text());
		assertEquals(Line.Kind.PRIVATE, chat.lines(p(2).id()).getLast().kind());
		assertTrue(chat.received(host.id(), "Player1 pinged Player2."), "the Storyteller sees every ping");

		int heard = chat.lines(p(3).id()).size();
		controller.handleAction(p(1), "{\"a\":\"ping\",\"seat\":3}");
		assertEquals(heard, chat.lines(p(3).id()).size(), "too soon after the last one");
		assertEquals("Wait a moment before you ping again.", chat.texts(p(1).id(), Line.Kind.ERROR).getLast());
		for (int i = 0; i < Controller.PING_COOLDOWN_TICKS; i++) {
			controller.tick();
		}
		controller.handleAction(p(1), "{\"a\":\"ping\",\"storyteller\":true}");
		Line toHost = chat.lines(host.id()).getLast();
		assertEquals("Player1 wants to talk to you.", toHost.text());
		assertEquals("/clocktower st tp 1", toHost.buttons().getFirst().command());
		controller.handleAction(p(2), "{\"a\":\"ping\",\"seat\":2}");
		assertEquals("That's you.", chat.texts(p(2).id(), Line.Kind.ERROR).getLast());
	}

	@Test
	void everyoneCarriesTheShortcutItemsDuringAGame() {
		// Given when the game starts, only to whoever doesn't have one, and never into a slot that is taken.
		String hand = "execute as " + p(1).id() + " unless items entity @s container.* *[minecraft:custom_data~{clocktower_ui:\"hand\"}] run give @s minecraft:rabbit_foot[";
		assertEquals(1, commands.stream().filter(c -> c.startsWith(hand)).count());
		assertTrue(commands.stream().anyMatch(c -> c.startsWith("execute as " + p(1).id()) && c.contains("clocktower:ui_ping")));
		List<String> forHost = commands.stream().filter(c -> c.startsWith("execute as " + host.id() + " unless items")).toList();
		assertEquals(1, forHost.size(), "the Storyteller gets the grimoire only");
		assertTrue(forHost.getFirst().contains("clocktower:ui_grimoire"));

		// Using one: the hand raises a hand, the grimoire and the bell open a screen.
		controller.useItem(p(2), "hand");
		assertTrue(seatForHost(2).get("hand").getAsBoolean());
		controller.useItem(p(2), "grimoire");
		controller.useItem(p(2), "ping");
		assertEquals(List.of(p(2).id() + "  -1", p(2).id() + " ping -1"), chat.opened);

		commands.clear();
		controller.endGame(host);
		assertTrue(commands.contains("execute as " + p(1).id() + " run clear @s *[minecraft:custom_data~{clocktower_ui:\"hand\"}]"), "taken back when the game ends");
		assertTrue(commands.contains("execute as " + host.id() + " run clear @s *[minecraft:custom_data~{clocktower_ui:\"grimoire\"}]"));
	}
}
