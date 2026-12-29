package dev.clocktower.action;

import static org.junit.jupiter.api.Assertions.*;

import dev.clocktower.core.GameRuleException;
import dev.clocktower.core.InfoCard;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The network's side of an action: what a screen sends, as the server reads it. */
class ActionJsonTest {
	/** A Save of the settings screen showing the default settings. */
	private static final String SAVED = "{\"a\":\"settings\",\"changes\":{\"vote\":{\"moveSeconds\":0.6,\"pauseSeconds\":0.4,"
		+ "\"countdownSeconds\":3.0},\"day\":{\"discussionMinutes\":5.0,\"nominationMinutes\":5.0},"
		+ "\"circle\":{\"radius\":0.0,\"cushion\":\"red\",\"deadCushion\":\"gray\"},\"execution\":{\"animation\":true,\"style\":\"random\"},"
		+ "\"nightDeaths\":{\"automatic\":true,\"style\":\"random\"},\"clock\":{\"drawn\":true}}}";

	@Test
	void everyActionHasANameAndReadsBackAsItWasWritten() throws ReflectiveOperationException {
		for (Class<?> type : Action.class.getPermittedSubclasses()) {
			Action action = (Action) example(type);
			String json = ActionJson.write(action);
			assertEquals(action, ActionJson.read(json), json);
		}
	}

	/** A value of this type to write and read back; a record is made of examples of its parts. */
	private static Object example(Type type) throws ReflectiveOperationException {
		if (type == int.class || type == Integer.class) {
			return 3;
		}
		if (type == boolean.class || type == Boolean.class) {
			return true;
		}
		if (type == Double.class) {
			return 2.5;
		}
		if (type == String.class) {
			return "empath";
		}
		if (type == Action.CardItem.class) {
			return Action.CardItem.player(2);
		}
		if (type instanceof Class<?> c && c.isEnum()) {
			return c.getEnumConstants()[1];
		}
		if (type instanceof Class<?> c && c.isRecord()) {
			RecordComponent[] parts = c.getRecordComponents();
			Class<?>[] types = new Class<?>[parts.length];
			Object[] values = new Object[parts.length];
			for (int i = 0; i < parts.length; i++) {
				types[i] = parts[i].getType();
				values[i] = example(parts[i].getGenericType());
			}
			return c.getDeclaredConstructor(types).newInstance(values);
		}
		if (type instanceof ParameterizedType list) {
			Object item = example(list.getActualTypeArguments()[0]);
			return List.of(item, item);
		}
		throw new AssertionError("No example of " + type);
	}

	@Test
	void theNamesAndPartsAreTheOnesTheScreensHaveAlwaysSent() {
		assertEquals("{\"a\":\"kill\",\"seat\":3,\"quiet\":false}", ActionJson.write(new Action.Kill(3, false)));
		assertEquals("{\"a\":\"token.public\",\"id\":7,\"public\":true}", ActionJson.write(new Action.SetTokenPublic(7, true)));
		assertEquals("{\"a\":\"message\",\"seats\":[2],\"cards\":[{\"card\":\"this_player_is\",\"items\":[{\"k\":\"player\",\"v\":\"5\"},"
			+ "{\"k\":\"character\",\"v\":\"imp\"}]}]}",
			ActionJson.write(Action.SendMessage.to(2, new Action.Card("this_player_is", List.of(Action.CardItem.player(5), Action.CardItem.character("imp"))))));
		assertEquals("{\"a\":\"message.answer\",\"items\":[{\"k\":\"word\",\"v\":\"Yes\"}]}",
			ActionJson.write(new Action.Answer(List.of(Action.CardItem.word("Yes")))));
		assertEquals("{\"a\":\"ping\"}", ActionJson.write(new Action.Ping(null)), "a part with nothing in it is left out");
	}

	/** The longest thing a screen sends: with every seat taken and three tokens beside each there is room to spare. */
	@Test
	void aCopyOfAFullCircleCanBeSent() {
		List<Action.CopiedToken> tokens = Collections.nCopies(3, new Action.CopiedToken("Something Bad Might Happen", "boomdandy", false));
		Action.Copy copy = new Action.Copy(IntStream.rangeClosed(1, 20).mapToObj(seat ->
			new Action.CopiedSeat(seat, "fortuneteller", "washerwoman", "good", tokens)).toList(), List.of("fortuneteller", "washerwoman", "investigator"));
		Action message = new Action.SendMessage(List.of(2), List.of(Action.Card.of(InfoCard.GRIMOIRE)), copy);
		String json = ActionJson.write(message);
		assertTrue(json.length() < ActionJson.MOST_LETTERS / 2, json.length() + " letters");
		assertEquals(message, ActionJson.read(json));
	}

	@Test
	void aTokenIsSentWithItsWordsAndItsCharacterOnly() {
		assertEquals("{\"a\":\"token.add\",\"seat\":3,\"label\":\"Poisoned\",\"source\":\"poisoner\"}",
			ActionJson.write(new Action.AddToken(3, "Poisoned", "poisoner")));
		assertEquals(new Action.AddToken(3, "A note", null), ActionJson.read("{\"a\":\"token.add\",\"seat\":3,\"label\":\"A note\"}"));
		assertEquals("The action is missing \"label\".", refused("{\"a\":\"token.add\",\"seat\":3}"));
	}

