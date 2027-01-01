package dev.creativeorigins.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Origin Realms' /catalog: the same tabs in the creative inventory, and every item under its own id for /give. The list
 * holds item data only; what the items look like comes from the server's resource pack.
 */
public final class Catalog {
	public static final String NAMESPACE = "originrealms";

	private record Entry(@Nullable String id, CompoundTag item) {
	}

	private record Tab(String name, CompoundTag icon, List<Integer> items) {
	}

	private static final Set<String> OWN_TOOLS = Set.of(NAMESPACE + ":paintbrush", NAMESPACE + ":chisel");
	private static final Set<String> OWN_BLOCKS = Set.of(NAMESPACE + ":mannequin", NAMESPACE + ":statue");
	private static final List<Entry> ENTRIES = new ArrayList<>();
	private static final List<Tab> TABS = new ArrayList<>();
	private static Map<String, CompoundTag> ids;

	private Catalog() {
	}

	private static void load() {
		try (Reader reader = new InputStreamReader(Catalog.class.getResourceAsStream("/assets/creativeorigins/catalog.json"),
			StandardCharsets.UTF_8)) {
			JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
			for (var element : root.getAsJsonArray("items")) {
				JsonObject entry = element.getAsJsonObject();
				ENTRIES.add(new Entry(entry.get("id").isJsonNull() ? null : entry.get("id").getAsString(), tag(entry.getAsJsonObject("item"))));
			}
			for (var element : root.getAsJsonArray("tabs")) {
				JsonObject tab = element.getAsJsonObject();
				JsonArray members = tab.getAsJsonArray("items");
				List<Integer> items = new ArrayList<>();
				members.forEach(member -> items.add(member.getAsInt()));
				TABS.add(new Tab(tab.get("name").getAsString(), tag(tab.getAsJsonObject("icon")), items));
			}
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not load the catalog", e);
		}
	}

	private static CompoundTag tag(JsonObject json) {
		Tag tag = new Dynamic<>(JsonOps.INSTANCE, json).convert(NbtOps.INSTANCE).getValue();
		return (CompoundTag)tag;
	}

	static void register() {
		load();
		for (int i = 0; i < TABS.size(); i++) {
			Tab tab = TABS.get(i);
			boolean tools = tab.name.equals("Tools & Utilities");
			boolean functional = tab.name.equals("Functional Blocks");
			Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("creativeorigins", "catalog_" + i),
				FabricCreativeModeTab.builder()
					.title(Component.literal(tab.name))
					.icon(() -> icon(tab.icon))
					.displayItems((parameters, output) -> {
						var ops = parameters.holders().createSerializationContext(NbtOps.INSTANCE);
						// The game refuses the same stack twice in one tab.
						Set<ItemStack> stacks = ItemStackLinkedSet.createTypeAndComponentsSet();
						for (int index : tab.items) {
							// The mod's own working versions of these are added below, once each.
							String id = ENTRIES.get(index).id;
							if (tools && (OWN_TOOLS.contains(id)) || functional && OWN_BLOCKS.contains(id)) {
								continue;
							}
							ItemStack stack = decode(ops, ENTRIES.get(index).item);
							if (stack != null) {
								stacks.add(stack);
							}
						}
						if (tools) {
							stacks.add(Statues.chisel());
							stacks.addAll(CosmeticLibrary.brushes(parameters.holders()));
						}
						if (functional) {
							stacks.add(CosmeticLibrary.mannequin(parameters.holders()));
							Statues.items().stream().filter(stack -> !Statues.isChisel(stack)).forEach(stacks::add);
						}
						stacks.forEach(output::accept);
					})
					.build());
		}
	}

	/** Tab icons are made before any world is loaded, so only the item and its model number are used. */
	private static ItemStack icon(CompoundTag tag) {
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(tag.getStringOr("id", "minecraft:paper"))));
		tag.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_model_data").getList("floats")
			.flatMap(list -> list.getFloat(0))
			.ifPresent(model -> stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(model), List.of(), List.of(), List.of())));
		return stack.isEmpty() ? Items.PAPER.getDefaultInstance() : stack;
	}

	public static @Nullable ItemStack decode(DynamicOps<Tag> ops, CompoundTag tag) {
		return ItemStack.CODEC.parse(new Dynamic<>(ops, tag)).resultOrPartial().map(stack -> stack.copyWithCount(1)).orElse(null);
	}

	/** Every originrealms: id that /give knows: the catalog first, then balloons and recorded cosmetics. */
	private static synchronized Map<String, CompoundTag> ids() {
		if (ids == null) {
			Map<String, CompoundTag> found = new LinkedHashMap<>();
			for (Entry entry : ENTRIES) {
				if (entry.id != null) {
					found.putIfAbsent(entry.id, entry.item);
				}
			}
			Balloons.ids().forEach((id, item) -> found.putIfAbsent(NAMESPACE + ":" + id, item));
			CosmeticLibrary.ids().forEach((id, item) -> found.putIfAbsent(NAMESPACE + ":" + id, item));
			// Ours replace anything recorded under the same name, since these are the ones that work.
			for (ItemStack tool : List.of(Statues.chisel(), Statues.item(0))) {
				String id = tool == null ? null : tool.get(DataComponents.CUSTOM_DATA).copyTag().getStringOr("creativeorigins_id", "");
				ItemStack.CODEC.encodeStart(NbtOps.INSTANCE, tool).result().ifPresent(tag -> found.put(id, (CompoundTag)tag));
			}
			ids = found;
		}
		return ids;
	}

	/** A fresh copy of the item /give would hand out under this id, or empty. */
	static ItemStack stack(net.minecraft.core.HolderLookup.Provider registries, String id) {
		CompoundTag template = template(id);
		ItemStack stack = template == null ? null : decode(registries.createSerializationContext(NbtOps.INSTANCE), template);
		return stack == null ? ItemStack.EMPTY : stack;
	}

	public static @Nullable CompoundTag template(String id) {
		return ids().get(id);
	}

	public static Iterable<String> suggestions(String typed) {
		String part = typed.startsWith(NAMESPACE + ":") ? typed.substring(NAMESPACE.length() + 1) : "";
		return ids().keySet().stream().filter(id -> id.substring(NAMESPACE.length() + 1).contains(part)).toList();
	}
}
