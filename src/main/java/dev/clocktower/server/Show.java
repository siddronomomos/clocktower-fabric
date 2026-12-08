package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A show the stage plays at the circle: an {@link Execution} at its centre, a {@link NightDeath} or a {@link Revival}
 * at the player's seat, the {@link Ending} of the game all round it. Each of them is written with what is here: where
 * things are and when they happen, the figures and the props, and the cameras everyone watches from. The server does
 * its part with commands and vanilla entities: it puts the props and figures in place, moves them about, and makes
 * the sounds and particles. The <em>acting</em> is the animation pack's (resourcepack/clocktower-animations, with
 * Entity Model Features and Entity Texture Features): how the executioner swings, how the condemned kneels and loses
 * their head, how wings beat. Without the pack the shows still run, but the figures stand stiff and a beheaded body
 * keeps its head.
 *
 * <p><b>The player's stand-in.</b> While a show is about a player, that player is put in spectator mode a few
 * steps away, looking at it, and a <em>mannequin with their skin</em> takes their place: it is the stand-in that is
 * beheaded, burnt, flattened or struck down, so everyone (the player too) sees it happen. When the show ends the
 * stand-in is removed, the player gets their game mode back and is sat on their cushion again. An offline player's
 * stand-in still plays its part.
 *
 * <p><b>Figures and clips.</b> Every figure is a <em>body model</em>: the executioner, the reaper and the angel are
 * mannequins too, in skins of the mod's own, and a player's soul is their own body model again. (Only the crows are
 * not: they are parrots.) A figure's name picks its <em>clip</em> in the pack: an animation that plays by itself on
 * every player's computer from the moment the figure appears, so it is smooth however busy the server is. The
 * stand-in of an execution has a clip too ("ct.body.axe.dies" ...). The clips keep the times in the shows' classes (a
 * test checks the pack against them). See docs/ANIMATIONS.md.
 */
class Show {
	/** No turn at all, as a quaternion. */
	static final String NO_ROTATION = "[0f,0f,0f,1f]";

	/** Entity data that draws a display fully lit, wherever it stands; and as in the open sky (what waits under a floor). */
	static final String LIT = ",brightness:{sky:15,block:15}";
	static final String SKY_LIGHT = ",brightness:{sky:15,block:0}";

	final CircleStage stage;
	/** How many ticks from now the show begins: every tick given to {@link #at} counts from there. */
	private final int startsAt;
	/**
	 * How far the show's whole scene is turned about the middle of the circle from the way it is written (a yaw, in
	 * degrees). An execution's scene is written facing one way (the condemned looks south, or east), and is turned so
	 * that its best side faces the camera ({@link Execution#play}). Nothing else is turned.
	 */
	double turned;

	Show(CircleStage stage, int startsAt) {
		this.stage = stage;
		this.startsAt = startsAt;
	}

	// ================================================================ when and where

	Settings.Circle circle() {
		return stage.settings().circle();
	}

	String in() {
		return stage.in();
	}

	void at(int tick, String... commands) {
		stage.schedule(startsAt + tick, List.of(commands));
	}

	void at(int tick, List<String> commands) {
		stage.schedule(startsAt + tick, commands);
	}

	/** The centre of the circle, {@code up} blocks above the floor, as "x y z". */
	String centre(double up) {
		Settings.Circle c = circle();
		return xyz(c.x(), c.y() + up, c.z());
	}

	/** "x y z" for a point of the show being staged: turned about the middle of the circle with the rest of its scene. */
	String xyz(double x, double y, double z) {
		if (turned == 0) {
			return num(x) + " " + num(y) + " " + num(z);
		}
		double[] p = turnedXz(x, z);
		return num(p[0]) + " " + num(y) + " " + num(p[1]);
	}

	String xyz(double[] p) {
		return xyz(p[0], p[1], p[2]);
	}

