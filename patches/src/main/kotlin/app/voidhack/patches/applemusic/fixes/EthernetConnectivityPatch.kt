package app.voidhack.patches.applemusic.fixes

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import app.voidhack.patches.applemusic.shared.appleMusicBytecodePatch
import app.voidhack.patches.applemusic.shared.appleMusicCompatibility
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val CONTEXT = "Landroid/content/Context;"
private const val CAPABILITIES = "Landroid/net/NetworkCapabilities;"
private const val TRANSPORT_CELLULAR = 0
private const val TRANSPORT_WIFI = 1
private const val TRANSPORT_ETHERNET = 3

private val hasTransport = ImmutableMethodReference(CAPABILITIES, "hasTransport", listOf("I"), "Z")

private object WifiConnection : Fingerprint(
    parameters = listOf(CONTEXT),
    returnType = "Z",
    filters = listOf(
        methodCall(definingClass = "Landroid/net/ConnectivityManager;", name = "getNetworkCapabilities"),
        methodCall(definingClass = CAPABILITIES, name = "hasTransport"),
        methodCall(parameters = listOf(CONTEXT, CAPABILITIES), returnType = "Z"),
        methodCall(definingClass = CAPABILITIES, name = "hasTransport"),
    ),
)

private object NetworkType : Fingerprint(
    parameters = listOf(CONTEXT),
    returnType = "Ljava/lang/String;",
    strings = listOf("WiFi", "Ethernet"),
)

private object WifiMetrics : Fingerprint(strings = listOf("wifi_frequency", "wifi_rssi"))
private object DownloadAudit : Fingerprint(returnType = "V", strings = listOf(" Downloads Audit result: source: "))

@Suppress("unused")
val ethernetConnectivityPatch = appleMusicBytecodePatch(
    name = "Fix Ethernet connectivity",
    description = "Uses Wi-Fi settings for lyrics, browsing, streaming quality and downloads over Ethernet.",
) {
    category("Fixes")
    compatibleWith(appleMusicCompatibility)

    execute {
        val wifi = WifiConnection.method
        val diagnostics = listOf(NetworkType.method, WifiMetrics.method, DownloadAudit.method)
        val actualWifi = wifi.includeEthernet()
        WifiConnection.classDef.methods.add(actualWifi)
        diagnostics.forEach { it.keepWifiReporting(wifi, actualWifi) }
    }
}

// Keep the native transport check for the network name, Wi-Fi radio metrics and download logs.
internal fun MutableMethod.keepWifiReporting(wifi: MethodReference, actualWifi: MethodReference) {
    val code = instructions
    val index = code.indices.single { (code[it] as? ReferenceInstruction)?.reference == wifi }
    val call = code[index] as FiveRegisterInstruction
    check(call.opcode == Opcode.INVOKE_VIRTUAL && call.registerCount == 2)
    replaceInstruction(index, "invoke-virtual {v${call.registerC}, v${call.registerD}}, $actualWifi")
}

internal fun MutableMethod.includeEthernet(): MutableMethod {
    val actualWifi = ImmutableMethod(
        definingClass, "voidhackIsActualWifi", parameters, returnType, accessFlags, null, null, implementation,
    ).toMutable()

    // Apple checks Wi-Fi twice. Only the second result is used, after native network validation.
    val code = instructions
    val checks = code.indices.filter { (code[it] as? ReferenceInstruction)?.reference == hasTransport }
    check(checks.size == 2) { "Unexpected Wi-Fi checks in $this" }
    val wifi = code[checks.first() - 1]
    val index = checks.last()
    val validation = code[index - 3] as FiveRegisterInstruction
    val call = code[index] as FiveRegisterInstruction
    val caps = call.registerC
    val result = (code[index + 1] as OneRegisterInstruction).registerA
    check(wifi.opcode == Opcode.CONST_4 && (wifi as NarrowLiteralInstruction).narrowLiteral == TRANSPORT_WIFI &&
        (wifi as OneRegisterInstruction).registerA == call.registerD && call.opcode == Opcode.INVOKE_VIRTUAL
    ) { "Expected a Wi-Fi transport check in $this" }
    check(validation.opcode == Opcode.INVOKE_VIRTUAL && validation.registerE == caps &&
        code[index - 2].opcode == Opcode.MOVE_RESULT && code[index - 1].opcode == Opcode.IF_EQZ &&
        (code[index - 2] as OneRegisterInstruction).registerA == (code[index - 1] as OneRegisterInstruction).registerA
    ) { "Expected native network validation in $this" }
    check(code[index + 1].opcode == Opcode.MOVE_RESULT && code[index + 2].opcode == Opcode.IF_EQZ &&
        (code[index + 2] as OneRegisterInstruction).registerA == result && caps != result && result < 16
    ) { "Unexpected Wi-Fi decision in $this" }

    // Reuse the validated snapshot. A mixed cellular route must still obey the mobile data settings.
    addInstructionsWithLabels(index + 2, """
        if-nez v$result, :done
        const/4 v$result, $TRANSPORT_ETHERNET
        invoke-virtual {v$caps, v$result}, $hasTransport
        move-result v$result
        if-eqz v$result, :done
        const/4 v$result, $TRANSPORT_CELLULAR
        invoke-virtual {v$caps, v$result}, $hasTransport
        move-result v$result
        xor-int/lit8 v$result, v$result, 0x1
    """, ExternalLabel("done", code[index + 2]))
    return actualWifi
}
