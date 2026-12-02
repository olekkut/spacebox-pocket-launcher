# Building and how it works

## How it works

- **Your copy, imported:** the official `Spacebox_v…_linux_arm64.zip` is unpacked into the app's private storage.
  The APK carries no game files, and the game's program is never modified.
- **A small Linux runtime:** glibc built for the app's private paths (Android has no `/usr`), Debian's OpenSSL for
  .NET, Termux:X11's X server as the screen and a tiny window manager.
- **Graphics:** Spacebox draws with OpenGL through GLFW and GLX. Mesa's Zink turns that into Vulkan on the phone's
  own driver, loaded through libhybris. Zink on Mali offers OpenGL 3.2, so the launcher asks Mesa for 4.2
  (`MESA_GL_VERSION_OVERRIDE`), which the game needs and which works in practice.
- **Sound:** the game's OpenAL Soft has no Android output, so it writes a WAV stream (its `wave` output) into a named
  pipe. The launcher reads the pipe and plays it on an `AudioTrack` (48 kHz, stereo, float).
- **Controls:** touch reaches the game through the X server as a mouse. The trackpad mode sends relative motion with
  no pointer acceleration, for mouse look; the on-screen keys send the keys Spacebox uses.
- **The launcher:** drawn from scratch, without game art, except Spacebox's interface font (Fusion Pixel, SIL OFL),
  read from your imported copy when it's there.

## Building

```sh
git submodule update --init --recursive              # the sources: Termux:X11, and the runtime's (glibc, Mesa...)
tools/setup.sh                                       # Termux:X11 with this project's patches
runtime/build.sh all                                 # the Linux runtime, in an arm64 Docker container
runtime/build.sh --here all                          # or on a Debian 13 machine, after runtime/deps.sh as root
tools/build.sh                                       # the debug APK
tools/build.sh :app:assembleRelease                  # the release APK
```

Without a local Android SDK, [tools/docker-gradle.sh](../tools/docker-gradle.sh) runs Gradle in a Debian container
(its first lines show how). For quick rebuilds, build the tools image once (`docker build -t sbpocket-build
tools/docker`) and keep the build folder in a volume (`-v sbpocket-build:/build`): the container then skips installing
the JDK and compiles only what changed, not the whole app and the X server.

The runtime's `PREFIX` in [runtime/build.sh](../runtime/build.sh) names the app id: a build with another id needs
the runtime rebuilt for it.

Every source comes from this repository: the runtime's are submodules in its pieces' folders (`runtime/mesa/src`
and so on), pinned to a commit, and the build downloads none. Debian's packages come from one snapshot of Debian,
`SNAPSHOT` in [runtime/deps.sh](../runtime/deps.sh), so the same commit builds the same bytes later.

Builds are signed with the key in `../pocketfoundry-keys/keystore.properties` when it exists (or the one
`$POCKETFOUNDRY_SIGNING` points at; relative paths start at the repo root), otherwise with the usual debug key.
