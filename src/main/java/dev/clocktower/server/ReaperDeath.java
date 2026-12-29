package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;

/**
 * A hooded reaper rises out of the ground behind the seat until it hangs over the back of the chair, raises a
 * scythe and swings it. The player dies in their seat, and their soul rises out of the body.
 */
final class ReaperDeath extends NightDeath {
	/**
	 * When things happen, in ticks from its start; the stand-in's acting keeps these times. The reaper swings, strikes,
	 * and the player dies.
	 */
	static final int REAPER_SWING = 48;
	static final int REAPER_HIT = REAPER_SWING + 2;
	static final int REAPER_KILL = REAPER_SWING + 5;

	/** The stand-in's clip: it sits in its seat. */
	static final String BODY_NIGHT_REAPER = "ct.body.night.reaper";

	/** The reaper's scythe: an item of the mod's own (a hoe, to anyone who somehow lacks its picture). */
	private static final String SCYTHE = "{id:\"minecraft:netherite_hoe\",count:1,components:{\"minecraft:item_model\":\"clocktower:show_scythe\"}}";

	/**
	 * How far behind the middle of the seat the reaper rises, and how high over the floor it hangs there: over the back
	 * of the chair (which stands as high as a head), where everyone in front of the seat sees it loom.
	 */
	static final double REAPER_BEHIND = 1.05;
	static final double REAPER_UP = 1.15;

	ReaperDeath(CircleStage stage, int delay) {
		super(stage, delay, REAPER_KILL);
	}

	@Override
	Camera camera(Spot s) {
		// From in front of the seat, the reaper over the back of the chair.
		return new Camera(s.point(-2.45, -0.35, 1.7), s.point(0.35, 0, 1.8));
	}

	@Override
	void scene(Spot s, SeatView seat, String tag, String body) {
		at(0, seated(s, seat, BODY_NIGHT_REAPER, NIGHT, tag, body));
		String reaper = tag + "_reaper";
		at(0,
			figure(s.at(REAPER_BEHIND, 0, -2), s.facingIn(), "reaper", CircleStage.REAPER_NAME, SCYTHE, NIGHT, tag, reaper),
			in() + "particle minecraft:large_smoke " + s.at(REAPER_BEHIND, 0, 0.3) + " 0.4 0.2 0.4 0.01 30 force",
			in() + "playsound minecraft:entity.vex.charge master @a " + s.at(0, 0, 1) + " 1.5 0.5");
		// It rises out of the ground, and on up over the back of the chair.
		drift(2, reaper, 2.0 + REAPER_UP, 20);
		for (int step = 1; step <= 10; step++) {
			at(step * 2, in() + "particle minecraft:soul " + s.at(REAPER_BEHIND, 0, 0.1 + step * 0.12) + " 0.3 0.15 0.3 0.01 2 force");
		}
		// They wake, turn, and see it: their heart pounds while it raises the scythe.
		for (int beat : new int[] {16, 26, 34, 41}) {
			at(beat, in() + "playsound minecraft:entity.warden.heartbeat master @a " + s.at(0, 0, 1) + " 2 " + num(1.0 + beat / 80.0));
		}
		// The scythe goes up, and comes down through the player (the pack's doing).
		at(REAPER_SWING, in() + "playsound minecraft:entity.player.attack.sweep master @a " + s.at(0, 0, 1) + " 2 0.5");
		at(REAPER_HIT, hurt(body),
			in() + "particle minecraft:sweep_attack " + s.at(0.3, 0, 1.2) + " 0.2 0.2 0.2 0 2 force",
			blood(s.at(0, 0, 1.1), 20),
			in() + "playsound minecraft:entity.player.hurt master @a " + s.at(0, 0, 1) + " 2 0.7");
		// They die in their seat, and slump there (the pack's doing; not Minecraft's own death, which would tip them over
		// sideways through the arm of the chair and puff them into smoke a moment later)...
		at(REAPER_KILL, in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.8");
		// ...and their soul leaves the body.
		String soul = tag + "_soul";
		at(REAPER_KILL + 3, soul(s.at(0, 0, 0.3), s.facingIn(), seat, NIGHT, tag, soul),
			in() + "particle minecraft:soul " + s.at(0, 0, 1) + " 0.25 0.5 0.25 0.03 30 force",
			in() + "particle minecraft:soul_fire_flame " + s.at(0, 0, 1) + " 0.2 0.4 0.2 0.02 20 force",
			in() + "playsound minecraft:particle.soul_escape master @a " + s.at(0, 0, 1) + " 2 0.8");
		drift(58, soul, 3.1, 26);
		at(85, in() + "particle minecraft:cloud " + s.at(0, 0, 4.2) + " 0.3 0.4 0.3 0.02 20 force");
		vanish(85, soul);
		// The reaper sinks back into the ground.
		drift(72, reaper, -2.2 - REAPER_UP, 18);
		vanish(90, reaper);
		at(72, in() + "particle minecraft:large_smoke " + s.at(REAPER_BEHIND, 0, 0.6) + " 0.4 0.4 0.4 0.01 20 force");
	}
}
