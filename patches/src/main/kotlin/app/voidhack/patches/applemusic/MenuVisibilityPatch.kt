package app.voidhack.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode

private val menuStrings = settingsStrings("menus", "strings")

@Suppress("unused")
val bottomBarVisibilityPatch = bytecodePatch(
    name = "Hide bottom bar tabs",
    description = "Choose which tabs appear in the phone bottom bar and tablet navigation in Apple Music settings.",
    default = false,
) {
    compatibleWith(Compatibility(
        name = "Apple Music",
        packageName = "com.apple.android.music",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xFA243C,
        targets = listOf(
            AppTarget(version = "7.0.3", versionCode = 1626),
            AppTarget(version = "7.1.0-beta", versionCode = 1629),
        ),
    ))
    dependsOn(appleMusicSettingsPatch, menuStrings, navigationMenuPatch)
    execute {
        AppleMusicAppOnCreate.method.apply {
            val superCall = instructions.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
            check(superCall >= 0) { "Missing AppleMusicApplication super.onCreate." }
            addInstruction(superCall + 1,
                "invoke-static/range {p0 .. p0}, Lapp/voidhack/extension/applemusic/menus/MenuVisibility;->initialize(Landroid/content/Context;)V")
        }
        enableSettingsEntry("navigation")
    }
}
