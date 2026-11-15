package dev.clocktower.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The server's {@code config/clocktower/settings.json}: where the circle's centre
 * (the town square) is, where each seat and each player's home is, how big the
 * circle is, and how fast the voting clock moves.
 *
 * <pre>{
 *   "circle": {"placed": true, "dimension": "minecraft:overworld", "x": 0.5, "y": 64, "z": 0.5,
  *              "radius": 0, "cushion": "minecraft:red_wool", "deadCushion": "minecraft:gray_wool",
  *              "seats": [{"x": 3.5, "y": 64, "z": 0.5}, null], "homes": [{"x": 40.5, "y": 70, "z": 12.5}]},
 *   "vote": {"moveSeconds": 0.6, "pauseSeconds": 0.4, "countdownSeconds": 3},
 *   "day": {"discussionMinutes": 5, "nominationMinutes": 5},
 *   "execution": {"animation": true, "style": "random"},
 *   "nightDeaths": {"automatic": true, "style": "random"},
 *   "clock": {"drawn": true}
 * }</pre>
 *
  * <p>Seats go round a circle around the centre unless a seat has its own place in
  * {@code seats} (index 0 is seat 1; {@code null} means "on the circle"), so any map
  * works: benches, a hall, a table. {@code homes} are where each seat's player goes at
  * night when the Storyteller sends everyone home.
  *
  * <p>{@code nightDeaths}: how the night's deaths are shown at dawn ({@link NightDeathStyle}); with
  * {@code automatic} false, only when the Storyteller presses "Show night deaths".
  * {@code clock.drawn}: the clock's hands and hub are the mod's own pixel art (players need the client mod or
  * the animation pack to see them); false uses gold and netherite blocks, which everyone sees.
  *
  * <p>{@code radius} 0 means "fit the number of players". {@code y} is the floor
 * the cushions sit on. Day times are in minutes; 0 means no time limit. Wrong values are replaced by the defaults and reported.
 */
