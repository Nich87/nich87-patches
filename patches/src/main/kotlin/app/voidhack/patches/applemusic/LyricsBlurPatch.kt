package app.voidhack.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val RECYCLER = "Landroidx/recyclerview/widget/RecyclerView;"
private const val ADAPTER = "Landroidx/recyclerview/widget/RecyclerView\$f;"
private const val HOLDER = "Landroidx/recyclerview/widget/RecyclerView\$D;"
private const val VIEW = "Landroid/view/View;"
private const val GROUP = "Landroid/view/ViewGroup;"
private const val HOOK = "Lapp/voidhack/extension/applemusic/lyrics/LyricsBlur;"
private const val BRIDGE = "Lapp/voidhack/extension/applemusic/lyrics/LyricsBlur\$Adapter;"
private const val LINE = "Lcom/apple/android/music/ttml/javanative/model/LyricsLine\$LyricsLineNative;"

@Suppress("unused")
val lyricsBlurPatch = bytecodePatch(
    name = "Blur unfocused lyrics",
    description = "Blurs upcoming synced lyrics during playback. Can be turned off in Lyrics settings. Requires Android 12 or later.",
    default = false,
) {
    compatibleWith(appleMusicCompatibility)
    dependsOn(lyricsSettingsPatch)

    execute {
        enableLyricsFeature("blur")

        val karaoke = InlinePronunciation.classDef
        val timedBase = mutableClassDefBy(checkNotNull(karaoke.superclass))
        val activeLines = timedBase.blurMethod(emptyList(), "Ljava/util/TreeSet;")
        val lineIndex = timedBase.blurMethod(listOf("I", "Z"), "I")
        val setSong = timedBase.blurMethod(listOf(SONG_INFO_PTR), "V")
        val updateLines = timedBase.blurMethod(listOf("Ljava/util/List;", "I", "[Landroid/util/Pair;"), "V")
        val adapterBase = mutableClassDefBy(ADAPTER)
        val holderClass = mutableClassDefBy(HOLDER)
        val itemView = holderClass.fields.single { it.type == VIEW }
        val itemCount = adapterBase.methods.single {
            it.parameterTypes.isEmpty() && it.returnType == "I" && AccessFlags.ABSTRACT.isSet(it.accessFlags)
        }
        val recycler = mutableClassDefBy(RECYCLER)
        val childPosition = recycler.methods.single {
            it.parameterTypes == listOf(VIEW) && it.returnType == "I" && AccessFlags.STATIC.isSet(it.accessFlags)
        }
        val (detach, attach) = recycler.blurMethod(listOf(ADAPTER, "Z", "Z"), "V").calls().filter {
            it.definingClass == ADAPTER && it.parameterTypes == listOf(RECYCLER) && it.returnType == "V"
        }.also { check(it.size == 2) { "Expected RecyclerView adapter detach and attach callbacks" } }

        val timedAdapters = mutableListOf<String>()
        classDefForEach { clazz ->
            if (clazz.superclass == timedBase.type && clazz.methods.any { method ->
                method.parameterTypes == listOf("I") && method.returnType == "J" &&
                    method.implementation?.instructions?.any {
                        val call = (it as? ReferenceInstruction)?.reference as? MethodReference
                        call?.definingClass == LINE && call.name == "getLineId"
                    } == true
            }) {
                timedAdapters.add(clazz.type)
            }
        }
        check(timedAdapters.size == 2 && karaoke.type in timedAdapters) { "Expected both timed lyrics adapters" }

        for (type in timedAdapters) {
            val adapter = mutableClassDefBy(type)
            val rowType = adapter.blurMethod(listOf("I"), "J").calls().distinct().single {
                it.definingClass == type && it.parameterTypes == listOf("I") && it.returnType == "I"
            }
            val interlude = adapter.overrideOf(rowType).fieldsRead(Opcode.IGET, "I").single()
            val setBrowsing = adapter.methods.single { method ->
                method.parameterTypes == listOf("Z") && method.returnType == "V" &&
                    method.calls().any {
                        it.definingClass == ADAPTER && it.parameterTypes.isEmpty() && it.returnType == "V"
                    }
            }
            val browsingField = setBrowsing.fieldsRead(Opcode.IPUT_BOOLEAN, "Z").single()
            val lyricRowType = if (type == karaoke.type) 3 else 0

            adapter.interfaces.add(BRIDGE)
            adapter.addBlurMethod("lyricsBlurLineIndex", listOf(VIEW), "I", 4,
                """
                    invoke-static {p1}, $childPosition
                    move-result v0
                    if-ltz v0, :invalid
                    invoke-virtual {p0}, $itemCount
                    move-result v1
                    if-ge v0, v1, :invalid
                    invoke-virtual {p0, v0}, $rowType
                    move-result v1
                    const/4 p1, $lyricRowType
                    if-ne v1, p1, :invalid
                    const/4 v1, 0x1
                    invoke-virtual {p0, v0, v1}, $lineIndex
                    move-result v0
                    return v0
                    :invalid
                    const/4 v0, -0x1
                    return v0
                """)
            adapter.addBlurMethod("lyricsBlurAnchor", emptyList(), "I", 3,
                """
                    iget v0, p0, $interlude
                    if-ltz v0, :active
                    add-int/lit8 v0, v0, -0x1
                    return v0
                    :active
                    invoke-virtual {p0}, $activeLines
                    move-result-object v0
                    invoke-virtual {v0}, Ljava/util/TreeSet;->isEmpty()Z
                    move-result v1
                    if-nez v1, :empty
                    invoke-virtual {v0}, Ljava/util/TreeSet;->last()Ljava/lang/Object;
                    move-result-object v0
                    check-cast v0, Ljava/lang/Integer;
                    invoke-virtual {v0}, Ljava/lang/Integer;->intValue()I
                    move-result v0
                    return v0
                    :empty
                    const/high16 v0, -0x80000000
                    return v0
                """)
            adapter.addBlurMethod("lyricsBlurIsBrowsing", emptyList(), "Z", 2,
                """
                    iget-boolean v0, p0, $browsingField
                    return v0
                """)
            adapter.addBlurMethod(attach.name, listOf(RECYCLER), "V", 2,
                """
                    invoke-super {p0, p1}, ${timedBase.type}->${attach.name}($RECYCLER)V
                    invoke-static {p0, p1}, $HOOK->attach($BRIDGE$GROUP)V
                    return-void
                """)
            adapter.overrideOf(detach)
                .addInstruction(0, "invoke-static/range {p0 .. p0}, $HOOK->detach($BRIDGE)V")
            adapter.overrideOf(setSong)
                .addInstruction(0, "invoke-static/range {p0 .. p0}, $HOOK->resetSong($BRIDGE)V")
            val bind = adapterBase.blurMethod(listOf(HOLDER, "I"), "V")
            val bindPayloads = adapterBase.blurMethod(listOf(HOLDER, "I", "Ljava/util/List;"), "V")
            for (method in listOf(adapter.overrideOf(updateLines), setBrowsing, adapter.overrideOf(bind), adapter.overrideOf(bindPayloads))) {
                method.addInstruction(0, "invoke-static/range {p0 .. p0}, $HOOK->requestRefresh($BRIDGE)V")
            }
            adapter.methods.single { method ->
                method.parameterTypes == listOf(HOLDER) && method.returnType == "V" &&
                    adapterBase.methods.any {
                        it.name == method.name && it.parameterTypes == method.parameterTypes && it.returnType == "V"
                    }
            }.addInstructions(0,
                """
                    iget-object v0, p1, $itemView
                    invoke-static {p0, v0}, $HOOK->recycle($BRIDGE$VIEW)V
                """)
        }

        LyricsScrollStateListener.method.addInstruction(
            0, "invoke-static/range {p1 .. p2}, $HOOK->onScrollState(${GROUP}I)V",
        )
    }
}