	/** Where (x, z) is once the scene is turned. */
	double[] turnedXz(double x, double z) {
		if (turned == 0) {
			return new double[] {x, z};
		}
		Settings.Circle c = circle();
		double a = Math.toRadians(turned);
		double dx = x - c.x();
		double dz = z - c.z();
		return new double[] {c.x() + dx * Math.cos(a) - dz * Math.sin(a), c.z() + dx * Math.sin(a) + dz * Math.cos(a)};
	}

	/** A direction of the scene being staged (east and south, as the scene is written), turned with it. */
	double[] turnedWay(double dx, double dz) {
		double a = Math.toRadians(turned);
		return new double[] {dx * Math.cos(a) - dz * Math.sin(a), dx * Math.sin(a) + dz * Math.cos(a)};
	}

	/** A yaw of the scene being staged, turned with it. */
	float yaw(double written) {
		return turned == 0 ? (float) written : (float) ((((written + turned) % 360) + 360) % 360);
	}

	/** Entity data that turns a display with the scene it belongs to (nothing while no scene is turned). */
	String turnedDisplay() {
		return turned == 0 ? "" : "Rotation:[" + num(yaw(0)) + "f,0f],";
	}

	static String num(double value) {
		return CircleStage.num(value);
	}

	/** A small distance to a tenth of a millimetre: a token's pictures are centred finer than a prop is placed. */
	static String exact(double value) {
		String text = String.format(Locale.ROOT, "%.4f", Math.abs(value) < 5e-5 ? 0 : value).replaceAll("0+$", "");
		return text.endsWith(".") ? text + "0" : text;
	}

	/** Entity tags as SNBT list items: Clocktower's own tag first. */
	static String tags(String... tags) {
		StringBuilder out = new StringBuilder("\"" + CircleStage.TAG + "\"");
		for (String tag : tags) {
			out.append(",\"").append(tag).append('"');
		}
		return out.toString();
	}

	/** "As the one entity with this tag, if it's there": commands after it do nothing, quietly, once it's gone. */
	static String only(String tag) {
		return "execute as @e[tag=" + tag + ",limit=1] run ";
	}

	/** Where a seat is, and which way is "out" (away from the centre), to place things around it. */
	record Spot(double x, double y, double z, double ox, double oz) {
		/** A point {@code out} blocks further out than the seat (negative: towards the centre), {@code side} to its right. */
		String at(double out, double side, double up) {
			return num(x + ox * out - oz * side) + " " + num(y + up) + " " + num(z + oz * out + ox * side);
		}

		double[] point(double out, double side, double up) {
			return new double[] {x + ox * out - oz * side, y + up, z + oz * out + ox * side};
		}

		/** The yaw that faces the centre from the seat. */
		float facingIn() {
			return CircleStage.yawToward(-ox, -oz);
		}
	}

	Spot spot(SeatView seat) {
		Settings.Circle c = circle();
		int index = stage.seatIndex(seat.seatId());
		if (!c.placed() || !stage.built() || index < 0) {
			return null;
		}
		double[] p = stage.seatPlace(index, stage.seatCount());
		double dx = p[0] - c.x();
		double dz = p[2] - c.z();
		double length = Math.hypot(dx, dz);
		return new Spot(p[0], p[1], p[2], length < 1e-6 ? 0 : dx / length, length < 1e-6 ? 1 : dz / length);
	}

	static String seatOf(SeatView seat) {
		return "@e[type=minecraft:cushion,tag=ct_seat,tag=ct_s" + seat.seatId() + ",limit=1]";
	}

	// ================================================================ a show about one player

	/**
	 * Everyone watches the show from its camera until {@code ends}, as spectators, a stand-in in each of their seats.
	 * The seat the show is about keeps its look until {@code keepsLook}: when its player is seen to die, or to sit
	 * there alive again. What puts that seat's own player at the camera.
	 */
	List<String> watched(SeatView seat, Camera camera, int ends, int keepsLook) {
		stage.audience(startsAt, startsAt + ends, seat.seatId(), watcher -> toCamera(watcher, camera));
		stage.holdLook(seat.seatId(), startsAt + keepsLook);
		return toCamera(seat, camera);
	}

