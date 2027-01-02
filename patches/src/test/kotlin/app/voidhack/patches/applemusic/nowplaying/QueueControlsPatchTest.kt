package app.voidhack.patches.applemusic.nowplaying

import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass.Companion.toMutable
import app.voidhack.patches.applemusic.lyrics.LyricsControlsMethods
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueControlsPatchTest {
    private val queueHook = "Lapp/voidhack/extension/applemusic/queue/QueueControls;"
    private val lyricsHook = "Lapp/voidhack/extension/applemusic/lyrics/LyricsControls;"
    private fun fragment(type: String, parent: String) = ImmutableClassDef(
        type, AccessFlags.PUBLIC.value, parent, emptyList(), null, emptyList(), emptyList(), emptyList(),
    ).toMutable()

    private val base = fragment("LControls;", "Ljava/lang/Object;").apply {
        addHelper("fade", listOf("I", "[I"), "V", 9, AccessFlags.PUBLIC.value, """
            const/4 v0, 0x4
            return-void
        """)
        addHelper("cancel", emptyList(), "V", 3, body = """
            invoke-virtual {v0, v1}, Landroid/os/Handler;->removeMessages(I)V
            return-void
        """)
        addHelper("schedule", emptyList(), "V", 3, body = """
            invoke-virtual {v0, v1}, Landroid/os/Handler;->obtainMessage(I)Landroid/os/Message;
            return-void
        """)
    }
    private val queue = fragment(QUEUE_FRAGMENT, base.type).apply {
        addHelper("onResume", emptyList(), "V", 2, AccessFlags.PUBLIC.value, """
            invoke-static {p0}, LImmersive;->otherResumed(Ljava/lang/Object;)V
            invoke-super {p0}, LControls;->onResume()V
            return-void
        """)
    }
    private val fade = LyricsControlsMethods(base).fade
    private val nativeEntry = fade.instructions.first()

    private fun assertGuards(vararg hooks: String) {
        val code = fade.instructions
        for ((index, hook) in hooks.withIndex()) {
            val start = index * 4
            val call = code[start] as FiveRegisterInstruction
            assertEquals(Opcode.INVOKE_STATIC, call.opcode)
            assertEquals("$hook->shouldBlockFade(Ljava/lang/Object;I)Z", (call as ReferenceInstruction).reference.toString())
            assertEquals(6, call.registerC)
            assertEquals(7, call.registerD)
            assertEquals(Opcode.MOVE_RESULT, code[start + 1].opcode)
            val branch = code[start + 2]
            assertEquals(Opcode.IF_EQZ, branch.opcode)
            assertEquals(Opcode.RETURN_VOID, code[start + 3].opcode)
            assertEquals(code[start + 4].location.codeAddress,
                branch.location.codeAddress + (branch as OffsetInstruction).codeOffset)
        }
        assertSame(nativeEntry, code[hooks.size * 4])
    }

    @Test
    fun queueAloneRestoresControlsAfterSuperAndGuardsTheSharedFade() {
        queue.bindQueueControls(LyricsControlsMethods(base))
        assertEquals(listOf(queueHook.dropLast(1) + "\$Host;"), queue.interfaces.toList())
        assertTrue(base.interfaces.isEmpty())
        assertGuards(queueHook)

        val bridge = queue.methods.single { it.name == "voidhackRefreshQueueControls" }
        assertEquals(AccessFlags.PUBLIC.value, bridge.accessFlags)
        assertEquals("$QUEUE_FRAGMENT->voidhackRefreshQueueControls()V", bridge.toString())
        val code = bridge.instructions
        assertEquals(listOf(Opcode.CONST_4, Opcode.FILLED_NEW_ARRAY, Opcode.MOVE_RESULT_OBJECT,
            Opcode.INVOKE_VIRTUAL, Opcode.RETURN_VOID), code.map { it.opcode })
        assertEquals(0, (code[0] as NarrowLiteralInstruction).narrowLiteral)
        assertEquals("[I", (code[1] as ReferenceInstruction).reference.toString())
        val array = code[1] as FiveRegisterInstruction
        assertEquals(1, array.registerCount)
        assertEquals(0, array.registerC)
        val call = code[3] as FiveRegisterInstruction
        assertEquals(fade, (call as ReferenceInstruction).reference)
        assertEquals(listOf(2, 0, 1), listOf(call.registerC, call.registerD, call.registerE))

        val resume = queue.methods.single { it.name == "onResume" }.instructions
        assertEquals(listOf(Opcode.INVOKE_STATIC, Opcode.INVOKE_SUPER, Opcode.INVOKE_STATIC_RANGE,
            Opcode.RETURN_VOID), resume.map { it.opcode })
        assertEquals("$queueHook->onResume(Ljava/lang/Object;)V", (resume[2] as ReferenceInstruction).reference.toString())
        assertEquals(1, (resume[2] as RegisterRangeInstruction).startRegister)
    }

    @Test
    fun queueThenLyricsPreservesBothGuards() {
        queue.bindQueueControls(LyricsControlsMethods(base))
        LyricsControlsMethods(base).guardLyricsFade()
        assertGuards(lyricsHook, queueHook)
    }

    @Test
    fun lyricsThenQueuePreservesBothGuards() {
        LyricsControlsMethods(base).guardLyricsFade()
        queue.bindQueueControls(LyricsControlsMethods(base))
        assertGuards(queueHook, lyricsHook)
    }
}
