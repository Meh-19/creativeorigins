package dev.creativeorigins.client;

import net.minecraft.world.item.ItemStack;

/** The soap-bubble finish. The pack's shader only finishes what is tinted with it, so the mod tints the whole item. */
public final class Soap {
	private static final int COLOR = 0xFF1EFF;
	public static final int TINT = 0xFF000000 | COLOR;

	private Soap() {
	}

	public static boolean is(ItemStack stack) {
		Integer color = stack.isEmpty() ? null : Cosmetics.color(stack);
		return color != null && (color & 0xFFFFFF) == COLOR;
	}

	public static boolean is(int[] tints) {
		for (int tint : tints) {
			if ((tint & 0xFFFFFF) == COLOR) {
				return true;
			}
		}
		return false;
	}
}
