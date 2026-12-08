package dev.clocktower.server;

import java.util.ArrayList;
import java.util.List;

/**
 * The grimoire itself, at the end of the game: a great book in the middle of the circle, its spine
 * {@link #BOOK_HEIGHT} over the floor and running north and south. Each half is {@link #BOOK_WIDE} from the spine to
 * its edge and {@link #BOOK_LONG} along it: pages on a cover. It comes up out of the floor shut, falls open, turns a
 * page for each player who is shown, shuts when everyone has taken their bow, and sinks away again. It is the
 * {@link Ending}'s, which says when each of those happens; it is written as a show is.
 */
final class GrimoireBook extends Show {
	/** Every piece of the book has this tag. */
	static final String BOOK = "ct_book";

	/** Its measures, as above; and how thick its pages are, and the cover under them. */
	static final double BOOK_HEIGHT = 0.95;
	static final double BOOK_WIDE = 1.1;
	static final double BOOK_LONG = 1.5;
	private static final double PAGES_THICK = 0.14;
	private static final double COVER_THICK = 0.06;

	/** How much of the cover shows round the pages. */
	private static final double PAGE_MARGIN = 0.1;

	/** What it is made of: its pages (red once evil has won), its cover, and the gold at the cover's corners. */
	private static final String BOOK_PAGES = "\"minecraft:smooth_sandstone\"";
	private static final String BOOK_PAGES_EVIL = "\"minecraft:smooth_red_sandstone\"";
	private static final String BOOK_COVER = "\"minecraft:purple_terracotta\"";
	private static final String BOOK_GOLD = "\"minecraft:gold_block\"";

	/** How long it takes to rise out of the floor (and to sink back into it), and to fall open. */
	static final int BOOK_RISE = 22;
	static final int BOOK_OPEN_TICKS = 14;

	/** How far under its place it waits before it rises, and goes back down to: all of it is under the floor there, shut and upright. */
	private static final double SUNK = BOOK_HEIGHT + BOOK_WIDE + 0.4;

	/** How many pages it has turned: each leaf of paper has a tag of its own. */
	private int leafNumber;

	GrimoireBook(CircleStage stage) {
		super(stage, 0);
	}

	/** From {@code tick} it comes up out of the floor, shut, standing on its spine: dust where it breaks the floor, and a hum as it rises. */
	void rises(int tick) {
		List<String> pieces = new ArrayList<>();
		String below = centre(BOOK_HEIGHT - SUNK);
		for (Leaf leaf : leaves()) {
			pieces.add(bookPiece(below, leaf.block(), leaf.shape(90), Ending.ENDING, BOOK, BOOK + "_rises", leaf.tag()));
		}
		double spine = PAGES_THICK + COVER_THICK + 0.012;
		pieces.add(bookPiece(below, BOOK_COVER, "{left_rotation:" + NO_ROTATION + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(-spine) + "f,-0.075f,"
			+ exact(-BOOK_LONG / 2) + "f],scale:[" + exact(2 * spine) + "f,0.07f," + exact(BOOK_LONG) + "f]}", Ending.ENDING, BOOK, BOOK + "_rises", BOOK + "_spine"));
		pieces.add(in() + "playsound minecraft:block.beacon.activate master @a " + centre(0) + " 3 0.6");
		at(tick - 2, pieces);
		at(tick, "execute as @e[tag=" + BOOK + "_rises] at @s run tp @s ~ ~" + num(SUNK) + " ~",
			in() + "particle minecraft:poof " + centre(0.1) + " 0.5 0.05 0.5 0.03 30 force",
			in() + "particle minecraft:block{block_state:\"minecraft:stone\"} " + centre(0.1) + " 0.5 0.05 0.5 0.1 40 force");
		streak(tick + 2, over(-BOOK_HEIGHT), over(BOOK_WIDE), BOOK_RISE - 2, "enchant", 6);
	}

	/** At {@code tick} it falls open: light and letters pour out of it, and go on rising from its pages. */
	void opens(int tick) {
		at(tick, in() + "playsound minecraft:block.ender_chest.open master @a " + centre(BOOK_HEIGHT) + " 3 0.8",
			in() + "playsound minecraft:block.enchantment_table.use master @a " + centre(BOOK_HEIGHT) + " 3 0.8");
		swing(tick, 90, 0, BOOK_OPEN_TICKS);
		at(tick + BOOK_OPEN_TICKS - 4, in() + "particle minecraft:end_rod " + xyz(over(0.3)) + " 0.5 0.1 0.6 0.12 60 force",
			in() + "particle minecraft:enchant " + xyz(over(1.2)) + " 0.6 0.5 0.7 1.2 120 force");
		at(tick + BOOK_OPEN_TICKS + 1, written());
		streak(tick + BOOK_OPEN_TICKS, over(0.1), over(3.2), 10, "end_rod", 3);
	}

