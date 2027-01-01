package dev.creativeorigins.client;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

/** What Origin Realms stores on its items: the model number, the paint colour and the badges in the lore. */
final class Cosmetics {
	static final int MANNEQUIN_ITEM = 6913;
	static final int PAINTBRUSH_ITEM = 6911;
	/** The character the server's resource pack draws as the PAINTABLE badge. */
	static final String PAINTABLE_BADGE = "\ua45e";

	private Cosmetics() {
	}

	static int model(ItemStack stack) {
		CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
		Float value = data == null ? null : data.getFloat(0);
		return value == null ? -1 : value.intValue();
	}

	static boolean isMannequinItem(ItemStack stack) {
		return stack.is(Items.PAPER) && model(stack) == MANNEQUIN_ITEM;
	}

	static boolean isPaintbrush(ItemStack stack) {
		return stack.is(Items.FIREWORK_STAR) && model(stack) == PAINTBRUSH_ITEM;
	}

	static boolean isPaintable(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		boolean badge = lore != null && lore.lines().stream().anyMatch(line -> line.getString().contains(PAINTABLE_BADGE));
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return badge || data != null && data.toString().contains("_paintable");
	}

	static @Nullable Integer color(ItemStack stack) {
		FireworkExplosion firework = stack.get(DataComponents.FIREWORK_EXPLOSION);
		if (firework != null && !firework.colors().isEmpty()) {
			return firework.colors().getInt(0);
		}
		DyedItemColor dye = stack.get(DataComponents.DYED_COLOR);
		return dye == null ? null : dye.rgb();
	}

	/**
	 * Gold, galaxy, molten, matrix, chrome, glitch, iridescent and void, as the colour list gives them. What is worn or
	 * placed in one of these glows, which the pack's shader takes from the colour being one step on.
	 */
	private static final java.util.Set<Integer> GLOWING = java.util.Set.of(0xFF02FF, 0xFF04FF, 0xFF06FF, 0xFF0CFF, 0xFF0EFF,
		0xFF10FF, 0xFF16FF, 0xFF18FF);

	/** Gives an item in a glowing finish its shine. */
	static void shine(ItemStack stack) {
		FireworkExplosion firework = stack.get(DataComponents.FIREWORK_EXPLOSION);
		if (firework != null && !firework.colors().isEmpty() && GLOWING.contains(firework.colors().getInt(0) & 0xFFFFFF)) {
			stack.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(firework.shape(),
				it.unimi.dsi.fastutil.ints.IntList.of((firework.colors().getInt(0) & 0xFFFFFF) + 0x100), firework.fadeColors(),
				firework.hasTrail(), firework.hasTwinkle()));
		}
		DyedItemColor dye = stack.get(DataComponents.DYED_COLOR);
		if (dye != null && GLOWING.contains(dye.rgb() & 0xFFFFFF)) {
			stack.set(DataComponents.DYED_COLOR, new DyedItemColor((dye.rgb() & 0xFFFFFF) + 0x100));
		}
	}

	/** A copy of the item in another colour, stored the way the item already stores one. */
	static ItemStack painted(ItemStack stack, int color) {
		ItemStack copy = stack.copy();
		FireworkExplosion old = copy.get(DataComponents.FIREWORK_EXPLOSION);
		if (old == null && copy.has(DataComponents.DYED_COLOR)) {
			copy.set(DataComponents.DYED_COLOR, new DyedItemColor(color));
		} else {
			copy.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(
				old == null ? FireworkExplosion.Shape.SMALL_BALL : old.shape(), it.unimi.dsi.fastutil.ints.IntList.of(color),
				it.unimi.dsi.fastutil.ints.IntList.of(), false, false));
		}
		shine(copy);
		return copy;
	}

	static List<net.minecraft.network.chat.Component> lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		return lore == null ? List.of() : lore.lines();
	}
}
