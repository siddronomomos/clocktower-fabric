package dev.clocktower.server;

import dev.clocktower.core.EndingSeen;
import dev.clocktower.server.CircleStage.Playing;
import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The end of the game, all round the circle. The grimoire (a {@link GrimoireBook}) comes up out of the floor in the
 * middle and falls open, and a token flies out of it to each seat ({@link #revealBegins}); the Storyteller shows each
 * player's character at their seat ({@link #reveal}), and who won ({@link #gameOver}), in whatever order; and when all
 * of it has been shown, everyone takes their bow. The stage keeps one of these: it remembers what has been shown of
 * the ending until the game is closed ({@link #forget}).
 */
final class Ending extends Show {
	/** What the end of the game puts in the world: a token over each seat, the winner over the centre, and what each reveal adds. */
	static final String ENDING = "ct_ending";

	/** The figures of the revealed glow in their side's colour: a glow takes the colour of its team. */
	private static final String GOOD_TEAM = "ct_good";
	private static final String EVIL_TEAM = "ct_evil";

	/** How long "The game has ended" stays on everyone's screen, and who won: less than other words, for what they would hide. */
	static final int OVER_WORDS = 34;
	static final int RESULT_WORDS = 44;

	/**
	 * The book comes up out of the floor as the words on everyone's screen go ({@link #OVER_WORDS}), shut; it has risen
	 * {@link GrimoireBook#BOOK_RISE} later, and falls open at {@link #BOOK_OPENS}, which takes
	 * {@link GrimoireBook#BOOK_OPEN_TICKS}.
	 */
	static final int BOOK_FROM = 48;
	static final int BOOK_OPENS = BOOK_FROM + GrimoireBook.BOOK_RISE + 8;

	/** The tokens fly out of the open book from this tick on, one every {@link #TOKEN_EVERY}; each is {@link #TOKEN_FLIGHT} on its way. */
	static final int TOKENS_FROM = BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS + 8;
	static final int TOKEN_EVERY = 4;
	static final int TOKEN_FLIGHT = 10;

	/**
	 * A reveal, in ticks. The light lands on the seat {@link #REVEAL_LAND} after it begins; the figure that gets up
	 * then acts its character out on three beats, is back at rest, and shows its side: the animation pack's clips keep
	 * these times, counted from when the figure appears.
	 */
	static final int REVEAL_LAND = 10;
	static final int EMOTE_FROM = 6;
	static final int BEAT_1 = 14;
	static final int BEAT_2 = 26;
	static final int BEAT_3 = 38;
	static final int EMOTE_TO = 50;
	static final int ALIGN_FROM = 56;
	static final int ALIGN_PEAK = 66;
	static final int ALIGN_TO = 86;

	/** The light has gone back up. The figure, its token and the names stay until the game is closed. */
	static final int REVEAL_TICKS = REVEAL_LAND + ALIGN_TO + 14;

	/**
	 * When the remaining players are revealed, each reveal starts this long after the one before: one at a time round
	 * the circle, as in the app, but slower. A figure's light lands, and it starts to act its character out, just as
	 * the one before finishes and shows its side: every emote has its moment.
	 */
	static final int REVEAL_EVERY = EMOTE_TO;

	/** When the {@code nth} reveal of a run begins (the first at once). */
	static int startsAt(int nth) {
		return nth * REVEAL_EVERY;
	}

	/**
	 * How a clip knows its figure's side: an evil figure is given {@link #EVIL_HEALTH}, and the pack's clips play the
	 * evil flourish for a figure with less health than {@link #EVIL_BELOW_HEALTH}. Nothing shows a figure's health.
	 */
	static final int GOOD_HEALTH = 20;
	static final int EVIL_HEALTH = 10;
	static final int EVIL_BELOW_HEALTH = 13;

	/**
	 * And what else its health says, once it is so: its side won or lost ({@link #HEALTH_WON} or {@link #HEALTH_LOST}
	 * less), and it is taking its bow ({@link #HEALTH_BOW} less still). The pack's clips react to the result no sooner
	 * than {@link #REACT_FROM} after the figure appeared, for {@link #REACT_TICKS} before they settle; a bow takes
	 * {@link #BOW_TICKS}.
	 */
	static final int HEALTH_WON = 1;
	static final int HEALTH_LOST = 2;
	static final int HEALTH_BOW = 3;
	static final int REACT_FROM = ALIGN_TO + 4;
	static final int REACT_TICKS = 60;
	static final int BOW_TICKS = 38;

	/**
	 * The result: {@link #ROCKETS} rockets, one every {@link #ROCKET_EVERY}, each {@link #ROCKET_RISE} going up; the
	 * revealed react {@link #RESULT_REACTS} after the winner's name appears; and it is all over by {@link #RESULT_TICKS}.
	 */
	static final int ROCKETS = 10;
	static final int ROCKET_EVERY = 11;
	static final int ROCKET_RISE = 7;
	static final int RESULT_REACTS = 24;
	static final int RESULT_TICKS = 8 + ROCKETS * ROCKET_EVERY + 16;

	/**
	 * The curtain call begins this long after the last thing shown is over. The figures bow {@link #CURTAIN_BOW} into
	 * it, as this many rockets go up at once, and the book begins to shut at {@link #CURTAIN_SHUT}. When the last
	 * thing shown is a reveal and everyone knows who won, the book is shut {@link #CURTAIN_OVER} after that reveal began.
	 */
	static final int CURTAIN_PAUSE = 14;
	static final int CURTAIN_ROCKETS = 8;
	static final int CURTAIN_BOW = 12;
	static final int CURTAIN_SHUT = CURTAIN_BOW + BOW_TICKS + 6;
	static final int CURTAIN_OVER = REVEAL_LAND + REACT_FROM + REACT_TICKS + CURTAIN_PAUSE + CURTAIN_SHUT + GrimoireBook.BOOK_OPEN_TICKS;

	/** The shut book stands for this long, and then sinks back into the floor (as fast as it rose). */
	static final int BOOK_SINKS_AFTER = 14;

	/** The grimoire itself, in the middle of the circle. */
	private final GrimoireBook book;

	Ending(CircleStage stage) {
		super(stage);
		book = new GrimoireBook(stage);
	}

	// ================================================================ the tokens over the seats

	/**
	 * A token floats over each seat, above its player's name: face down, its middle at {@link #TOKEN_HEIGHT}, until
	 * the player is revealed; then face up a little higher, over the character's name and the player's. Its size is
	 * its scale: a token's face is half a block across at 1. Turned over, it swells to {@link #TOKEN_POP} before it
	 * settles.
	 */
	static final double TOKEN_HEIGHT = 3.8;
	static final double TOKEN_SHOWN_HEIGHT = 4.35;
	static final double TOKEN_SIZE = 1.6;
	static final double TOKEN_POP = 4.0;
	static final double TOKEN_SHOWN = 2.0;

	/**
	 * The names under a token, from this high and this large: the player's (their stand-in shows no name), and over
	 * it, once it is shown, their character's. Not bold: small bold letters run together from across the circle.
	 */
	static final double NAMES_HEIGHT = 3.08;
	static final double NAMES_SIZE = 0.9;

	/** A character's name longer than this is written on two lines, so that neighbours' names stay apart. */
	static final int ROLE_NAME_LINE = 12;

	/** Every display of a seat's token (its two layers, and the names under it) carries this. */
	static final String SEAT_TOKEN = "ct_seat_token";

	/**
	 * Once the result is known, a revealed winner's token is this much higher and larger, and a loser's this much lower
	 * and smaller, and dull.
	 */
	static final double TOKEN_WON_UP = 0.3;
	static final double TOKEN_LOST_DOWN = 0.15;
	static final double TOKEN_WON = 1.15;
	static final double TOKEN_LOST = 0.85;
	private static final String TOKEN_DULL = "#77778a";

	/** A token's back is its face, darkened; its mark and its icon are drawn this far in front of the face (never in it). */
	private static final String TOKEN_BACK = "#4a4060";
	private static final double TOKEN_FRONT = 0.03;

	/** Edge on, a token is this wide (not nothing: a display can't be squeezed to nothing and come back). */
	private static final double TOKEN_EDGE = 0.03;

	/**
	 * A long name on two lines, broken at the space nearest its middle (as a command writes a line break); a short
	 * one, or one word, as it is.
	 */
	static String twoLines(String name) {
		if (name.length() <= ROLE_NAME_LINE) {
			return name;
		}
		int best = -1;
		for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1)) {
			if (best < 0 || Math.abs(i - name.length() / 2.0) < Math.abs(best - name.length() / 2.0)) {
				best = i;
			}
		}
		return best < 0 ? name : name.substring(0, best) + "\\n" + name.substring(best + 1);
	}

	/**
	 * The names under a token: the player's, and over it their character's once it is shown ({@code character} as a
	 * command writes it, in {@code colour}; null before it is shown).
	 */
	private static String namesText(SeatView seat, String character, String colour) {
		String player = "{text:\"" + CircleStage.escape(seat.name()) + "\",color:\"white\"}";
		return character == null ? player
			: "{text:\"\",extra:[{text:\"" + character + "\",color:\"" + colour + "\"},{text:\"\\n\"}," + player + "]}";
	}

	private static String tokenTag(SeatView seat) {
		return ENDING + "_s" + seat.seatId();
	}

	/**
	 * The shape of one of a token's two layers, the token as wide and as tall as this: the picture's drawing dead centre
	 * on the seat's spot (each picture is moved by what {@link Tokens} measured, which grows and shrinks with the
	 * token), the face flat on it and anything on the face just in front.
	 */
	private static String tokenShape(double wide, double tall, Tokens.Letter picture, boolean onFace) {
		return "{left_rotation:" + NO_ROTATION + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(picture.x() * wide) + "f," + exact(picture.y() * tall)
			+ "f," + num(onFace ? TOKEN_FRONT : 0) + "f],scale:[" + num(wide) + "f," + num(tall) + "f,1f]}";
	}

	/**
	 * One of a token's two layers: a letter of the mod's token font, floating at {@code where} and facing whoever looks.
	 * {@code moves} is how many ticks a move of it takes.
	 */
	private String tokenLayer(String where, Tokens.Letter picture, String colour, boolean onFace, int moves, String... tags) {
		return in() + "summon minecraft:text_display " + where + " {Tags:[" + tags(tags) + "],billboard:\"center\",background:0,"
			+ "brightness:{sky:15,block:15},teleport_duration:" + moves + ",transformation:" + tokenShape(TOKEN_EDGE, TOKEN_EDGE, picture, onFace)
			+ ",text:" + picture.written(colour) + "}";
	}

	/** Changes the shape of both of a token's layers, over {@code ticks}; {@code onIt} is the picture on its face now. */
	private List<String> tokenTo(String tag, int ticks, double wide, double tall, Tokens.Letter onIt) {
		return List.of(reshape(tag + "_face", ticks, tokenShape(wide, tall, Tokens.face(), false)),
			reshape(tag + "_icon", ticks, tokenShape(wide, tall, onIt, true)));
	}

	// ================================================================ what the ending remembers

	/** A player whose character has been shown: their seat, their side, and when their figure is on its feet (in the stage's ticks). */
	private record Revealed(SeatView seat, boolean good, long landsAt, Tokens.Letter sided) {
	}

	/** Who has been shown, by seat; how many seats have a token; and who won, once the Storyteller has shown it. */
	private final Map<Integer, Revealed> revealed = new LinkedHashMap<>();
	private int tokens;
	private Boolean goodWon;

	/** When the book lies open, and each token over its seat (by the stage's clock): what is shown waits for them. */
	private long bookOpen;
	private final Map<Integer, Long> tokenOut = new HashMap<>();

	/** How much of it the town may know by now ({@link Stage#endingSeen}): each part once it is shown, circle or not. */
	private EndingSeen seen = EndingSeen.NOTHING;
	/** Everyone watching it, once it has begun (null: nobody does, or there is no circle to watch it in). */
	private Playing watched;

	/** The last of what is being shown is over by then: the curtain call waits for it. */
	private long busyUntil;
	private boolean curtainCalled;

	/** The game is closed: nothing of its ending is remembered. */
	void forget() {
		revealed.clear();
		tokens = 0;
		goodWon = null;
		bookOpen = 0;
		tokenOut.clear();
		seen = EndingSeen.NOTHING;
		watched = null;
		busyUntil = 0;
		curtainCalled = false;
	}

	EndingSeen seen() {
		return seen;
	}

	/** What a figure's health says of it: its side, whether that side won (null: not known yet), and whether it bows. */
	static int health(boolean good, Boolean won, boolean bows) {
		return (good ? GOOD_HEALTH : EVIL_HEALTH) - (won == null ? 0 : won ? HEALTH_WON : HEALTH_LOST) - (bows ? HEALTH_BOW : 0);
	}

	private static String setHealth(String figure, int health) {
		return "execute as @e[tag=" + figure + "] run data merge entity @s {Health:" + health + "f}";
	}

	/**
	 * The result has reached a revealed player's token: a winner's rises and swells, with its side's sparks; a loser's
	 * sinks, shrinks and goes dull.
	 */
	private void tokenKnows(int tick, Revealed who) {
		Spot s = spot(who.seat());
		if (s == null) {
			return;
		}
		String tag = tokenTag(who.seat());
		boolean won = who.good() == goodWon;
		at(tick, "execute as @e[tag=" + tag + "_token] at @s run tp @s ~ ~" + num(won ? TOKEN_WON_UP : -TOKEN_LOST_DOWN) + " ~");
		double size = TOKEN_SHOWN * (won ? TOKEN_WON : TOKEN_LOST);
		at(tick, tokenTo(tag, 6, size, size, who.sided()));
		String top = s.at(0, 0, TOKEN_SHOWN_HEIGHT + (won ? TOKEN_WON_UP : -TOKEN_LOST_DOWN));
		if (won) {
			at(tick, in() + "particle minecraft:" + (who.good() ? "scrape" : "wax_on") + " " + top + " 0.35 0.35 0.35 6 18 force",
				in() + "playsound minecraft:block.amethyst_block.chime master @a " + top + " 1.6 " + (who.good() ? "1.4" : "0.7"));
		} else {
			at(tick, "execute as @e[tag=" + tag + "_face] run data merge entity @s {text:" + Tokens.face().written(TOKEN_DULL) + "}",
				"execute as @e[tag=" + tag + "_icon] run data merge entity @s {text:" + who.sided().written(TOKEN_DULL) + "}",
				in() + "particle minecraft:smoke " + top + " 0.25 0.25 0.25 0.01 10 force");
		}
	}

	// ================================================================ the game is over

	/**
	 * The game is over, and the grimoire is about to be opened. Everyone becomes a spectator, with a stand-in in each
	 * seat, until the game is closed; the clock goes; and the grimoire itself comes up out of the floor in the middle
	 * of the circle: a great book, shut, standing on its spine. It falls open, its pages alight, and out of it fly the
	 * tokens, one after another, each to its place over a seat, face down, above its player's name; then a glint runs
	 * round them twice. Who won isn't shown yet ({@link #gameOver}), and nobody's character is ({@link #reveal}): both
	 * are the Storyteller's to show. The {@code audience} read across their screens that the game has ended, circle or
	 * not.
	 */
	void revealBegins(List<SeatView> seats, Collection<UUID> audience) {
		forget();
		seen = EndingSeen.BEGUN;
		audience.forEach(id -> stage.title(id, "Grimoire reveal", "The game has ended", "gold", OVER_WORDS));
		Settings.Circle c = circle();
		if (!c.placed() || !stage.built()) {
			return;
		}
		// They watch from their own seats, looking over the book: at the figures across the circle, and the tokens over them.
		String lookAt = centre(AUDIENCE_LOOKS_AT);
		watched = stage.endingWatched(watcher -> toOwnSeat(watcher, lookAt));
		clockOutOfSight();
		List<String> start = new ArrayList<>();
		start.add("team add " + GOOD_TEAM);
		start.add("team modify " + GOOD_TEAM + " color blue");
		start.add("team add " + EVIL_TEAM);
		start.add("team modify " + EVIL_TEAM + " color red");
		start.add(in() + "playsound minecraft:block.bell.resonate master @a " + centre(0) + " 3 0.6");
		at(0, start);

		// The book comes up, shut, and falls open.
		book.rises(BOOK_FROM);
		book.opens(BOOK_OPENS);
		bookOpen = stage.now() + BOOK_OPENS + GrimoireBook.BOOK_OPEN_TICKS;

		// The tokens fly out of it, up and over to their seats, each a note higher than the one before.
		List<SeatView> placed = seats.stream().filter(seat -> spot(seat) != null).toList();
		int count = placed.size();
		tokens = count;
		double[] from = book.over(0.35);
		for (int i = 0; i < count; i++) {
			SeatView seat = placed.get(i);
			Spot s = spot(seat);
			String tag = tokenTag(seat);
			int leave = TOKENS_FROM + i * TOKEN_EVERY;
			int arrive = leave + TOKEN_FLIGHT;
			tokenOut.put(seat.seatId(), stage.now() + tokensSettled(i + 1));
			double pitch = 0.6 + 0.9 * i / Math.max(1, count - 1);
			double[] to = s.point(0, 0, TOKEN_HEIGHT);
			double[] top = {from[0] + (to[0] - from[0]) * 0.4, to[1] + 1.1, from[2] + (to[2] - from[2]) * 0.4};
			String here = xyz(from);
			at(leave, tokenLayer(here, Tokens.face(), TOKEN_BACK, false, TOKEN_FLIGHT / 2, ENDING, SEAT_TOKEN, tag, tag + "_token", tag + "_face"),
				tokenLayer(here, Tokens.mark(), null, true, TOKEN_FLIGHT / 2, ENDING, SEAT_TOKEN, tag, tag + "_token", tag + "_icon"),
				in() + "playsound minecraft:item.book.page_turn master @a " + here + " 1.5 " + num(0.8 + 0.6 * i / Math.max(1, count - 1)),
				in() + "particle minecraft:enchant " + xyz(book.over(0.9)) + " 0.3 0.3 0.3 0.8 12 force");
			at(leave + 1, "execute as @e[tag=" + tag + "_token] run tp @s " + xyz(top));
			at(leave + 1, tokenTo(tag, TOKEN_FLIGHT - 1, TOKEN_SIZE, TOKEN_SIZE, Tokens.mark()));
			at(leave + 1 + TOKEN_FLIGHT / 2, "execute as @e[tag=" + tag + "_token] run tp @s " + xyz(to));
			streak(leave + 1, from, top, TOKEN_FLIGHT / 2, "end_rod", 1);
			streak(leave + 1 + TOKEN_FLIGHT / 2, top, to, TOKEN_FLIGHT / 2, "end_rod", 1);
			// It is there: a chime, and under it whose it is (the stand-in in the seat shows no name).
			at(arrive + 1, "execute as @e[tag=" + tag + "_token] run data merge entity @s {teleport_duration:6}",
				in() + "playsound minecraft:block.note_block.chime master @a " + s.at(0, 0, TOKEN_HEIGHT) + " 1.5 " + num(pitch),
				in() + "particle minecraft:wax_off " + s.at(0, 0, TOKEN_HEIGHT) + " 0.25 0.25 0.25 4 8 force",
				in() + "summon minecraft:text_display " + s.at(0, 0, NAMES_HEIGHT) + " {Tags:[" + tags(ENDING, SEAT_TOKEN, tag, tag + "_name") + "],"
					+ "billboard:\"center\",shadow:1b,background:0,brightness:{sky:15,block:15},transformation:" + transform(0, 0, 0, NO_ROTATION, 0.2, 0.2, 0.2)
					+ ",text:" + namesText(seat, null, null) + "}");
			at(arrive + 2, reshape(tag + "_name", 5, transform(0, 0, 0, NO_ROTATION, NAMES_SIZE, NAMES_SIZE, NAMES_SIZE)));
			// The glint: twice round the circle, each token swelling as it passes.
			for (int lap = 0; lap < 2; lap++) {
				int glint = tokensSettled(count) + 4 + lap * (count * 2 + 14) + i * 2;
				at(glint, tokenTo(tag, 2, TOKEN_SIZE * 1.3, TOKEN_SIZE * 1.3, Tokens.mark()));
				at(glint, in() + "particle minecraft:end_rod " + s.at(0, 0, TOKEN_HEIGHT + 0.3) + " 0.2 0.2 0.2 0.02 4 force");
				at(glint + 2, tokenTo(tag, 4, TOKEN_SIZE, TOKEN_SIZE, Tokens.mark()));
			}
		}
		busyUntil = stage.now() + tokensSettled(count);
	}

	/** Every token is in its place over its seat, this long after the game is over. */
	static int tokensSettled(int seats) {
		return TOKENS_FROM + Math.max(0, seats - 1) * TOKEN_EVERY + TOKEN_FLIGHT + 8;
	}

	// ================================================================ who won

	/** Who won, as the app's banner says it: the side, and under it these words. */
	private static final String HAS_WON = "HAS WON!";

	private static String sideWord(boolean good) {
		return good ? "GOOD" : "EVIL";
	}

	/** The colour of a side's name on the banner: the app's blue for good, its orange-red for evil. */
	private static String sideColour(boolean good) {
		return good ? "#3C96FF" : "#F04A0A";
	}

	/** How high over the floor the winner's banner floats. */
	static final double BANNER_HEIGHT = 5.6;

	/** How large the banner's two lines are written: the side, and "HAS WON!" under it. */
	static final double BANNER_SIDE = 3.6;
	static final double BANNER_WON = 1.3;

	/**
	 * The Storyteller shows who won. Light shoots up out of the book, and the winner's name rises out of it with the
	 * light and grows over the middle of the circle; rockets go up all round and burst, in the winner's colours (for
	 * good with bells, for evil with thunder, and the book's pages turn red). Everyone who has been revealed reacts:
	 * the winners' tokens rise and the losers' go dull, and their figures do as the animation pack has winners and
	 * losers do. Those revealed later react when their side has shown. Across the {@code audience}'s screens, circle
	 * or not, it is written as the app writes it over its table: the side, and "HAS WON!" under it. Shown before the
	 * book lies open, all of it waits until it does, the words across the screens too.
	 */
	void gameOver(boolean goodWon, Collection<UUID> audience) {
		if (stage.now() < bookOpen) {
			stage.cue((int) (bookOpen - stage.now()), () -> gameOver(goodWon, audience));
			return;
		}
		seen = EndingSeen.WINNER;
		audience.forEach(id -> stage.title(id, sideWord(goodWon), HAS_WON, sideColour(goodWon), RESULT_WORDS));
		Settings.Circle c = circle();
		if (!c.placed() || !stage.built()) {
			return;
		}
		this.goodWon = goodWon;
		String banner = ENDING + "_banner";
		List<String> start = new ArrayList<>();
		// As the app writes it over its table: the side in great letters of its colour, and "HAS WON!" under it in white.
		// It ends high over the circle, so it never hides a chair, a token or a reveal from anyone sitting or flying round.
		String rising = "{Tags:[" + tags(ENDING, banner, banner + "_%s") + "],billboard:\"center\",shadow:1b,background:0,brightness:{sky:15,block:15},"
			+ "teleport_duration:14,transformation:" + transform(0, 0, 0, NO_ROTATION, 0.2, 0.2, 0.2) + ",text:{text:\"%s\",color:\"%s\",bold:true}}";
		start.add(in() + "summon minecraft:text_display " + xyz(book.over(0.4)) + " "
			+ String.format(Locale.ROOT, rising, "side", sideWord(goodWon), sideColour(goodWon)));
		start.add(in() + "summon minecraft:text_display " + xyz(book.over(0.4)) + " " + String.format(Locale.ROOT, rising, "won", HAS_WON, "white"));
		start.add(in() + "playsound minecraft:" + (goodWon ? "ui.toast.challenge_complete" : "entity.wither.spawn") + " master @a " + centre(0) + " 3 "
			+ (goodWon ? "1" : "0.7"));
		start.add(in() + "particle minecraft:enchant " + xyz(book.over(1.2)) + " 0.6 0.5 0.7 1.4 150 force");
		if (!goodWon) {
			start.addAll(book.pagesTurnRed());
		}
		at(0, start);
		// Everyone looks up at it as it rises, and at the rockets; and back down when they have burst.
		turnTo(4, centre(RESULT_LOOKS_AT), -1);
		turnTo(RESULT_TICKS, centre(AUDIENCE_LOOKS_AT), -1);
		at(1, "execute as @e[tag=" + banner + "] run tp @s " + centre(BANNER_HEIGHT));
		// Both are where the banner is, and turn to whoever reads them: the second line is moved down under the first.
		at(2, reshape(banner + "_side", 16, transform(0, 0, 0, NO_ROTATION, BANNER_SIDE, BANNER_SIDE, BANNER_SIDE)),
			reshape(banner + "_won", 16, transform(0, -BANNER_WON * 0.3, 0, NO_ROTATION, BANNER_WON, BANNER_WON, BANNER_WON)));
		streak(0, book.over(0.1), book.over(BANNER_HEIGHT - GrimoireBook.BOOK_HEIGHT), 12, goodWon ? "end_rod" : "flame", 4);
		// Rockets: each goes up from outside the ring of seats, a different place each time, and bursts overhead.
		double out = stage.radius() + 1.7;
		for (int i = 0; i < ROCKETS; i++) {
			int t = 8 + i * ROCKET_EVERY;
			double angle = i * 2.4;
			double[] foot = {c.x() + Math.cos(angle) * out, c.y() + 0.3, c.z() + Math.sin(angle) * out};
			double[] top = {c.x() + Math.cos(angle) * (out - 1.2), c.y() + 6.2 + (i % 3) * 1.1, c.z() + Math.sin(angle) * (out - 1.2)};
			rocket(t, foot, top, goodWon, i);
		}
		at(20, goodWon ? totem().getFirst() : in() + "particle minecraft:smoke " + centre(0.3) + " 2.5 0.2 2.5 0.01 200 force");
		// Whoever has been revealed already hears it: their figure (when it is on its feet) and their token (when its
		// side has shown).
		long now = stage.now();
		for (Revealed who : revealed.values()) {
			int landed = (int) Math.max(0, who.landsAt() - now);
			String figure = tokenTag(who.seat()) + "_figure";
			at(Math.max(RESULT_REACTS, landed + 1), setHealth(figure, health(who.good(), who.good() == goodWon, false)));
			tokenKnows(Math.max(RESULT_REACTS + 4, landed + REACT_FROM), who);
			busyUntil = Math.max(busyUntil, now + landed + REACT_FROM + REACT_TICKS);
		}
		busyUntil = Math.max(busyUntil, now + RESULT_TICKS);
		curtainCall();
	}

	/** A rocket: a trail of sparks from the ground to where it bursts, in the winner's colours. */
	private void rocket(int tick, double[] foot, double[] top, boolean good, int number) {
		at(tick, in() + "playsound minecraft:entity.firework_rocket.launch master @a " + xyz(foot) + " 3 " + num(0.9 + (number % 3) * 0.1));
		streak(tick, foot, top, ROCKET_RISE, "firework", 2);
		String where = xyz(top);
		List<String> burst = new ArrayList<>();
		burst.add(in() + "particle minecraft:firework " + where + " 0.1 0.1 0.1 0.24 80 force");
		if (good) {
			burst.add(in() + "particle minecraft:scrape " + where + " 0.5 0.5 0.5 14 60 force");
			burst.add(in() + "particle minecraft:end_rod " + where + " 0.2 0.2 0.2 0.14 30 force");
			burst.add(in() + "particle minecraft:dust{color:[0.35,0.75,1.0],scale:2.2} " + where + " 0.9 0.9 0.9 0 40 force");
		} else {
			burst.add(in() + "particle minecraft:flame " + where + " 0.2 0.2 0.2 0.16 70 force");
			burst.add(in() + "particle minecraft:wax_on " + where + " 0.5 0.5 0.5 14 50 force");
			burst.add(in() + "particle minecraft:dust{color:[0.9,0.08,0.05],scale:2.2} " + where + " 0.9 0.9 0.9 0 40 force");
			burst.add(in() + "particle minecraft:large_smoke " + where + " 0.6 0.6 0.6 0.03 16 force");
		}
		burst.add(in() + "playsound minecraft:entity.firework_rocket." + (number % 2 == 0 ? "large_blast" : "twinkle") + " master @a " + where + " 3 "
			+ (good ? "1" : "0.7"));
		if (!good && number % 3 == 0) {
			burst.add(in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + where + " 2 0.7");
		}
		if (good && number % 3 == 0) {
			burst.add(in() + "playsound minecraft:block.bell.use master @a " + where + " 3 " + num(0.8 + (number % 4) * 0.15));
		}
		at(tick + ROCKET_RISE, burst);
	}

	// ================================================================ a player's character is shown

	/** What the name of every reveal clip starts with; the character's id follows (or its type's, after an underscore). */
	static final String REVEAL_CLIP = "ct.body.reveal.";

	/** The clip that acts a character out: its own, or its type's for a character the pack doesn't know. */
	static String revealClip(String roleId, String type) {
		return REVEAL_CLIP + (RevealEmotes.has(roleId) ? roleId : "_" + (RevealEmotes.types().contains(type) ? type : "townsfolk"));
	}

	/** A revealed player's figure stands this far in front of its seat, towards the middle. */
	static final double REVEAL_OUT = 0.95;

	/** The plate under a revealed figure is this wide. */
	static final double PLATE = 1.05;

	/**
	 * After the game: each player's character is shown to everyone at their seat.
	 *
	 * <p>The book turns a page, and a spark flies from it to the player's token, to a roll of drums; a white light comes
	 * down on the seat. When it lands, the token over the seat turns face up, swells, and settles over the character's
	 * name and the player's; and the player's stand-in is on its feet in front of its seat, in a ring of sparks of its
	 * kind (a Demon's is of fire, and every other token shudders at it). The light lifts, and the figure acts its
	 * character out with what the character carries, to its sounds and sparks (the acting is the animation pack's:
	 * {@link #revealClip}). Then its side shows: a blue or a red light comes down on it, and the token's icon, the
	 * character's name and the figure's glow take that colour, and a plate of that colour spreads on the floor under
	 * it, while the figure opens its arms to the light, or hunches and rubs its hands. That light lifts too; the rest
	 * stays until the game is closed. If everyone knows who won, the figure then takes it as a winner or a loser does,
	 * and its token with it ({@link #gameOver}); and when the last player has been shown, and the result, they all
	 * take their bow ({@link #curtainCall}).
	 *
	 * <p>"Remaining players" reveals them one after another round the circle, each {@link #REVEAL_EVERY} after the one
	 * before. The first begins after {@code wait} ticks: once its token is there ({@link #untilTokensOut}) and its turn
	 * has come ({@link TokenTurns#reveal}).
	 */
	void reveal(List<Stage.Reveal> reveals, int wait) {
		for (int i = 0; i < reveals.size(); i++) {
			Stage.Reveal r = reveals.get(i);
			reveal(r.seat(), r.roleId(), r.character(), r.type(), r.good(), wait + startsAt(i));
		}
	}

	/**
	 * How many ticks these reveals wait for their tokens to lie over their seats: one player for their own token,
	 * "Remaining players" for all of theirs. None once they do, nor when the game ended with no circle to show them.
	 */
	int untilTokensOut(List<Stage.Reveal> reveals) {
		long out = reveals.stream().mapToLong(r -> tokenOut.getOrDefault(r.seat().seatId(), 0L)).max().orElse(0);
		return (int) Math.max(0, out - stage.now());
	}

	private void reveal(SeatView seat, String roleId, String character, String type, boolean good, int delay) {
		Spot s = spot(seat);
		if (s == null) {
			return;
		}
		String tag = tokenTag(seat);
		String beam = tag + "_beam";
		String name = tag + "_name";
		String figure = tag + "_figure";
		double[] foot = s.point(-REVEAL_OUT / 2, 0, 0);
		double[] feet = s.point(-REVEAL_OUT, 0, 0.1);
		boolean demon = "demon".equals(type);
		String text = twoLines(CircleStage.escape(character));
		RevealEmotes.Emote emote = RevealEmotes.of(roleId, type);
		int land = delay + REVEAL_LAND;
		String at = s.at(-REVEAL_OUT, 0, 1);
		Tokens.Letter icon = Tokens.icon(roleId, type, "n");
		Tokens.Letter sided = Tokens.icon(roleId, type, good ? "g" : "e");
		Revealed who = new Revealed(seat, good, stage.now() + land, sided);
		revealed.put(seat.seatId(), who);

		// Everyone turns to the seat. Its own player couldn't see any of it from there (it is over and before them): they
		// see it from across the circle, a little to one side of the book; when it is over they are back at their own
		// place, which is before their figure now.
		turnTo(delay, s.at(-REVEAL_OUT / 2, 0, REVEAL_LOOKS_AT), seat.seatId());
		if (seat.player() != null) {
			at(delay, look(seat, new Camera(s.point(-4.0, 1.0, 2.5), s.point(-0.5, 0, 2.75))));
			at(delay + REVEAL_TICKS, atOwnSeat(seat, s, centre(AUDIENCE_LOOKS_AT)));
		}
		// The book names them: a page turns, and a spark flies from it to their token, to a roll of drums.
		book.turnPage(delay);
		streak(delay + 1, book.over(0.2), s.point(0, 0, TOKEN_HEIGHT), REVEAL_LAND - 3, "end_rod", 2);
		for (int i = 0; i < 5; i++) {
			at(delay + i * 2, in() + "playsound minecraft:block.note_block.snare master @a " + centre(1) + " 2 " + num(0.8 + i * 0.15));
		}

		// The light comes down, wide enough for the seat and the figure in front of it; the token turns on its edge.
		at(delay, prop(foot[0], foot[1] + 12, foot[2], "\"minecraft:white_stained_glass\"", -0.7, 0, -0.7, 1.4, 12, 1.4, 8, LIT, ENDING, tag, beam),
			in() + "playsound minecraft:block.beacon.activate master @a " + s.at(0, 0, 1) + " 2 1.1");
		glide(delay + 2, beam, -12, 8);
		at(land - 4, tokenTo(tag, 4, TOKEN_EDGE, TOKEN_SIZE, Tokens.mark()));
		// It has done its work: it goes back up as the figure starts to act, so nothing stands between the figure and
		// whoever watches it (seen through the light, it would be washed out).
		glide(land + EMOTE_FROM, beam, 12, 8);
		at(land + EMOTE_FROM + 9, "kill @e[tag=" + beam + "]");

		// It lands. The stand-in makes room for the figure, on its feet in front of the seat with what its character carries.
		Boolean won = goodWon == null ? null : good == goodWon;
		if (watched != null) {
			stage.figureFrom(watched, land, seat.seatId());
		}
		at(land, in() + "summon minecraft:mannequin " + s.at(-REVEAL_OUT, 0, 0) + " {Tags:[" + tags(ENDING, tag, figure) + "],"
				+ (knownName(seat.name()) ? "profile:{name:\"" + seat.name() + "\"}," : "") + "CustomName:\"" + revealClip(roleId, type) + "\","
				+ "hide_description:1b,immovable:1b,Invulnerable:1b,NoGravity:1b,Silent:1b,Health:" + health(good, won, false) + "f,"
				+ "Rotation:[" + num(s.facingIn()) + "f,0f]" + emote.equipment() + "}",
			in() + "particle minecraft:end_rod " + at + " 0.3 0.7 0.3 0.12 40 force",
			in() + "particle minecraft:firework " + at + " 0.2 0.5 0.2 0.1 20 force",
			in() + "playsound minecraft:entity.firework_rocket.blast master @a " + at + " 1.5 1.3",
			// The token is face up: its face its own colour again, and on it the character's icon.
			"execute as @e[tag=" + tag + "_face] run data merge entity @s {text:" + Tokens.face().written("white") + "}",
			"execute as @e[tag=" + tag + "_icon] run data merge entity @s {text:" + icon.written(null) + ",transformation:"
				+ tokenShape(TOKEN_EDGE, TOKEN_SIZE, icon, true) + "}",
			"execute as @e[tag=" + tag + "_token] at @s run tp @s ~ ~" + num(TOKEN_SHOWN_HEIGHT - TOKEN_HEIGHT) + " ~");
		at(land, entrance(type, feet, at));
		if (demon) {
			// Every other token shudders.
			String others = "execute as @e[tag=" + SEAT_TOKEN + ",tag=!" + tag + "] at @s run tp @s ~ ~";
			at(land + 1, others + "-0.12 ~");
			at(land + 4, others + "0.24 ~");
			at(land + 7, others + "-0.24 ~");
			at(land + 10, others + "0.12 ~");
		}
		at(land + 1, tokenTo(tag, 4, TOKEN_POP, TOKEN_POP, icon));
		// It settles, and the character's name is written under it.
		at(land + 16, tokenTo(tag, 6, TOKEN_SHOWN, TOKEN_SHOWN, icon));
		at(land + 18, "execute as @e[tag=" + name + "] run data merge entity @s {text:" + namesText(seat, text, "yellow") + "}",
			reshape(name, 2, transform(0, 0, 0, NO_ROTATION, NAMES_SIZE * 1.3, NAMES_SIZE * 1.3, NAMES_SIZE * 1.3)));
		at(land + 21, reshape(name, 4, transform(0, 0, 0, NO_ROTATION, NAMES_SIZE, NAMES_SIZE, NAMES_SIZE)));

		// The character's own sounds and sparks, on the emote's beats.
		for (RevealEmotes.Cue cue : emote.cues()) {
			int beat = land + (cue.beat() == 1 ? BEAT_1 : cue.beat() == 2 ? BEAT_2 : BEAT_3);
			List<String> now = new ArrayList<>();
			now.add(in() + "playsound minecraft:" + cue.sound() + " master @a " + at + " 1.6 " + num(cue.pitch()));
			if (cue.particle() != null) {
				now.add(in() + "particle minecraft:" + cue.particle() + " " + s.at(-REVEAL_OUT - 0.3, 0, 1.2) + " 0.25 0.3 0.25 0.03 " + cue.count() + " force");
			}
			at(beat, now);
		}

		// Its side: the light takes its colour, and so do the token's icon, the name, and the figure's glow.
		String whom = "@e[tag=" + figure + "]";
		List<String> side = new ArrayList<>();
		side.add("team join " + (good ? GOOD_TEAM : EVIL_TEAM) + " " + whom);
		side.add("execute as " + whom + " run data merge entity @s {Glowing:1b}");
		side.add("execute as @e[tag=" + tag + "_icon] run data merge entity @s {text:" + sided.written(null) + "}");
		side.add("execute as @e[tag=" + name + "] run data merge entity @s {text:" + namesText(seat, text, good ? "aqua" : "red") + "}");
		if (good) {
			side.add(in() + "particle minecraft:end_rod " + at + " 0.3 0.6 0.3 0.1 40 force");
			side.add(in() + "particle minecraft:happy_villager " + at + " 0.5 0.6 0.5 0 16 force");
			side.add(in() + "playsound minecraft:entity.player.levelup master @a " + at + " 1.5 1.2");
		} else {
			side.add(in() + "particle minecraft:flame " + s.at(-REVEAL_OUT, 0, 0.8) + " 0.3 0.5 0.3 0.05 " + (demon ? 90 : 40) + " force");
			side.add(in() + "particle minecraft:large_smoke " + at + " 0.3 0.6 0.3 0.02 " + (demon ? 40 : 15) + " force");
			side.add(in() + "playsound minecraft:" + (demon ? "entity.ender_dragon.growl" : "entity.evoker.prepare_summon") + " master @a "
				+ at + " " + (demon ? "2 0.8" : "1.5 0.9"));
		}
		at(land + ALIGN_FROM, side);
		at(land + ALIGN_FROM, tokenTo(tag, 3, TOKEN_SHOWN * 1.35, TOKEN_SHOWN * 1.35, sided));
		at(land + ALIGN_FROM + 4, tokenTo(tag, 5, TOKEN_SHOWN, TOKEN_SHOWN, sided));
		if (demon) {
			at(land + ALIGN_PEAK, in() + "particle minecraft:soul_fire_flame " + s.at(-REVEAL_OUT, 0, 1.2) + " 0.5 0.9 0.5 0.06 80 force",
				in() + "playsound minecraft:entity.wither.ambient master @a " + at + " 2 0.6");
		}
		// A plate of its side's colour spreads on the floor under it: two squares, one turned an eighth of a turn. It stays.
		String plate = tag + "_plate";
		String block = "\"minecraft:" + (good ? "light_blue" : "red") + "_concrete\"";
		at(land + ALIGN_FROM, plate(feet, block, 0, 0.05, 0, ENDING, tag, plate, plate + "_a"), plate(feet, block, 45, 0.05, 0.004, ENDING, tag, plate, plate + "_b"));
		at(land + ALIGN_FROM + 1, reshape(plate + "_a", 7, plateShape(0, PLATE)), reshape(plate + "_b", 7, plateShape(45, PLATE)));
		// Its side's own light comes down on it for that, blue or red, and goes back up when it is over; the figure, its
		// glow, the token, the plate and the names stay until the game is closed.
		String sideLight = tag + "_side";
		at(land + ALIGN_FROM - 10, prop(foot[0], foot[1] + 12, foot[2], "\"minecraft:" + (good ? "light_blue" : "red") + "_stained_glass\"",
			-0.7, 0, -0.7, 1.4, 12, 1.4, 8, LIT, ENDING, tag, sideLight));
		glide(land + ALIGN_FROM - 8, sideLight, -12, 8);
		glide(delay + REVEAL_TICKS - 12, sideLight, 12, 10);
		at(delay + REVEAL_TICKS, "kill @e[tag=" + sideLight + "]");

		// If the result is known, its token takes it as soon as its side has shown (the figure does, by the pack).
		long over = stage.now() + delay + REVEAL_TICKS;
		if (goodWon != null) {
			tokenKnows(land + REACT_FROM, who);
			over = Math.max(over, stage.now() + land + REACT_FROM + REACT_TICKS);
		}
		busyUntil = Math.max(busyUntil, over);
		curtainCall();
	}

	/** Sparks in a ring, flat, round a point. */
	private List<String> ring(double[] middle, double radius, int points, String particle, String speed, int each) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < points; i++) {
			double angle = 2 * Math.PI * i / points;
			out.add(in() + "particle minecraft:" + particle + " " + xyz(middle[0] + Math.cos(angle) * radius, middle[1], middle[2] + Math.sin(angle) * radius)
				+ " 0.03 0.03 0.03 " + speed + " " + each + " force");
		}
		return out;
	}

	/** How a figure of each kind arrives: a ring of sparks round its feet, and a sound, of its kind. */
	private List<String> entrance(String type, double[] feet, String at) {
		List<String> out = new ArrayList<>();
		switch (type) {
			case "outsider" -> {
				out.addAll(ring(feet, 0.7, 12, "glow", "0.02", 3));
				out.add(in() + "playsound minecraft:block.amethyst_block.chime master @a " + at + " 2 0.8");
			}
			case "minion" -> {
				out.addAll(ring(feet, 0.7, 12, "flame", "0.02", 3));
				out.add(in() + "particle minecraft:smoke " + at + " 0.3 0.6 0.3 0.02 20 force");
				out.add(in() + "playsound minecraft:entity.blaze.shoot master @a " + at + " 1.5 0.7");
			}
			case "demon" -> {
				out.addAll(ring(feet, 0.75, 16, "soul_fire_flame", "0.03", 4));
				out.addAll(ring(feet, 1.1, 16, "flame", "0.03", 3));
				out.add(in() + "particle minecraft:large_smoke " + at + " 0.4 0.9 0.4 0.03 50 force");
				out.add(in() + "particle minecraft:lava " + at + " 0.4 0.3 0.4 0 12 force");
				out.add(in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + at + " 3 0.6");
				out.add(in() + "playsound minecraft:entity.ravager.roar master @a " + at + " 2 0.6");
			}
			case "traveller" -> {
				out.addAll(ring(feet, 0.7, 12, "cloud", "0.02", 2));
				out.add(in() + "playsound minecraft:entity.wandering_trader.reappeared master @a " + at + " 2 1");
			}
			default -> {
				out.addAll(ring(feet, 0.7, 12, "wax_off", "3", 3));
				out.add(in() + "playsound minecraft:block.note_block.bell master @a " + at + " 2 1.2");
			}
		}
		return out;
	}

	/** The shape of one square of the plate under a revealed figure: flat on the floor, this wide, turned this far. */
	private static String plateShape(double degrees, double wide) {
		double turn = Math.toRadians(degrees);
		double half = wide / 2;
		// Turned about its own middle: where its corner goes to.
		double x = -half * Math.cos(turn) - half * Math.sin(turn);
		double z = half * Math.sin(turn) - half * Math.cos(turn);
		return "{left_rotation:[0f," + String.format(Locale.ROOT, "%.5f", Math.sin(turn / 2)) + "f,0f," + String.format(Locale.ROOT, "%.5f", Math.cos(turn / 2))
			+ "f],right_rotation:[0f,0f,0f,1f],translation:[" + exact(x) + "f,0f," + exact(z) + "f],scale:[" + exact(wide) + "f,0.012f," + exact(wide) + "f]}";
	}

	private String plate(double[] feet, String block, double degrees, double wide, double up, String... tags) {
		return in() + "summon minecraft:block_display " + xyz(feet[0], feet[1] - 0.1 + 0.012 + up, feet[2]) + " {Tags:[" + tags(tags) + "],block_state:" + block
			+ ",transformation:" + plateShape(degrees, wide) + LIT + "}";
	}

	// ================================================================ the curtain call

	/**
	 * The curtain call: when everyone has been shown, and who won, and the last of it has had its moment. A roll of
	 * drums; every figure bows to the middle (the pack's doing: the winners deeper), every token swelling in a wave
	 * round the circle; rockets burst all round at once as they are down; and when they are up again the book shuts
	 * on its spine, and that is the end. Everything stays as it is until the game is closed.
	 */
	private void curtainCall() {
		Settings.Circle c = circle();
		if (curtainCalled || goodWon == null || tokens == 0 || revealed.size() < tokens) {
			return;
		}
		curtainCalled = true;
		boolean good = goodWon;
		int from = (int) Math.max(0, busyUntil - stage.now()) + CURTAIN_PAUSE;
		// Everyone looks at the middle again: every figure bows to it.
		turnTo(from, centre(AUDIENCE_LOOKS_AT), -1);
		for (int i = 0; i < 6; i++) {
			at(from + i * 2, in() + "playsound minecraft:block.note_block.snare master @a " + centre(1) + " 3 " + num(0.7 + i * 0.12));
		}
		int bow = from + CURTAIN_BOW;
		int i = 0;
		for (Revealed who : revealed.values()) {
			String tag = tokenTag(who.seat());
			at(bow, setHealth(tag + "_figure", health(who.good(), who.good() == good, true)));
			boolean won = who.good() == good;
			double size = TOKEN_SHOWN * (won ? TOKEN_WON : TOKEN_LOST);
			at(bow + i * 2, tokenTo(tag, 3, size * 1.3, size * 1.3, who.sided()));
			at(bow + i * 2 + 3, tokenTo(tag, 5, size, size, who.sided()));
			i++;
		}
		at(bow, in() + "playsound minecraft:block.bell.use master @a " + centre(2) + " 3 0.8");
		// They are down: everything goes up at once.
		int down = bow + 10;
		double out = stage.radius() + 1.7;
		for (int r = 0; r < CURTAIN_ROCKETS; r++) {
			double angle = 2 * Math.PI * r / CURTAIN_ROCKETS;
			double[] foot = {c.x() + Math.cos(angle) * out, c.y() + 0.3, c.z() + Math.sin(angle) * out};
			double[] top = {c.x() + Math.cos(angle) * (out - 1.2), c.y() + 6.4 + (r % 2) * 1.3, c.z() + Math.sin(angle) * (out - 1.2)};
			rocket(down - ROCKET_RISE + (r % 2) * 3, foot, top, good, r);
		}
		at(down, totem().getFirst(), in() + "playsound minecraft:ui.toast.challenge_complete master @a " + centre(0) + " 3 " + (good ? "1.2" : "0.6"));
		// They are up. The book shuts; and, shut, it goes back down into the floor: it would stand in the middle of the
		// circle between everyone and the figures across it.
		int shut = from + CURTAIN_SHUT;
		book.shuts(shut);
		int sinks = shut + GrimoireBook.BOOK_OPEN_TICKS + BOOK_SINKS_AFTER;
		book.sinks(sinks);
		busyUntil = stage.now() + sinks + GrimoireBook.BOOK_RISE;
	}

	// ================================================================ where everyone watches it from

	/**
	 * How high over the middle of the circle the audience of the reveal looks from their seats: over the book, with the
	 * figures across the circle and the tokens over them in the picture.
	 */
	static final double AUDIENCE_LOOKS_AT = 2.0;

	/** How high over the middle they look while the result is shown: up at the winner's name, and the rockets. */
	static final double RESULT_LOOKS_AT = 4.6;

	/** How high over a seat (and half way to its figure) everyone looks while its player is revealed: figure, names and token. */
	static final double REVEAL_LOOKS_AT = 2.5;

	/**
	 * Someone watching the end of the game is at their own seat: this far in front of the middle of it (their stand-in
	 * sits just behind them), their eyes this high. Their own token is over the seat: over and behind them, never
	 * before their eyes, where it would hide the circle from them.
	 */
	static final double OWN_SEAT_BEFORE = 0.35;
	static final double OWN_SEAT_EYE = 1.7;

	/**
	 * Once they have been revealed, their own figure stands before their seat ({@link #REVEAL_OUT}), and they stand this
	 * far before it: far enough that it isn't in the corner of their eye when they turn to a neighbour, and that it
	 * doesn't bow into their face.
	 */
	static final double OWN_FIGURE_BEFORE = 1.05;

	/**
	 * For the end of the game, which is all round the circle: everyone watches from their own seat, looking at
	 * {@code lookAt}. (The show turns them to what happens: see {@link #turnTo}.)
	 */
	List<String> toOwnSeat(SeatView seat, String lookAt) {
		Spot s = spot(seat);
		if (s == null || seat.player() == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>(toSpectator(seat));
		out.add(atOwnSeat(seat, s, lookAt));
		return out;
	}

	/** What puts a watcher of the end of the game at their own place (before their seat, or before their figure), looking at {@code lookAt}. */
	private String atOwnSeat(SeatView seat, Spot s, String lookAt) {
		double before = revealed.containsKey(seat.seatId()) ? REVEAL_OUT + OWN_FIGURE_BEFORE : OWN_SEAT_BEFORE;
		return "execute as " + seat.player() + " " + FOR_A_SHOW + "in " + circle().dimension() + " " + LOOK_FROM_EYES + "run tp @s "
			+ s.at(-before, 0, OWN_SEAT_EYE - EYE) + " facing " + lookAt;
	}

	/**
	 * At {@code tick}, turns everyone who watches the end of the game to look at a point, from wherever they are (they
	 * are free to fly round: they aren't moved). Not the player of one seat ({@code -1}: everyone).
	 */
	private void turnTo(int tick, String point, int notSeat) {
		for (SeatView seat : stage.playersSeated()) {
			if (seat.seatId() != notSeat) {
				at(tick, "execute as " + seat.player() + " " + FOR_A_SHOW + "at @s " + LOOK_FROM_EYES + "run tp @s ~ ~ ~ facing " + point);
			}
		}
	}
}
