package dev.clocktower.client.mixin;

import dev.clocktower.client.CushionYaw;
import net.minecraft.client.renderer.entity.state.CushionRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Gives a cushion's render state room for the exact way it faces (see {@link CushionAngleMixin}). */
@Mixin(CushionRenderState.class)
abstract class CushionRenderStateMixin implements CushionYaw {
	@Unique
	private float clocktower$exactYaw;

	@Override
	public float clocktower$yaw() {
		return clocktower$exactYaw;
	}

	@Override
	public void clocktower$setYaw(float yaw) {
		clocktower$exactYaw = yaw;
	}
}
