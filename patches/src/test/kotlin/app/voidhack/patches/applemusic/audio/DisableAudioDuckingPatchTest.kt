package app.voidhack.patches.applemusic.audio

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DisableAudioDuckingPatchTest {
    private val builder = "Landroid/media/AudioFocusRequest\$Builder;"
    private val listener = "Landroid/media/AudioManager\$OnAudioFocusChangeListener;"

    private fun request(owner: String) = ImmutableMethod(
        "LController;", "requestAudioFocus", emptyList(), "Z",
        AccessFlags.PRIVATE.value, null, null, MutableMethodImplementation(6),
    ).toMutable().apply {
        addInstructions(0, """
            invoke-virtual {v0, $owner, v1}, $builder->setOnAudioFocusChangeListener(${listener}Landroid/os/Handler;)$builder
            move-result-object v2
            invoke-virtual {v2}, $builder->build()Landroid/media/AudioFocusRequest;
            move-result-object v3
            const/4 v0, 0x1
            return v0
        """)
    }

    @Test
    fun configuresTheBuilderReturnedByTheNativeListenerRegistration() {
        val method = request("p0")
        method.requestDuckingCallbacks()
        val code = method.instructions
        val hook = code[2] as FiveRegisterInstruction
        assertEquals("requestCallbacks", ((hook as ReferenceInstruction).reference as MethodReference).name)
        assertEquals(2, hook.registerC)
        assertEquals(5, (code[0] as FiveRegisterInstruction).registerD)
        assertEquals(2, (code[3] as FiveRegisterInstruction).registerC)
        assertEquals(Opcode.MOVE_RESULT_OBJECT, code[4].opcode)
    }

    @Test
    fun refusesToRedirectDuckingToAnotherListener() {
        assertThrows(IllegalStateException::class.java) { request("v4").requestDuckingCallbacks() }
    }

    @Test
    fun passesTheOriginalFocusChangeToTheControllerUnlessIgnored() {
        val method = ImmutableMethod(
            "LController;", "onAudioFocusChange", listOf(ImmutableMethodParameter("I", null, null)), "V",
            AccessFlags.PUBLIC.value, null, null, MutableMethodImplementation(4),
        ).toMutable().apply {
            addInstructions(0, "invoke-virtual {p0, p1}, LController;->dispatch(I)V\nreturn-void")
        }
        method.filterDuckingCallbacks()
        val code = method.instructions
        assertEquals(3, (code[0] as RegisterRangeInstruction).startRegister)
        assertEquals("shouldIgnore", ((code[0] as ReferenceInstruction).reference as MethodReference).name)
        assertEquals(Opcode.IF_EQZ, code[2].opcode)
        assertEquals(Opcode.RETURN_VOID, code[3].opcode)
        assertEquals(code[4].location.codeAddress, code[2].location.codeAddress + (code[2] as OffsetInstruction).codeOffset)
        assertEquals(3, (code[4] as FiveRegisterInstruction).registerD)
    }
}
