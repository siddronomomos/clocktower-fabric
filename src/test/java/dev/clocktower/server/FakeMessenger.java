package dev.clocktower.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Records every line sent, per player. */
final class FakeMessenger implements Messenger {
	private final Map<UUID, List<Line>> lines = new LinkedHashMap<>();

	@Override
	public void send(UUID player, Line line) {
		lines.computeIfAbsent(player, k -> new ArrayList<>()).add(line);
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

	void clear() {
		lines.clear();
	}
}
