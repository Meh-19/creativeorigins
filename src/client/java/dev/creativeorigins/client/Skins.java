package dev.creativeorigins.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Tool skins. A skin is another model number on the tool; which number is read from the server's resource pack, by the
 * model's name. The smithing table puts one on, and the salvaging table takes it off again.
 */
public final class Skins {
	private static final String TOKEN = "_skin_token";
	private static final String SKIN = "creativeorigins_skin";
	private static final String BEFORE = "creativeorigins_unskinned";
	private static final String LINES = "creativeorigins_skin_lines";
	/** Skins whose name is not the name of their model. */
	private static final Map<String, String> MODELS = Map.ofEntries(
		Map.entry("heroic_sword", "abandoned_blade"), Map.entry("cyber_sword", "rave_sword"), Map.entry("raid_axe", "battle_axe"),
		Map.entry("raid_shield", "illager_shield"), Map.entry("tribal_spear", "primitive_spear"),
		Map.entry("sickle_hoe", "sickle"), Map.entry("space_drill_pickaxe", "space_drill"),
		Map.entry("punk_bat_sword", "punk_bat"));

	private Skins() {
	}

	/** The skin a token stands for, such as easter_sword, or null. */
	private static @Nullable String skin(ItemStack token) {
		String id = ItemTags.id(token);
		return id.endsWith(TOKEN) ? id.substring(0, id.length() - TOKEN.length()) : null;
	}

	public static boolean isToken(ItemStack stack) {
		return skin(stack) != null;
	}