	/** The book turns a page, from its east half over to its west one: a leaf of paper, there while it turns. */
	void turnPage(int tick) {
		String tag = BOOK + "_leaf" + (leafNumber++);
		Leaf page = new Leaf("leaf", true, BOOK_PAGES, 0.02, -0.012, BOOK_WIDE - 0.1, 0.012, -BOOK_LONG / 2 + 0.08, BOOK_LONG - 0.16);
		at(tick, bookPiece(centre(BOOK_HEIGHT), BOOK_PAGES, page.shape(4), Ending.ENDING, BOOK, tag),
			in() + "playsound minecraft:item.book.page_turn master @a " + centre(BOOK_HEIGHT) + " 2 0.9");
		at(tick + 1, reshape(tag, 3, page.shape(60)));
		at(tick + 4, reshape(tag, 3, page.shape(120)));
		at(tick + 7, reshape(tag, 3, page.shape(176)));
		at(tick + 11, "kill @e[tag=" + tag + "]");
	}

	/** What turns its pages red: evil has won. */
	List<String> pagesTurnRed() {
		return List.of("execute as @e[tag=" + BOOK + "_e_pages] run data merge entity @s {block_state:" + BOOK_PAGES_EVIL + "}",
			"execute as @e[tag=" + BOOK + "_w_pages] run data merge entity @s {block_state:" + BOOK_PAGES_EVIL + "}");
	}

	/** At {@code tick} it shuts: its letters go, its halves swing up together, and a last breath of light leaves it. */
	void shuts(int tick) {
		at(tick, "kill @e[tag=" + BOOK_OPEN + "]", in() + "playsound minecraft:block.ender_chest.close master @a " + centre(BOOK_HEIGHT) + " 3 0.7");
		swing(tick, 0, 90, BOOK_OPEN_TICKS - 4);
		at(tick + BOOK_OPEN_TICKS - 4, in() + "particle minecraft:enchant " + xyz(over(1.3)) + " 0.3 0.5 0.6 1 80 force",
			in() + "particle minecraft:poof " + xyz(over(0.6)) + " 0.15 0.4 0.5 0.02 14 force",
			in() + "playsound minecraft:block.note_block.chime master @a " + centre(BOOK_HEIGHT) + " 3 0.5");
	}

	/** At {@code tick} it goes back down into the floor it came up out of. */
	void sinks(int tick) {
		at(tick, "execute as @e[tag=" + BOOK + "] at @s run tp @s ~ ~" + num(-SUNK) + " ~",
			in() + "playsound minecraft:block.beacon.deactivate master @a " + centre(BOOK_HEIGHT) + " 3 0.6",
			in() + "particle minecraft:poof " + centre(0.1) + " 0.5 0.05 0.5 0.03 30 force");
	}

	/** A point over the middle of its open pages, {@code up} above them: where its light comes from. */
	double[] over(double up) {
		Settings.Circle c = circle();
		return new double[] {c.x(), c.y() + BOOK_HEIGHT + up, c.z()};
	}

	// ================================================================ how it is made

	/**
	 * One piece of one half of the book: a box hinged on the spine, which runs north and south through the middle of
	 * the circle. {@code x0} is how far from the spine it begins and {@code d0} how far under the open page's surface,
	 * {@code sx} and {@code sy} how far it goes on from there; {@code z0} and {@code sz} are along the spine.
	 */
	private record Leaf(String name, boolean east, String block, double x0, double d0, double sx, double sy, double z0, double sz) {
		String tag() {
			return BOOK + "_" + name;
		}

		/**
		 * Its shape when its half stands {@code up} degrees from lying open (90: the book is shut, upright on its spine).
		 * The west half is the east one turned half way round the spine, so every piece's own corner stays by the hinge
		 * and swings true.
		 */
		String shape(double up) {
			double degrees = east ? up : 180 - up;
			double turn = Math.toRadians(degrees);
			double y0 = east ? -(d0 + sy) : d0;
			return "{left_rotation:" + aboutZ(degrees) + ",right_rotation:[0f,0f,0f,1f],translation:["
				+ exact(x0 * Math.cos(turn) - y0 * Math.sin(turn)) + "f," + exact(x0 * Math.sin(turn) + y0 * Math.cos(turn)) + "f," + exact(z0)
				+ "f],scale:[" + exact(sx) + "f," + exact(sy) + "f," + exact(sz) + "f]}";
		}
	}

	/** The book's halves: on each side its pages, its cover under them, and a gold corner at each outer corner of the cover. */
	private static List<Leaf> leaves() {
		List<Leaf> out = new ArrayList<>();
		for (boolean east : new boolean[] {true, false}) {
			String side = east ? "e" : "w";
			out.add(new Leaf(side + "_pages", east, BOOK_PAGES, 0, 0, BOOK_WIDE - PAGE_MARGIN, PAGES_THICK, -BOOK_LONG / 2 + PAGE_MARGIN, BOOK_LONG - 2 * PAGE_MARGIN));
			out.add(new Leaf(side + "_cover", east, BOOK_COVER, 0, PAGES_THICK, BOOK_WIDE, COVER_THICK, -BOOK_LONG / 2, BOOK_LONG));
			out.add(new Leaf(side + "_north", east, BOOK_GOLD, BOOK_WIDE - 0.2, PAGES_THICK - 0.01, 0.215, COVER_THICK + 0.025, -BOOK_LONG / 2 - 0.015, 0.215));
			out.add(new Leaf(side + "_south", east, BOOK_GOLD, BOOK_WIDE - 0.2, PAGES_THICK - 0.01, 0.215, COVER_THICK + 0.025, BOOK_LONG / 2 - 0.2, 0.215));
		}
		return out;
	}

