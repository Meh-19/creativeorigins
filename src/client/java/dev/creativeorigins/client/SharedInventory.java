package dev.creativeorigins.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One creative inventory for every creative world: your own realms and other people's. Your game keeps it in a file and
 * puts it into your hands, the way the creative menu would, wherever you are in creative. Where you're only a visitor in
 * adventure mode nothing is touched, and nothing is forgotten.
 */
final class SharedInventory {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	/** Long enough after arriving for the world to have sent its own inventory and game mode. */
	private static final int SETTLE = 20;
	private static final int EVERY = 10;
	/** Hotbar, main inventory, armour and the other hand. */
	private static final int SLOTS = 41;

	/** The world this inventory has been put into, known by its connection; null while in none. */
	private static @Nullable Object into;
	private static @Nullable Object waitingFor;
	private static int waited;
	private static @Nullable ListTag saved;

	private SharedInventory() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(SharedInventory::tick);
	}

	private static boolean here(Minecraft mc) {
		return Pocket.isActive() && mc.level != null && !Pocket.isParkedLevel(mc.level) && mc.player != null
			&& mc.gameMode != null && mc.gameMode.getPlayerMode() == GameType.CREATIVE;
	}

	private static void tick(Minecraft mc) {
		if (!here(mc)) {
			into = null;
			waitingFor = null;
			return;
		}
		Object world = mc.player.connection;
		if (world != into) {
			if (world != waitingFor) {
				waitingFor = world;
				waited = 0;
			}
			if (++waited < SETTLE) {
				return;
			}
			ListTag kept = read();
			if (kept == null) {
				// The first time: what you're holding is the inventory from now on.
				saved = null;
				save(mc);
			} else {
				load(mc, kept);
			}
			into = world;
		} else if (mc.player.tickCount % EVERY == 0) {
			save(mc);
		}
	}

	/** Called before leaving a creative world, so that nothing from the last half second is lost. */
	static void leaving() {
		Minecraft mc = Minecraft.getInstance();
		if (here(mc) && mc.player.connection == into) {
			save(mc);
		}
		into = null;
		waitingFor = null;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("creativeorigins").resolve("inventory.nbt");
	}

	private static RegistryOps<Tag> ops(Minecraft mc) {
		return mc.player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
	}

	private static ListTag contents(Minecraft mc) {
		ListTag list = new ListTag();
		Inventory inventory = mc.player.getInventory();
		for (int slot = 0; slot < SLOTS; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty()) {
				CompoundTag entry = new CompoundTag();
				entry.putInt("slot", slot);
				ItemStack.CODEC.encodeStart(ops(mc), stack).result().ifPresent(item -> entry.put("item", item));
				list.add(entry);
			}
		}
		return list;
	}

	private static void save(Minecraft mc) {
		ListTag now = contents(mc);
		// An empty world never starts the shared inventory off.
		if (now.equals(saved) || now.isEmpty() && !Files.exists(file())) {
			return;
		}
		if (write(file(), now)) {
			saved = now;
		}
	}

	private static boolean write(Path file, ListTag items) {
		try {
			Files.createDirectories(file.getParent());
			CompoundTag root = new CompoundTag();
			root.put("items", items);
			Path half = file.resolveSibling(file.getFileName() + ".new");
			NbtIo.write(root, half);
			Files.move(half, file, StandardCopyOption.REPLACE_EXISTING);
			return true;
		} catch (IOException e) {
			LOG.error("Could not save your creative inventory", e);
			return false;
		}
	}

	private static @Nullable ListTag read() {
		try {
			CompoundTag root = Files.exists(file()) ? NbtIo.read(file()) : null;
			return root == null ? null : root.getListOrEmpty("items");
		} catch (IOException | RuntimeException e) {
			LOG.error("Could not read your creative inventory", e);
			return null;
		}
	}

	private static void load(Minecraft mc, ListTag kept) {
		ListTag there = contents(mc);
		// What a world had of its own is put aside, not thrown away.
		if (!there.isEmpty() && !there.equals(kept)) {
			write(file().resolveSibling("inventory-backups").resolve(System.currentTimeMillis() + ".nbt"), there);
		}
		ItemStack[] wanted = new ItemStack[SLOTS];
		java.util.Arrays.fill(wanted, ItemStack.EMPTY);
		for (int i = 0; i < kept.size(); i++) {
			CompoundTag entry = kept.getCompoundOrEmpty(i);
			int slot = entry.getIntOr("slot", -1);
			Tag item = entry.get("item");
			if (slot >= 0 && slot < SLOTS && item != null) {
				wanted[slot] = ItemStack.CODEC.parse(ops(mc), item).result().orElse(ItemStack.EMPTY);
			}
		}
		Inventory inventory = mc.player.getInventory();
		for (int slot = 0; slot < SLOTS; slot++) {
			if (!ItemStack.matches(inventory.getItem(slot), wanted[slot])) {
				// The numbering the creative menu uses: hotbar at 36, armour from the head down at 5, the other hand at 45.
				int menu = slot < 9 ? slot + 36 : slot < 36 ? slot : slot < 40 ? 8 - (slot - 36) : 45;
				inventory.setItem(slot, wanted[slot]);
				mc.gameMode.handleCreativeModeItemAdd(wanted[slot].copy(), menu);
			}
		}
		saved = contents(mc);
	}
}
