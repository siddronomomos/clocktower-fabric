package dev.clocktower.action;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import dev.clocktower.core.GameRuleException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The network's side of an action: what a screen sends, as the server reads it. */
class ActionJsonTest {
	@Test
	void everyActionHasANameAndReadsBackAsItWasWritten() throws ReflectiveOperationException {
		for (Class<?> type : Action.class.getPermittedSubclasses()) {
			RecordComponent[] parts = type.getRecordComponents();
			Class<?>[] types = new Class<?>[parts.length];
			Object[] values = new Object[parts.length];
			for (int i = 0; i < parts.length; i++) {
				types[i] = parts[i].getType();
				values[i] = example(parts[i].getGenericType());
			}
			Action action = (Action) type.getDeclaredConstructor(types).newInstance(values);
			String json = ActionJson.write(action);
			assertEquals(action, ActionJson.read(json), json);
		}
	}

	private static Object example(Type type) {
		if (type == int.class || type == Integer.class) {
			return 3;
		}
		if (type == boolean.class) {
			return true;
		}
		if (type == String.class) {
			return "empath";
		}
		if (type == Action.CardItem.class) {
			return Action.CardItem.player(2);
		}
		if (type == JsonObject.class) {
			JsonObject changes = new JsonObject();
			changes.addProperty("radius", 12);
			return changes;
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
		assertEquals("{\"a\":\"card\",\"seat\":2,\"card\":\"this_player_is\",\"items\":[{\"k\":\"player\",\"v\":\"5\"},"
			+ "{\"k\":\"character\",\"v\":\"imp\"}]}",
			ActionJson.write(new Action.ShowCard(2, "this_player_is", List.of(Action.CardItem.player(5), Action.CardItem.character("imp")))));
		assertEquals("{\"a\":\"ping\"}", ActionJson.write(new Action.Ping(null)), "a part with nothing in it is left out");
	}

	@Test
	void aYesOrNoAListOrAPartThatMayBeEmptyCanBeLeftOut() {
		assertEquals(new Action.Kill(3, false), ActionJson.read("{\"a\":\"kill\",\"seat\":3}"));
		assertEquals(new Action.SetTokenPublic(1, false), ActionJson.read("{\"a\":\"token.public\",\"id\":1}"));
		assertEquals(new Action.WorkOut(2, List.of(), List.of()), ActionJson.read("{\"a\":\"act\",\"seat\":2}"));
		assertEquals(new Action.Ping(null), ActionJson.read("{\"a\":\"ping\"}"));
		assertEquals(new Action.Execute(4, false, null), ActionJson.read("{\"a\":\"execute\",\"seat\":4,\"style\":null}"));
		assertEquals(new Action.ReplyToCard(List.of(Action.CardItem.player(5))),
			ActionJson.read("{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\",\"v\":5}]}"), "a seat on a card may be a number");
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
		assertEquals("That action couldn't be read.", refused("{\"a\":\"card.reply\",\"items\":[{\"k\":\"player\"}]}"));
	}

	private static String refused(String json) {
		return assertThrows(GameRuleException.class, () -> ActionJson.read(json)).getMessage();
	}
}
