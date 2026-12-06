package dev.clocktower.client.mixin;

import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The boss bars at the top of the screen, to count them: the mod's count and night row are drawn under however many
 * there are (its own timer, a map's or a datapack's bars), not over them.
 */
@Mixin(BossHealthOverlay.class)
public interface BossBarsAccessor {
	@Accessor("events")
	Map<UUID, LerpingBossEvent> clocktower$events();
}
