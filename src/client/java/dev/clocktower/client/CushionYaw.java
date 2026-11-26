package dev.clocktower.client;

/**
 * The exact way a cushion faces, kept in its render state. Minecraft draws a cushion squared to north, south, east or
 * west; the circle's face its middle, at any angle, and lie in chairs turned the same way. (Cushions players place are
 * always squared already, so they look as before.) See the cushion mixins.
 */
public interface CushionYaw {
	float clocktower$yaw();

	void clocktower$setYaw(float yaw);
}