	/**
	 * The show is over at {@code end}: everything with its tag goes, the voting clock and the label over the seat are
	 * back, and a tick later the player gets their game mode back and is sat on their cushion again. Until then nothing
	 * else seats them (they are watching as a spectator).
	 */
	void over(int end, String props, SeatView seat) {
		at(end, clearAway(props));
		at(end, clock(true));
		at(end, seatLabel(seat, true));
		if (seat.player() != null) {
			stage.seatAfter(startsAt + end + 1, seat);
		}
	}

	/** Shows or hides the label over a seat (its player's name): hidden while a show about them plays, where it would be in the way. */
	static String seatLabel(SeatView seat, boolean shown) {
		return "execute as @e[tag=ct_label,tag=ct_s" + seat.seatId() + "] run data merge entity @s {view_range:" + (shown ? "1f" : "0f") + "}";
	}

	/** The parts of the voting clock at the centre of the circle: its two hands, its hub and the text over it. */
	static final String[] CLOCK = {"ct_hand", "ct_hour", "ct_hub", "ct_centre"};

	/**
	 * Shows or hides the voting clock. Hidden, it stays where it is and still turns; it just isn't drawn, so nothing
	 * pokes through the guillotine or lies on what the anvil leaves.
	 */
	static List<String> clock(boolean shown) {
		List<String> out = new ArrayList<>();
		for (String part : CLOCK) {
			out.add("execute as @e[tag=" + part + "] run data merge entity @s {view_range:" + (shown ? "1f" : "0f") + "}");
		}
		return out;
	}

	// ================================================================ figures

	/**
	 * The player's stand-in: a mannequin with their skin. Players can't hurt or push it, so nobody ends the show
	 * early with their fists; only the show strikes it (see {@link #hurt}). Nothing drops when it dies. With a
	 * {@code clip}, that is its name (never shown), and the animation pack makes it act that part.
	 */
	String standIn(String pos, float yaw, SeatView seat, String clip, String... tags) {
		return standInPosed("", pos, yaw, seat, clip, tags);
	}

	/** A stand-in that lies down from the moment it appears: in the pose "swimming" (face down) or "sleeping" (on its back). */
	String standInLying(String pose, String pos, float yaw, SeatView seat, String clip, String... tags) {
		return standInPosed("pose:\"" + pose + "\",", pos, yaw, seat, clip, tags);
	}

	private String standInPosed(String posed, String pos, float yaw, SeatView seat, String clip, String... tags) {
		boolean known = knownName(seat.name());
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(tags) + "]," + (known ? "profile:{name:\"" + seat.name() + "\"}," : "")
			+ (clip != null ? "CustomName:\"" + clip + "\"," : "")
			+ "hide_description:1b," + posed + "immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Rotation:[" + num(yaw(yaw)) + "f,0f]}";
	}

	/**
	 * A figure of the shows: a mannequin, which Minecraft draws with the player model, in one of the mod's own skins
	 * (the executioner, the reaper, the angel). Its name is its clip: the animation pack makes it act that part.
	 * Players can't hurt or push it. {@code item}: what it holds in its right hand, or null.
	 */
	String figure(String pos, float yaw, String skin, String clip, String item, String... tags) {
		return in() + "summon minecraft:mannequin " + pos + " {Tags:[" + tags(tags) + "],profile:{texture:\"clocktower:entity/figure/" + skin
			+ "\",model:\"wide\"},CustomName:\"" + clip + "\",hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Rotation:["
			+ num(yaw(yaw)) + "f,0f]" + (item == null ? "" : ",equipment:{mainhand:" + item + "}") + "}";
	}

	private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

	/** A name Minecraft can look a skin up for; anything else gets the default skin. */
	static boolean knownName(String name) {
		return name != null && PLAYER_NAME.matcher(name).matches();
	}

