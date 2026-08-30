# Fabric WebStreamer mod

Displays web video streams on a block in Minecraft. Targets **Minecraft 26.2** (Fabric, Java 25).

More information on:
- [Modrinth](https://modrinth.com/mod/webstreamer)
- [CurseForge](https://www.curseforge.com/minecraft/mc-mods/webstreamer)

## Sources

| Source | What to enter | Notes |
| --- | --- | --- |
| Raw URL | An HLS `.m3u8` URL, or a `.jpeg` / `.jpg` / `.bmp` / `.png` image URL | Played as-is |
| Twitch | A channel name | Qualities come from Twitch's HLS master playlist |
| YouTube | A video URL (`watch?v=`, `youtu.be/`, `/live/`, `/embed/`) or a bare video id | Live broadcasts and regular videos |

### How YouTube resolution works

The mod resolves a YouTube video through YouTube's private *InnerTube* player endpoint
(`/youtubei/v1/player`), using the **Android** client identity, with **iOS** as a fallback. Neither
needs an attestation ("PO") token, which the web clients now require. What comes back decides how the
video is played:

1. **HLS**, when `streamingData.hlsManifestUrl` is present — every live broadcast, and a small number
   of regular videos. Each `EXT-X-STREAM-INF` variant becomes a selectable quality, and playback then
   uses exactly the same code path as Twitch. This is preferred wherever it exists, because its short
   per-segment URLs avoid the transfer limit described below.
2. **Adaptive streams** otherwise — how regular videos are served above 360p. Picture and sound are
   separate downloads, decoded on their own threads by `DisplayLayerAdaptive` and pulled together
   against one wall clock. Qualities go up to 1080p60; a stereo AAC track is paired with each.

Two details of Google's video servers shape `RangeHttpStream`, which does the transfer for adaptive
streams instead of letting FFmpeg do it:

- They reject an open-ended `Range: bytes=0-` with 403, and FFmpeg's HTTP client always sends exactly
  that. Requests are therefore made with closed ranges.
- They cap how much one URL will serve, and the cap tightens the further into the file a request
  reaches. The chunk size backs off on refusal, and once even the smallest chunk is refused the
  source is asked for a freshly issued URL and reading continues at the same byte offset.

**Known limitation:** that transfer cap is Google's throttling, which `yt-dlp` works around by
descrambling the URL's `n` parameter — something that needs YouTube's player JavaScript executed, and
is out of scope here. In practice a long adaptive video can still be interrupted; the display then
re-resolves its source and restarts. Choosing a lower quality stretches the budget considerably,
since it is a byte limit rather than a time one, and HLS-backed videos are unaffected.

Two other approaches were considered and rejected:

- **JCEF (`me.friwi:jcefmaven`)** — embedding Chromium adds a per-platform native browser
  (hundreds of MB) to the mod jar and still needs frames pulled out of an off-screen surface. Far
  too heavy for the benefit.
- **`yt-dlp` + ffmpeg as an external helper** — the most robust option against YouTube's frequent
  changes, but it requires every player to install and maintain an external binary, and shelling out
  from a Minecraft mod is a poor fit. It remains the natural fallback if the InnerTube route breaks.

Because the InnerTube API is private and unversioned, the client identity constants at the top of
`YoutubeClient` are the thing most likely to need updating over time.

## Building

```sh
./gradlew build      # jar in build/libs/
./gradlew runClient  # launch a development client
```
