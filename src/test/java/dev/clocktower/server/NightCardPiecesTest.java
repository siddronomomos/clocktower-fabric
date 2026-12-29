package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clocktower.action.Action;
import dev.clocktower.action.Action.CardItem;
import dev.clocktower.core.Team;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What goes on a night card, piece by piece, as it is written for the screens. */
class NightCardPiecesTest {
	private FakeMessenger chat;
	private Controller controller;
	private final Actor host = new Actor(UUID.randomUUID(), "Host", true);
	private final List<Actor> players = new ArrayList<>();

	/** A new game on that script, in its first night, with these characters in seats 1, 2, ... (Player1, Player2, ...). */
	private void begin(String script, String... characters) {
		chat = new FakeMessenger();
		players.clear();
		controller = new Controller(ServerData.builtInOnly(), chat, new Random(1), (m, e) -> fail(m, e));
		controller.newGame(host, script);
		for (int i = 1; i <= characters.length; i++) {
			Actor player = new Actor(UUID.randomUUID(), "Player" + i, false);
			players.add(player);
			controller.addPlayer(host, player.id(), player.name());
			controller.assign(host, chat.seat(player.name()), characters[i - 1]);
		}
		controller.start(host);
	}

	private void act(Action action) {
		controller.handleAction(host, action);
	}

	/** One of the lists in the latest state sent to someone, as it is written for their screens. */
	private List<JsonObject> written(Actor to, String list) {
		return objects(JsonParser.parseString(SnapshotJson.write(chat.lastState(to.id()))).getAsJsonObject().getAsJsonArray(list));
	}

	private static List<JsonObject> objects(JsonArray list) {
		return list.asList().stream().map(JsonElement::getAsJsonObject).toList();
	}

	/** Pieces as they are written, each as "kind|value|label". */
	private static List<String> pieces(JsonObject on, String list) {
		return objects(on.getAsJsonArray(list)).stream()
			.map(piece -> piece.get("kind").getAsString() + "|" + piece.get("value").getAsString() + "|" + piece.get("label").getAsString()).toList();
	}

	/** What is on each of a player's cards tonight, of every message, oldest first. */
	private List<List<String>> cards(int seat) {
		return written(players.get(seat - 1), "nightMessages").stream()
			.flatMap(message -> objects(message.getAsJsonArray("cards")).stream()).map(card -> pieces(card, "items")).toList();
	}

	/** What the answer waiting for a player would put on their card. */
	private List<String> waiting(int seat) {
		return written(host, "pendingInfo").stream().filter(answer -> answer.get("seat").getAsInt() == seat)
			.map(answer -> pieces(answer, "parts")).findFirst().orElseThrow();
	}

	private String told(int seat) {
		return chat.texts(players.get(seat - 1).id(), Line.Kind.PRIVATE).getLast();
	}

	private String refused(Action action) {
		int before = chat.texts(host.id(), Line.Kind.ERROR).size();
		act(action);
		List<String> errors = chat.texts(host.id(), Line.Kind.ERROR);
		assertEquals(before + 1, errors.size(), "refused once");
		return errors.getLast();
	}

	@Test
	void whateverElseAScreenCallsAPieceIsAWord() {
		begin("tb", FivePlayerGame.CHARACTERS);
		act(Action.SendMessage.to(1, new Action.Card("this_player_is", List.of(CardItem.player(2), CardItem.character("imp"), new CardItem("Player", "2"),
			new CardItem("number", "3"), CardItem.word("  Evil ")))));
		assertEquals(List.of(List.of("player|2|Player2", "character|imp|Imp", "word|2|2", "word|3|3", "word|Evil|Evil")), cards(1));
	}

	@Test
	void aCharacterGivenByNameIsKeptByItsId() {
		begin("tb", FivePlayerGame.CHARACTERS);
		act(Action.SendMessage.to(1, new Action.Card("this_character_selected_you", List.of(CardItem.character("Fortune Teller")))));
		assertEquals(List.of(List.of("character|fortuneteller|Fortune Teller")), cards(1));
	}

	@Test
	void aBlankWordIsLeftOutAndALongOneIsKeptWholeAndReadsCutShort() {
		begin("tb", FivePlayerGame.CHARACTERS);
		act(Action.SendMessage.to(1, new Action.Card("you_learn", List.of(CardItem.word("   "), CardItem.word("a".repeat(81))))));
		assertEquals(List.of(List.of("word|" + "a".repeat(81) + "|" + "a".repeat(80))), cards(1));
		assertEquals("You learn: " + "a".repeat(80), told(1));
	}