private fun MutableMethod.calls() =
    implementation?.instructions.orEmpty().mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }

private fun MutableMethod.fieldsRead(opcode: Opcode, fieldType: String) = instructions.mapNotNull {
    ((it as? ReferenceInstruction)?.reference as? FieldReference)?.takeIf { field ->
        it.opcode == opcode && field.definingClass == definingClass && field.type == fieldType
    }
}.distinct()

private fun MutableClass.blurMethod(parameters: List<String>, returnType: String) =
    methods.single { it.parameterTypes == parameters && it.returnType == returnType }

private fun MutableClass.overrideOf(method: MethodReference) = methods.single {
    it.name == method.name && it.parameterTypes == method.parameterTypes && it.returnType == method.returnType
}

private fun MutableClass.addBlurMethod(
    name: String,
    parameters: List<String>,
    returnType: String,
    registers: Int,
    code: String,
) {
    check(methods.none { it.name == name && it.parameterTypes == parameters })
    val method = ImmutableMethod(
        type,
        name,
        parameters.map { ImmutableMethodParameter(it, emptySet(), null) },
        returnType,
        AccessFlags.PUBLIC.value,
        null,
        null,
        MutableMethodImplementation(registers),
    ).toMutable()
    method.addInstructions(0, code)
    methods.add(method)
}
