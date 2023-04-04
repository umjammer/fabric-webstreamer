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
import java.net.URL;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;

@Environment(EnvType.CLIENT)
public class YoutubeClient {
	
	private final HashMap<String, Playlist> cache = new HashMap<>();
	public YoutubeClient() {
		this("");
	}
	
	private Playlist requestPlaylistInternal(String video) throws PlaylistException, IOException, URISyntaxException, InterruptedException {
		
		Playlist playlist = new Playlist(video);
		playlist.addQuality(new PlaylistQuality(video, new URI(video)));
		return playlist;
		
	}
	
	public Playlist requestPlaylist(String video) throws PlaylistException {
		synchronized (this.cache) {
			Playlist playlist = this.cache.get(video);
			if (playlist == null) {
				try {
					playlist = this.requestPlaylistInternal(video);
					this.cache.put(video, playlist);
				} catch (IOException | URISyntaxException | InterruptedException e) {
					e.printStackTrace();
					throw new PlaylistException(PlaylistExceptionType.UNKNOWN);
				}
			}
			return playlist;
		}
	}
	
	public void forgetPlaylist(String channel) {
		synchronized (this.cache) {
			this.cache.remove(channel);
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
