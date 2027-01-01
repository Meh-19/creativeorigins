package dev.creativeorigins.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import org.slf4j.LoggerFactory;

/**
 * The server's resource pack draws its own blocks over note block states, so an ordinary note block in the creative
 * world must keep the state it was placed with. Its note is remembered beside the world instead.
 */
public final class NoteBlocks {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("creativeorigins/notes.json");
	private static JsonObject notes;
	private static final Set<BlockPos> powered = new HashSet<>();

	private NoteBlocks() {
	}

	private static synchronized JsonObject notes() {
		if (notes == null) {
			try {
				notes = Files.exists(FILE) ? JsonParser.parseString(Files.readString(FILE)).getAsJsonObject() : new JsonObject();
			} catch (IOException | RuntimeException e) {
				LoggerFactory.getLogger("creativeorigins").error("Could not read the note block tunes", e);
				notes = new JsonObject();
			}
		}
		return notes;
	}

	private static String key(Level level, BlockPos pos) {
		return level.dimension().identifier() + " " + pos.toShortString();
	}

	/** For a realm that is being reset. */
	static synchronized void forget() {
		notes = new JsonObject();
		powered.clear();
		try {
			Files.deleteIfExists(FILE);
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not clear the note block tunes", e);
		}
	}

	private static int note(Level level, BlockPos pos) {
		return notes().has(key(level, pos)) ? notes().get(key(level, pos)).getAsInt() : 0;
	}

	public static void tune(Level level, BlockPos pos) {
		if (level.isClientSide()) {
			return;
		}
		notes().addProperty(key(level, pos), (note(level, pos) + 1) % 25);
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, notes().toString());
		} catch (IOException e) {
			LoggerFactory.getLogger("creativeorigins").error("Could not save the note block tunes", e);
		}
		play(level, pos);
	}

	public static void play(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel server)) {
			return;
		}
		NoteBlockInstrument above = level.getBlockState(pos.above()).instrument();
		boolean head = above.worksAboveNoteBlock();
		NoteBlockInstrument instrument = head ? above : level.getBlockState(pos.below()).instrument();
		if (!head && instrument.worksAboveNoteBlock()) {
			instrument = NoteBlockInstrument.HARP;
		}
		if (!head && !level.getBlockState(pos.above()).isAir()) {
			return;
		}
		int note = note(level, pos);
		float pitch = instrument.isTunable() ? NoteBlock.getPitchFromNote(note) : 1.0F;
		server.playSound(null, pos, instrument.getSoundEvent().value(), SoundSource.RECORDS, 3.0F, pitch);
		server.sendParticles(ParticleTypes.NOTE, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 0, note / 24.0, 0.0, 0.0, 1.0);
	}

	/** Redstone beside it: plays once each time the power comes on. */
	public static void signal(Level level, BlockPos pos, BlockState state) {
		if (level.isClientSide()) {
			return;
		}
		if (!level.hasNeighborSignal(pos)) {
			powered.remove(pos);
		} else if (powered.add(pos.immutable())) {
			play(level, pos);
		}
	}
}
