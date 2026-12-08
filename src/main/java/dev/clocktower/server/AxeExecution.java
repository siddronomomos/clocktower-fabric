package dev.clocktower.server;

import dev.clocktower.server.Stage.SeatView;
import java.util.ArrayList;
import java.util.List;

/**
 * The headsman's axe. A block rises from the floor and the condemned kneels at it, their neck across it; the
 * executioner raises the axe with the tolls and strikes. Their head comes off and rolls away; or the axe is
 * stopped half way, and they get up again.
 */
final class AxeExecution extends Execution {
	/** They kneel down at the block between these ticks; the animation pack's clips keep these times too. */
	static final int KNEEL_FROM = 12;
	static final int KNEEL_TO = 26;

	/** The clips of the condemned's stand-in: what it acts when they die, and when they are spared. */
	static final String BODY_AXE_DIES = "ct.body.axe.dies";
	static final String BODY_AXE_SURVIVES = "ct.body.axe.survives";

	AxeExecution(CircleStage stage) {
		super(stage, new Staging(-22, 1.5, 2.7, new double[] {0.35, 1.1, -0.3}, AXE_CHOP));
	}

	@Override
	void scene(SeatView seat, boolean dies) {
		Settings.Circle c = circle();
		// The condemned faces east; the block is in front of them and the executioner beside it, to the north.
		double block = c.x() + 0.89;
		double ex = c.x() + 0.85;
		double ez = c.z() - 1.3;
		List<String> start = new ArrayList<>();
		start.add(standIn(centre(0), -90, seat, dies ? BODY_AXE_DIES : BODY_AXE_SURVIVES, EXEC, CONDEMNED));
		start.add(nameOver(seat, 2.5));
		start.add(model("block", block, c.y() - 0.5, c.z(), 10, EXEC, "ct_block"));
		start.addAll(executioner(dies ? "Executioner.axe.dies" : "Executioner.axe.survives", "minecraft:iron_axe", ex, ez, 0));
		at(0, start);
		outOfTheFloor(0, 3, "ct_block", 0.5, 10);
		at(3, in() + "playsound minecraft:block.wood.place master @a " + centre(0) + " 2 0.5");
		// They kneel at the block (the pack folds their legs back and bends them over it as they go down), lowered just
		// as fast as their legs fold, so that their legs rest on the floor all the way down.
		follow(CONDEMNED, KNEEL_FROM, KNEEL_TO, t -> -kneelDepth(ease(t, KNEEL_FROM, KNEEL_TO)));
		// The axe rises with the first toll, stays up until the third has rung, and falls (the pack's doing).
		at(STRIKE, in() + "playsound minecraft:entity.player.attack.sweep master @a " + centre(0) + " 2 0.6");
		if (dies) {
			String neck = xyz(c.x() + 0.62, c.y() + 0.62, c.z());
			at(AXE_CHOP, hurt(CONDEMNED), blood(neck, 50), gore(neck, 16),
				in() + "playsound minecraft:entity.player.hurt master @a " + centre(1) + " 2 0.8",
				in() + "playsound minecraft:entity.player.attack.crit master @a " + centre(1) + " 2 0.7",
				in() + "playsound minecraft:block.wood.hit master @a " + centre(0) + " 2 0.6",
				// Their head comes off: it drops beyond the block...
				head(xyz(c.x() + 0.98, c.y() + 0.25, c.z()), seat, transform(0, 0.42, 0, NO_ROTATION, 1, 1, 1), EXEC, "ct_head"));
			at(AXE_CHOP + 2, reshape("ct_head", 4, transform(0.42, 0, 0.05, aboutZ(-90), 1, 1, 1)));
			// ...and rolls away across the floor.
			for (int i = 1; i <= 4; i++) {
				at(AXE_CHOP + 3 + i * 4, reshape("ct_head", 4, transform(0.42 + 0.3 * i, 0, 0.05 + 0.1 * i, aboutZ(-90 - 90 * i), 1, 1, 1)),
					blood(xyz(c.x() + 1.4 + 0.3 * i, c.y() + 0.15, c.z() + 0.05 + 0.1 * i), 4));
			}
			at(AXE_CHOP + 10, in() + "playsound minecraft:entity.player.death master @a " + centre(0) + " 2 0.8");
			pool(AXE_CHOP + 4, c.x() + 1.05, c.y(), c.z(), 1.4, 34, EXEC, "ct_pool");
		} else {
			// The axe is stopped half way; they flinch, and get up again.
			survivorChest = 0.75;
			at(AXE_CHOP, in() + "playsound minecraft:item.shield.block master @a " + centre(0) + " 2 0.8");
			// Up again as their legs unfold, standing on them all the way.
			follow(CONDEMNED, RISE_FROM, RISE_TO, t -> kneelDepth(1) - kneelDepth(1 - ease(t, RISE_FROM, RISE_TO)));
		}
		intoTheFloor(LEAVE, "ct_block", -0.6, 12);
		executionerLeaves(END - 4, ex, ez);
	}
}
