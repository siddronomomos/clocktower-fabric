package dev.clocktower.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.mc.ClocktowerNetwork;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * What this client knows about the game: the latest grimoire state the server
 * sent, recent feedback lines, and the info card being shown. Also sends actions.
 */
public final class ClientState {
	public record LogLine(String kind, String text) {
	}

	public record Card(String title, String detail, long shownAt) {
	}

	private static Snapshot state = SnapshotJson.read("{}");
	private static int version;
	private static final Deque<LogLine> log = new ArrayDeque<>();
	private static Card card;
	private static String clockKey = "";
	private static long clockChangedAt;

	private static long dayTimerChangedAt;

	private ClientState() {
	}

	static void update(String json) {
		try {
			state = SnapshotJson.read(json);
		} catch (RuntimeException e) {
			ClocktowerMod.LOGGER.warn("Clocktower: ignored an unreadable grimoire state", e);
			return;
		}
		version++;
		Snapshot.Clock clock = state.vote() == null ? null : state.vote().clock();
		String key = clock == null ? "" : clock.from() + ">" + clock.to() + "/" + clock.countdown();
		if (!key.equals(clockKey)) {
			clockKey = key;
			clockChangedAt = System.currentTimeMillis();
		}
		// The server's number is what's left right now, so the local countdown restarts from every state.
		dayTimerChangedAt = System.currentTimeMillis();
	}

	/** Something the screens draw changed without a new state (e.g. icons arrived): rebuild them. */
	static void changed() {
		version++;
	}

	static void log(String kind, String text) {
		log.addLast(new LogLine(kind, text));
		while (log.size() > 8) {
			log.removeFirst();
		}
		version++;
	}

	static void showCard(String title, String detail) {
		card = new Card(title, detail, System.currentTimeMillis());
	}

	/** When the voting clock's hand last started moving to a new player (or the countdown changed). */
	public static long clockChangedAt() {
		return clockChangedAt;
	}

	/**
	 * Seconds left of this part of the day, counted down locally from the last state
	 * the server sent; -1 for no time limit or outside the day.
	 */
	public static int daySecondsLeft() {
		int seconds = state.dayTimer() == null ? -1 : state.dayTimer().seconds();
		if (seconds < 0) {
			return -1;
		}
		return Math.max(0, seconds - (int) ((System.currentTimeMillis() - dayTimerChangedAt) / 1000));
	}

	/**
	 * The state the screens draw: this client's own, or, while a screen is looking through another one (the Grimoire
	 * the Storyteller is showing a Spy), that one.
	 */
	public static Snapshot state() {
		return lens != null ? lens : state;
	}

	/** This client's own state, whatever is being looked through. */
	static Snapshot ownState() {
		return state;
	}

	/** Whether the server has this player in a show now: in its audience, or as the one it is about. */
	public static boolean inAShow() {
		// (Only a player is ever in one. Someone outside the game has a "watching" of their own: that they follow it.)
		return state instanceof Snapshot.Player player && player.watching();
	}

	private static Snapshot lens;

	/** Runs {@code body} with every read of the state going to {@code other} instead of this client's own. */
	static <T> T through(Snapshot other, Supplier<T> body) {
		Snapshot before = lens;
		lens = other;
		try {
			return body.get();
		} finally {
			lens = before;
		}
	}

	private static int followedVersion = -1;
	private static UUID followed;

	/** The Minecraft UUID of the player this person follows (they glow for them), or null. */
	public static UUID followed() {
		if (followedVersion != version) {
			followedVersion = version;
			followed = null;
			Integer seat = state.following();
			for (Snapshot.Seat s : state.seats()) {
				if (seat != null && s.id() == seat) {
					followed = uuid(s.uuid());
				}
			}
		}
		return followed;
	}

	/** The Minecraft UUID a state gives as text; null for none, and for an empty seat's id, which is one of the server's own. */
	static UUID uuid(String id) {
		try {
			return id == null ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** Changes whenever new state or log lines arrive, so screens know to rebuild. */
	public static int version() {
		return version;
	}

	public static List<LogLine> log() {
		return new ArrayList<>(log);
	}

	public static Card card() {
		return card;
	}

	public static void clearCard() {
		card = null;
	}

	private static boolean unreadCards;

	/** A night card came while the player was busy with another screen: it waits for them. */
	static void cardArrived() {
		unreadCards = true;
	}

	/** The player has their night cards open. */
	static void readCards() {
		unreadCards = false;
	}

	/** True while a night card the player hasn't looked at is waiting (and the night it came in isn't over). */
	public static boolean unreadCards() {
		if (unreadCards && state.nightCards().isEmpty()) {
			unreadCards = false;
		}
		return unreadCards;
	}

	public static Snapshot.Role role() {
		return state().role();
	}

	/** Sends an action to the server. */
	public static void send(JsonObject action) {
		if (ClientPlayNetworking.canSend(ClocktowerNetwork.ActionPayload.TYPE)) {
			ClientPlayNetworking.send(new ClocktowerNetwork.ActionPayload(action.toString()));
		} else {
			log("error", "This server doesn't have Clocktower installed.");
		}
	}

	/** Builds and sends {@code {"a": action, key1: value1, ...}}. */
	public static void act(String action, Object... keyValues) {
		JsonObject o = new JsonObject();
		o.addProperty("a", action);
		for (int i = 0; i + 1 < keyValues.length; i += 2) {
			String key = (String) keyValues[i];
			Object value = keyValues[i + 1];
			switch (value) {
				case null -> o.add(key, JsonNull.INSTANCE);
				case Number n -> o.addProperty(key, n);
				case Boolean b -> o.addProperty(key, b);
				case JsonElement element -> o.add(key, element);
				case List<?> list -> {
					JsonArray array = new JsonArray();
					for (Object item : list) {
						if (item instanceof Number n) {
							array.add(n);
						} else {
							array.add(String.valueOf(item));
						}
					}
					o.add(key, array);
				}
				default -> o.addProperty(key, value.toString());
			}
		}
		send(o);
	}

	// ------------------------------------------------------ json helpers (the settings are the config file's own)

	public static String str(JsonObject o, String key, String fallback) {
		JsonElement e = o == null ? null : o.get(key);
		return e == null || e.isJsonNull() ? fallback : e.getAsString();
	}

	public static int integer(JsonObject o, String key, int fallback) {
		JsonElement e = o == null ? null : o.get(key);
		return e == null || e.isJsonNull() ? fallback : e.getAsInt();
	}

	public static boolean bool(JsonObject o, String key) {
		JsonElement e = o == null ? null : o.get(key);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	public static JsonObject obj(JsonObject o, String key) {
		JsonElement e = o == null ? null : o.get(key);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}
}