	private static String base(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	public static boolean isTool(ItemStack stack) {
		String base = base(stack);
		return base.equals("bow") || base.equals("shield")
			|| base.endsWith("_sword") || base.endsWith("_axe") || base.endsWith("_pickaxe")
			|| base.endsWith("_shovel") || base.endsWith("_hoe") || base.endsWith("_spear");
	}

	private static String model(String skin) {
		String named = MODELS.get(skin);
		if (named != null) {
			return named;
		}
		return skin.replaceFirst("^lucky_", "shamrock_").replaceFirst("^marigold_", "muerte_")
			.replaceFirst("^rosegold_", "rose_gold_");
	}

	/** The tool wearing the token's skin, or empty if this skin does not go on this tool. */
	public static ItemStack apply(ItemStack tool, ItemStack token, HolderLookup.Provider registries) {
		String skin = skin(token);
		if (skin == null || !isTool(tool)) {
			return ItemStack.EMPTY;
		}
		String kind = skin.substring(skin.lastIndexOf('_') + 1);
		String base = base(tool);
		if (!base.equals(kind) && !base.endsWith("_" + kind)) {
			return ItemStack.EMPTY;
		}
		Integer number = number(base, model(skin));
		if (number == null) {
			return ItemStack.EMPTY;
		}
		// One skin at a time: take the old one off first.
		ItemStack result = stripped(tool);
		result.setCount(1);
		float before = result.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY).floats().stream()
			.findFirst().orElse(-1.0F);
		setModel(result, number);

		List<Component> lore = new ArrayList<>();
		String name = token.getHoverName().getString().replaceFirst("^[^A-Za-z]+", "").replaceFirst(" Skin$", "");
		name = name.replaceFirst("(?i) (sword|axe|pickaxe|shovel|hoe|bow|shield|spear)$", "");
		lore.add(Component.empty().append(Component.literal(icon(tool)).withStyle(s -> s.withColor(0xFFFFFF).withItalic(false)))
			.append(Component.literal(" + " + name + " Skin").withStyle(s -> s.withColor(0xA7AEBA).withItalic(false))));
		for (Component line : token.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
			if (line.getString().contains("Exclusive")) {
				lore.add(line);
			}
		}
		lore.add(Component.empty());
		int added = lore.size();
		lore.addAll(result.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
		result.set(DataComponents.LORE, new ItemLore(lore));
		CustomData.update(DataComponents.CUSTOM_DATA, result, tag -> {
			tag.putString(SKIN, ItemTags.id(token));
			tag.putFloat(BEFORE, before);
			tag.putInt(LINES, added);
		});
		return result;
	}

	/**
	 * The little picture of this tool, from the server pack's own row of item icons: its own kind of gear if the pack
	 * draws one (a toxic sword, a platinum bow), else the vanilla item's.
	 */
	private static String icon(ItemStack tool) {
		var resource = Minecraft.getInstance().getResourceManager()
			.getResource(Identifier.withDefaultNamespace("font/default_base.json"));
		if (resource.isEmpty()) {
			return "";
		}
		Map<String, String> icons = new HashMap<>();
		try (Reader reader = resource.get().openAsReader()) {
			for (JsonElement element : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("providers")) {
				JsonObject provider = element.getAsJsonObject();
				if (provider.has("file") && provider.has("chars")) {
					String file = provider.get("file").getAsString();
					icons.putIfAbsent(file.substring(file.lastIndexOf('/') + 1).replace(".png", ""),
						provider.getAsJsonArray("chars").get(0).getAsString());
				}
			}
		} catch (IOException | RuntimeException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not read the item icons", e);
		}
		String base = base(tool);
		String kind = base.substring(base.lastIndexOf('_') + 1);
		// Wooden and golden gear are drawn under the vanilla names; a shield has no material at all.
		String found = icons.get(ItemTags.id(tool));
		if (found == null) {
			found = icons.get(base);
		}
		return found != null ? found : icons.getOrDefault(kind, "");
	}

	private static CompoundTag data(ItemStack stack) {
		return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
	}

	/** The catalog id of the token for the skin this tool wears, or null. */
	static @Nullable String worn(ItemStack tool) {
		String id = data(tool).getStringOr(SKIN, "");
		return id.isEmpty() ? null : id;
	}

	/** The tool as it was before it was skinned. */
	static ItemStack stripped(ItemStack tool) {
		ItemStack copy = tool.copy();
		if (worn(tool) == null) {
			return copy;
		}
		float before = data(tool).getFloatOr(BEFORE, -1.0F);
		if (before < 0) {
			copy.remove(DataComponents.CUSTOM_MODEL_DATA);
		} else {
			setModel(copy, before);
		}
		List<Component> lines = copy.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
		copy.set(DataComponents.LORE, new ItemLore(new ArrayList<>(
			lines.subList(Math.min(lines.size(), data(tool).getIntOr(LINES, 0)), lines.size()))));
		CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> {
			tag.remove(SKIN);
			tag.remove(BEFORE);
			tag.remove(LINES);
		});
		return copy;
	}

	private static void setModel(ItemStack stack, float number) {
		CustomModelData old = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(number), old.flags(), old.strings(), old.colors()));
	}

	/** The model number under which the pack draws this gear on this vanilla item. */
	private static @Nullable Integer number(String base, String model) {
		var resource = Minecraft.getInstance().getResourceManager()
			.getResource(Identifier.withDefaultNamespace("items/" + base + ".json"));
		if (resource.isEmpty()) {
			return null;
		}
		try (Reader reader = resource.get().openAsReader()) {
			return find(JsonParser.parseReader(reader), model);
		} catch (IOException | RuntimeException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not read the models for {}", base, e);
			return null;
		}
	}

	private static @Nullable Integer find(JsonElement node, String model) {
		if (node.isJsonObject()) {
			JsonObject object = node.getAsJsonObject();
			if (object.has("threshold") && object.has("model")) {
				String text = object.get("model").toString();
				if (text.contains("/" + model + "\"") || text.contains("/" + model + "_standby\"")) {
					return object.get("threshold").getAsInt();
				}
			}
			for (var entry : object.entrySet()) {
				Integer found = find(entry.getValue(), model);
				if (found != null) {
					return found;
				}
			}
		} else if (node.isJsonArray()) {
			for (JsonElement element : node.getAsJsonArray()) {
				Integer found = find(element, model);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}
}
