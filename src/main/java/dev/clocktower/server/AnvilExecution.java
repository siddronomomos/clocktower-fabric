package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The anvil. It hangs high above on a chain, is let down a little with each toll, and drops: the condemned is
 * flattened under it, and it is hauled up again to show what is left; or the chain catches it just above their head
 * while they duck, and it is hauled away.
 */
final class AnvilExecution extends Execution {
	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_ANVIL_DIES = "ct.body.anvil.dies";
	static final String BODY_ANVIL_SURVIVES = "ct.body.anvil.survives";

	/** A head turned to look straight up, then squashed flat and wide: what an anvil leaves. */
	private static final String FACE_UP_PANCAKE = "{left_rotation:[0f,0f,0f,1f],right_rotation:[-0.70711f,0f,0f,0.70711f],"
		+ "translation:[0f,0f,0f],scale:[2.7f,0.3f,2.7f]}";

	/** How many blocks of chain the anvil hangs from (they go up out of sight). */
	private static final int ANVIL_CHAIN = 14;

	AnvilExecution(CircleStage stage) {
		super(stage, new Staging(0, 1.5, 2.8, new double[] {0, 1.6, 0}, STRIKE + 3));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		List<String> start = new ArrayList<>(List.of(standIn(centre(0), 0, seat, dies ? BODY_ANVIL_DIES : BODY_ANVIL_SURVIVES, EXEC, CONDEMNED),
			nameOver(seat, NAME_HEIGHT), prop(c.x(), c.y() + 16, c.z(), "{id:\"minecraft:anvil\",properties:{facing:\"north\"}}",
				-0.5, 0, -0.5, 1, 1, 1, 10, "", EXEC, "ct_anvil")));
		// It hangs on a chain that goes up out of sight, and is let down on it: the chain moves with it.
		for (int link = 0; link < ANVIL_CHAIN; link++) {
			start.add(prop(c.x(), c.y() + 16, c.z(), "{id:\"minecraft:iron_chain\",properties:{axis:\"y\"}}",
				-0.5, 1 + link, -0.5, 1, 1, 1, 10, "", EXEC, "ct_anvil"));
		}
		at(0, start);
		// While the bell tolls, the camera lies at their feet and looks up past them at the anvil coming down; it is back
		// in front of them for the drop.
		cut(TOLL_1 - 8, cameraAt(c.x(), c.y() + 0.35, c.z() + 2.0, c.x(), c.y() + 4.2, c.z()));
		cut(STRIKE - 7, camera);
		glide(TOLL_1, "ct_anvil", -4, 10);
		at(TOLL_1, in() + "playsound minecraft:block.chain.step master @a " + centre(10) + " 2 0.6");
		glide(TOLL_2, "ct_anvil", -4, 10);
		at(TOLL_2, in() + "playsound minecraft:block.chain.step master @a " + centre(7) + " 2 0.6");
		glide(TOLL_3, "ct_anvil", -3, 10);
		at(TOLL_3, in() + "playsound minecraft:block.chain.step master @a " + centre(5) + " 2 0.6",
			in() + "particle minecraft:white_ash " + centre(4) + " 0.4 0.2 0.4 0 30 force");
		// The anvil comes down through where their name is.
		at(STRIKE, "kill @e[tag=" + NAME + "]");
		if (dies) {
			// The chain is let go: it runs out with a rattle, and the anvil drops.
			glide(STRIKE, "ct_anvil", -4.84, 3);
			at(STRIKE, in() + "playsound minecraft:block.chain.fall master @a " + centre(4) + " 2 0.8");
			// Flattened: only a pancake with their face on it is left under the anvil.
			vanish(STRIKE + 2, CONDEMNED);
			at(STRIKE + 3, head(xyz(c.x(), c.y() + 0.08, c.z()), seat, FACE_UP_PANCAKE, EXEC, "ct_head"),
				in() + "playsound minecraft:block.anvil.land master @a " + centre(0) + " 2 0.7",
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(0) + " 2 0.6",
				in() + "particle minecraft:cloud " + centre(0.2) + " 0.7 0.1 0.7 0.05 30 force",
				blood(centre(0.3), 60), gore(centre(0.3), 20));
			pool(STRIKE + 4, c.x(), c.y(), c.z(), 2.0, 30, EXEC, "ct_pool");
			// It is hauled up again, slowly, to show what is left of them; then away.
			glide(STRIKE + 16, "ct_anvil", 1.7, 14);
			at(STRIKE + 16, in() + "playsound minecraft:block.chain.step master @a " + centre(1) + " 2 0.5");
			glide(LEAVE, "ct_anvil", 14, 20);
		} else {
			// It drops, and the chain catches it just above their head with a jerk; then it is hauled away. (Their name
			// comes back when it has gone.)
			survivorChest = 0.9;
			sparedName = RISE_FROM + 6;
			// They duck under it, and straighten up as it is hauled off (the pack's doing: Minecraft's own crouch is a jump).
			glide(STRIKE, "ct_anvil", -2.8, 4);
			at(STRIKE, in() + "playsound minecraft:block.chain.fall master @a " + centre(4) + " 2 0.8");
			at(STRIKE + 4, in() + "playsound minecraft:block.anvil.place master @a " + centre(2) + " 2 1.4",
				in() + "playsound minecraft:block.chain.hit master @a " + centre(4) + " 2 0.7");
			glide(RISE_FROM, "ct_anvil", 14, 30);
			at(RISE_FROM, in() + "playsound minecraft:block.chain.step master @a " + centre(3) + " 2 0.6");
		}
	}
}
