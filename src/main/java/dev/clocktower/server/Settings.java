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
 * The server's {@code config/clocktower/settings.json}: where the circle of
 * cushions is, how big it is, and how fast the voting clock moves.
 *
 * <pre>{
 *   "circle": {"placed": true, "dimension": "minecraft:overworld", "x": 0.5, "y": 64, "z": 0.5,
 *              "radius": 0, "cushion": "minecraft:red_wool", "deadCushion": "minecraft:gray_wool"},
 *   "vote": {"secondsPerPlayer": 1.0, "countdownSeconds": 3},
 *   "day": {"discussionMinutes": 5, "nominationMinutes": 5},
 *   "execution": {"animation": true}
 * }</pre>
 *
 * <p>{@code radius} 0 means "fit the number of players". {@code y} is the floor
 * the cushions sit on. Day times are in minutes; 0 means no time limit. Wrong values are replaced by the defaults and reported.
 */
public record Settings(Circle circle, Vote vote, Day day, boolean executionAnimation) {
	public static final String FILE_NAME = "settings.json";
	private static final Pattern BLOCK_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Where the circle is. Not placed until the Storyteller builds it. */
	public record Circle(boolean placed, String dimension, double x, double y, double z, double radius,
	                     String cushion, String deadCushion) {
		/** The radius used for this many seats: the configured one, or one that fits them. */
		public double radiusFor(int seats) {
			if (radius > 0) {
				return radius;
			}
			return Math.max(3.0, seats * 1.4 / (2 * Math.PI) + 1.5);
		}

		public Circle at(String newDimension, double newX, double newY, double newZ) {
			return new Circle(true, newDimension, newX, newY, newZ, radius, cushion, deadCushion);
		}
	}

	/** How the voting clock moves. */
	public record Vote(double secondsPerPlayer, int countdownSeconds) {
		public int ticksPerPlayer() {
			return (int) Math.round(secondsPerPlayer * 20);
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
			new Vote(1.0, 3), new Day(5, 5), true);
	}

	public Settings withCircle(Circle newCircle) {
		return new Settings(newCircle, vote, day, executionAnimation);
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
		Circle dc = d.circle();
		Circle circle = new Circle(
			bool(c, "placed", dc.placed()),
			block(c, "dimension", dc.dimension(), problems),
			number(c, "x", dc.x(), -3.0e7, 3.0e7, problems),
			number(c, "y", dc.y(), -2048, 2048, problems),
			number(c, "z", dc.z(), -3.0e7, 3.0e7, problems),
			number(c, "radius", dc.radius(), 0, 64, problems),
			block(c, "cushion", dc.cushion(), problems),
			block(c, "deadCushion", dc.deadCushion(), problems));
		Vote vote = new Vote(
			number(v, "secondsPerPlayer", d.vote().secondsPerPlayer(), 0.25, 10, problems),
			(int) number(v, "countdownSeconds", d.vote().countdownSeconds(), 0, 10, problems));
		Day day = new Day(
			number(dy, "discussionMinutes", d.day().discussionMinutes(), 0, 60, problems),
			number(dy, "nominationMinutes", d.day().nominationMinutes(), 0, 60, problems));
		return new Settings(circle, vote, day, bool(e, "animation", d.executionAnimation()));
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
		root.add("circle", c);
		JsonObject v = new JsonObject();
		v.addProperty("secondsPerPlayer", vote.secondsPerPlayer());
		v.addProperty("countdownSeconds", vote.countdownSeconds());
		root.add("vote", v);
		JsonObject dy = new JsonObject();
		dy.addProperty("discussionMinutes", day.discussionMinutes());
		dy.addProperty("nominationMinutes", day.nominationMinutes());
		root.add("day", dy);
		JsonObject e = new JsonObject();
		e.addProperty("animation", executionAnimation);
		root.add("execution", e);
		return GSON.toJson(root);
	}

	// ------------------------------------------------------------ fields

	private static JsonObject object(JsonObject root, String key) {
		return root.get(key) instanceof JsonObject o ? o : new JsonObject();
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
