package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import dev.clocktower.snapshot.Snapshot;
import dev.clocktower.snapshot.SnapshotJson;

/** Records every line and state sent, per player. */
class FakeMessenger implements Messenger {
	private final Map<UUID, List<Line>> lines = new LinkedHashMap<>();
	private final Map<UUID, List<Snapshot>> states = new LinkedHashMap<>();
	private final Map<UUID, List<String>> inOrder = new LinkedHashMap<>();

	@Override
	public void send(UUID player, Line line) {
		lines.computeIfAbsent(player, k -> new ArrayList<>()).add(line);
		inOrder.computeIfAbsent(player, k -> new ArrayList<>()).add(line.text());
	}

	/** Every state is sent as it would be over the network, and must read back as it was. */
	@Override
	public void state(UUID player, Snapshot state) {
		String json = SnapshotJson.write(state);
		assertEquals(state, SnapshotJson.read(json), json);
		states.computeIfAbsent(player, k -> new ArrayList<>()).add(state);
		inOrder.computeIfAbsent(player, k -> new ArrayList<>()).add("(state)");
		if (!state.seats().isEmpty()) {
			seated = state;
		}
	}

	/** The newest state sent to anyone that has seats in it: who sits where now. */
	private Snapshot seated;

	/** The seat a player sits in now, by their name. */
	int seat(String name) {
		if (seated == null) {
			throw new AssertionError("No seats have been sent to anyone yet");
		}
		return seated.seats().stream().filter(seat -> seat.name().equalsIgnoreCase(name)).findFirst()
			.orElseThrow(() -> new AssertionError("Nobody called " + name + " is seated: " + seated.seats())).id();
	}

	/**
	 * The cards put on a player's screen for something the chat had told them already: "uuid: title: detail". (They
	 * are recorded as a card's line too, as a messenger with nothing better to show them with would send them.)
	 */
	final List<String> cards = new ArrayList<>();

	@Override
	public void card(UUID player, String title, String detail) {
		cards.add(player + ": " + title + (detail == null || detail.isEmpty() ? "" : ": " + detail));
		Messenger.super.card(player, title, detail);
	}

	/** Whoever plays without the client mod. */
	final Set<UUID> withoutTheMod = new HashSet<>();

	@Override
	public boolean hasScreens(UUID player) {
		return !withoutTheMod.contains(player);
	}

	/** The screens the server asked each player's game to open: "message 3", "ping -1", " -1" for the grimoire. */
	final List<String> opened = new ArrayList<>();

	/** Whoever was told that the message or the answer they had put together was taken, in order. */
	final List<UUID> taken = new ArrayList<>();

	@Override
	public void open(UUID player, String screen, int seat) {
		if (screen.equals("sent")) {
			taken.add(player);
		} else {
			opened.add(player + " " + screen + " " + seat);
		}
	}

	/** The sky each player sees now: its time and how far it goes each tick; nobody listed sees the world's own. */
	final Map<UUID, Sun> skies = new LinkedHashMap<>();
	/** How many times each player has been sent a sky. */
	final Map<UUID, Integer> skiesSent = new LinkedHashMap<>();

	record Sun(double time, double perTick) {
	}

	@Override
	public void sky(UUID player, double time, double perTick) {
		skies.put(player, new Sun(time, perTick));
		skiesSent.merge(player, 1, Integer::sum);
	}

	@Override
	public void worldSky(UUID player) {
		assertNotNull(skies.remove(player), "they had the world's own sky already");
	}

	/** The latest grimoire state sent to this player, or null. */
	Snapshot lastState(UUID player) {
		List<Snapshot> sent = states.get(player);
		return sent == null || sent.isEmpty() ? null : sent.getLast();
	}

	/** Every grimoire state sent to this player so far, in order. */
	List<Snapshot> states(UUID player) {
		return List.copyOf(states.getOrDefault(player, List.of()));
	}

	int stateCount(UUID player) {
		return states.getOrDefault(player, List.of()).size();
	}

	List<Line> lines(UUID player) {
		return lines.getOrDefault(player, List.of());
	}

	List<String> texts(UUID player) {
		return lines(player).stream().map(Line::text).toList();
	}

	List<String> texts(UUID player, Line.Kind kind) {
		return lines(player).stream().filter(l -> l.kind() == kind).map(Line::text).toList();
	}

	boolean received(UUID player, String text) {
		return texts(player).stream().anyMatch(t -> t.contains(text));
	}

	/**
	 * What a player was sent since the last {@link #clear}, lines and states in the order they went out: each line's
	 * text, and "(state)" for a state.
	 */
	List<String> sent(UUID player) {
		return inOrder.getOrDefault(player, List.of());
	}

	void clear() {
		lines.clear();
		inOrder.clear();
	}
}
