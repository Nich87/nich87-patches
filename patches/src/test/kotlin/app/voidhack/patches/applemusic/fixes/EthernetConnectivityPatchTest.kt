package app.voidhack.patches.applemusic.fixes

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EthernetConnectivityPatchTest {
    private val context = "Landroid/content/Context;"
    private val capabilities = "Landroid/net/NetworkCapabilities;"
    private val hasTransport = "$capabilities->hasTransport(I)Z"

    private fun method(name: String) = ImmutableMethod(
        "LNetwork;", name, listOf(ImmutableMethodParameter(context, null, null)), "Z",
        AccessFlags.PUBLIC.value, null, null, MutableMethodImplementation(6),
    ).toMutable()

    private fun wifiCheck(transport: Int = 1) = method("wifi").apply {
        addInstructions(0, """
            const/4 v0, 0
            const/4 v2, $transport
            invoke-virtual {v1, v2}, $hasTransport
            invoke-virtual {p0, p1, v1}, LNetwork;->valid($context$capabilities)Z
            move-result v3
            if-eqz v3, :offline
            invoke-virtual {v1, v2}, $hasTransport
            move-result v3
            if-eqz v3, :offline
            return v2
            :offline
            return v0
        """)
    }.let {
        // Resolve the smali labels into DEX offsets before editing, just as for an APK method.
        ImmutableMethod.of(it).toMutable()
    }

    @Test
    fun onlyValidatedNonWifiConnectionsReachTheEthernetAndCellularChecks() {
        val wifi = wifiCheck()
        val original = wifi.instructions.map { it.opcode }
        val physical = wifi.includeEthernet()
        assertEquals(original, physical.instructions.map { it.opcode })
        val code = wifi.instructions
        fun target(i: Int) = code[i].location.codeAddress + (code[i] as OffsetInstruction).codeOffset
        val decision = code[code.lastIndex - 2]
        assertEquals(Opcode.IF_EQZ, decision.opcode)
        assertEquals(code.last().location.codeAddress, target(5)) // Native validation failed.
        assertEquals(Opcode.IF_NEZ, code[8].opcode)
        assertEquals(decision.location.codeAddress, target(8)) // Wi-Fi already allowed.

        for ((i, transport) in listOf(9 to 3, 13 to 0)) {
            assertEquals(transport, (code[i] as NarrowLiteralInstruction).narrowLiteral)
            assertEquals(3, (code[i] as OneRegisterInstruction).registerA)
            val call = code[i + 1] as FiveRegisterInstruction
            assertEquals(hasTransport, (call as ReferenceInstruction).reference.toString())
            assertEquals(1, call.registerC)
            assertEquals(3, call.registerD)
            assertEquals(Opcode.MOVE_RESULT, code[i + 2].opcode)
            assertEquals(3, (code[i + 2] as OneRegisterInstruction).registerA)
        }
        assertEquals(Opcode.IF_EQZ, code[12].opcode)
        assertEquals(decision.location.codeAddress, target(12)) // No Ethernet.
        assertEquals(Opcode.XOR_INT_LIT8, code[16].opcode)
        assertEquals(1, (code[16] as NarrowLiteralInstruction).narrowLiteral)
    }

    @Test
    fun neverExtendsTheCellularPredicate() {
        assertThrows(IllegalStateException::class.java) { wifiCheck(0).includeEthernet() }
    }

    @Test
    fun diagnosticsUseTheOriginalPredicateWithTheSameReceiverAndContext() {
        val wifi = wifiCheck()
        val physical = wifi.includeEthernet()
        val report = method("report")
        report.addInstructions(0, """
            invoke-virtual {p0, p1}, $wifi
            move-result v0
            return v0
        """)
        report.keepWifiReporting(wifi, physical)
        val call = report.instructions.first() as FiveRegisterInstruction
        assertEquals(Opcode.INVOKE_VIRTUAL, call.opcode)
        assertEquals(physical, (call as ReferenceInstruction).reference)
        assertEquals(4, call.registerC)
        assertEquals(5, call.registerD)
    }
}
