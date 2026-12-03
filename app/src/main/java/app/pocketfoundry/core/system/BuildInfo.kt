package app.pocketfoundry.core.system

import app.pocketfoundry.BuildConfig

/**
 * Which build this is, said the way the other Spacebox tools of this project say it: the game version it targets, the
 * epoch and channel, and the launcher's own version with its commit, so a screenshot or a report names the build.
 */
object BuildInfo {
    /** The oldest Spacebox the launcher runs: the first with a Linux arm64 build. */
    const val TARGET_SPACEBOX = "0.1.6"
    const val EPOCH = "Epoch 0 Alpha"
    const val AUTHOR = "olekkut"
    const val AUTHOR_URL = "https://github.com/olekkut"

    /** "dev-nightly-build" for a debug build, "alpha" for a release. */
    val channel: String get() = BuildConfig.CHANNEL
    val dev: Boolean get() = BuildConfig.DEBUG

    /** "Target: Spacebox 0.1.6". */
    val target get() = "Target: Spacebox $TARGET_SPACEBOX"

    /** "Epoch 0 Alpha dev-nightly-build", or "Epoch 0 Alpha" for a release. */
    val epoch get() = if (dev) "$EPOCH $channel" else EPOCH

    /** "Launcher 0.1.0 alpha · build 2836740 · 2026-12-03" from the plain version ("0.1.0", gradle.properties). */
    fun launcher(version: String) = "Launcher ${plain(version)} alpha · build ${BuildConfig.COMMIT} · ${BuildConfig.BUILD_DAY}"

    /** One line for a report or the clipboard: all of the above. */
    fun summary(version: String) = "Pocket Launcher ${plain(version)} alpha ($channel, ${BuildConfig.COMMIT}, " +
        "${BuildConfig.BUILD_DAY}), target Spacebox $TARGET_SPACEBOX"

    /** The version without its build suffix: "0.1.0-dev+2836740" -> "0.1.0". */
    fun plain(version: String) = version.substringBefore('-').substringBefore('+')
}
