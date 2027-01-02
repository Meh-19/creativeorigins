package dev.creativeorigins.client;

import dev.creativeorigins.client.mixin.DisplayAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;

/**
 * The little cube over the ruby ATM: it turns twice while it rises and falls, every 85 ticks, which is also how often
 * the ATM hums. The steps are the ones Origin Realms sends, in 1/4096 of a block.
 */
final class Atm {
	static final int LOOP = 85;
	/** Where the cube rests, above the middle of the ATM's block. */
	private static final double REST = 0.406;
	private static final int[] STEPS = {
		35, 56, 75, 90, 103, 115, 123, 128, 133, 134, 132, 129, 123, 115, 103, 90, 74, 56, 36, 12, 0,
		-43, -52, -68, -83, -96, -106, -115, -121, -126, -127, -128, -125, -121, -115, -106, -96, -83, -68, -52, -32, 0, 0,
		32, 52, 68, 83, 96, 106, 115, 121, 125, 128, 127, 126, 121, 115, 106, 96, 83, 68, 52, 32, 0, 0,
		-41, -62, -81, -98, -112, -123, -132, -137, -140, -140, -137, -132, -123, -112, -98, -81, -62, -39, -13, 12};
	private static final double[] HEIGHT = new double[LOOP];

	static {
		int sum = 0;
		for (int i = 0; i < LOOP; i++) {
			sum += STEPS[i];
			HEIGHT[i] = sum / 4096.0;
		}
	}

	private Atm() {
	}

	static void spin(ServerLevel level, Display.ItemDisplay cube) {
		// The block the ATM stands in, as noted on each of its parts.
		String cell = cube.entityTags().stream().filter(tag -> tag.startsWith(Furniture.CELL)).findFirst().orElse(null);
		if (cell == null || Cosmetics.model(cube.getSlot(0).get()) != 1051) {
			return;
		}
		String[] at = cell.substring(Furniture.CELL.length()).split(",");
		int tick = (int)(level.getGameTime() % LOOP);
		cube.getEntityData().set(DisplayAccessor.creativeorigins$moveDuration(), 3);
		cube.snapTo(Integer.parseInt(at[0]) + 0.5, Integer.parseInt(at[1]) + 0.5 + REST + HEIGHT[tick],
			Integer.parseInt(at[2]) + 0.5, -720.0F * tick / LOOP, 0.0F);
	}
}
