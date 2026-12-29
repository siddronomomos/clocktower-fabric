package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/** Three crows circle down above the seat, dive at the player and peck them to death, and fly off. */
final class CrowsDeath extends NightDeath {
	/** When things happen, in ticks from its start; the stand-in's acting keeps these times. The crows dive, and the third peck kills. */
	static final int CROWS_DIVE = 52;
	static final int CROWS_KILL = CROWS_DIVE + 9;

	/** The stand-in's clip: it sits in its seat. */
	static final String BODY_NIGHT_CROWS = "ct.body.night.crows";

	CrowsDeath(CircleStage stage, int delay) {
		super(stage, delay, CROWS_KILL);
	}

	@Override
	Camera camera(Spot s) {
		// From low down, looking up at them circling (and closer in for the dive: see the scene).
		return new Camera(s.point(-2.7, 0, 1.0), s.point(0, 0, 2.7));
	}

	@Override
	void scene(Spot s, SeatView seat, String tag, String body) {
		at(0, seated(s, seat, BODY_NIGHT_CROWS, NIGHT, tag, body));
		int crows = 3;
		String flock = tag + "_crows";
		List<String> start = new ArrayList<>();
		for (int i = 0; i < crows; i++) {
			double a = 2 * Math.PI * i / crows;
			double[] p = s.point(0, 0, 6);
			// A crow is a grey parrot that does nothing by itself (the pack paints it black): the show flies it.
			start.add(in() + "summon minecraft:parrot " + xyz(p[0] + Math.cos(a) * 1.5, p[1], p[2] + Math.sin(a) * 1.5) + " {Tags:["
				+ tags(NIGHT, tag, tag + "_crow" + i, flock) + "],CustomName:\"" + CircleStage.CROW_NAME + "\",Variant:4,NoAI:1b,NoGravity:1b,Silent:1b,"
				+ "Invulnerable:1b,PersistenceRequired:1b,DeathLootTable:\"minecraft:empty\",attributes:[{id:\"minecraft:scale\",base:1.4d}]}");
		}
		start.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, 5) + " 2 0.5");
		at(0, start);
		// As they come down to dive, the camera is close in front of the seat.
		cut(CROWS_DIVE - 8, new Camera(s.point(-2.2, -0.45, 1.6), s.point(0, 0, 1.35)));
		// Circling down: from 6 blocks up to 2.5, a third of the way round apart, a small step every tick so they
		// glide. They beat their wings by themselves, as birds in the air do.
		int steps = 48;
		for (int step = 0; step < steps; step++) {
			List<String> list = new ArrayList<>();
			double up = 6 - 3.5 * step / (steps - 1.0);
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows + step * 0.15;
				double[] p = s.point(0, 0, up);
				// Flying round: facing along the circle.
				float yaw = CircleStage.yawToward(-Math.sin(a), Math.cos(a));
				list.add(fly(tag + "_crow" + i, new double[] {p[0] + Math.cos(a) * 1.5, p[1], p[2] + Math.sin(a) * 1.5}, yaw, 0));
			}
			if (step % 15 == 6) {
				list.add(in() + "playsound minecraft:entity.parrot.ambient master @a " + s.at(0, 0, up) + " 1.5 " + num(0.45 + 0.05 * (step % 3)));
			}
			at(2 + step, list);
		}
		// The dive: each to its side of the player's head, beak towards it.
		for (int i = 0; i < crows; i++) {
			double a = 2 * Math.PI * i / crows;
			double[] p = s.point(Math.cos(a) * 0.4, Math.sin(a) * 0.4, 1.3);
			at(CROWS_DIVE, fly(tag + "_crow" + i, p, CircleStage.yawToward(s.x() - p[0], s.z() - p[2]), 40));
		}
		// They peck: once, twice, and the third time the player dies in their seat.
		for (int peck = 0; peck < 3; peck++) {
			at(CROWS_DIVE + 1 + peck * 3, hurt(body),
				in() + "particle minecraft:squid_ink " + s.at(0, 0, 1.3) + " 0.3 0.3 0.3 0.02 10 force",
				in() + "playsound minecraft:entity.player.hurt master @a " + s.at(0, 0, 1) + " 2 " + num(0.8 - peck * 0.08),
				peck == 0 ? in() + "playsound minecraft:entity.phantom.bite master @a " + s.at(0, 0, 1) + " 1.5 0.7"
					: in() + "playsound minecraft:entity.parrot.hurt master @a " + s.at(0, 0, 1) + " 1.5 0.5",
				blood(s.at(0, 0, 1.2), 12));
		}
		// The player dies in their seat, and slumps there (the pack's doing: not Minecraft's own death, which would tip
		// them over through the arm of the chair and puff them into smoke).
		at(CROWS_KILL, in() + "playsound minecraft:entity.player.death master @a " + s.at(0, 0, 1) + " 2 0.8");
		// And away, up and out.
		for (int step = 1; step <= 20; step++) {
			List<String> list = new ArrayList<>();
			for (int i = 0; i < crows; i++) {
				double a = 2 * Math.PI * i / crows;
				list.add(fly(tag + "_crow" + i, s.point(Math.cos(a) * 0.4 + step * 0.35, Math.sin(a) * (0.4 + step * 0.15), 1.3 + step * 0.4),
					s.facingIn() + 180, -30));
			}
			at(CROWS_KILL + 1 + step, list);
		}
		vanish(83, flock);
	}

	/**
	 * Puts a crow somewhere, facing a way. Not with /tp: that tells a bird it has landed, and a parrot on the ground
	 * folds its wings. Set like this it stays in the air, and beats them.
	 */
	private static String fly(String crow, double[] p, float yaw, float pitch) {
		return "data merge entity @e[tag=" + crow + ",limit=1] {Pos:[" + num(p[0]) + "d," + num(p[1]) + "d," + num(p[2]) + "d],Rotation:["
			+ num(yaw) + "f," + num(pitch) + "f]}";
	}
}
