package dev.creativeorigins.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Your creative realms: every world folder in "creative_saves", in the game folder. Any world can be dropped in
 * there, downloaded or your own.
 */
final class Saves {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	static final String FIRST = "My Realm";
	/** Where the one creative world was kept before there could be several. */
	private static final String OLD = "creativeorigins_pocket";
	/** In the folder of a world this mod made: only those get the superflat's border. */
	private static final String MADE = "creativeorigins.made";
	private static LevelStorageSource source;

	private Saves() {
	}

	static Path folder() {
		return FabricLoader.getInstance().getGameDir().resolve("creative_saves");
	}

	static LevelStorageSource source() {
		if (source == null) {
			source = LevelStorageSource.createDefault(folder());
		}
		return source;
	}

	/** Makes the folder, moves the world of an earlier version into it, and keeps a place for your own superflat. */
	static void prepare() {
		try {
			Files.createDirectories(folder());
			Path old = FabricLoader.getInstance().getGameDir().resolve("saves").resolve(OLD);
			Path first = folder().resolve(FIRST);
			if (Files.exists(old.resolve("level.dat")) && !Files.exists(first)) {
				Files.move(old, first);
				markMade(FIRST);
			}
			// Your superflat is always on the list; if it has no world yet, one is made when you go in.
			if (!Files.exists(first)) {
				markMade(FIRST);
			}
		} catch (IOException e) {
			LOG.error("Could not set up creative_saves", e);
		}
	}

	/** The folder names of your realms: every world, and every realm still waiting to be made. */
	static List<String> list() {
		try (Stream<Path> found = Files.list(folder())) {
			return found.filter(path -> Files.isRegularFile(path.resolve("level.dat")) || Files.exists(path.resolve(MADE)))
				.map(path -> path.getFileName().toString())
				.sorted(String.CASE_INSENSITIVE_ORDER).toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	static boolean exists(String name) {
		return list().contains(name);
	}

	/** Whether there is a world in the folder yet, rather than only its place. */
	static boolean hasWorld(String name) {
		return Files.isRegularFile(folder().resolve(name).resolve("level.dat"));
	}

	static void markMade(String name) {
		try {
			Files.createDirectories(folder().resolve(name));
			Files.writeString(folder().resolve(name).resolve(MADE), "");
		} catch (IOException e) {
			LOG.warn("Could not mark {}", name, e);
		}
	}

	static boolean made(String name) {
		return Files.exists(folder().resolve(name).resolve(MADE));
	}
}
