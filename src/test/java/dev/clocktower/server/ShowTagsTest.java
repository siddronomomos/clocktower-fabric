package dev.clocktower.server;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The shows keep to tags of their own. A show moves, lights and removes what it brings by their tags: a tag the
 * circle's own things carry too (its chairs, cushions, labels) would take those along.
 */
class ShowTagsTest {
	private static final Pattern TAGS = Pattern.compile("Tags:\\[([^\\]]*)\\]");

	/** The tags given to whatever these commands summon. */
	private static Set<String> tagsGiven(List<String> commands) {
		Set<String> tags = new TreeSet<>();
		for (String command : commands) {
			Matcher given = TAGS.matcher(command);
			while (given.find()) {
				for (String tag : given.group(1).split(",")) {
					tags.add(tag.replace("\"", ""));
				}
			}
		}
		return tags;
	}

	@Test
	void noShowSharesATagWithTheCircleButTheModsOwn() {
		// (The mod's own is on everything it summons, so that closing the game clears all of it away.)
		List<Stage.SeatView> seats = new ArrayList<>();
		for (int id = 1; id <= 7; id++) {
			seats.add(new Stage.SeatView(id, new UUID(0, id), "Player" + id, true, true, false, false, 0));
		}
		Stage.SeatView seat = seats.get(1);
		Map<String, Consumer<CircleStage>> shows = new LinkedHashMap<>();
		for (ExecutionStyle style : ExecutionStyle.values()) {
			shows.put(style + ", dying", stage -> stage.execution(seat, true, style));
			shows.put(style + ", spared", stage -> stage.execution(seat, false, style));
		}
		for (NightDeathStyle style : NightDeathStyle.values()) {
			shows.put(style + " in the night", stage -> stage.lastNight(List.of(new Stage.Died(seat, style)), List.of(), false));
		}
		shows.put("a revival", stage -> stage.revive(seat));
		shows.put("the ending", stage -> {
			stage.revealBegins(seats, List.of());
			stage.gameOver(true, List.of());
			stage.reveal(List.of(new Stage.Reveal(seat, "imp", "Imp", "demon", false)));
		});
		shows.forEach((name, show) -> {
			List<String> played = new ArrayList<>();
			CircleStage stage = new CircleStage(Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0)), played::add);
			stage.show(new Stage.View(seats, null, ""));
			Set<String> circle = tagsGiven(played);
			played.clear();
			show.accept(stage);
			// Well past the end of the longest show.
			for (int i = 0; i < 2 * Execution.END; i++) {
				stage.tick();
			}
			Set<String> shared = tagsGiven(played);
			shared.retainAll(circle);
			shared.remove(CircleStage.TAG);
			assertEquals(Set.of(), shared, name);
		});
	}
}
