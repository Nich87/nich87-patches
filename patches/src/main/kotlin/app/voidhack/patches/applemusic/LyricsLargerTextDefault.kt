package app.voidhack.patches.applemusic

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val BAG_CONFIG = "Lcom/apple/android/music/storeapi/model/BagConfig;"
private const val LYRICS_PREFERENCES = "Lja/i0;"
private const val PREFERENCES_MANAGER = "Lja/E0;"
private const val KEY = "LO2/e\$a;"
private const val DEFAULT_EDIT = "Lapp/voidhack/extension/applemusic/lyrics/LargerTextDefault;"

private object StoreLyricsDefaults : Fingerprint(
    parameters = listOf(BAG_CONFIG, "Lkotlin/coroutines/Continuation;"),
    returnType = "Ljava/lang/Object;",
    filters = listOf(
        methodCall(definingClass = BAG_CONFIG, name = "getLyricsLargerTextDefaultSetting"),
        methodCall(definingClass = LYRICS_PREFERENCES, name = "k", returnType = "V"),
    ),
)

internal fun BytecodePatchContext.preserveLargerTextPreference() {
    val collector = StoreLyricsDefaults.method
    val setterIndex = StoreLyricsDefaults.instructionMatches.last().index
    val setter = collector.instructions[setterIndex]
    val optionType = ((setter as ReferenceInstruction).reference as MethodReference).parameterTypes.single()
    val optionRegister = (setter as FiveRegisterInstruction).registerC
    val edit = classDefBy(PREFERENCES_MANAGER).methods.single {
        it.name == "b" && it.parameterTypes.size == 1 && it.returnType == "V"
    }
    val callback = mutableClassDefBy(DEFAULT_EDIT)
    callback.interfaces.add(edit.parameterTypes.single().toString())
    // The optimized DataStore wrapper casts its Function2 to the app's SuspendLambda class.
    val suspendLambda = checkNotNull(classDefBy("Lja/E0\$i;").superclass)
    callback.setSuperClass(suspendLambda)
    val constructor = callback.methods.single { it.name == "<init>" }
    val superCall = constructor.instructions.indexOfFirst {
        (it as? ReferenceInstruction)?.reference.toString() == "Ljava/lang/Object;-><init>()V"
    }
    check(superCall >= 0 && checkNotNull(constructor.implementation).registerCount > 2)
    constructor.replaceInstruction(superCall, "invoke-direct {p0, v0}, $suspendLambda-><init>(I)V")
    constructor.addInstruction(superCall, "const/4 v0, 0x2")
    callback.addHelper(
        name = "invoke",
        parameters = listOf("Ljava/lang/Object;", "Ljava/lang/Object;"),
        returnType = "Ljava/lang/Object;",
        registers = 4,
        accessFlags = AccessFlags.PUBLIC.value,
        body = """
            check-cast p1, LO2/a;
            sget-object p2, $LYRICS_PREFERENCES->i:$KEY
            invoke-virtual {p1, p2}, LO2/a;->b($KEY)Z
            move-result v0
            if-nez v0, :done
            iget-object v0, p0, $DEFAULT_EDIT->ordinal:Ljava/lang/Integer;
            invoke-virtual {p1, p2, v0}, LO2/a;->h(${KEY}Ljava/lang/Object;)V
            iget-object v0, p0, $DEFAULT_EDIT->option:Ljava/lang/Enum;
            check-cast v0, $optionType
            sput-object v0, $LYRICS_PREFERENCES->r:$optionType
            :done
            sget-object v0, Lkotlin/Unit;->a:Lkotlin/Unit;
            return-object v0
        """,
    )
    val schedule = callback.addHelper(
        name = "applyIfMissing",
        parameters = listOf("Ljava/lang/Enum;"),
        returnType = "V",
        registers = 2,
        accessFlags = AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
        body = """
            new-instance v0, $DEFAULT_EDIT
            invoke-direct {v0, p0}, $DEFAULT_EDIT-><init>(Ljava/lang/Enum;)V
            invoke-static {}, $LYRICS_PREFERENCES->h()$PREFERENCES_MANAGER
            move-result-object p0
            invoke-virtual {p0, v0}, $edit
            return-void
        """,
    )
    collector.replaceInstruction(setterIndex, "invoke-static {v$optionRegister}, $schedule")
}