	@Test
	void theSettingsScreensChangeIsWrittenAsItAlwaysWas() {
		SettingsChange shown = new SettingsChange(new SettingsChange.Vote(0.6, 0.4, 3.0), new SettingsChange.Day(5.0, 5.0),
			new SettingsChange.Circle(0.0, "red", "gray"), new SettingsChange.Execution(true, "random"),
			new SettingsChange.NightDeaths(true, "random"), new SettingsChange.Clock(true));
		assertEquals(SAVED, ActionJson.write(new Action.UpdateSettings(shown)), "the names a server reads, in the screen's order");
		assertEquals("{\"a\":\"settings\",\"changes\":{\"vote\":{\"moveSeconds\":NaN}}}",
			ActionJson.write(new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(Double.NaN, null, null)))),
			"NaN is written as it is, for the server to refuse");
	}

	@Test
	void aSettingsChangeSkipsWhatItDoesNotKnowAndRefusesWhatItCannotHold() {
		assertEquals(new Action.UpdateSettings(new SettingsChange(new SettingsChange.Vote(1.5, null, null))),
			ActionJson.read("{\"a\":\"settings\",\"changes\":{\"vote\":{\"moveSeconds\":\"1.5\",\"pauseSeconds\":null,\"moveSecond\":2},\"votes\":{}}}"),
			"a number may come as text; null is left out; a name the change doesn't have is skipped");
		assertEquals(new Action.UpdateSettings(new SettingsChange(null, new SettingsChange.Day(null, null), null,
			new SettingsChange.Execution(null, "axe"), null, new SettingsChange.Clock(null))),
			ActionJson.read("{\"a\":\"settings\",\"changes\":{\"day\":{},\"execution\":{\"animation\":null,\"style\":\"axe\"},\"clock\":{}}}"),
			"a yes or no, null or not there, is left out like a number");
		assertEquals("That action couldn't be read.", refused("{\"a\":\"settings\",\"changes\":{\"vote\":{\"moveSeconds\":\"soon\"}}}"));
		assertEquals("That action couldn't be read.", refused("{\"a\":\"settings\",\"changes\":{\"vote\":{\"moveSeconds\":[1.5]}}}"));
		assertEquals("That action couldn't be read.", refused("{\"a\":\"settings\",\"changes\":{\"execution\":{\"animation\":1}}}"));
		assertEquals("That action couldn't be read.", refused("{\"a\":\"settings\",\"changes\":{\"execution\":{\"style\":{}}}}"));
		assertEquals("That action couldn't be read.", refused("{\"a\":\"settings\",\"changes\":{\"vote\":5}}"));
		assertEquals("The action is missing \"changes\".", refused("{\"a\":\"settings\"}"));
	}

	@Test
	void aYesOrNoAListOrAPartThatMayBeEmptyCanBeLeftOut() {
		assertEquals(new Action.Kill(3, false), ActionJson.read("{\"a\":\"kill\",\"seat\":3}"));
		assertEquals(new Action.SetTokenPublic(1, false), ActionJson.read("{\"a\":\"token.public\",\"id\":1}"));
		assertEquals(new Action.WorkOut(2, List.of(), List.of()), ActionJson.read("{\"a\":\"act\",\"seat\":2}"));
		assertEquals(new Action.Ping(null), ActionJson.read("{\"a\":\"ping\"}"));
		assertEquals(new Action.Execute(4, false, null), ActionJson.read("{\"a\":\"execute\",\"seat\":4,\"style\":null}"));
		assertEquals(new Action.Answer(List.of(Action.CardItem.player(5))),
			ActionJson.read("{\"a\":\"message.answer\",\"items\":[{\"k\":\"player\",\"v\":5}]}"), "a seat on a card may be a number");
	}

	@Test
	void whatIsntAnActionIsRefusedInWords() {
		assertEquals("That action couldn't be read.", refused("not json"));
		assertEquals("That action couldn't be read.", refused("[1,2]"));
		assertEquals("The action is missing \"a\".", refused("{\"seat\":3}"));
		assertEquals("Unknown action \"teleport\".", refused("{\"a\":\"teleport\"}"));
		assertEquals("The action is missing \"seat\".", refused("{\"a\":\"kill\"}"));
		assertEquals("The action is missing \"seat\".", refused("{\"a\":\"kill\",\"seat\":null}"));
		assertEquals("That action couldn't be read.", refused("{\"a\":\"kill\",\"seat\":\"Player2\"}"));
		assertEquals("That action couldn't be read.", refused("{\"a\":\"act\",\"seat\":2,\"targets\":[\"Player1\"]}"));
		assertEquals("That action couldn't be read.", refused("{\"a\":\"message.answer\",\"items\":[{\"k\":\"player\"}]}"));
	}

	private static String refused(String json) {
		return assertThrows(GameRuleException.class, () -> ActionJson.read(json)).getMessage();
	}
}
