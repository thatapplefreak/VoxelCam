VoxelCam
========

VoxelCam is a mod for Minecraft that makes screenshots easier to handle: it
adds an in-game screenshot browser for finding, renaming, deleting, and sharing
the shots you have taken.

Features
--------

* A screenshot manager with search, thumbnails, and a large preview, opened
  with the `H` key in-game or from the camera button on the title screen and
  the pause menu. Sort by date, name, file size or dimensions, star the ones
  worth keeping, and filter down to just those.
* Rename and delete screenshots without leaving the game.
* Hold `F2` for a capture menu: aim at **Screenshot**, **Big Screenshot**,
  **Burst** or **Timelapse** and let go. Tapping `F2` still takes an ordinary
  screenshot, so nothing changes if you never hold it. The menu's outer ring
  sets the burst length, the oversized size and the timelapse interval without
  leaving the dial. While a timelapse is running, that wedge stops it.
* Take screenshots far larger than your window — up to whatever your GPU
  allows — from the capture menu's **Big Screenshot** wedge. Set the size from
  the menu's outer ring, the settings screen, or `/bigscreenshot` (or `/bs`),
  which takes presets like `4k` and `imax`, a multiple of your window such as
  `4x`, or exact dimensions like `3840x2160`.
* Capture a burst: two to five seconds of play at ten frames a second. The
  manager lists a burst as a single entry you can expand, and any frame in it
  can be promoted to the one that represents the group. **Export Animation** turns the whole burst into one
  looping animation, at full quality and at the speed it was captured, that plays
  right in the manager. Sharing it hands out an animated WebP copy, which plays
  on Discord, and offers a smaller copy when it is over Discord's 10 MB limit.
* Start a **timelapse** from the capture menu, or with
  `/voxelcam timelapse <interval> <count>`: a plain screenshot every N ticks,
  up to 500 frames. The menu uses the interval and count from settings
  (defaults: every 20 ticks, 30 screenshots). The top-left status line shows
  how far it has got. Hold `F2` and pick **Stop Timelapse**, or type
  `/voxelcam timelapse stop`. Opening a menu skips that interval and the run
  keeps going. Leaving the world stops it. Each run is saved in its own folder
  under `screenshots/timelapse/`, named by the time it started, and the manager
  shows that folder as one row. Open it to browse the frames, and Back returns
  to the main list.
* Let VoxelCam catch the moments you would have missed: it takes a screenshot
  by itself when you earn an advancement, when a boss is defeated, when you
  die, and the first time you arrive in a dimension. All four are on by
  default, each can be switched off, and no more than one is taken every ten
  seconds so a run of advancements is one screenshot rather than five.
* A small status line in the top corner says what a capture is doing — saving,
  saved and under what name, or why it could not — instead of chat. It stays
  visible with the HUD hidden (`F1`), never shows up in the screenshots it is
  reporting on, and can be switched off in the settings.
* Every capture records where it came from — dimension and coordinates, the
  world or server name, the mods that were loaded, and the Iris shader pack if
  there is one. It is written into the PNG itself, so it survives copying,
  renaming and sharing. The server's address is deliberately not recorded.
