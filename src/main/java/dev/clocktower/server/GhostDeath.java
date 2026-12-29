package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.List;

/**
 * The rising ghost: the player slumps out of their seat, dead, and their ghost (their own body model again,
 * see-through) rises from the seat in a column of light and fades away.
 */
final class GhostDeath extends NightDeath {
	/** The tick at which the player slumps out of their seat; the stand-in's acting keeps this time. */
	static final int GHOST_SLUMP = 24;

	/** The stand-in's clip: it sits in its seat. */
	static final String BODY_NIGHT_GHOST = "ct.body.night.ghost";

	/**
	 * How far in front of its seat a body that slumps out of it lies (its middle). Minecraft lays a body down a block
	 * behind its feet; the mod draws it falling forward over them, so it pitches out of the front of the chair.
	 */
	static final double SLUMP_OUT = 1.6;

	GhostDeath(CircleStage stage, int delay) {
		super(stage, delay, GHOST_SLUMP);
	}

	@Override
	Camera camera(Spot s) {
		// From a little above and to one side, the floor before the seat in the picture (they slump onto it).
		return new Camera(s.point(-2.5, 0.6, 2.0), s.point(-0.8, 0, 0.7));
	}

	@Override
	void scene(Spot s, SeatView seat, String tag, String body) {
		at(0, seated(s, seat, BODY_NIGHT_GHOST, NIGHT, tag, body));
		String ghost = tag + "_ghost";
		double[] foot = s.point(0, 0, 0);
		at(0, prop(foot[0], foot[1] + 0.3, foot[2], "\"minecraft:white_stained_glass\"", -0.4, 0, -0.4, 0.8, 6.5, 0.8, 0, LIT, NIGHT, tag),
			in() + "playsound minecraft:entity.vex.ambient master @a " + s.at(0, 0, 1) + " 1.5 0.6",
			in() + "particle minecraft:end_rod " + s.at(0, 0, 1) + " 0.3 0.6 0.3 0.02 20 force");
		// Their heart is giving out: it beats faster and faster, clutched at, and stops; they slump out of their seat.
		for (int beat : new int[] {3, 9, 14, 18, 21}) {
			at(beat, in() + "playsound minecraft:entity.warden.heartbeat master @a " + s.at(0, 0, 1) + " 2 " + num(0.9 + beat / 40.0));
		}
		at(GHOST_SLUMP, slump(s, body));
		at(GHOST_SLUMP, in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.7");
		at(GHOST_SLUMP + 6, soul(s.at(0, 0, 0.2), s.facingIn(), seat, NIGHT, tag, ghost),
			in() + "playsound minecraft:particle.soul_escape master @a " + s.at(0, 0, 2) + " 2 1.2");
		drift(GHOST_SLUMP + 8, ghost, 4.6, 50);
		// Their ghost is looked up at as it rises, from low down in front of the seat.
		cut(GHOST_SLUMP + 18, new Camera(s.point(-2.6, 0, 1.0), s.point(0, 0, 3.0)));
		for (int t = 0; t <= 56; t += 4) {
			double up = 1 + 4.5 * Math.min(1, t / 56.0);
			at(GHOST_SLUMP + 4 + t, in() + "particle minecraft:end_rod " + s.at(0, 0, up) + " 0.2 0.4 0.2 0.01 4 force",
				in() + "particle minecraft:soul " + s.at(0, 0, up - 0.5) + " 0.25 0.3 0.25 0.01 2 force",
				in() + "particle minecraft:white_ash " + s.at(0, 0, up) + " 0.4 1 0.4 0 10 force");
		}
		at(GHOST_SLUMP + 60, in() + "particle minecraft:cloud " + s.at(0, 0, 5.8) + " 0.3 0.4 0.3 0.02 20 force",
			in() + "playsound minecraft:block.amethyst_block.chime master @a " + s.at(0, 0, 5) + " 1.5 1.4");
		vanish(GHOST_SLUMP + 60, ghost);
	}

	/** The stand-in slumps out of its seat towards the centre and lies face down on the floor. */
	private List<String> slump(Spot s, String body) {
		return List.of(only(body) + "ride @s dismount",
			in() + "tp @e[tag=" + body + ",limit=1] " + s.at(-SLUMP_OUT, 0, 0) + " " + num(s.facingIn()) + " 0",
			pose(body, "swimming"));
	}
}
