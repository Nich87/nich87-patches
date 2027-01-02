package app.voidhack.patches.applemusic.nowplaying

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val VIEW = "Landroid/view/View;"
private const val SPLIT = "Lapp/voidhack/extension/applemusic/tablet/SplitControls;"

private object MediaControlsBinding : Fingerprint(
    name = "<clinit>",
    strings = listOf("player_progress_seek_bar", "player_live_radio_seek_bar"),
)

private object ModeClick : Fingerprint(
    parameters = listOf(VIEW),
    returnType = "V",
    filters = listOf(
        methodCall(name = "setShuffleModeEnabled", parameters = listOf("Z")),
        methodCall(name = "setRepeatMode", parameters = listOf("I")),
    ),
)

/** Bind both split pages to the same observable model and actions as Apple's queue header. */
internal fun BytecodePatchContext.bindSplitTransport() {
    val binding = MediaControlsBinding.classDef
    val fields = classDefBy(checkNotNull(binding.superclass)).instanceFields
    val actions = ModeClick.classDef
    val click = ModeClick.method
    val renderers = actions.methods.filter { method ->
        AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "V" &&
            method.parameterTypes.size == 2 && method.parameterTypes.first() == VIEW &&
            method.instructions.any { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "setSelected" }
    }
    // Repeat reads the integer mode (none/all/one), shuffle reads only boolean fields.
    val repeat = renderers.single { method -> method.instructions.any { it.opcode == Opcode.IGET } }
    val shuffle = renderers.single { it != repeat }
    val model = repeat.parameterTypes.last()
    check(shuffle.parameterTypes.last() == model)
    val state = fields.single { it.type == model }
    val handler = fields.single { it.type == actions.type }
    val route = fields.single { it.type == "Lcom/apple/android/music/player/mediarouter/cast/CustomMediaRouteButton;" }
    val execute = binding.methods.single { method ->
        method.parameterTypes.isEmpty() && method.returnType == "V" && method.instructions.any {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "setOnClickListener"
        }
    }
    val bind = binding.addHelper(
        name = "voidhackBindSplitTransport",
        parameters = emptyList(),
        returnType = "V",
        registers = 4,
        body = """
            iget-object v0, p0, $route
            iget-object v1, p0, $handler
            iget-object v2, p0, $state
            invoke-static {v0, v1, v2}, $SPLIT->bindModes(${VIEW}Ljava/lang/Object;Ljava/lang/Object;)V
            return-void
        """,
    )
    execute.addInstruction(0, "invoke-direct/range {p0 .. p0}, $bind")

    val controls = mutableClassDefBy(SPLIT)
    controls.methods.single { it.name == "renderModes" }.addInstructions(0, """
        check-cast p2, $model
        invoke-static {p0, p2}, $shuffle
        invoke-static {p1, p2}, $repeat
    """)
    controls.methods.single { it.name == "clickMode" }.addInstructions(0, """
        check-cast p0, ${actions.type}
        invoke-virtual {p0, p1}, $click
    """)
}
