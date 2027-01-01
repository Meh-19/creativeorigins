package dev.creativeorigins.client.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Puts the new jar where the old one was. It can't be done while the game is running, so this is started as a small
 * program of its own that waits for the game to close. Only the JDK may be used here: nothing else is on its path.
 */
public final class Swap {
	private Swap() {
	}

	/** Arguments: the game's process id, the jar in use, the downloaded jar, where it goes, where the old one is kept. */
	public static void main(String[] args) throws Exception {
		ProcessHandle game = ProcessHandle.of(Long.parseLong(args[0])).orElse(null);
		if (game != null) {
			game.onExit().get();
		}
		Path old = Path.of(args[1]);
		Path fresh = Path.of(args[2]);
		Path target = Path.of(args[3]);
		Path kept = Path.of(args[4]);
		// The file can stay locked for a moment after the game has gone.
		for (int tries = 1; ; tries++) {
			try {
				Files.move(old, kept, StandardCopyOption.REPLACE_EXISTING);
				break;
			} catch (IOException e) {
				if (tries == 60) {
					throw e;
				}
				Thread.sleep(500);
			}
		}
		try {
			Files.copy(fresh, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			// Better the old version than none.
			Files.move(kept, old, StandardCopyOption.REPLACE_EXISTING);
			throw e;
		}
		System.out.println("Updated to " + target.getFileName());
	}
}
