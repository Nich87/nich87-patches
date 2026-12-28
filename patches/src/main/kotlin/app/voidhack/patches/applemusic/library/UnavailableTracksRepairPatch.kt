package app.voidhack.patches.applemusic.library

import app.morphe.patcher.patch.bytecodePatch
import app.voidhack.patches.applemusic.shared.appleMusicCompatibility
import app.voidhack.patches.applemusic.shared.appleMusicLibraryToolsExtension
import app.voidhack.patches.applemusic.shared.appleMusicSettingsPatch
import app.voidhack.patches.applemusic.shared.enableSettingsEntry
import app.voidhack.patches.applemusic.shared.settingsStrings

private val unavailableTracksResources = settingsStrings("unavailable", "voidhack_unavailable_repair")

@Suppress("unused")
val unavailableTracksRepairPatch = bytecodePatch(
    name = "Repair unavailable library tracks",
    description = "Detects unavailable tracks in the library and playlists, compares playable album replacements using Apple Music equivalents, ISRC and catalog search, and repairs selected tracks while preserving playlist positions.",
) {
    category("Library & Playlists")
    dependsOn(appleMusicLibraryToolsExtension)

    dependsOn(unavailableTracksResources, appleMusicSettingsPatch)
    compatibleWith(appleMusicCompatibility)

    execute {
        enableSettingsEntry("unavailableRepair")
    }
}
