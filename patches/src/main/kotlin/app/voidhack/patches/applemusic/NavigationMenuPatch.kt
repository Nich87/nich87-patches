package app.voidhack.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val NAV_PACKAGE = "Lcom/apple/android/music/common/"
private const val NAV_MODEL = "${NAV_PACKAGE}NavTabsViewModel;"
private const val NAV_FRAGMENT = "${NAV_PACKAGE}fragment/MusicContentFragment;"
private const val NAV_DESTINATION = "${NAV_PACKAGE}z;"
private const val NAV_MENUS = "Lapp/voidhack/extension/applemusic/menus/NavigationMenus"
private const val NAV_HISTORY = "$NAV_MENUS\$History;"
private const val NAV_LIST = "Ljava/util/List;"
private const val NAV_BINDING = "Lq8/Q4;"
private const val BOTTOM_BAR = "Lcom/google/android/material/bottomnavigation/BottomNavigationView;"
private const val BOTTOM_BAR_WIDTH = "Lapp/voidhack/extension/applemusic/menus/BottomBarWidth;"
private const val FRAGMENT = "Landroidx/fragment/app/o;"
private const val RESOURCES = "Landroid/content/res/Resources;"
private const val USE_NAVIGATION_DRAWER = "0x7f050020" // R.bool.useNavigationDrawer in 7.0.3

internal val navigationMenuPatch = bytecodePatch {
    execute {
        val tab = mutableClassDefBy("${NAV_PACKAGE}y;")
        val id = tab.fields.single { it.type == NAV_DESTINATION }
        tab.addNavigationBridge("Tab", "navigationDestination", emptyList(), "Ljava/lang/Enum;", """
            iget-object p0, p0, ${tab.type}->${id.name}:$NAV_DESTINATION
            return-object p0
        """)

        val fragment = mutableClassDefBy(NAV_FRAGMENT)
        fragment.addNavigationBridge("History", "findNavigationFragment", listOf("Ljava/lang/String;"), "Ljava/lang/Object;", """
            invoke-virtual {p0}, Landroidx/fragment/app/o;->getChildFragmentManager()Landroidx/fragment/app/G;
            move-result-object p0
            invoke-virtual {p0, p1}, Landroidx/fragment/app/G;->E(Ljava/lang/String;)Landroidx/fragment/app/o;
            move-result-object p0
            return-object p0
        """)

        // k1 selects the native menu item. m1 builds the actual tab fragment transaction.
        for (name in listOf("k1", "m1")) {
            val method = fragment.methods.single { it.name == name }
            method.addInstructionsWithLabels(0, """
                invoke-virtual {p0}, $FRAGMENT->getResources()$RESOURCES
                move-result-object v0
                const v1, $USE_NAVIGATION_DRAWER
                invoke-virtual {v0, v1}, $RESOURCES->getBoolean(I)Z
                move-result v0
                if-nez v0, :select_tab
                invoke-virtual {p0}, $NAV_FRAGMENT->s1()$NAV_MODEL
                move-result-object v0
                invoke-virtual {v0}, $NAV_MODEL->getGetBottomTabsLiveData()Landroidx/lifecycle/H;
                move-result-object v0
                invoke-virtual {v0}, Landroidx/lifecycle/H;->getValue()Ljava/lang/Object;
                move-result-object v0
                check-cast v0, $NAV_LIST
                invoke-static {p1, v0}, $NAV_MENUS;->route(Ljava/lang/Enum;$NAV_LIST)Ljava/lang/Enum;
                move-result-object p1
                check-cast p1, $NAV_DESTINATION
            """, ExternalLabel("select_tab", method.instructions.first()))
        }

        val observerClass = mutableClassDefBy("${NAV_PACKAGE}fragment/i;")
        val observer = observerClass.methods.single { it.name == "invoke" }
        val drawerFlag = observerClass.fields.single { it.type == "Z" }
        val code = observer.instructions
        val compare = code.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "getPreviousTopLevelNavDestinations"
        } + 2
        val menuIterator = code.indices.single { index ->
            val instruction = code[index]
            val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            ref?.toString() == "Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;" &&
                (instruction as FiveRegisterInstruction).registerC == 9
        }
        val savedState = code.indices.single { i ->
            val ref = (code[i] as? ReferenceInstruction)?.reference as? FieldReference
            ref?.definingClass == observer.definingClass && ref.type == "Landroid/os/Bundle;"
        }
        check(compare < menuIterator && menuIterator < savedState &&
            code[compare].opcode == Opcode.INVOKE_STATIC && code[savedState + 1].opcode == Opcode.IF_EQZ)
        // 7.0.3 copies p0 to v0 on entry and never reads p0 again. Carry the reset decision
        // across Apple's cleanup so the saved-state guard also permits creating its replacement.
        observer.addInstructionsWithLabels(savedState + 1, """
            if-eqz p0, :keep_state
            const/4 v6, 0
        """, ExternalLabel("keep_state", code[savedState + 1]))
        // Keep the original list in v4 for Apple's change detection across layout changes.
        // v6 is Apple's drawer flag and v9 is the list used to build menu items.
        observer.addInstructionsWithLabels(menuIterator, """
            if-nez v6, :draw_items
            invoke-static {v4}, $NAV_MENUS;->visibleTabs($NAV_LIST)$NAV_LIST
            move-result-object v9
            invoke-virtual {v13}, Ljava/lang/Integer;->intValue()I
            move-result v3
            invoke-interface {v4}, $NAV_LIST->size()I
            move-result v7
            invoke-static {v7, v3}, Ljava/lang/Math;->min(II)I
            move-result v7
            invoke-interface {v9}, $NAV_LIST->size()I
            move-result v8
            invoke-static {v8, v3}, Ljava/lang/Math;->min(II)I
            move-result v8
            iget-object v3, v5, $NAV_FRAGMENT->a:$NAV_BINDING
            iget-object v3, v3, $NAV_BINDING->Z:$BOTTOM_BAR
            invoke-static {v3, v7, v8}, $BOTTOM_BAR_WIDTH->update(Landroid/view/View;II)V
        """, ExternalLabel("draw_items", code[menuIterator]))
        observer.addInstructionsWithLabels(compare, """
            const/16 p0, 0x0
            iget-boolean v7, v0, $drawerFlag
            if-nez v7, :compare_lists
            invoke-static {v5, v4}, $NAV_MENUS;->hasHiddenHistory($NAV_HISTORY$NAV_LIST)Z
            move-result p0
            if-eqz p0, :compare_lists
            invoke-static {}, Ljava/util/Collections;->emptyList()Ljava/util/List;
            move-result-object v6
        """, ExternalLabel("compare_lists", code[compare]))
    }
}

private fun MutableClass.addNavigationBridge(
    contract: String, name: String, parameters: List<String>, result: String, body: String,
) {
    interfaces.add("$NAV_MENUS\$$contract;")
    val bridge = ImmutableMethod(type, name, parameters.map { ImmutableMethodParameter(it, null, null) },
        result, AccessFlags.PUBLIC.value, null, null, MutableMethodImplementation(parameters.size + 1)).toMutable()
    bridge.addInstructions(0, body)
    methods.add(bridge)
}
