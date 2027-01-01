package dev.creativeorigins.client;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * The server's items are vanilla items wearing its models. The advanced tooltip names them by the server's own id
 * rather than as paper or a note block.
 */
final class ItemIds {
	private static final String MOD_NAME = "Minecraft";

	private ItemIds() {
	}

	static void register() {
		Identifier last = Identifier.fromNamespaceAndPath("creativeorigins", "ids");
		ItemTooltipCallback.EVENT.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, last);
		ItemTooltipCallback.EVENT.register(last, (stack, context, flag, lines) -> {
			String id = of(stack);
			if (id == null) {
				return;
			}
			String vanilla = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			for (int i = 1; i < lines.size(); i++) {
				String text = lines.get(i).getString();
				if (text.equals(vanilla)) {
					lines.set(i, Component.literal(id).setStyle(lines.get(i).getStyle()));
				} else if (text.equals(MOD_NAME)) {
					// The mod-name line other mods add under the tooltip.
					lines.set(i, Component.literal(id.substring(0, id.indexOf(':'))).setStyle(lines.get(i).getStyle()));
				}
			}
		});
	}

	static String of(ItemStack stack) {
		CompoundTag custom = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
		for (String key : new String[] {"creativeorigins_id", CosmeticData.ID}) {
			String id = custom.getStringOr(key, "");
			if (id.contains(":")) {
				return id;
			}
		}
		String server = custom.getCompoundOrEmpty("$polymer:stack").getStringOr("id", "");
		if (server.contains(":")) {
			return server;
		}
		CosmeticData.Entry cosmetic = custom.contains("PublicBukkitValues") ? CosmeticData.of(stack) : null;
		return cosmetic == null ? null : Catalog.NAMESPACE + ":" + cosmetic.id();
	}
}