public record Settings(Circle circle, Vote vote, Day day, boolean executionAnimation, String executionStyle,
                       NightDeaths nightDeaths, boolean drawnClock) {
	public static final String FILE_NAME = "settings.json";
	private static final Pattern BLOCK_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** How deaths in the night are shown at dawn: by themselves, or when the Storyteller asks; in which style. */
	public record NightDeaths(boolean automatic, String style) {
	}

	/** A place in the world: the floor a seat's cushion stands on, or where a player stands at home. */
	public record Pos(double x, double y, double z) {
	}

	/** The most seats or homes kept (more than any game has). */
	public static final int MAX_PLACES = 30;

	/**
	 * Where the circle is. Not placed until the Storyteller builds it. {@code seats} and
	 * {@code homes} are by seat index; a missing or null entry means none (for a seat: on the circle).
	 */
	public record Circle(boolean placed, String dimension, double x, double y, double z, double radius,
	                     String cushion, String deadCushion, List<Pos> seats, List<Pos> homes) {
		public Circle {
			seats = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(seats == null ? List.of() : seats));
			homes = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(homes == null ? List.of() : homes));
		}

		public Circle(boolean placed, String dimension, double x, double y, double z, double radius,
		              String cushion, String deadCushion) {
			this(placed, dimension, x, y, z, radius, cushion, deadCushion, List.of(), List.of());
		}

		/** The seat's own place, or null if it sits on the circle. */
		public Pos seat(int index) {
			return index >= 0 && index < seats.size() ? seats.get(index) : null;
		}

		/** The home of the player in this seat, or null if it has none. */
		public Pos home(int index) {
			return index >= 0 && index < homes.size() ? homes.get(index) : null;
		}

		public boolean hasCustomSeats() {
			return seats.stream().anyMatch(java.util.Objects::nonNull);
		}

		public Circle withSeat(int index, Pos pos) {
			return new Circle(placed, dimension, x, y, z, radius, cushion, deadCushion, set(seats, index, pos), homes);
		}

		public Circle withHome(int index, Pos pos) {
			return new Circle(placed, dimension, x, y, z, radius, cushion, deadCushion, seats, set(homes, index, pos));
		}

		/** Every seat back on the circle. */
		public Circle withoutCustomSeats() {
			return new Circle(placed, dimension, x, y, z, radius, cushion, deadCushion, List.of(), homes);
		}

		private static List<Pos> set(List<Pos> list, int index, Pos pos) {
			if (index < 0 || index >= MAX_PLACES) {
				throw new IllegalArgumentException("seat index " + index);
			}
			List<Pos> copy = new java.util.ArrayList<>(list);
			while (copy.size() <= index) {
				copy.add(null);
			}
			copy.set(index, pos);
			while (!copy.isEmpty() && copy.getLast() == null) {
				copy.removeLast();
			}
			return copy;
		}
		/** The radius used for this many seats: the configured one, or one that fits them. */
		public double radiusFor(int seats) {
			if (radius > 0) {
				return radius;
			}
			return Math.max(3.0, seats * 1.4 / (2 * Math.PI) + 1.5);
		}

		public Circle at(String newDimension, double newX, double newY, double newZ) {
			return new Circle(true, newDimension, newX, newY, newZ, radius, cushion, deadCushion, seats, homes);
		}
	}

	/** How the voting clock moves. */
	/**
	 * How the voting clock moves: {@code moveSeconds} to go from one player to the next, then
	 * {@code pauseSeconds} stopped at each player. These are the defaults for new games; the
	 * Storyteller can change them during a game.
	 */
	public record Vote(double moveSeconds, double pauseSeconds, int countdownSeconds) {
		public int moveTicks() {
			return Math.max(1, (int) Math.round(moveSeconds * 20));
		}

		public int pauseTicks() {
			return Math.max(0, (int) Math.round(pauseSeconds * 20));
		}

		/** Moving plus stopping, for one player. */
		public int ticksPerPlayer() {
			return moveTicks() + pauseTicks();
		}
	}

	/**
	 * How long each part of the day lasts by default; the Storyteller can change it during the game.
	 * 0 means no time limit.
	 */
	public record Day(double discussionMinutes, double nominationMinutes) {
		public int discussionSeconds() {
			return (int) Math.round(discussionMinutes * 60);
		}

		public int nominationSeconds() {
			return (int) Math.round(nominationMinutes * 60);
		}
	}

	public static Settings defaults() {
		return new Settings(new Circle(false, "minecraft:overworld", 0.5, 64, 0.5, 0, "minecraft:red_wool", "minecraft:gray_wool"),
			new Vote(0.6, 0.4, 3), new Day(5, 5), true, ExecutionStyle.RANDOM, new NightDeaths(true, NightDeathStyle.RANDOM), true);
	}

	public Settings withCircle(Circle newCircle) {
		return new Settings(newCircle, vote, day, executionAnimation, executionStyle, nightDeaths, drawnClock);
	}

	/** Reads settings, falling back to the default for anything missing or wrong (listed in {@code problems}). */
	public static Settings parse(String json, List<String> problems) {
		Settings d = defaults();
		JsonObject root;
		try {
			root = JsonParser.parseString(json).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			problems.add(FILE_NAME + " couldn't be read (" + e.getMessage() + "); using the defaults.");
			return d;
		}
		JsonObject c = object(root, "circle");
		JsonObject v = object(root, "vote");
		JsonObject e = object(root, "execution");
		JsonObject dy = object(root, "day");
		JsonObject nd = object(root, "nightDeaths");
		JsonObject ck = object(root, "clock");
		Circle dc = d.circle();
		Circle circle = new Circle(
			bool(c, "placed", dc.placed()),
			block(c, "dimension", dc.dimension(), problems),
			number(c, "x", dc.x(), -3.0e7, 3.0e7, problems),
			number(c, "y", dc.y(), -2048, 2048, problems),
			number(c, "z", dc.z(), -3.0e7, 3.0e7, problems),
			number(c, "radius", dc.radius(), 0, 64, problems),
			block(c, "cushion", dc.cushion(), problems),
				block(c, "deadCushion", dc.deadCushion(), problems),
				places(c, "seats", problems),
				places(c, "homes", problems));
		// Older files have one "secondsPerPlayer": 60% of it moving, the rest stopped.
		double legacy = v.has("secondsPerPlayer") && !v.has("moveSeconds")
			? number(v, "secondsPerPlayer", 1.0, 0.25, 20, problems) : -1;
		Vote vote = new Vote(
			legacy > 0 ? legacy * 0.6 : number(v, "moveSeconds", d.vote().moveSeconds(), 0.1, 10, problems),
			legacy > 0 ? legacy * 0.4 : number(v, "pauseSeconds", d.vote().pauseSeconds(), 0, 10, problems),
			(int) number(v, "countdownSeconds", d.vote().countdownSeconds(), 0, 10, problems));
		Day day = new Day(
			number(dy, "discussionMinutes", d.day().discussionMinutes(), 0, 60, problems),
			number(dy, "nominationMinutes", d.day().nominationMinutes(), 0, 60, problems));
		String style = e.has("style") ? text(e, "style") : d.executionStyle();
		if (!ExecutionStyle.settingValues().contains(style)) {
			problems.add(FILE_NAME + ": \"style\" must be one of " + String.join(", ", ExecutionStyle.settingValues()) + "; using random.");
			style = ExecutionStyle.RANDOM;
		}
		String deathStyle = nd.has("style") ? text(nd, "style") : d.nightDeaths().style();
		if (!NightDeathStyle.settingValues().contains(deathStyle)) {
			problems.add(FILE_NAME + ": night deaths' \"style\" must be one of " + String.join(", ", NightDeathStyle.settingValues())
				+ "; using random.");
			deathStyle = NightDeathStyle.RANDOM;
		}
		return new Settings(circle, vote, day, bool(e, "animation", d.executionAnimation()), style,
			new NightDeaths(bool(nd, "automatic", d.nightDeaths().automatic()), deathStyle), bool(ck, "drawn", d.drawnClock()));
	}

	/** The settings that can be changed from the grimoire: everything except where the circle is. */
	private static final java.util.Map<String, java.util.Set<String>> CHANGEABLE = java.util.Map.of(
		"vote", java.util.Set.of("moveSeconds", "pauseSeconds", "countdownSeconds"),
		"day", java.util.Set.of("discussionMinutes", "nominationMinutes"),
		"execution", java.util.Set.of("animation", "style"),
		"nightDeaths", java.util.Set.of("automatic", "style"),
		"clock", java.util.Set.of("drawn"),
		"circle", java.util.Set.of("radius", "cushion", "deadCushion"));

	/**
	 * These settings with some values changed, e.g. {@code {"vote": {"moveSeconds": 1}}}. Only the
	 * settings the grimoire can change are taken (not the circle's position). Wrong values are
	 * listed in {@code problems}; the caller should then keep the old settings.
	 */
	public Settings with(JsonObject changes, List<String> problems) {
		JsonObject root = JsonParser.parseString(toJson()).getAsJsonObject();
		for (var section : CHANGEABLE.entrySet()) {
			if (!(changes.get(section.getKey()) instanceof JsonObject given)) {
				continue;
			}
			JsonObject target = root.getAsJsonObject(section.getKey());
			for (String key : section.getValue()) {
				if (given.has(key)) {
					target.add(key, given.get(key));
				}
			}
		}
		return parse(root.toString(), problems);
	}

	/** Loads the file, creating it with the defaults if it doesn't exist. */
	public static Settings load(Path file, List<String> problems) {
		try {
			if (!Files.exists(file)) {
				Settings d = defaults();
				d.save(file);
				return d;
			}
			if (Files.size(file) > ServerData.MAX_FILE_BYTES) {
				problems.add(FILE_NAME + " is too large; using the defaults.");
				return defaults();
			}
			return parse(Files.readString(file, StandardCharsets.UTF_8), problems);
		} catch (IOException e) {
			problems.add("Couldn't read " + FILE_NAME + ": " + e.getMessage());
			return defaults();
		}
	}

	public void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, toJson(), StandardCharsets.UTF_8);
	}

	public String toJson() {
		JsonObject root = new JsonObject();
		JsonObject c = new JsonObject();
		c.addProperty("placed", circle.placed());
		c.addProperty("dimension", circle.dimension());
		c.addProperty("x", circle.x());
		c.addProperty("y", circle.y());
		c.addProperty("z", circle.z());
		c.addProperty("radius", circle.radius());
		c.addProperty("cushion", circle.cushion());
		c.addProperty("deadCushion", circle.deadCushion());
		c.add("seats", placesJson(circle.seats()));
		c.add("homes", placesJson(circle.homes()));
		root.add("circle", c);
		JsonObject v = new JsonObject();
		v.addProperty("moveSeconds", vote.moveSeconds());
		v.addProperty("pauseSeconds", vote.pauseSeconds());
		v.addProperty("countdownSeconds", vote.countdownSeconds());
		root.add("vote", v);
		JsonObject dy = new JsonObject();
		dy.addProperty("discussionMinutes", day.discussionMinutes());
		dy.addProperty("nominationMinutes", day.nominationMinutes());
		root.add("day", dy);
		JsonObject e = new JsonObject();
		e.addProperty("animation", executionAnimation);
		e.addProperty("style", executionStyle);
		root.add("execution", e);
		JsonObject nd = new JsonObject();
		nd.addProperty("automatic", nightDeaths.automatic());
		nd.addProperty("style", nightDeaths.style());
		root.add("nightDeaths", nd);
		JsonObject ck = new JsonObject();
		ck.addProperty("drawn", drawnClock);
		root.add("clock", ck);
		return GSON.toJson(root);
	}

	// ------------------------------------------------------------ fields

	/** A list of places; null entries are kept (an unset seat or home), anything unreadable is reported and skipped. */
	private static List<Pos> places(JsonObject o, String key, List<String> problems) {
		List<Pos> list = new java.util.ArrayList<>();
		if (!(o.get(key) instanceof com.google.gson.JsonArray array)) {
			return list;
		}
		for (int i = 0; i < array.size() && i < MAX_PLACES; i++) {
			com.google.gson.JsonElement e = array.get(i);
			if (e == null || e.isJsonNull()) {
				list.add(null);
				continue;
			}
			if (e instanceof JsonObject p && p.has("x") && p.has("y") && p.has("z")) {
				List<String> found = new java.util.ArrayList<>();
				double x = number(p, "x", 0, -3.0e7, 3.0e7, found);
				double y = number(p, "y", 0, -2048, 2048, found);
				double z = number(p, "z", 0, -3.0e7, 3.0e7, found);
				if (found.isEmpty()) {
					list.add(new Pos(x, y, z));
					continue;
				}
			}
			problems.add(FILE_NAME + ": " + key + " entry " + (i + 1) + " must be {\"x\": .., \"y\": .., \"z\": ..} or null; it was left out.");
			list.add(null);
		}
		return list;
	}

	private static com.google.gson.JsonArray placesJson(List<Pos> list) {
		com.google.gson.JsonArray array = new com.google.gson.JsonArray();
		for (Pos pos : list) {
			if (pos == null) {
				array.add(com.google.gson.JsonNull.INSTANCE);
			} else {
				JsonObject o = new JsonObject();
				o.addProperty("x", pos.x());
				o.addProperty("y", pos.y());
				o.addProperty("z", pos.z());
				array.add(o);
			}
		}
		return array;
	}

	private static JsonObject object(JsonObject root, String key) {
		return root.get(key) instanceof JsonObject o ? o : new JsonObject();
	}

	private static String text(JsonObject o, String key) {
		try {
			return o.get(key).getAsString().trim().toLowerCase(java.util.Locale.ROOT);
		} catch (RuntimeException e) {
			return "";
		}
	}

	private static boolean bool(JsonObject o, String key, boolean fallback) {
		try {
			return o.has(key) ? o.get(key).getAsBoolean() : fallback;
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	private static double number(JsonObject o, String key, double fallback, double min, double max, List<String> problems) {
		if (!o.has(key)) {
			return fallback;
		}
		try {
			double value = o.get(key).getAsDouble();
			if (Double.isFinite(value) && value >= min && value <= max) {
				return value;
			}
		} catch (RuntimeException ignored) {
			// reported below
		}
		problems.add(FILE_NAME + ": \"" + key + "\" must be a number from " + fmt(min) + " to " + fmt(max) + "; using " + fmt(fallback) + ".");
		return fallback;
	}

	private static String block(JsonObject o, String key, String fallback, List<String> problems) {
		if (!o.has(key)) {
			return fallback;
		}
		try {
			String value = o.get(key).getAsString();
			if (BLOCK_ID.matcher(value).matches()) {
				return value;
			}
		} catch (RuntimeException ignored) {
			// reported below
		}
		problems.add(FILE_NAME + ": \"" + key + "\" must be an id like \"" + fallback + "\"; using that.");
		return fallback;
	}

	private static String fmt(double d) {
		return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
	}
}