	/** A piece of the book, where the book is: every piece is placed on the spine and shaped from there. */
	private String bookPiece(String at, String block, String shape, String... tags) {
		return in() + "summon minecraft:block_display " + at + " {Tags:[" + tags(tags) + "],teleport_duration:" + BOOK_RISE + ",block_state:" + block
			+ ",transformation:" + shape + LIT + "}";
	}

	/**
	 * The book's halves swing between two angles, starting at {@code tick}: in three steps, because a display's shape
	 * changes in straight lines, and a corner far from the hinge would cut across its arc.
	 */
	private void swing(int tick, double from, double to, int ticks) {
		int steps = 3;
		for (int i = 0; i < steps; i++) {
			double up = from + (to - from) * (i + 1) / steps;
			int start = tick + ticks * i / steps;
			int length = tick + ticks * (i + 1) / steps - start;
			for (Leaf leaf : leaves()) {
				at(start, reshape(leaf.tag(), length, leaf.shape(up)));
			}
		}
	}

	/** What is on the book only while it lies open carries this: what is written in it, its gutter, its ribbon. */
	private static final String BOOK_OPEN = BOOK + "_open";
	/** Lying flat, face up, its top to the north: read from the south. */
	private static final String FLAT = "[-0.70711f,0f,0f,0.70711f]";

	/**
	 * Words on an open page, in the letters of the enchanting table: {@code x} east of the spine and {@code z} south of
	 * the book's middle is the middle of their {@code lines} lines.
	 */
	private String runes(double x, double z, double size, String words, int lines) {
		Settings.Circle c = circle();
		double tall = lines * 0.25 * size;
		return in() + "summon minecraft:text_display " + xyz(c.x() + x, c.y() + BOOK_HEIGHT + 0.006, c.z() + z + tall / 2)
			+ " {Tags:[" + tags(Ending.ENDING, BOOK, BOOK_OPEN) + "],background:0,brightness:{sky:15,block:15},line_width:120,transformation:"
			+ "{left_rotation:" + FLAT + ",right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + num(size) + "f," + num(size) + "f,"
			+ num(size) + "f]},text:{text:\"" + words + "\",font:\"minecraft:alt\",color:\"#4a3320\"}}";
	}

	/** The mod's mark drawn on an open page, as on the back of a token: its middle {@code x} east and {@code z} south. */
	private String emblem(double x, double z, double size) {
		Settings.Circle c = circle();
		Tokens.Letter mark = Tokens.mark();
		// Where a token's picture is moved to sit on its token's middle, turned flat with it.
		return in() + "summon minecraft:text_display " + xyz(c.x() + x, c.y() + BOOK_HEIGHT + 0.006, c.z() + z)
			+ " {Tags:[" + tags(Ending.ENDING, BOOK, BOOK_OPEN) + "],background:0,brightness:{sky:15,block:15},transformation:"
			+ "{left_rotation:" + FLAT + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(mark.x() * size) + "f,0f," + exact(-mark.y() * size)
			+ "f],scale:[" + num(size) + "f," + num(size) + "f,1f]},text:" + mark.written("#6b4a26") + "}";
	}

	/** A box on the open book, from this corner (east, up and south of the middle of the spine) and this large. */
	private String onTheBook(String block, double x0, double y0, double z0, double sx, double sy, double sz) {
		return bookPiece(centre(BOOK_HEIGHT), block, "{left_rotation:" + NO_ROTATION + ",right_rotation:[0f,0f,0f,1f],translation:[" + exact(x0) + "f,"
			+ exact(y0) + "f," + exact(z0) + "f],scale:[" + exact(sx) + "f," + exact(sy) + "f," + exact(sz) + "f]}", Ending.ENDING, BOOK, BOOK_OPEN);
	}

	/** The book lies open: the dark of its gutter, a red ribbon to keep the place, and what is written on its two pages. */
	private List<String> written() {
		double page = (BOOK_WIDE - PAGE_MARGIN) / 2;
		double pages = BOOK_LONG - 2 * PAGE_MARGIN;
		return List.of(
			onTheBook("\"minecraft:dark_oak_planks\"", -0.02, -0.01, -pages / 2, 0.04, 0.013, pages),
			onTheBook("\"minecraft:red_wool\"", 0.07, -0.004, -0.2, 0.07, 0.008, BOOK_LONG / 2 + 0.2 + 0.02),
			onTheBook("\"minecraft:red_wool\"", 0.07, -(PAGES_THICK + COVER_THICK + 0.22), BOOK_LONG / 2 + 0.012, 0.07, PAGES_THICK + COVER_THICK + 0.224, 0.008),
			runes(-page, 0, 0.55, "blood\\non the\\nclock\\ntower", 4),
			emblem(page + 0.06, -0.16, 1.9),
			runes(page + 0.06, 0.42, 0.5, "grimoire", 1));
	}
}
