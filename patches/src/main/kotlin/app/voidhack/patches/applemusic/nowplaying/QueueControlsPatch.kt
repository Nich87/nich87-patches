package app.voidhack.patches.applemusic.nowplaying

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.smali.ExternalLabel
import app.voidhack.patches.applemusic.lyrics.LyricsControlsMethods
import app.voidhack.patches.applemusic.shared.appleMusicBytecodePatch
import app.voidhack.patches.applemusic.shared.appleMusicCompatibility
import app.voidhack.patches.applemusic.shared.appleMusicNowPlayingExtension
import app.voidhack.patches.applemusic.shared.enableSettingsEntry
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

private const val HOOK = "Lapp/voidhack/extension/applemusic/queue/QueueControls;"
private const val HOST = "Lapp/voidhack/extension/applemusic/queue/QueueControls\$Host;"

@Suppress("unused")
val queueControlsPatch = appleMusicBytecodePatch(
    name = "Keep playback controls visible in queue",
    description = "Adds a switch in Now Playing settings to keep playback controls visible while scrolling through the queue. Off by default.",
    default = false,
) {
    category("Now Playing")
    dependsOn(appleMusicNowPlayingExtension)

    compatibleWith(appleMusicCompatibility)

    execute {
        enableSettingsEntry("queueControls")
        val queue = mutableClassDefBy(QUEUE_FRAGMENT)
        queue.bindQueueControls(LyricsControlsMethods(mutableClassDefBy(checkNotNull(queue.superclass))))
    }
}

internal fun MutableClass.bindQueueControls(controls: LyricsControlsMethods) {
    interfaces.add(HOST)
    val fade = controls.fade
    addHelper("voidhackRefreshQueueControls", emptyList(), "V", 3, AccessFlags.PUBLIC.value, """
        const/4 v0, 0x0
        filled-new-array {v0}, [I
        move-result-object v1
        invoke-virtual {p0, v0, v1}, $fade
        return-void
    """)

    // Immersive hooks method entry. Restore controls after the native super call on every path.
    val resume = methods.single { it.name == "onResume" && it.parameterTypes.isEmpty() && it.returnType == "V" }
    val superCall = resume.instructions.withIndex().single { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_SUPER || instruction.opcode == Opcode.INVOKE_SUPER_RANGE
    }
    resume.addInstruction(superCall.index + 1, "invoke-static/range {p0 .. p0}, $HOOK->onResume(Ljava/lang/Object;)V")

    check(checkNotNull(fade.implementation).registerCount > 3) { "No scratch register in $fade" }
    fade.addInstructionsWithLabels(0, """
        invoke-static {p0, p1}, $HOOK->shouldBlockFade(Ljava/lang/Object;I)Z
        move-result v0
        if-eqz v0, :native_queue_fade
        return-void
    """, ExternalLabel("native_queue_fade", fade.getInstruction(0)))
}