	/** A body's size when it hides inside another (Minecraft's least is 1/16): a figure an eighth of a block tall. */
	static final double TINY = 0.07;

	/**
	 * A figure moved a step a tick ({@link #nudge}) is drawn about this many ticks behind where it is; displays that
	 * {@link #glide} beside it start this much later, to stay with it.
	 */
	static final int BODY_LAG = 2;

	/** Moves a figure up or down a little (body models can't glide like display entities). */
	static String nudge(String tag, double dy) {
		return "execute as @e[tag=" + tag + ",limit=1] at @s run tp @s ~ ~" + num(dy) + " ~";
	}

	/**
	 * Moves a figure up or down by {@code dy} over {@code ticks}: a step every tick, small at first and at the end, so
	 * it sets off and arrives gently. (Each player's game fills in between the steps, so it floats.)
	 */
	void drift(int tick, String tag, double dy, int ticks) {
		double done = 0;
		for (int i = 1; i <= ticks; i++) {
			double part = (double) i / ticks;
			double target = Math.round(dy * part * part * (3 - 2 * part) * 1000) / 1000.0;
			if (Math.abs(target - done) > 1e-9) {
				at(tick + i - 1, nudge(tag, target - done));
			}
			done = target;
		}
	}

	/** Sets a stand-in's pose: "standing", "crouching", or "swimming" (which lays it face down). */
	static String pose(String tag, String pose) {
		return only(tag) + "data merge entity @s {pose:\"" + pose + "\"}";
	}

	/**
	 * The stand-in is struck: it flashes red. The stand-in is invulnerable, so this uses the one kind of damage that
	 * still reaches it.
	 */
	static String hurt(String tag) {
		return only(tag) + "damage @s 1 minecraft:out_of_world";
	}

	/** A figure on its way out of the world carries this tag for the few ticks until it is gone. */
	static final String LEAVING = "ct_leaving";
	/**
	 * How long after a figure is whisked away it is killed. A player's game takes a few ticks to move a figure, and a
	 * dying one is drawn red: killed any sooner, it would flash red where it stood.
	 */
	static final int GONE_AFTER = 6;

	/** What takes the figures with a tag out of sight at once: too small to see, and far overhead. */
	static List<String> whiskAway(String tag) {
		String who = "execute as @e[tag=" + tag + ",tag=!" + LEAVING + "] ";
		return List.of(who + "run ride @s dismount",
			who + "run attribute @s minecraft:scale base set " + num(TINY),
			who + "at @s run tp @s ~ ~300 ~",
			who + "run tag @s add " + LEAVING);
	}

	/**
	 * What clears a show away: everything with its tag goes. Whichever of its figures was whisked away a moment ago is
	 * ended at once, where it is (out of sight): simply killed, a figure takes a second to die, and is still there
	 * meanwhile.
	 */
	static List<String> clearAway(String tag) {
		return List.of("execute as @e[tag=" + tag + ",tag=" + LEAVING + "] run data merge entity @s {DeathTime:19s}", "kill @e[tag=" + tag + "]");
	}

	/** What ends the figures that were whisked away: they die at once, unseen (their dying is set to its last moment). */
	static List<String> endWhisked(String tag) {
		String gone = "@e[tag=" + tag + ",tag=" + LEAVING + "]";
		return List.of("execute as " + gone + " run data merge entity @s {DeathTime:19s}", "kill " + gone);
	}

	/**
	 * Removes figures without a death scene: at once they are too small to see and far overhead, so nobody sees them
	 * turn red, fall over and puff into smoke; they die there a few ticks later.
	 */
	void vanish(int tick, String tag) {
		at(tick, whiskAway(tag));
		at(tick + GONE_AFTER, endWhisked(tag));
	}

	// ================================================================ the audience and its camera

	/**
	 * A show's camera: where the eyes of everyone who watches it are put, and what they look at. Each show is staged for
	 * its camera, close by and in front of it at about eye level, and everybody sees it from there: nobody watches the
	 * back of it from across the circle, or over the back of their own chair. (They are spectators: free to fly off and
	 * look from anywhere else. The mod doesn't draw the other spectators who share the camera with them.)
	 */
	record Camera(double[] eye, double[] lookAt) {
	}

