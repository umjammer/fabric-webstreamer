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

The mod's playback engine is HLS based: it follows a media playlist and decodes each segment with
FFmpeg. YouTube is therefore resolved down to an HLS playlist before anything is played:

1. `YoutubeClient` calls YouTube's private *InnerTube* player endpoint (`/youtubei/v1/player`) and
   reads `streamingData.hlsManifestUrl`. Two client identities are needed, because neither covers
   both cases: the **Android** client returns that field for *live broadcasts*, and the **iOS**
   client returns it for *regular videos* (the iOS app plays everything over HLS). Android is tried
   first, iOS is the fallback. Neither needs an attestation ("PO") token, which the web clients now
   require.
2. That manifest is a normal HLS master playlist. Each `EXT-X-STREAM-INF` variant becomes a
   selectable quality, named after its resolution (`720p`, `1080p60`, ...). YouTube publishes several
   variants per resolution, so they are collapsed to the highest-bandwidth one of each.
3. From there a YouTube stream is handled by exactly the same code path as a Twitch one.
   `DisplayLayerHls` recognises a finished playlist (one carrying `EXT-X-ENDLIST`): it starts from
   the beginning instead of seeking to the live edge, stops re-polling a playlist that can never
   change, and restarts on reaching the end — so regular videos loop.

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
