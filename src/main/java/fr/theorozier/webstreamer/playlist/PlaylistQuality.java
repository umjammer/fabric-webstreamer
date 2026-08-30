package fr.theorozier.webstreamer.playlist;

import fr.theorozier.webstreamer.display.source.StreamSpec;
import org.jetbrains.annotations.Nullable;

import java.net.URI;

/**
 * One selectable quality of a stream.
 *
 * @param name        Display name, e.g. {@code 1080p60}.
 * @param uri         The playlist, muxed stream, or video-only stream.
 * @param audioUri    The separate audio stream, when this quality is an adaptive one.
 * @param length      Byte length of {@link #uri}, or 0 when not applicable.
 * @param audioLength Byte length of {@link #audioUri}, or 0 when not applicable.
 */
public record PlaylistQuality(String name, URI uri, @Nullable URI audioUri, long length, long audioLength) {

	public PlaylistQuality(String name, URI uri) {
		this(name, uri, null, 0, 0);
	}

	public StreamSpec toStreamSpec() {
		return new StreamSpec(this.uri, this.audioUri, this.length, this.audioLength);
	}

}
