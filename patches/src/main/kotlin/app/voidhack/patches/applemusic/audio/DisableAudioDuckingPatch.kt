package app.voidhack.patches.applemusic.audio

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.voidhack.patches.applemusic.shared.appleMusicBytecodePatch
import app.voidhack.patches.applemusic.shared.appleMusicCompatibility
import app.voidhack.patches.applemusic.shared.appleMusicPlaybackExtension
import app.voidhack.patches.applemusic.shared.enableSettingsEntry
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val DUCKING = "Lapp/voidhack/extension/applemusic/playback/AudioDucking;"
private const val BUILDER = "Landroid/media/AudioFocusRequest\$Builder;"
private const val LISTENER = "Landroid/media/AudioManager\$OnAudioFocusChangeListener;"

@Suppress("unused")
val disableAudioDuckingPatch = appleMusicBytecodePatch(
    name = "Disable audio ducking",
    description = "Prevents notifications and navigation prompts from lowering music volume. Can be turned off in settings.",
    default = false,
) {
    category("Audio & Playback")
    dependsOn(appleMusicPlaybackExtension)
    compatibleWith(appleMusicCompatibility)

    execute {
        val controller = mutableClassDefBy("Lcom/apple/android/music/playback/controller/LocalMediaPlayerController;")
        controller.methods.single {
            it.name == "requestAudioFocus" && it.parameterTypes.isEmpty() && it.returnType == "Z"
        }.requestDuckingCallbacks()
        controller.methods.single {
            it.name == "onAudioFocusChange" && it.parameterTypes == listOf("I") && it.returnType == "V"
        }.filterDuckingCallbacks()

        AppleMusicAppOnCreate.method.addInstruction(
            0, "invoke-static/range {p0 .. p0}, $DUCKING->initialize(Landroid/content/Context;)V",
        )
        enableSettingsEntry("disableAudioDucking")
    }
}

internal fun MutableMethod.requestDuckingCallbacks() {
    val code = instructions
    val build = code.indices.single {
        (code[it] as? ReferenceInstruction)?.reference.toString() == "$BUILDER->build()Landroid/media/AudioFocusRequest;"
    }
    check(build >= 2 && code[build].opcode == Opcode.INVOKE_VIRTUAL) { "Unexpected audio focus builder in $this" }
    val builder = (code[build] as FiveRegisterInstruction).registerC
    // Keep Apple's listener identity so abandonAudioFocus(this) still releases the same request.
    val listener = code[build - 2]
    check(listener.opcode == Opcode.INVOKE_VIRTUAL &&
        (listener as ReferenceInstruction).reference.toString() ==
            "$BUILDER->setOnAudioFocusChangeListener(${LISTENER}Landroid/os/Handler;)$BUILDER" &&
        (listener as FiveRegisterInstruction).registerD == implementation!!.registerCount - 1 &&
        code[build - 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
        (code[build - 1] as OneRegisterInstruction).registerA == builder
    ) { "Expected the controller's audio focus listener before build() in $this" }
    addInstruction(build, "invoke-static {v$builder}, $DUCKING->requestCallbacks($BUILDER)V")
}

internal fun MutableMethod.filterDuckingCallbacks() {
    check(checkNotNull(implementation).registerCount >= 3) { "Expected a local register in $this" }
    addInstructionsWithLabels(0, """
        invoke-static/range {p1 .. p1}, $DUCKING->shouldIgnore(I)Z
        move-result v0
        if-eqz v0, :original
        return-void
    """, ExternalLabel("original", instructions.first()))
}