	@Test
	void aPieceNobodyCanReadIsRefusedAndNothingIsShown() {
		begin("tb", FivePlayerGame.CHARACTERS);
		assertEquals("A player on a card is given by seat number.",
			refused(Action.SendMessage.to(1, new Action.Card("this_player_is", List.of(new CardItem("player", "Player2"))))));
		assertEquals("There is no seat 9.", refused(Action.SendMessage.to(1, new Action.Card("this_player_is", List.of(CardItem.player(9))))));
		assertEquals("Unknown character \"nobody\".", refused(Action.SendMessage.to(1, new Action.Card("this_player_is", List.of(CardItem.character("nobody"))))));
		assertEquals(List.of(), cards(1));
	}

	@Test
	void aPlayerWhoHasLeftIsLeftOutOfWhatIsShownAndRefusedWhenPutOnACard() {
		begin("snv", "clockmaker", "eviltwin", "dreamer", "vortox", "oracle");
		controller.addTraveller(host, UUID.randomUUID(), "Tess", "barista", "good");
		assertEquals(6, chat.seat("Tess"));
		act(new Action.GoToNightStep("character:2:eviltwin"));
		act(new Action.WorkOut(2, List.of(6), List.of()));
		act(new Action.TravellerLeaves(6));
		apply("Show Player2: This player is, Tess, Barista");
		assertEquals(List.of(List.of("character|barista|Barista")), cards(2));
		assertEquals("This player is: Barista", told(2));
		assertEquals("There is no seat 6.", refused(Action.SendMessage.to(2, new Action.Card("this_player_is", List.of(CardItem.player(6))))));
	}

	private void apply(String text) {
		List<Snapshot.Suggestion> toApply = chat.lastState(host.id()).suggestions();
		act(new Action.ApplySuggestion(toApply.stream().filter(suggestion -> suggestion.text().equals(text)).findFirst()
			.orElseThrow(() -> new AssertionError("nothing to apply called \"" + text + "\": " + toApply)).id()));
	}

	@Test
	void minionInfoAndDemonInfoArePiecesInTheirOrder() {
		begin("tb", "washerwoman", "librarian", "investigator", "chef", "empath", "fortuneteller", "undertaker", "poisoner", "spy", "imp");
		act(new Action.Bluffs(List.of("soldier", "mayor", "monk")));
		act(new Action.MinionInfo());
		act(new Action.DemonInfo());
		assertEquals(List.of(List.of("player|10|Player10"), List.of("player|9|Player9")), cards(8));
		assertEquals("This is the Demon: Player10. The other Minions: Player9", told(8));
		assertEquals(List.of(List.of("player|10|Player10"), List.of("player|8|Player8")), cards(9));
		assertEquals(List.of(List.of("player|8|Player8", "player|9|Player9"),
			List.of("character|soldier|Soldier", "character|mayor|Mayor", "character|monk|Monk")), cards(10));
	}

	@Test
	void onAYouAreCardTheOneCharacterIsWhoTheyAreAndOnlyWordsSayGoodOrEvil() {
		begin("snv", "clockmaker", "eviltwin", "dreamer", "vortox", "oracle");
		act(Action.SendMessage.to(3, new Action.Card("you_are", List.of(CardItem.player(1), CardItem.character("eviltwin"), CardItem.word("Good")))));
		Snapshot.Me told = chat.lastState(players.get(2).id()).me();
		assertEquals("eviltwin", told.character().id());
		assertEquals(Team.GOOD, told.team(), "the card says Good; Evil is only in the character's name");
	}

	@Test
	void toldWhoTheyAreAtNightTheCardIsKeptAndByDayNot() {
		begin("tb", FivePlayerGame.CHARACTERS);
		act(new Action.TellWhoTheyAre(1));
		assertEquals("You are: Good, Empath", told(1));
		assertEquals(List.of(List.of("word|Good|Good", "character|empath|Empath")), cards(1));
		act(new Action.Assign(2, "washerwoman"));
		act(new Action.TellWhoTheyAre(2));
		assertEquals(List.of(List.of("word|Evil|Evil", "character|washerwoman|Washerwoman")), cards(2),
			"their own alignment: a new character doesn't change it");
		controller.next(host);
		act(new Action.TellWhoTheyAre(1));
		assertEquals(List.of(), cards(1));
	}

	@Test
	void anAnswerIsShownAsItWasWorkedOut() {
		begin("tb", FivePlayerGame.CHARACTERS);
		act(new Action.GoToNightStep("character:1:empath"));
		assertEquals(List.of("word|1|1"), waiting(1));
		act(new Action.GoToNightStep("character:3:washerwoman"));
		List<String> washerwomans = waiting(3);
		assertEquals(List.of("player", "player", "character"), washerwomans.stream().map(piece -> piece.substring(0, piece.indexOf('|'))).toList());
		act(new Action.SendInfo(3));
		assertEquals(washerwomans, cards(3).getLast());

		begin("tb", "washerwoman", "spy", "chef", "imp", "empath");
		act(new Action.GoToNightStep("character:2:spy"));
		assertEquals(List.of("grimoire||The Grimoire"), waiting(2));
	}
}