	/** A spectator's eyes are this far above their feet. */
	static final double EYE = 1.62;
	/**
	 * "tp ... facing" turns someone to look at a point from wherever the command is anchored, and that is their feet
	 * unless the command says otherwise: they would look over the point, 1.62 blocks too high. From their eyes, they
	 * look at it.
	 */
	static final String LOOK_FROM_EYES = "anchored eyes ";
	/** Whoever the mod has made a spectator for a show carries one of these tags (the game mode they get back). */
	static final String FOR_A_SHOW = "unless entity @s[tag=!ct_gm_survival,tag=!ct_gm_adventure,tag=!ct_gm_creative] ";

	/** The game modes a player may be in before a show, remembered with a tag while they watch it as a spectator. */
	private static final String[] GAME_MODES = {"survival", "adventure", "creative"};

	/**
	 * Puts a player at a show's camera: in spectator mode (their game mode is remembered with a tag, so
	 * {@link #fromSpectator} can give it back), their eyes where the camera is, looking at what it looks at. Someone who
	 * is a spectator of their own accord, and not for a show, is left where they are. Nothing for an offline player.
	 */
	List<String> toCamera(SeatView seat, Camera camera) {
		if (seat.player() == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>(toSpectator(seat));
		out.add(look(seat, camera));
		return out;
	}

	/** Makes a player a spectator for a show, remembering their game mode. */
	static List<String> toSpectator(SeatView seat) {
		String player = "execute as " + seat.player() + " ";
		List<String> out = new ArrayList<>();
		out.add(player + "unless entity @s[gamemode=spectator] run ride @s dismount");
		for (String mode : GAME_MODES) {
			out.add(player + "if entity @s[gamemode=" + mode + ",tag=!ct_gm_" + mode + "] run tag @s add ct_gm_" + mode);
		}
		out.add(player + "unless entity @s[gamemode=spectator] run gamemode spectator @s");
		return out;
	}

	/** Moves someone to a camera, if the mod made them a spectator for a show. */
	String look(SeatView seat, Camera camera) {
		double[] eye = camera.eye();
		double[] at = camera.lookAt();
		return "execute as " + seat.player() + " " + FOR_A_SHOW + "in " + circle().dimension() + " " + LOOK_FROM_EYES + "run tp @s "
			+ num(eye[0]) + " " + num(eye[1] - EYE) + " " + num(eye[2]) + " facing " + num(at[0]) + " " + num(at[1]) + " " + num(at[2]);
	}

	/** A cut: at {@code tick}, everyone watching the show is moved to another camera. */
	void cut(int tick, Camera camera) {
		for (SeatView seat : stage.playersSeated()) {
			at(tick, look(seat, camera));
		}
	}

	/** Gives a player back the game mode they had before the show. Does nothing for anyone who wasn't in one. */
	static List<String> fromSpectator(UUID id) {
		String player = "execute as " + id + " ";
		List<String> out = new ArrayList<>();
		for (String mode : GAME_MODES) {
			out.add(player + "if entity @s[tag=ct_gm_" + mode + "] run gamemode " + mode + " @s");
			out.add(player + "if entity @s[tag=ct_gm_" + mode + "] run tag @s remove ct_gm_" + mode);
		}
		return out;
	}

	/** The stand-ins that sit in the others' seats while they watch a show. */
	static final String BODY_WATCH = "ct.body.watch";

	/** Every stand-in of an audience carries this tag. */
	static final String STAND_IN = "ct_standin";

	/**
	 * The stand-in that sits in a seat while its player watches a show: their own body model, on their cushion, watching
	 * uneasily (the pack's doing).
	 */
	List<String> standInFor(SeatView seat) {
		Spot s = spot(seat);
		if (s == null) {
			return List.of();
		}
		String tag = CircleStage.standInTag(seat.seatId());
		return List.of(standIn(s.at(0, 0, CircleStage.CUSHION_HEIGHT), s.facingIn(), seat, BODY_WATCH, STAND_IN, tag),
			"ride @e[tag=" + tag + ",limit=1] mount " + seatOf(seat));
	}

	// ================================================================ props

	/** A block display: placed at (x, y, z), its block shifted and scaled inside it. {@code extra} is more entity data, starting with a comma. */
	String prop(double x, double y, double z, String block, double tx, double ty, double tz,
			double sx, double sy, double sz, int teleportTicks, String extra, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "teleport_duration:" + teleportTicks
			+ ",block_state:" + block + ",transformation:" + transform(tx, ty, tz, NO_ROTATION, sx, sy, sz) + extra + "}";
	}

	/** A block display placed at (x, y, z), its block put inside it by a whole transformation (turned, say). */
	String prop(double x, double y, double z, String block, String transformation, int teleportTicks, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "teleport_duration:" + teleportTicks
			+ ",block_state:" + block + ",transformation:" + transformation + "}";
	}

	/** A turn, as a quaternion (x, y, z, w): how a display is turned about its own axes. */
	record Quat(double x, double y, double z, double w) {
		static final Quat NONE = new Quat(0, 0, 0, 1);

		/** A turn about the display's own x axis (to its right, as seen from the middle of the circle), in degrees. */
		static Quat aboutX(double degrees) {
			double half = Math.toRadians(degrees) / 2;
			return new Quat(Math.sin(half), 0, 0, Math.cos(half));
		}

		/** A turn about any axis (x, y, z), in degrees. */
		static Quat about(double x, double y, double z, double degrees) {
			double half = Math.toRadians(degrees) / 2;
			double s = Math.sin(half) / Math.sqrt(x * x + y * y + z * z);
			return new Quat(x * s, y * s, z * s, Math.cos(half));
		}

		/** A turn about the display's own z axis (towards the middle of the circle), in degrees. */
		static Quat aboutZ(double degrees) {
			double half = Math.toRadians(degrees) / 2;
			return new Quat(0, 0, Math.sin(half), Math.cos(half));
		}

		/** This turn after {@code first}. */
		Quat times(Quat first) {
			return new Quat(w * first.x + x * first.w + y * first.z - z * first.y,
				w * first.y - x * first.z + y * first.w + z * first.x,
				w * first.z + x * first.y - y * first.x + z * first.w,
				w * first.w - x * first.x - y * first.y - z * first.z);
		}

		double[] rotate(double[] v) {
			// v' = q v q*, written out.
			double tx = 2 * (y * v[2] - z * v[1]);
			double ty = 2 * (z * v[0] - x * v[2]);
			double tz = 2 * (x * v[1] - y * v[0]);
			return new double[] {v[0] + w * tx + (y * tz - z * ty), v[1] + w * ty + (z * tx - x * tz), v[2] + w * tz + (x * ty - y * tx)};
		}

		String snbt() {
			return "[" + String.format(Locale.ROOT, "%.5ff,%.5ff,%.5ff,%.5ff", x, y, z, w) + "]";
		}
	}

	/**
	 * A half turn about the upright axis. Minecraft draws an item display's model turned half round: every model of the
	 * mod's own is turned back, so that it stands as it was made (x east, z south, as a scene is written).
	 */
	private static final Quat HALF_TURN = new Quat(0, 1, 0, 0);
	/** A prop's model is drawn about its middle, which is this far over its floor. */
	static final double PROP_MIDDLE = 1.5;
	/** How a prop stands on its display, as it was made. */
	static final String STANDING = shape(0, PROP_MIDDLE, 0, Quat.NONE, 1, 1, 1);

	/** The shape of one of the mod's own models: where its middle is from its display, how it is turned, and how much bigger it is. */
	static String shape(double tx, double ty, double tz, Quat turn, double sx, double sy, double sz) {
		return "{left_rotation:" + turn.times(HALF_TURN).snbt() + ",right_rotation:[0f,0f,0f,1f],translation:[" + num(tx) + "f," + num(ty) + "f," + num(tz)
			+ "f],scale:[" + num(sx) + "f," + num(sy) + "f," + num(sz) + "f]}";
	}

	/** The item that shows one of the mod's own models ({@code clocktower:show_<name>}). */
	static String modelItem(String name) {
		return "{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"clocktower:show_" + name + "\"}}";
	}

	/** A prop of the mod's own making, standing with the middle of its floor at (x, y, z). */
	String model(String name, double x, double y, double z, int teleportTicks, String... tags) {
		return model(name, x, y, z, STANDING, teleportTicks, tags);
	}

	/** One of the mod's own models, by a display at (x, y, z), in a shape (see {@link #shape}). */
	String model(String name, double x, double y, double z, String shaped, int teleportTicks, String... tags) {
		return modelLit("", name, x, y, z, shaped, teleportTicks, tags);
	}

	/** As above, in a light of its own: {@link #SKY_LIGHT} for earth that waits under a floor, {@link #LIT} for what glows. */
	String modelLit(String light, String name, double x, double y, double z, String shaped, int teleportTicks, String... tags) {
		return in() + "summon minecraft:item_display " + xyz(x, y, z) + " {Tags:[" + tags(tags) + "]," + turnedDisplay() + "teleport_duration:" + teleportTicks
			+ ",item:" + modelItem(name) + ",transformation:" + shaped + light + "}";
	}

	static String transform(double tx, double ty, double tz, String rotation, double sx, double sy, double sz) {
		return "{left_rotation:" + rotation + ",right_rotation:[0f,0f,0f,1f],translation:[" + num(tx) + "f," + num(ty) + "f," + num(tz)
			+ "f],scale:[" + num(sx) + "f," + num(sy) + "f," + num(sz) + "f]}";
	}

	/** A turn about the display's own z axis (the way it faces), as a quaternion. */
	static String aboutZ(double degrees) {
		double half = Math.toRadians(degrees) / 2;
		return "[0f,0f," + String.format(Locale.ROOT, "%.5f", Math.sin(half)) + "f," + String.format(Locale.ROOT, "%.5f", Math.cos(half)) + "f]";
	}

	/** Changes a display's shape smoothly over {@code ticks}. */
	static String reshape(String tag, int ticks, String transformation) {
		return "execute as @e[tag=" + tag + "] run data merge entity @s {start_interpolation:0,interpolation_duration:" + ticks
			+ ",transformation:" + transformation + "}";
	}

	/**
	 * Moves every display with a tag up or down, gliding over {@code ticks}, starting at {@code tick} (2 or later).
	 * How long the glide takes is set a tick before the move: a client only uses it for moves it hears of afterwards,
	 * so setting both at once would make this move glide for as long as the one before it.
	 */
	void glide(int tick, String tag, double dy, int ticks) {
		at(tick - 1, "execute as @e[tag=" + tag + "] run data merge entity @s {teleport_duration:" + ticks + "}");
		at(tick, "execute as @e[tag=" + tag + "] at @s run tp @s ~ ~" + num(dy) + " ~");
	}

	/** The tag of a prop drawn in the open sky's light while it is under the floor (see {@link #outOfTheFloor}). */
	static final String SKY_LIT = "ct_skylit";

	/**
	 * Draws the props with this tag in the open sky's light from {@code tick}: a display is drawn in the light of the
	 * block it is in, so one under the floor would be drawn black. Props that glow keep their own light.
	 */
	private void inSkyLight(int tick, String tag) {
		at(tick, "execute as @e[tag=" + tag + "] unless data entity @s brightness run tag @s add " + SKY_LIT,
			"execute as @e[tag=" + tag + ",tag=" + SKY_LIT + "] run data merge entity @s {brightness:{sky:15,block:0}}");
	}

	/**
	 * Props summoned under the floor at {@code spawn} come up out of it by {@code dy}, gliding from {@code tick} for
	 * {@code ticks}: drawn in the open sky's light while they are under it (as the floor around them is: not black), and
	 * in their own light once they are up.
	 */
	void outOfTheFloor(int spawn, int tick, String tag, double dy, int ticks) {
		inSkyLight(spawn, tag);
		glide(tick, tag, dy, ticks);
		at(tick + ticks + 1, "execute as @e[tag=" + tag + ",tag=" + SKY_LIT + "] run data remove entity @s brightness");
	}

	/** Props go down into the floor by {@code dy} (negative), drawn in the open sky's light as they go. */
	void intoTheFloor(int tick, String tag, double dy, int ticks) {
		inSkyLight(tick - 1, tag);
		glide(tick, tag, dy, ticks);
	}

	/**
	 * Figures come up out of the floor by {@code dy} over {@code ticks} from tick 2, standing on the props that bring
	 * them (summoned under it at the start): the figures a step a tick, the props gliding {@link #BODY_LAG} ticks after
	 * them, to stay with them.
	 */
	void riseWith(List<String> figures, double dy, int ticks, String... props) {
		for (int i = 0; i < ticks; i++) {
			for (String figure : figures) {
				at(2 + i, nudge(figure, dy / ticks));
			}
		}
		for (String prop : props) {
			outOfTheFloor(0, 2 + BODY_LAG, prop, dy, ticks);
		}
	}

	/**
	 * Props sink back into the floor by {@code dy} (negative) over {@code ticks}, and take the figures standing on them
	 * along: the figures a step a tick from {@code tick}, the props gliding {@link #BODY_LAG} ticks after them.
	 */
	void sinkWith(int tick, List<String> figures, double dy, int ticks, String... props) {
		for (int i = 0; i < ticks; i++) {
			for (String figure : figures) {
				at(tick + i, nudge(figure, dy / ticks));
			}
		}
		for (String prop : props) {
			intoTheFloor(tick + BODY_LAG, prop, dy, ticks);
		}
	}

	/** A spray of blood. */
	String blood(String pos, int count) {
		return in() + "particle minecraft:dust{color:[0.62,0.02,0.02],scale:1.3} " + pos + " 0.25 0.2 0.25 0.02 " + count + " force";
	}

	String gore(String pos, int count) {
		return in() + "particle minecraft:block{block_state:\"minecraft:redstone_block\"} " + pos + " 0.2 0.15 0.2 0.1 " + count + " force";
	}

	/** Sparks along a line, a step a tick: something flying from one place to another. */
	void streak(int tick, double[] from, double[] to, int ticks, String particle, int each) {
		for (int i = 0; i <= ticks; i++) {
			double part = (double) i / ticks;
			at(tick + i, in() + "particle minecraft:" + particle + " " + xyz(from[0] + (to[0] - from[0]) * part, from[1] + (to[1] - from[1]) * part,
				from[2] + (to[2] - from[2]) * part) + " 0.04 0.04 0.04 0.01 " + each + " force");
		}
	}

	/**
	 * A pool of blood that spreads over the floor to {@code size} blocks across, with these tags; the last is the pool's
	 * own. (The puddle's picture is two blocks across, and the puddle a little less.)
	 */
	void pool(int tick, double x, double y, double z, double size, int ticks, String... tags) {
		at(tick, model("blood", x, y + 0.012, z, shape(0, 0, 0, Quat.NONE, 0.1, 1, 0.1), 0, tags));
		at(tick + 2, reshape(tags[tags.length - 1], ticks, shape(0, 0, 0, Quat.NONE, size / 1.8, 1, size / 1.8)));
	}

	List<String> totem() {
		return List.of(in() + "particle minecraft:totem_of_undying " + centre(1) + " 0.3 0.7 0.3 0.2 60 force",
			in() + "playsound minecraft:item.totem.use master @a " + centre(0) + " 1.5 1");
	}
}
