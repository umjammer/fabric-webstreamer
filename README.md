[![Fabric](https://img.shields.io/badge/Mod_Loader-Fabric-blue)](https://fabricmc.net/)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.2-green)](https://www.minecraft.net/)
[![Java CI](https://github.com/umjammer/fabric-webstreamer/actions/workflows/build.yml/badge.svg)](https://github.com/umjammer/fabric-webstreamer/actions/workflows/build.yml)
[![GitHub Release Assets](https://github.com/umjammer/fabric-webstreamer/actions/workflows/publish.yml/badge.svg)](https://github.com/umjammer/fabric-webstreamer/actions/workflows/publish.yml)
![Java](https://img.shields.io/badge/Java-25-b07219)

# Fabric WebStreamer mod

<img alt="screen shot" src="src/test/resources/ss.png" width="480"/>

Displays web video streams on a block in Minecraft.

This is a fork of [the original](https://github.com/theorzr/fabric-webstreamer).

## Install

- [maven](https://github.com/umjammer/fabric-webstreamer)

```sh
./gradlew build      # jar in build/libs/
./gradlew runClient  # launch a development client
```

## Usage

### Sources

| Source  | What to enter                                                                 | Notes                                            |
|---------|-------------------------------------------------------------------------------|--------------------------------------------------|
| Raw URL | An HLS `.m3u8` URL, or a `.jpeg` / `.jpg` / `.bmp` / `.png` image URL         | Played as-is                                     |
| Twitch  | A channel name                                                                | Qualities come from Twitch's HLS master playlist |
| YouTube | A video URL (`watch?v=`, `youtu.be/`, `/live/`, `/embed/`) or a bare video id | Live broadcasts and regular videos               |

## References

- [Original](https://github.com/theorzr/fabric-webstreamer)
  - More information on:
    - [Modrinth](https://modrinth.com/mod/webstreamer)
    - [CurseForge](https://www.curseforge.com/minecraft/mc-mods/webstreamer)

## TODO

- outsource InnerTube API to script engine
