package app.voidhack.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.bytecodePatch

private const val CONTROLLER = "Lapp/voidhack/extension/applemusic/analysis/TempoKeyController;"

@Suppress("unused")
val songTempoKeyPatch = bytecodePatch(
    name = "Song tempo and key",
    description = "Shows the tempo and key of the current song below the audio quality badge on Now Playing.",
    default = false,
) {
    compatibleWith(appleMusicCompatibility)
    dependsOn(appleMusicSettingsPatch)

    execute {
        enableSettingsEntry("tempoKey")
        observePlaybackSessions(CONTROLLER)

        mutableClassDefBy("Lcom/apple/android/music/AppleMusicApplication;")
            .methods.first { it.name == "onCreate" }
            .addInstruction(0, "invoke-static/range {p0 .. p0}, $CONTROLLER->init(Landroid/app/Application;)V")
    }
}
