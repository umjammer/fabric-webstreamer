package fr.theorozier.webstreamer.youtube;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.theorozier.webstreamer.playlist.Playlist;
import fr.theorozier.webstreamer.playlist.PlaylistQuality;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * <p>Resolves a YouTube video into an HLS playlist usable by the HLS display layer.</p>
 *
 * <p>The resolution goes through YouTube's own "InnerTube" player endpoint — the private API the
 * official apps talk to. Two client identities are needed because neither covers both cases:</p>
 *
 * <ul>
 *   <li><b>Android</b> is the one that returns {@code hlsManifestUrl} for <i>live</i> broadcasts.</li>
 *   <li><b>iOS</b> is the one that returns it for <i>regular videos</i>, because the iOS app plays
 *       everything over HLS. It refuses live broadcasts, hence the pair.</li>
 * </ul>
 *
 * <p>Both are used without an attestation ("PO") token, which the web clients now require. The
 * manifest they hand back is an ordinary HLS master playlist, so once it is parsed into qualities
 * the rest of the mod treats a YouTube stream exactly like a Twitch one.</p>
 */
@Environment(EnvType.CLIENT)
public class YoutubeClient {

	private static final URI PLAYER_URI = URI.create("https://www.youtube.com/youtubei/v1/player?prettyPrint=false");

	/**
	 * An InnerTube client identity. The name, version and user agent have to agree with each other
	 * or the endpoint rejects the request outright.
	 */
	private record ClientIdentity(String name, String version, String userAgent, JsonObject extraContext) {

		JsonObject context() {
			JsonObject client = extraContext.deepCopy();
			client.addProperty("clientName", this.name);
			client.addProperty("clientVersion", this.version);
			client.addProperty("hl", "en");
			return client;
		}

	}

	private static final ClientIdentity ANDROID = androidIdentity();
	private static final ClientIdentity IOS = iosIdentity();

	/** Handles live broadcasts. */
	private static ClientIdentity androidIdentity() {
		JsonObject extra = new JsonObject();
		extra.addProperty("androidSdkVersion", 34);
		extra.addProperty("osName", "Android");
		extra.addProperty("osVersion", "14");
		return new ClientIdentity("ANDROID", "20.10.38",
				"com.google.android.youtube/20.10.38 (Linux; U; Android 14; en_US) gzip", extra);
	}

	/** Handles regular videos, which the Android client only exposes as progressive/DASH. */
	private static ClientIdentity iosIdentity() {
		JsonObject extra = new JsonObject();
		extra.addProperty("deviceMake", "Apple");
		extra.addProperty("deviceModel", "iPhone16,2");
		extra.addProperty("osName", "iPhone");
		extra.addProperty("osVersion", "18.3.2.22D82");
		return new ClientIdentity("IOS", "20.10.4",
				"com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X; en_US)", extra);
	}

	/** Matches every URL form a user is likely to paste, plus a bare video id. */
	private static final Pattern VIDEO_ID_PATTERN = Pattern.compile(
			"(?:youtu\\.be/|youtube\\.com/(?:watch\\?(?:.*&)?v=|live/|embed/|shorts/|v/))([A-Za-z0-9_-]{11})"
					+ "|^([A-Za-z0-9_-]{11})$");

	/** Extracts {@code RESOLUTION=WxH} and {@code FRAME-RATE=N} from an {@code EXT-X-STREAM-INF} line. */
	private static final Pattern RESOLUTION_PATTERN = Pattern.compile("RESOLUTION=(\\d+)x(\\d+)");
	private static final Pattern FRAME_RATE_PATTERN = Pattern.compile("FRAME-RATE=([\\d.]+)");
	private static final Pattern BANDWIDTH_PATTERN = Pattern.compile("[^-]BANDWIDTH=(\\d+)");

	private final Gson gson = new GsonBuilder().create();
	private final HttpClient httpClient = HttpClient.newHttpClient();

	private final HashMap<String, Playlist> cache = new HashMap<>();

	/**
	 * Extract the 11 character video id from anything the user may have typed.
	 * @param raw A YouTube URL or a bare video id.
	 * @return The video id, or null if none could be found.
	 */
	public static String extractVideoId(String raw) {
		if (raw == null) {
			return null;
		}
		Matcher matcher = VIDEO_ID_PATTERN.matcher(raw.trim());
		if (!matcher.find()) {
			return null;
		}
		return matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
	}

	private JsonObject requestPlayerResponse(String videoId, ClientIdentity identity)
			throws PlaylistException, IOException, InterruptedException {

		JsonObject context = new JsonObject();
		context.add("client", identity.context());

		JsonObject body = new JsonObject();
		body.addProperty("videoId", videoId);
		body.add("context", context);
		body.addProperty("contentCheckOk", true);
		body.addProperty("racyCheckOk", true);

		HttpRequest request = HttpRequest.newBuilder(PLAYER_URI)
				.POST(HttpRequest.BodyPublishers.ofString(this.gson.toJson(body)))
				.header("Content-Type", "application/json")
				.header("Accept", "application/json")
				.header("User-Agent", identity.userAgent())
				.timeout(Duration.ofSeconds(10))
				.build();

		HttpResponse<String> response = this.httpClient.send(request, HttpResponse.BodyHandlers.ofString());

		if (response.statusCode() != 200) {
			throw new PlaylistException(PlaylistExceptionType.NO_TOKEN);
		}

		return this.gson.fromJson(response.body(), JsonObject.class);

	}

