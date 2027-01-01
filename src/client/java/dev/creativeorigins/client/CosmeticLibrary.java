package dev.creativeorigins.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mannequin, the paintbrushes and every cosmetic the player's recordings have seen. No textures or models ship with
 * the mod: they all come from the server's resource pack.
 */
final class CosmeticLibrary {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	private static final String[] FINISHES = {"Rainbow", "Gold", "Galaxy", "Molten", "Bubble", "Floral", "Matrix", "Chrome", "Glitch",
		"Iridescent", "Void", "Glacial", "Soap"};
	private static final int[] FINISH_COLORS = {16711935, 16712447, 16712959, 16713471, 16713983, 16714495, 16715007, 16715519, 16716031,
		16717567, 16718079, 16718591, 16719615};

	/** The mannequin and paintbrush items, decoded only once a world's registries are available. */
	private static JsonObject tools;

	private CosmeticLibrary() {
	}

	/** Cosmetic id to item data, for /give. */
	static Map<String, CompoundTag> ids() {
		Map<String, CompoundTag> ids = new LinkedHashMap<>();
		CosmeticData.all().values().stream().filter(entry -> entry.part() != Mannequins.Part.BALLOON)
			.forEach(entry -> ids.put(entry.id(), entry.item()));
		return ids;
	}

	private static synchronized JsonObject tools() {
		if (tools == null) {
			try (Reader reader = new InputStreamReader(CosmeticLibrary.class.getResourceAsStream("/assets/creativeorigins/tools.json"),
				StandardCharsets.UTF_8)) {
				tools = JsonParser.parseReader(reader).getAsJsonObject();
			} catch (IOException e) {
				LOG.error("Could not load the mannequin items", e);
				tools = new JsonObject();
			}
		}
		return tools;
	}

	private static ItemStack plain(ItemStack stack, int model, String name) {
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float)model), List.of(), List.of(), List.of()));
		stack.set(DataComponents.ITEM_NAME, Component.literal(name));
		return stack;
	}

	static ItemStack mannequin(HolderLookup.Provider registries) {
		ItemStack mannequin = decode(tools().get("Mannequin"), registries.createSerializationContext(JsonOps.INSTANCE));
		return mannequin != null ? mannequin : plain(Items.PAPER.getDefaultInstance(), Cosmetics.MANNEQUIN_ITEM, "Mannequin");
	}

	/** A paintbrush for every finish. */
	private static List<ItemStack> finishes(ItemStack brush) {
		List<ItemStack> items = new ArrayList<>();
		for (int i = 0; i < FINISHES.length; i++) {
			// Every finish is a colour of its own; gold is stored as the glowing one the server draws.
			ItemStack finish = Cosmetics.painted(brush, FINISH_COLORS[i]);
			finish.set(DataComponents.ITEM_NAME, Component.literal(FINISHES[i] + " Paintbrush"));
			items.add(finish);
		}
		return items;
	}

	/** The plain paintbrush and the finishes, for the catalog's tools tab. */
	static List<ItemStack> brushes(HolderLookup.Provider registries) {
		ItemStack decoded = decode(tools().get("Paintbrush"), registries.createSerializationContext(JsonOps.INSTANCE));
		ItemStack brush = decoded != null ? decoded : plain(Items.FIREWORK_STAR.getDefaultInstance(), Cosmetics.PAINTBRUSH_ITEM, "Paintbrush");
		List<ItemStack> items = new ArrayList<>(List.of(brush));
		items.addAll(finishes(brush));
		return items;
	}

	private static ItemStack decode(JsonElement element, com.mojang.serialization.DynamicOps<JsonElement> ops) {
		ItemStack item = element == null ? null : ItemStack.CODEC.parse(ops, element).resultOrPartial().map(stack -> stack.copyWithCount(1))
			.orElse(null);
		if (item != null) {
			// The server's own note of what it really is. Mods with Polymer in them leave items carrying it out of creative tabs.
			CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.remove("$polymer:stack"));
		}
		return item;
	}
}
