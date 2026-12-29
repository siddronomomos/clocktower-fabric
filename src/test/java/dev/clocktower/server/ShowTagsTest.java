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
	private static final String EXPLOSION = "the clock striking after an explosion";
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

	/** A scene as the controller hands it over: the scene, then the town's view. */
	private static Consumer<CircleStage> played(Stage.Scene scene, Stage.View view) {
		return stage -> {
			stage.play(scene);
			stage.show(view);
		};
	}

	@Test
	void noShowSharesATagWithTheCircleButTheModsOwn() {
		// (The mod's own is on everything it summons, so that closing the game clears all of it away.)
		List<Stage.SeatView> seats = new ArrayList<>();
		for (int id = 1; id <= 7; id++) {
			seats.add(new Stage.SeatView(id, new UUID(0, id), "Player" + id, true, true, false, false, null));
		}
		Stage.SeatView seat = seats.get(1);
		Stage.View view = new Stage.View(seats, null, "");
		Map<String, Consumer<CircleStage>> shows = new LinkedHashMap<>();
		for (ExecutionStyle style : ExecutionStyle.values()) {
			shows.put(style + ", dying", played(new Stage.Scene.Executed(seat, true, style), view));
			shows.put(style + ", spared", played(new Stage.Scene.Executed(seat, false, style), view));
		}
		for (NightDeathStyle style : NightDeathStyle.values()) {
			shows.put(style + " in the night", played(new Stage.Scene.LastNight(List.of(new Stage.Died(seat, style)), List.of(), false), view));
		}
		shows.put("a revival", played(new Stage.Scene.Revived(seat), view));
		shows.put(EXPLOSION, played(new Stage.Scene.ClockStrikes(seats.getFirst(),
			List.of(new Stage.Struck(seat, true), new Stage.Struck(seats.get(3), false))), view));
		shows.put("the clock striking whoever they pointed at", played(new Stage.Scene.ClockStrikes(null, List.of(new Stage.Struck(seat, true))), view));
		shows.put("the ending", stage -> {
			stage.revealBegins(seats, List.of());
			stage.gameOver(true, List.of());
			stage.reveal(List.of(new Stage.Reveal(seat, "imp", "Imp", "demon", false)));
		});
		shows.forEach((name, show) -> {
			List<String> played = new ArrayList<>();
			CircleStage stage = new CircleStage(Settings.defaults().withCircle(Settings.defaults().circle().at("minecraft:overworld", 0, 64, 0)), played::add);
			stage.show(view);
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
			if (name.equals(EXPLOSION)) {
				// (The chair that blew up is put back, as the circle's own.)
				shared.removeAll(Set.of(CircleStage.SEAT_TAG, "ct_cushion", "ct_s1"));
			}
			assertEquals(Set.of(), shared, name);
		});
	}
}