	/** @return the HLS manifest URL this client identity offers, or null if it offers none. */
	private String requestHlsManifest(String videoId, ClientIdentity identity)
			throws PlaylistException, IOException, InterruptedException {

		JsonObject playerResponse = this.requestPlayerResponse(videoId, identity);

		JsonObject playability = playerResponse.getAsJsonObject("playabilityStatus");
		String status = (playability != null && playability.has("status"))
				? playability.get("status").getAsString() : null;
		if (status != null && !status.equals("OK")) {
			return null;
		}

		JsonObject streamingData = playerResponse.getAsJsonObject("streamingData");
		JsonElement hlsManifest = streamingData == null ? null : streamingData.get("hlsManifestUrl");
		return (hlsManifest != null && hlsManifest.isJsonPrimitive()) ? hlsManifest.getAsString() : null;

	}

	private Playlist requestPlaylistInternal(String rawVideo) throws PlaylistException, IOException, URISyntaxException, InterruptedException {

		String videoId = extractVideoId(rawVideo);
		if (videoId == null) {
			throw new PlaylistException(PlaylistExceptionType.NOT_FOUND);
		}

		// Android answers for live broadcasts, iOS for regular videos; try both before giving up.
		ClientIdentity identity = ANDROID;
		String hlsManifest = this.requestHlsManifest(videoId, identity);
		if (hlsManifest == null) {
			identity = IOS;
			hlsManifest = this.requestHlsManifest(videoId, identity);
		}

		if (hlsManifest == null) {
			throw new PlaylistException(PlaylistExceptionType.NOT_FOUND);
		}

		return this.requestVariants(rawVideo, new URI(hlsManifest), identity);

	}

	/** Fetch the HLS master playlist and turn each variant stream into a selectable quality. */
	private Playlist requestVariants(String video, URI manifestUri, ClientIdentity identity)
			throws PlaylistException, IOException, URISyntaxException, InterruptedException {

		HttpRequest request = HttpRequest.newBuilder(manifestUri)
				.GET()
				.header("User-Agent", identity.userAgent())
				.timeout(Duration.ofSeconds(10))
				.build();

		HttpResponse<String> response = this.httpClient.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			throw new PlaylistException(PlaylistExceptionType.UNKNOWN);
		}

		List<String> lines = response.body().lines().toList();

		// YouTube publishes several variants per resolution (differing codecs and bitrates), so they
		// are collapsed by display name, keeping the highest bandwidth one of each.
		Map<String, Variant> best = new HashMap<>();

		for (int i = 0; i < lines.size(); i++) {

			String line = lines.get(i);
			if (!line.startsWith("#EXT-X-STREAM-INF:")) {
				continue;
			}

			// The variant URI is the first following line that is not a tag or blank.
			String uri = null;
			for (int j = i + 1; j < lines.size(); j++) {
				String candidate = lines.get(j).trim();
				if (!candidate.isEmpty() && !candidate.startsWith("#")) {
					uri = candidate;
					break;
				}
			}

			if (uri == null) {
				continue;
			}

			Variant variant = new Variant(qualityName(line, best.size()), height(line), bandwidth(line), new URI(uri));
			Variant previous = best.get(variant.name());
			if (previous == null || variant.bandwidth() > previous.bandwidth()) {
				best.put(variant.name(), variant);
			}

		}

		if (best.isEmpty()) {
			throw new PlaylistException(PlaylistExceptionType.UNKNOWN);
		}

		Playlist playlist = new Playlist(video);
		best.values().stream()
				.sorted(Comparator.comparingInt(Variant::height).thenComparingLong(Variant::bandwidth))
				.forEach(v -> playlist.addQuality(new PlaylistQuality(v.name(), v.uri())));

		return playlist;

	}

	private record Variant(String name, int height, long bandwidth, URI uri) { }

	private static int height(String streamInfLine) {
		Matcher m = RESOLUTION_PATTERN.matcher(streamInfLine);
		return m.find() ? Integer.parseInt(m.group(2)) : 0;
	}

	private static long bandwidth(String streamInfLine) {
		Matcher m = BANDWIDTH_PATTERN.matcher(streamInfLine);
		return m.find() ? Long.parseLong(m.group(1)) : 0L;
	}

	/**
	 * Build a human readable quality name out of a variant's attributes. YouTube, unlike Twitch,
	 * does not put a {@code NAME} attribute on its variants, so it is derived from the resolution.
	 */
	private static String qualityName(String streamInfLine, int fallbackIndex) {

		Matcher resolution = RESOLUTION_PATTERN.matcher(streamInfLine);
		if (!resolution.find()) {
			return "variant " + fallbackIndex;
		}

		String name = resolution.group(2) + "p";

		Matcher frameRate = FRAME_RATE_PATTERN.matcher(streamInfLine);
		if (frameRate.find()) {
			int fps = (int) Math.round(Double.parseDouble(frameRate.group(1)));
			if (fps > 30) {
				name += fps;
			}
		}

		return name;

	}

	public Playlist requestPlaylist(String video) throws PlaylistException {
		synchronized (this.cache) {
			Playlist playlist = this.cache.get(video);
			if (playlist == null) {
				try {
					playlist = this.requestPlaylistInternal(video);
					this.cache.put(video, playlist);
				} catch (PlaylistException e) {
					throw e;
				} catch (IOException | URISyntaxException | InterruptedException e) {
					throw new PlaylistException(PlaylistExceptionType.UNKNOWN);
				}
			}
			return playlist;
		}
	}

	public void forgetPlaylist(String video) {
		synchronized (this.cache) {
			this.cache.remove(video);
		}
	}

	public enum PlaylistExceptionType {
		UNKNOWN,
		NO_TOKEN,
		NOT_FOUND,
	}

	public static class PlaylistException extends Exception {

		private final PlaylistExceptionType exceptionType;

		public PlaylistException(PlaylistExceptionType exceptionType) {
			super(exceptionType.name());
			this.exceptionType = exceptionType;
		}

		public PlaylistExceptionType getExceptionType() {
			return exceptionType;
		}

	}

}
