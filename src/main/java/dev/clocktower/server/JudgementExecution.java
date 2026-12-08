package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;

/**
 * Judgement. A column of light comes down around the condemned and lifts them off the ground. Thunder: for a
 * moment their bones show through, then only charred bones hang there, fall, and crumble to ash; or the light
 * sets them down again, unharmed.
 */
final class JudgementExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_JUDGEMENT_DIES = "ct.body.judgement.dies";
	static final String BODY_JUDGEMENT_SURVIVES = "ct.body.judgement.survives";

	JudgementExecution(CircleStage stage) {
		super(stage, new Staging(0, 1.5, 2.8, new double[] {0, 1.75, 0}, STRIKE + 10));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		String lifted = xyz(c.x(), c.y() + 1.0, c.z());
		at(0, standIn(centre(0), 0, seat, dies ? BODY_JUDGEMENT_DIES : BODY_JUDGEMENT_SURVIVES, EXEC, CONDEMNED), nameOver(seat, NAME_HEIGHT),
			prop(c.x(), c.y() + 60, c.z(), "\"minecraft:yellow_stained_glass\"", -0.45, 0, -0.45, 0.9, 40, 0.9, 6, LIT, EXEC, "ct_light"),
			in() + "particle minecraft:end_rod " + centre(6) + " 1.5 2 1.5 0.01 60 force");
		glide(TOLL_2, "ct_light", -60, 12);
		at(TOLL_2, in() + "particle minecraft:end_rod " + centre(4) + " 1 2 1 0.01 60 force",
			in() + "playsound minecraft:block.beacon.ambient master @a " + centre(0) + " 2 0.6");
		at(TOLL_3, in() + "playsound minecraft:block.beacon.power_select master @a " + centre(0) + " 2 0.5");
		// The light lifts them off the ground, and their name with them.
		for (int i = 0; i < 18; i++) {
			at(TOLL_3 + 1 + i, nudge(CONDEMNED, 1.0 / 18));
		}
		glide(TOLL_3 + 1 + BODY_LAG, NAME, 1.0, 18);
		if (dies) {
			// Their bones wait inside them, too small to see. At the flash the two swap sizes: the bones show through,
			// twice, and then bones are all that is left. (Nothing is moved away and back: a body whisked off and
			// back streaks through the light, its cape flying out as if it fell.)
			at(STRIKE - 2, bones(lifted, 0, false, TINY));
			at(STRIKE, in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + centre(0) + " 2 0.8");
			for (int flash = 0; flash < 5; flash++) {
				boolean showBones = flash % 2 == 0;
				at(STRIKE + flash * 2,
					size(CONDEMNED, showBones ? TINY : 1),
					size("ct_bones", showBones ? 1 : TINY),
					in() + "particle minecraft:electric_spark " + centre(1.8) + " 0.5 0.8 0.5 0.12 30 force");
			}
			at(STRIKE + 4, in() + "playsound minecraft:entity.lightning_bolt.impact master @a " + centre(0) + " 2 0.9",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.6",
				in() + "particle minecraft:end_rod " + centre(1.8) + " 0.5 0.9 0.5 0.05 50 force");
			at(STRIKE + 10, "kill @e[tag=" + NAME + "]");
			vanish(STRIKE + 10, CONDEMNED);
			// The bones fall, and crumble to ash.
			at(STRIKE + 20, in() + "tp @e[tag=ct_bones,limit=1] " + centre(0));
			crumble(STRIKE + 30);
		} else {
			// They are still up in the light, their name over them.
			survivorChest = 2.2;
			nameHeight = NAME_HEIGHT + 1.0;
			at(STRIKE, in() + "playsound minecraft:entity.lightning_bolt.thunder master @a " + centre(0) + " 2 0.8",
				in() + "particle minecraft:end_rod " + centre(1.8) + " 0.5 0.9 0.5 0.03 40 force");
			// The light fades without harming them, and sets them down.
			at(AFTERMATH + 2, in() + "playsound minecraft:block.beacon.deactivate master @a " + centre(0) + " 2 1");
			for (int i = 0; i < 18; i++) {
				at(108 + i, nudge(CONDEMNED, -1.0 / 18));
			}
			glide(108 + BODY_LAG, NAME, -1.0, 18);
		}
		glide(LEAVE, "ct_light", 60, 20);
	}
}
