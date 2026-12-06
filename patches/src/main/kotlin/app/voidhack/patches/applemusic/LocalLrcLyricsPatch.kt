package app.voidhack.patches.applemusic

import app.morphe.patcher.patch.bytecodePatch

@Suppress("unused")
val localLrcLyricsPatch = bytecodePatch(
    name = "Local LRC lyrics",
    description = "Loads synced and unsynced local .lrc files (per-song or auto-matched folder) and pasted plain-text/LRC lyrics completely offline, with per-song overrides, timing offsets, LRC export, and a source indicator. Can be used standalone without LRCLIB or alongside LRCLIB lyrics.",
) {
    dependsOn(externalLyricsBasePatch)
    compatibleWith(appleMusicCompatibility)
    extendWith("extensions/extension.mpe")

    execute {
        enableLyricsFeature("localLyrics")
    }
}
