package dev.creativeorigins.client.update;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.creativeorigins.client.Realm;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asks GitHub whether there is a newer release, from the first server join and then every few minutes. While there is,
 * playing together is held back, as both sides need the same mod, and one click downloads it. If GitHub can't be asked,
 * nothing is held back.
 */
public final class Update {
	private static final Logger LOG = LoggerFactory.getLogger("creativeorigins");
	private static final String REPOSITORY = "Meh-19/creativeorigins";
	private static final String LATEST = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
	/** Nothing is downloaded from anywhere else. */
	private static final String DOWNLOADS = "https://github.com/" + REPOSITORY + "/releases/download/";

	/** GitHub allows 60 unsigned requests an hour from one address; this leaves room for several players behind it. */
	private static final int MINUTES_BETWEEN_CHECKS = 5;

	private record Release(String version, String file, String url, String sha256) {
	}

	private static boolean asked;
	private static volatile @Nullable Release newer;
	private static boolean busy;
	/** Set once a downloaded update is waiting for the game to close. */
	private static volatile boolean scheduled;

	private Update() {
	}

	/** On joining a server: starts looking for newer versions, or repeats what is already known. */
	public static void joinedServer() {
		if (asked) {
			Realm.remindUpdate();
			return;
		}
		asked = true;
		Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "CreativeOrigins update check");
			thread.setDaemon(true);
			return thread;
		}).scheduleWithFixedDelay(Update::look, 0, MINUTES_BETWEEN_CHECKS, TimeUnit.MINUTES);
	}

	/** One check. Each newer version is announced once, also when it comes out during play. */
	private static void look() {
		try {
			Release found = latest();
			Release known = newer;
			// One that is already waiting to be put in place is left alone.
			if (!scheduled && found != null && isNewer(found.version(), known != null ? known.version() : installed())) {
				newer = found;
				Minecraft.getInstance().execute(Realm::remindUpdate);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (IOException | RuntimeException e) {
			LOG.info("Could not look for a newer CreativeOrigins: {}", e.toString());
		}
	}

	public static boolean needed() {
		return newer != null;
	}

	public static boolean waitingForQuit() {
		return scheduled;
	}

	private static String installed() {
		return FabricLoader.getInstance().getModContainer("creativeorigins").orElseThrow().getMetadata().getVersion().getFriendlyString();
	}

	private static HttpClient client() {
		return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build();
	}

	private static HttpRequest request(String url) {
		return HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "CreativeOrigins").timeout(Duration.ofSeconds(60)).build();
	}

	private static @Nullable Release latest() throws IOException, InterruptedException {
		try (HttpClient client = client()) {
			HttpResponse<String> answer = client.send(request(LATEST), HttpResponse.BodyHandlers.ofString());
			if (answer.statusCode() != 200) {
				return null;
			}
			JsonObject release = JsonParser.parseString(answer.body()).getAsJsonObject();
			String version = release.get("tag_name").getAsString().replaceFirst("^v", "");
			String wanted = "creativeorigins-" + version + ".jar";
			for (var element : release.getAsJsonArray("assets")) {
				JsonObject asset = element.getAsJsonObject();
				String url = asset.get("browser_download_url").getAsString();
				if (asset.get("name").getAsString().equals(wanted) && url.startsWith(DOWNLOADS) && asset.has("digest")
						&& !asset.get("digest").isJsonNull() && asset.get("digest").getAsString().startsWith("sha256:")) {
					return new Release(version, wanted, url, asset.get("digest").getAsString().substring(7));
				}
			}
			return null;
		}
	}

	/** Compares versions like 0.23.0 number by number. Anything else counts as not newer. */
	static boolean isNewer(String offered, String have) {
		if (!offered.matches("\\d+(\\.\\d+)*") || !have.matches("\\d+(\\.\\d+)*")) {
			return false;
		}
		String[] a = offered.split("\\.");
		String[] b = have.split("\\.");
		for (int i = 0; i < Math.max(a.length, b.length); i++) {
			int difference = Integer.compare(i < a.length ? Integer.parseInt(a[i]) : 0, i < b.length ? Integer.parseInt(b[i]) : 0);
			if (difference != 0) {
				return difference > 0;
			}
		}
		return false;
	}

	/**
	 * A button was clicked: downloads the new jar, to be put in place once the game has closed. Now closes it straight
	 * away; later leaves that to you.
	 */
	public static void start(boolean later) {
		if (scheduled) {
			if (later) {
				Realm.say("It's ready. It installs when you close the game.", false);
			} else {
				Minecraft.getInstance().stop();
			}
			return;
		}
		Release release = newer;
		if (release == null) {
			Realm.say("CreativeOrigins is up to date.", false);
			return;
		}
		if (busy) {
			return;
		}
		Path old = jar();
		if (old == null) {
			Realm.say("Can't update by itself here. Download " + release.file() + " from github.com/" + REPOSITORY + "/releases", true);
			return;
		}
		busy = true;
		Realm.say("Downloading CreativeOrigins " + release.version() + "...", false);
		Thread thread = new Thread(() -> {
			try {
				Path fresh = download(release);
				Minecraft.getInstance().execute(() -> {
					try {
						swapOnExit(old, fresh, old.resolveSibling(release.file()));
						scheduled = true;
						busy = false;
						if (later) {
							Realm.say("CreativeOrigins " + release.version() + " is ready. It installs when you close the game.", false);
						} else {
							Minecraft.getInstance().stop();
						}
					} catch (IOException e) {
						failed(e);
					}
				});
			} catch (IOException | InterruptedException | RuntimeException e) {
				Minecraft.getInstance().execute(() -> failed(e));
			}
		}, "CreativeOrigins update");
		thread.setDaemon(true);
		thread.start();
	}

	private static void failed(Exception e) {
		busy = false;
		LOG.error("Could not update CreativeOrigins", e);
		Realm.say("The update didn't work. Download it from github.com/" + REPOSITORY + "/releases", true);
	}

	/** The jar the mod was loaded from, or null when it isn't one (a development run). */
	private static @Nullable Path jar() {
		var paths = FabricLoader.getInstance().getModContainer("creativeorigins").orElseThrow().getOrigin().getPaths();
		Path path = paths.isEmpty() ? null : paths.getFirst();
		return path != null && Files.isRegularFile(path) && path.toString().endsWith(".jar") ? path : null;
	}

	private static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("creativeorigins").resolve("update");
	}

	/** Downloads the release and checks it is exactly the file GitHub lists, and is this mod. */
	private static Path download(Release release) throws IOException, InterruptedException {
		Files.createDirectories(folder());
		Path file = folder().resolve(release.file());
		try (HttpClient client = client()) {
			HttpResponse<Path> answer = client.send(request(release.url()), HttpResponse.BodyHandlers.ofFile(file));
			if (answer.statusCode() != 200) {
				throw new IOException("GitHub answered " + answer.statusCode());
			}
		}
		check(file, release);
		return file;
	}

	private static void check(Path file, Release release) throws IOException {
		try {
			String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
			if (!sha256.equalsIgnoreCase(release.sha256())) {
				throw new IOException("The download doesn't match the release");
			}
		} catch (NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
		try (JarFile jar = new JarFile(file.toFile())) {
			var entry = jar.getEntry("fabric.mod.json");
			if (entry == null) {
				throw new IOException("The download isn't a mod");
			}
			JsonObject mod = JsonParser.parseString(new String(jar.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
			if (!mod.get("id").getAsString().equals("creativeorigins") || !mod.get("version").getAsString().equals(release.version())) {
				throw new IOException("The download is the wrong mod or version");
			}
		}
	}

	/** Starts {@link Swap} from a copy of the new jar; it does its work once this game has closed. */
	private static void swapOnExit(Path old, Path fresh, Path target) throws IOException {
		Path runner = folder().resolve("swap.jar");
		Files.copy(fresh, runner, StandardCopyOption.REPLACE_EXISTING);
		boolean windows = System.getProperty("os.name").startsWith("Windows");
		Path java = Path.of(System.getProperty("java.home"), "bin", windows ? "javaw.exe" : "java");
		new ProcessBuilder(java.toString(), "-cp", runner.toString(), Swap.class.getName(), Long.toString(ProcessHandle.current().pid()),
			old.toString(), fresh.toString(), target.toString(), folder().resolve("previous.jar.bak").toString())
			.redirectOutput(folder().resolve("swap.log").toFile())
			.redirectErrorStream(true)
			.start();
	}
}
