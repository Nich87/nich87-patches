package app.voidhack.patches.applemusic.lyrics

import app.morphe.patcher.patch.bytecodePatch
import app.voidhack.patches.applemusic.shared.appleMusicCompatibility
import app.voidhack.patches.applemusic.shared.appleMusicLyricsExtension

@Suppress("unused")
val lyricsEditorPatch = bytecodePatch(
    name = "Lyrics editor",
    description = "Adds an Apple Music-style full-song lyrics editor (accessed by long-pressing any lyric line) with batch editing, timing adjustments, interlude insertion with native three-dot indicators, LRC export, and edit restore controls.",
) {
    category("Lyrics")
    dependsOn(appleMusicLyricsExtension)

    dependsOn(
        lyricsBasePatch,
        lyricsLineEditPatch,
        lyricsInterludePatch,
        lyricsScrollSyncPatch,
    )
    compatibleWith(appleMusicCompatibility)

    execute {
        enableLyricsFeature("editor")
    }
}
