package app.voidhack.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import org.w3c.dom.Element

private const val EXT = "Lapp/voidhack/extension/applemusic/predictiveback/PredictiveBack;"
private const val MUSIC = "Lcom/apple/android/music/"
private const val PACKAGE = "com.apple.android.music"

// These are the declaring classes, including the shared implementations inherited by
// Settings and room pages. The extension filters concrete fragments at runtime.
private val PAGE_OWNERS = listOf(
    "${MUSIC}browse/TopChartRoomFragment;",
    "${MUSIC}browse/TopChartsFragment;",
    "${MUSIC}collection/mediaapi/fragment/AlbumFragment;",
    "${MUSIC}collection/mediaapi/fragment/PlaylistFragment;",
    "${MUSIC}collection/mediaapi/fragment/SelectPlaylistFragment;",
    "${MUSIC}collection2/fragment/AlbumPageFragment;",
    "${MUSIC}common/BaseActivityFragment;",
    "${MUSIC}download/fragment/DownloadingFragment;",
    "${MUSIC}groupings/EditorialGroupingViewFragment;",
    "${MUSIC}library/fragments/LibraryRecentlyAddedFragment;",
    "${MUSIC}library/fragments/LibraryShowsDetailBaseFragment;",
    "${MUSIC}library/fragments/LibraryShowsDetailFragment;",
    "${MUSIC}library3/LibraryDownloadsComposeContentFragment;",
    "${MUSIC}listennow/ListenNowRoomFragment;",
    "${MUSIC}lyrics/StaticLyricsFragment;",
    "${MUSIC}profiles/CuratorLabelFragment;",
    "${MUSIC}profiles2/ArtistFragment;",
    "${MUSIC}profiles2/ArtistInfoFragment;",
    "${MUSIC}replayinapp/ReplayRoomFragment;",
    "${MUSIC}room/BaseRoomFragment;",
    "${MUSIC}room/IdRoomFragment;",
    "${MUSIC}room/PaginatedPathRoomFragment;",
    "${MUSIC}room/PathRoomFragment;",
    "${MUSIC}shows/ShowsFragment;",
    "${MUSIC}social/fragments/SocialProfileFollowRequestsFragment;",
    "${MUSIC}social/fragments/SocialProfileFragment;",
    "${MUSIC}social/fragments/SocialProfileRoomFragment;",
)

// Keep third-party activities untouched. A clone changes the package, not Apple's classes.
private val predictiveBackManifest = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val activities = manifest.getElementsByTagName("activity")
            var foundMain = false
            for (index in 0 until activities.length) {
                val activity = activities.item(index) as Element
                val name = activity.getAttribute("android:name")
                val type = when {
                    name.startsWith('.') -> PACKAGE + name
                    '.' !in name -> "$PACKAGE.$name"
                    else -> name
                }
                if (!type.startsWith("$PACKAGE.")) continue
                activity.setAttribute("android:enableOnBackInvokedCallback", "true")
                if (type == "$PACKAGE.common.MainActivity" || type == "$PACKAGE.MainActivity") foundMain = true
            }
            check(foundMain) { "Apple Music main activity not found" }
        }
    }
}

@Suppress("unused")
val predictiveBackPatch = bytecodePatch(
    name = "Predictive back gesture",
    description = "Preview the previous page or collapse Now Playing as you swipe back. Requires Android 14 or later.",
    default = false,
) {
    compatibleWith(appleMusicCompatibility)
    extendWith("extensions/extension.mpe")
    dependsOn(predictiveBackManifest)

    execute {
        bindPlayerSheetState(EXT)
        PAGE_OWNERS.forEach { owner ->
            mutableClassDefBy(owner).methods.single {
                it.name == "onViewCreated" && it.parameterTypes == listOf("Landroid/view/View;", "Landroid/os/Bundle;") &&
                    it.returnType == "V" && it.implementation != null
            }.addInstruction(0, "invoke-static/range {p0 .. p1}, $EXT->opened(Ljava/lang/Object;Landroid/view/View;)V")
        }
        AppleMusicAppOnCreate.method.apply {
            val superCall = instructions.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
            check(superCall >= 0) { "Missing AppleMusicApplication super.onCreate." }
            addInstruction(superCall + 1, "invoke-static/range {p0 .. p0}, $EXT->init(Landroid/app/Application;)V")
        }
    }
}
