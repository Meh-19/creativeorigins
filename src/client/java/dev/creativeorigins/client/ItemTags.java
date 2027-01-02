package dev.creativeorigins.client;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Which Origin Realms item a stack from the catalog is. */
final class ItemTags {
	private ItemTags() {
	}

	/** The id without its namespace, or empty for an ordinary item. */
	static String id(ItemStack stack) {
		String id = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("creativeorigins_id", "");
		return id.substring(id.indexOf(':') + 1);
	}
}
