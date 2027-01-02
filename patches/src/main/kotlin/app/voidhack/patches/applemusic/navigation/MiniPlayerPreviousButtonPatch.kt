package app.voidhack.patches.applemusic.navigation

import app.morphe.patcher.patch.resourcePatch
import app.voidhack.patches.applemusic.shared.appleMusicCompatibility
import app.voidhack.patches.applemusic.shared.appleMusicResourcePatch
import org.w3c.dom.Document
import org.w3c.dom.Element

// Apple's phone binding has no previous action. Use its wide binding for both patches,
// leaving the phone layout unchanged unless the visible button is selected.
internal val miniPlayerTransport = resourcePatch {
    execute {
        document("res/layout/mini_player.xml").use { phone ->
            get("res/layout-w675dp/mini_player.xml").inputStream().use { source ->
                document(source).use { wide -> phone.useThreeButtonBinding(wide) }
            }
        }
    }
}

val miniPlayerPreviousButtonPatch = appleMusicResourcePatch(
    name = "Mini-player previous button",
    description = "Adds Apple Music's previous track button to the left of play/pause in the phone mini-player.",
) {
    category("Navigation")

    compatibleWith(appleMusicCompatibility)
    dependsOn(miniPlayerTransport)

    execute {
        document("res/layout/mini_player.xml").use { it.showPreviousButton() }
    }
}

internal fun Document.showPreviousButton() {
    val views = miniPlayerViews()
    val play = views.getValue("mini_player_play_btn")
    val next = views.getValue("mini_player_next_btn")
    views.getValue("mini_player_back_btn").removeAttribute("android:visibility")
    play.removeAttribute("app:layout_constraintLeft_toLeftOf")
    play.setAttribute("app:layout_constraintLeft_toRightOf", "@id/mini_player_back_btn")
    play.setAttribute("android:layout_marginStart", next.getAttribute("android:layout_marginStart"))
}

private fun Document.miniPlayerViews(): Map<String, Element> {
    val views = getElementsByTagName("*")
    return (0 until views.length).map { views.item(it) as Element }
        .associateBy { it.getAttribute("android:id").substringAfter('/') }
}

internal fun Document.useThreeButtonBinding(wide: Document) {
    val phoneViews = miniPlayerViews()
    val wideViews = wide.miniPlayerViews()
    val play = phoneViews.getValue("mini_player_play_btn")
    val previous = importNode(wideViews.getValue("mini_player_back_btn"), true) as Element
    val overflow = importNode(wideViews.getValue("overflow_button"), true) as Element

    for ((id, view) in phoneViews) {
        val binding = wideViews.getValue(id).getAttribute("android:tag")
        if (binding.isNotEmpty()) view.setAttribute("android:tag", binding)
    }

    previous.setAttribute("android:visibility", "gone")
    play.parentNode.insertBefore(previous, play)
    overflow.setAttribute("android:visibility", "gone")
    phoneViews.getValue("mini_player_content").appendChild(overflow)
}