* Share a screenshot by saving a copy through your platform's native file
  dialog, showing it in your file manager, copying its path, or uploading it to
  [catbox.moe](https://catbox.moe) for a link. No account or API key is needed
  for any of these.
* Settings live behind the gear button in the manager, or in
  [Mod Menu](https://modrinth.com/mod/modmenu) if you have it installed.

Requirements
------------

* Minecraft 26.4.1
* [Fabric Loader](https://fabricmc.net/) 0.20.1 or newer
* [Fabric API](https://modrinth.com/mod/fabric-api)
* Java 25 — the runtime the Minecraft launcher already ships with

Installing
----------

VoxelCam is client-side only. Install it in your own game; servers do not need
it, and you can use it on any server, modded or vanilla.

1. Install [Fabric Loader](https://fabricmc.net/use/installer) 0.20.1 or newer
   for Minecraft 26.4.1.
2. Download [Fabric API](https://modrinth.com/mod/fabric-api) for 26.4.1.
3. Download `voxelcam-2.5.0.jar` from the
   [latest release](https://github.com/thatapplefreak/VoxelCam/releases/latest).
4. Put both jars in your `mods` folder, creating it if it does not exist:
   * Windows — `%appdata%\.minecraft\mods`
   * macOS — `~/Library/Application Support/minecraft/mods`
   * Linux — `~/.minecraft/mods`
5. Launch Minecraft using the Fabric profile.

Press `H` in-game to open the screenshot manager, or use the camera button on
the title screen or the pause menu. Tapping `F2` takes a screenshot as usual;
hold it to pick a big screenshot, a burst or a timelapse from the capture menu, and press
`Escape` while it is open to back out without taking anything. Both keys can
be rebound under Controls, in a VoxelCam category.

VoxelCam targets **Java 25**, the runtime Minecraft 26.4.1 ships with, so the
official launcher needs no changes.

Building
--------

    ./gradlew build

The built jar lands in `build/libs/`. `./gradlew runClient` launches a
development client with the mod loaded.

There are two test suites, and both gate the build in CI:

    ./gradlew test               # unit tests, no game needed
    ./gradlew runClientGameTest  # drives a real client

History
-------

Versions before 2.0.0 were a LiteLoader mod that also posted screenshots to
Twitter, Facebook, Reddit, Imgur, Dropbox, and Google Drive, and included an
image editor. Those depended on credentialed APIs and a LiteLoader-era
rendering stack; the Fabric port replaces them with keyless sharing. The old
implementation remains in this repository's Git history.

2.2.0 moved from Minecraft 1.21.11 to 26.2. Nothing changed for players beyond
the camera button joining the title screen's row of icon buttons; the work was
following Minecraft's own move to unobfuscated code and a rewritten GUI layer.

2.5.0 moved from 26.2 to 26.3, and this time players get something too. A
status line in the top corner says what a capture is doing, in place of chat
messages. A burst can be anywhere from two to five seconds long. **Export
Animation** turns a burst into one looping animation, and sharing it hands out
an animated WebP copy that plays on Discord. Underneath, 26.3 moved its GPU
abstraction into a new package and swapped GLFW for SDL, so the rest of the
work was following that: the key handling, the pointer in the capture menu, and
the Save-As dialog, which is SDL's now and opens without a custom caption.

2.6.0 moves from 26.3 to 26.4.1. A timelapse takes a plain screenshot every
N ticks, for a build or a farm you want to watch over a session. Start it
from the capture menu or `/voxelcam timelapse`. The status line shows the
run; hold `F2` to stop it. Each run is kept in its own folder under
`screenshots/timelapse/`, and the manager lists that folder rather than every
frame. The row is marked as a timelapse folder, Open on the selected row
browses its frames, and the preview shows a grid of those frames. The Folder
button still opens the screenshots folder on your computer. Underneath, 26.4
changed how screens draw and how textures are uploaded, so the manager, the
buttons and the command all follow that.

AI disclosure
-------------

Since 2.0.0, most of VoxelCam's code, tests and documentation have been written
with Claude Code, an AI coding assistant, under my direction. I decide what the
mod does and how it behaves, review every change before it is merged, and test
each release in game. Versions before 2.0.0 (2013–2014) were written by hand.

The in-game English strings, the Modrinth description and the release notes
were drafted with Claude too, and the 16×16 star icon was drawn by a script
Claude wrote. The camera icon and the original pirate translation are
hand-made; strings added to the translation since were drafted with Claude.
The mod does not use generative AI while you play.

[`AI_DISCLOSURE.md`](AI_DISCLOSURE.md) has the details, and is what the
disclosure on the [Modrinth page](https://modrinth.com/mod/voxelcam) says.

Licence
-------

VoxelCam is free software: you can redistribute it and/or modify it under the
terms of the GNU Lesser General Public License version 3, as published by the
Free Software Foundation.

VoxelCam is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
PARTICULAR PURPOSE. See [`COPYING.LESSER`](COPYING.LESSER) and
[`COPYING`](COPYING) for the full terms — LGPLv3 applies on top of GPLv3, so
both texts are included.

You are free to include VoxelCam in a modpack. Modifications to VoxelCam itself
must be released under the same licence.

Versions 1.x were released under a different, closed arrangement ("Copyright ©
2013-2014 Thatapplefreak", modpack use by written permission). The LGPL applies
to 2.0.0 onward. Some 1.x source in this repository's history was contributed by
others and is not covered by this grant.
