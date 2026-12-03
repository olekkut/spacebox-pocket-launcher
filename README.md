# Pocket Launcher for Spacebox

<img src="art/logo/logo-pixel.svg" alt="" width="96" height="96">

**Play your own copy of Spacebox on an Android phone.** The game's official Linux arm64 build runs on the phone
itself, on its GPU: no emulation, no streaming, no game files in the app.

**Website:** https://olekkut.github.io/spacebox-pocket-launcher-site/, with a [layout editor](https://olekkut.github.io/spacebox-pocket-launcher-site/layout/)
for the on-screen keys.

An unofficial, fan-made launcher, built from [Pocket Foundry](https://github.com/JulioFerrero/pocket-foundry) by
JulioFerrero, which does the same for Factorio.

| | |
|---|---|
| ![Importing the Linux arm64 zip](docs/screenshots/1-importing.webp) | ![Getting ready: checking the phone's Vulkan driver](docs/screenshots/2-getting-ready.webp) |
| ![Playing on a Pixel 8 Pro, about 90 FPS in-world](docs/screenshots/3-playing.webp) | ![Paused, connected to a multiplayer server](docs/screenshots/6-paused.webp) |
| ![Editing the on-screen keys in game](docs/screenshots/4-editing-keys.webp) | ![Adding a key from the full keyboard](docs/screenshots/5-new-key.webp) |

*Pixel 8 Pro, Spacebox 0.1.6. The game's screens show Spacebox by PasterLak.*

## Getting started

1. Install the APK from [Releases](https://github.com/olekkut/spacebox-pocket-launcher/releases/latest). Android
   asks to allow installing from your browser or file manager the first time.
2. Get Spacebox's **Linux arm64** build, `Spacebox_v…_linux_arm64.zip` (0.1.6 or later), and copy it to the phone.
3. Open Pocket Launcher, tap **Import Spacebox** and pick the zip.
4. Tap **Play**.

Needs Android 10 or later. Tested on a Pixel 8 Pro (Mali-G715, through its own Vulkan driver): the title screen runs
at about 120-140 FPS; and a moto g54 5G (PowerVR BXM-8-256): about 20-25 FPS. Other phones may work;
[tell us](https://github.com/olekkut/spacebox-pocket-launcher/issues) how it goes.

Releases are signed with the certificate whose SHA-256 is
`410f8ac3dda24d83b5afafc6d149ebf85a73ebda858392593c4d34751b152360`.

## Controls

- **Trackpad:** drag anywhere to look around (relative mouse, no acceleration); tap to click.
- **Stick:** move. **Space** up, **Ctrl** down, **Shift** sprint (stays on until tapped again), **R**.
- **Mouse buttons:** destroy and shoot (left), place and use (right), ping (middle).
- **Top row:** Esc, Tab (inventory), J (tutorial), more keys (roll Q/E, zoom Z, view V, chat T, F, G, M, B, N, Alt,
  Shift+R, Ctrl+R) and the number row. In the inventory: Shift, Ctrl and Alt to move, halve and split stacks.
- **Gyroscope look** (Settings -> Controls, off by default): turn the phone to aim; the trackpad still works with it.
  **Tilt to roll**: turn the phone like a steering wheel to roll (Q/E). Both have an on/off key in the top row's
  more keys.
- **Mouse and keyboard** (USB, Bluetooth, or a phone in desktop mode on a monitor): work as on a PC; the mouse is
  captured while the game has it. With a keyboard plugged in, the on-screen keys step aside (the eye button brings
  them back); unplugged, they return.

**Settings -> Controls -> Layout**: Edit moves the keys around; Share sends your layout as text (to Discord, a
message, an issue), and Paste loads one someone shared after you copy it.

## Your worlds, structures and mods

**Game files** on the main menu opens the game's folders in Android's Files app: **Spacebox** holds Worlds,
Structures (`.sbs` ships and builds) and the game's settings; **Mods** holds Extensions, GameSets, Languages and
TexturePacks. Copy files in and out there, or from another app's file picker.

## Privacy

Nothing leaves the phone on its own. The launcher sends no reports or statistics anywhere. Logs -> Report opens a
new [issue](https://github.com/olekkut/spacebox-pocket-launcher/issues) here with the logs copied for you to
paste; nothing is sent until you post it yourself. Only the game
goes online, when you play multiplayer. The launcher can offer to download extra GPU drivers from Pocket Foundry's
[driver catalog](https://github.com/JulioFerrero/pocket-foundry-drivers); it does only when you tap Download.

## More

- [Building and how it works](docs/building.md)

## Licence

GPL-3.0-only, as Pocket Foundry and Termux:X11 are ([LICENSE](LICENSE)). The app shows every bundled licence in
**Settings -> Licences**. Changed from Pocket Foundry 0.9.5: it runs
Spacebox instead of Factorio, with its own look, sound, controls and app id; every change is in this repository's
history after the commit `Pocket Foundry 0.9.5`.

Also bundled: glibc (LGPL-2.1), Mesa (MIT), SDL (zlib), OpenSSL (Apache-2.0), liblzma (0BSD), Titillium Web
(OFL-1.1), Apache Commons Compress and AndroidX (Apache-2.0). The phone's own drivers load through
[libhybris](https://github.com/taowen/libhybris) (Apache-2.0), whose Vulkan libraries (GPL-3.0) include
[MaliBridge by ASEbrahim](https://github.com/ASEbrahim/MaliBridge), and older phones' drivers get Khronos's timeline
semaphore layer from [Vulkan-ExtensionLayer](https://github.com/KhronosGroup/Vulkan-ExtensionLayer) (Apache-2.0).

Spacebox is made by PasterLak. This launcher isn't affiliated with or endorsed by PasterLak or Pocket Foundry, and
includes none of the game's files: each player imports their own copy.
