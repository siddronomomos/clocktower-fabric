package dev.clocktower.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.clocktower.ClocktowerMod;
import dev.clocktower.action.Action;
import dev.clocktower.action.ActionJson;
import dev.clocktower.mc.ClocktowerNetwork;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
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
	/** How many lines of what has been said are kept: all that a player with open eyes sees in a night, and some. */
	private static final int KEPT = 60;
	private static final Deque<LogLine> log = new ArrayDeque<>();
	private static Card card;
	private static String clockKey = "";
	private static long clockChangedAt;

	private static long dayTimerChangedAt;

	private ClientState() {
	}

	/** They have come to a world: nothing of a game they were in elsewhere holds here. */
	static void forget() {
		update("{}");
		log.clear();
		card = null;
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
		while (log.size() > KEPT) {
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
		Snapshot.DayTimer timer = state.dayTimer();
		if (timer == null || timer.seconds() < 0) {
			return -1;
		}
		return timer.still() ? timer.seconds() : Math.max(0, timer.seconds() - (int) ((System.currentTimeMillis() - dayTimerChangedAt) / 1000));
	}

	/** The game as this client knows it. */
	public static Snapshot state() {
		return state;
	}

	/** The seat with this id; null for none. */
	static Snapshot.Seat seat(int id) {
		return state.seats().stream().filter(seat -> seat.id() == id).findFirst().orElse(null);
	}

	static String seatName(int id) {
		Snapshot.Seat seat = seat(id);
		return seat == null ? "?" : seat.name();
	}

	/** Several players in a few words: "Ann", "Ann, Bob", "Ann, Bob +3". */
	static String seatNames(List<Integer> seats) {
		String first = String.join(", ", seats.stream().limit(2).map(ClientState::seatName).toList());
		return seats.size() > 2 ? first + " +" + (seats.size() - 2) : first;
	}

	/** Whether the server has this player in a show, now or soon: in its audience, or as the one it is about. */
	public static boolean inAShow() {
		// (Only a player is ever in one. Someone outside the game has a "watching" of their own: that they follow it.)
		return state instanceof Snapshot.Player player && player.watching();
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

	/** The latest line; null while nothing has been said. */
	static LogLine lastLine() {
		return log.peekLast();
	}

	public static Card card() {
		return card;
	}

	public static void clearCard() {
		card = null;
	}

	public static Snapshot.Role role() {
		return state.role();
	}

	/** Sends an action to the server. What can't be sent is said as the server says a refusal: in a line. */
	public static void send(Action action) {
		String json = ActionJson.write(action);
		if (!ClientPlayNetworking.canSend(ClocktowerNetwork.ActionPayload.TYPE)) {
			log("error", "This server doesn't have Clocktower installed.");
		} else if (json.length() > ActionJson.MOST_LETTERS) {
			log("error", "That is too much to send at once.");
		} else {
			ClientPlayNetworking.send(new ClocktowerNetwork.ActionPayload(json));
		}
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
