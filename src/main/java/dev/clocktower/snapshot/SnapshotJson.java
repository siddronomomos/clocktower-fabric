package dev.clocktower.snapshot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.util.Locale;

/**
 * A {@link Snapshot} as it crosses the network: JSON, whose "role" says which state it is ("none", "storyteller",
 * "player"). Names of enums are written in lower case ("first_night", "evil").
 */
public final class SnapshotJson {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().registerTypeAdapterFactory(new LowerCaseEnums())
		.create();

	private SnapshotJson() {
	}

	public static String write(Snapshot snapshot) {
		JsonObject json = new JsonObject();
		json.addProperty("role", word(snapshot.role()));
		GSON.toJsonTree(snapshot).getAsJsonObject().asMap().forEach(json::add);
		return json.toString();
	}

	/**
	 * The state written in {@code json}: a part it leaves out reads as nothing, and a state of no role it knows is the
	 * lobby's.
	 *
	 * @throws JsonParseException if it isn't a state
	 */
	public static Snapshot read(String json) {
		JsonElement parsed = JsonParser.parseString(json);
		if (!parsed.isJsonObject()) {
			throw new JsonParseException("A state is an object: " + json);
		}
		JsonElement role = parsed.getAsJsonObject().get("role");
		Class<? extends Snapshot> type = switch (role == null || role.isJsonNull() ? "none" : role.getAsString()) {
			case "storyteller" -> Snapshot.Storyteller.class;
			case "player" -> Snapshot.Player.class;
			default -> Snapshot.Lobby.class;
		};
		return GSON.fromJson(parsed, type);
	}

	private static String word(Enum<?> value) {
		return value.name().toLowerCase(Locale.ROOT);
	}

	/** Every enum as its name in lower case. */
	private static final class LowerCaseEnums implements TypeAdapterFactory {
		@Override
		@SuppressWarnings({"unchecked", "rawtypes"})
		public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
			Class<? super T> raw = type.getRawType();
			if (!raw.isEnum()) {
				return null;
			}
			Class<? extends Enum> enumType = (Class<? extends Enum>) raw;
			return (TypeAdapter<T>) new TypeAdapter<Enum<?>>() {
				@Override
				public void write(JsonWriter out, Enum<?> value) throws IOException {
					if (value == null) {
						out.nullValue();
					} else {
						out.value(word(value));
					}
				}

				@Override
				public Enum<?> read(JsonReader in) throws IOException {
					if (in.peek() == JsonToken.NULL) {
						in.nextNull();
						return null;
					}
					String word = in.nextString();
					try {
						return Enum.valueOf(enumType, word.toUpperCase(Locale.ROOT));
					} catch (IllegalArgumentException e) {
						throw new JsonParseException("No " + enumType.getSimpleName() + " is called \"" + word + "\"", e);
					}
				}
			};
		}
	}
}
