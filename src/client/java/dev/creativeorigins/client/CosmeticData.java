package dev.creativeorigins.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/** Every cosmetic in the server's wardrobe: which slot it goes in, its item and the styles it can be switched between. */
final class CosmeticData {
	/** Kept apart from the furniture and block id, which some cosmetics share a name with. */
	static final String ID = "creativeorigins_cosmetic";

	record Style(String name, int model) {
	}

	record Entry(String id, Mannequins.Part part, CompoundTag item, List<Style> styles) {
	}

	private static Map<String, Entry> entries;
	private static final Map<String, Entry> BY_MODEL = new HashMap<>();

	private CosmeticData() {
	}

	static synchronized Map<String, Entry> all() {
		if (entries != null) {
			return entries;
		}
		entries = new LinkedHashMap<>();
		try (Reader reader = new InputStreamReader(CosmeticData.class.getResourceAsStream("/assets/creativeorigins/cosmetics.json"),
			StandardCharsets.UTF_8)) {
			for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
				JsonObject json = element.getAsJsonObject();
				String id = json.get("id").getAsString();
				Mannequins.Part part = switch (json.get("cat").getAsString()) {
					case "hat" -> Mannequins.Part.HAT;
					case "backswag" -> Mannequins.Part.BACK;
					case "balloon" -> Mannequins.Part.BALLOON;
					default -> Mannequins.Part.PROP;
				};
				List<Style> styles = new ArrayList<>();
				for (var style : json.getAsJsonArray("styles")) {
					styles.add(new Style(style.getAsJsonArray().get(0).getAsString(), style.getAsJsonArray().get(1).getAsInt()));
				}
				String base = json.get("item").getAsString();
				CompoundTag item = item(id, json.get("name").getAsString(), base,
					TagParser.parseCompoundFully(json.get("data").getAsString()));
				Entry entry = new Entry(id, part, item, styles);
				entries.put(id, entry);
				CompoundTag components = item.getCompoundOrEmpty("components");
				components.getCompoundOrEmpty("minecraft:custom_model_data").getList("floats")
					.ifPresent(floats -> BY_MODEL.putIfAbsent(base + ":" + (int)floats.getFloatOr(0, -1), entry));
				styles.forEach(style -> BY_MODEL.putIfAbsent(base + ":" + style.model, entry));
			}
		} catch (IOException | CommandSyntaxException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not load the cosmetics", e);
		}
		return entries;
	}

	/** The real cosmetic inside a wardrobe menu entry, without the menu's click hints. */
	private static CompoundTag item(String id, String name, String base, CompoundTag data) {
		CompoundTag components = data.getCompoundOrEmpty("$polymer:stack").getCompoundOrEmpty("components").copy();
		components.keySet().removeIf(key -> !key.startsWith("minecraft:"));
		components.put("minecraft:item_name", StringTag.valueOf(name));
		ListTag lore = new ListTag();
		for (Tag line : components.getListOrEmpty("minecraft:lore")) {
			if (!line.toString().contains("Click to")) {
				lore.add(line);
			}
		}
		components.put("minecraft:lore", lore);
		CompoundTag custom = components.getCompoundOrEmpty("minecraft:custom_data");
		custom.putString(ID, Catalog.NAMESPACE + ":" + id);
		components.put("minecraft:custom_data", custom);
		CompoundTag item = new CompoundTag();
		item.putString("id", base);
		item.putInt("count", 1);
		item.put("components", components);
		return item;
	}

	/** The wardrobe entry for a cosmetic item, however it was come by; null for an ordinary item. */
	static @Nullable Entry of(ItemStack stack) {
		all();
		CompoundTag custom = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
		String id = custom.getCompoundOrEmpty("PublicBukkitValues").getStringOr("Cosmetic", "");
		Entry entry = entries.get(id.substring(id.indexOf(':') + 1));
		if (entry == null && Cosmetics.model(stack) >= 0) {
			entry = BY_MODEL.get(stack.typeHolder().getRegisteredName() + ":" + Cosmetics.model(stack));
		}
		return entry;
	}

	/** Null if the item is not a cosmetic, so only a hand can hold it. */
	static Mannequins.@Nullable Part slot(ItemStack stack) {
		if (Balloons.isBalloon(stack)) {
			return Mannequins.Part.BALLOON;
		}
		Entry entry = of(stack);
		return entry == null ? null : entry.part;
	}

	static boolean hasStyles(ItemStack stack) {
		if (Balloons.isBalloon(stack)) {
			return Balloons.hasStyles(stack);
		}
		Entry entry = of(stack);
		return entry != null && entry.styles.size() > 1;
	}

	/** The name of the style the item is in; null if it has only one. */
	static @Nullable String style(ItemStack stack) {
		Entry entry = Balloons.isBalloon(stack) ? null : of(stack);
		if (entry != null) {
			for (Style style : entry.styles) {
				if (style.model == Cosmetics.model(stack)) {
					return style.name;
				}
			}
		}
		return null;
	}

	/** A copy of the item in its next style, keeping its colour. */
	static ItemStack nextStyle(net.minecraft.core.HolderLookup.Provider registries, ItemStack stack) {
		if (Balloons.isBalloon(stack)) {
			return Balloons.nextStyle(registries, stack);
		}
		Entry entry = of(stack);
		int next = 0;
		for (int i = 0; i < entry.styles.size(); i++) {
			if (entry.styles.get(i).model == Cosmetics.model(stack)) {
				next = (i + 1) % entry.styles.size();
			}
		}
		ItemStack copy = stack.copy();
		CustomModelData old = copy.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
		List<Float> floats = new ArrayList<>(old.floats());
		if (floats.isEmpty()) {
			floats.add(0.0F);
		}
		floats.set(0, (float)entry.styles.get(next).model);
		copy.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(floats, old.flags(), old.strings(), old.colors()));
		return copy;
	}
}
