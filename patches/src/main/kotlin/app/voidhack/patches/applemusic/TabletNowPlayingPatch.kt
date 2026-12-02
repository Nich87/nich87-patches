package app.voidhack.patches.applemusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private const val DIVIDER = "@id/artwork_guideline_end"
private const val LYRICS_FOOTER = "voidhack_split_lyrics_footer"
private const val TABLET_CONTROLS = "app.voidhack.extension.applemusic.tablet.SplitControls"
private const val SPLIT_LAYOUT = "layout-sw600dp-w720dp-land"
private const val PHONE_LAYOUT = "layout-sw320dp-w480dp-land"
private const val PHONE_LYRICS_CONTROLS = "@layout/voidhack_compact_lyrics_controls"
private const val TABLET_SONG_CONTROLS = "@layout/voidhack_tablet_song_controls"

private fun Element.android(name: String, value: String) = setAttribute("android:$name", value)
private fun Element.constraint(name: String, value: String) = setAttribute("app:layout_constraint$name", value)
private fun Element.children() = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
private fun Element.id() = getAttribute("android:id").substringAfter('/')
private fun Element.width(value: String) = android("layout_width", value)
private fun Element.height(value: String) = android("layout_height", value)

private fun Element.divider() {
    val guide = ownerDocument.createElement("androidx.constraintlayout.widget.Guideline")
    guide.android("id", DIVIDER)
    guide.android("orientation", "vertical")
    guide.width("wrap_content")
    guide.height("wrap_content")
    guide.constraint("Guide_percent", "0.5")
    appendChild(guide)
}

private fun Element.rightColumn() {
    width("0dp")
    removeAttribute("app:layout_constraintStart_toStartOf")
    constraint("Start_toEndOf", DIVIDER)
    constraint("End_toEndOf", "parent")
}

private fun Element.addTranslationsButton(
    startTo: String,
    endAttr: String,
    endTo: String,
    bottomTo: String,
    marginBottom: String,
    bias: String,
    size: String = "48dp",
    padding: String = "6dp",
) {
    val btn = ownerDocument.createElement("ImageView")
    btn.android("id", "@+id/voidhack_translations_button")
    btn.width(size)
    btn.height(size)
    btn.android("padding", padding)
    btn.android("scaleType", "centerInside")
    btn.android("src", "@drawable/selector_nowplaying_translations")
    btn.android("tint", "@color/player_page_launcher_button_selector_light")
    btn.android("tintMode", "src_in")
    btn.android("enabled", "false")
    btn.android("layout_marginBottom", marginBottom)
    btn.constraint("Start_toStartOf", startTo)
    btn.constraint(endAttr, endTo)
    btn.constraint("Bottom_toBottomOf", bottomTo)
    btn.constraint("Horizontal_bias", bias)
    appendChild(btn)
}

private fun Element.addSingSlot(
    controlsId: String,
    marginBottom: String,
    bias: String,
    size: String = "48dp",
    padding: String = "6dp",
) {
    val slot = ownerDocument.createElement("FrameLayout")
    slot.android("id", "@+id/voidhack_sing_slot")
    slot.width(size)
    slot.height(size)
    slot.android("padding", padding)
    slot.android("layout_marginBottom", marginBottom)
    slot.constraint("Start_toStartOf", controlsId)
    slot.constraint("End_toEndOf", controlsId)
    slot.constraint("Bottom_toBottomOf", controlsId)
    slot.constraint("Horizontal_bias", bias)
    appendChild(slot)
}

private fun Element.trackHeader(compact: Boolean) {
    val (cover, details) = children().partition { it.id().endsWith("_thumbnail_container") }
    val card = cover.single()
    android("orientation", "vertical")
    val gutter = if (compact) "16dp" else "52dp"
    android("paddingStart", gutter)
    android("paddingEnd", gutter)
    val artwork = ownerDocument.createElement("app.voidhack.extension.applemusic.tablet.SplitArtwork")
    artwork.width("match_parent")
    artwork.height("0dp")
    artwork.android("layout_weight", "1")
    appendChild(artwork)
    artwork.appendChild(card)
    card.width("wrap_content")
    card.height("wrap_content")
    card.android("layout_gravity", "center")
    val row = ownerDocument.createElement("LinearLayout")
    row.width("match_parent")
    row.height("wrap_content")
    row.android("gravity", "center_vertical")
    row.android("paddingTop", if (compact) "2dp" else "16dp")
    appendChild(row)
    details.forEach { row.appendChild(it) }
}

private fun Element.splitSheet(lyrics: Boolean, compact: Boolean) {
    val header = children().single { it.id() == "current_player_item" }
    val rootMarginTop = getAttribute("android:layout_marginTop")
    if (!compact && rootMarginTop.isNotEmpty()) {
        header.android("layout_marginTop", rootMarginTop)
    }
    removeAttribute("android:layout_marginTop")
    if (lyrics) {
        val footer = ownerDocument.createElement("FrameLayout")
        footer.android("id", "@+id/$LYRICS_FOOTER")
        footer.rightColumn()
        footer.height("wrap_content")
        footer.constraint("Bottom_toBottomOf", "parent")
        appendChild(footer)
    }
    for (view in children()) {
        when (view.id()) {
            "current_player_item" -> {
                view.width("0dp")
                view.constraint("Start_toStartOf", "parent")
                view.constraint("End_toStartOf", DIVIDER)
                view.height("0dp")
                view.constraint("Bottom_toTopOf", "@id/controls")
                view.android("layout_marginBottom", "0dp")
                if (compact) {
                    view.android("layout_marginTop", "2dp")
                }
                if (view.tagName != "include") view.trackHeader(compact)
            }
            "controls" -> {
                ownerDocument.renameNode(view, null, TABLET_CONTROLS)
                val controlsLayout = if (compact) PHONE_LYRICS_CONTROLS else "@layout/voidhack_split_media_controls"
                view.children().single().setAttribute("layout", controlsLayout)
                view.width("0dp")
                view.constraint("Start_toStartOf", "parent")
                view.constraint("End_toStartOf", DIVIDER)
                if (compact) {
                    view.height("wrap_content")
                    view.removeAttribute("app:layout_constraintHeight_default")
                    view.removeAttribute("app:layout_constraintHeight_percent")
                    view.children().single().apply {
                        width("match_parent")
                        height("wrap_content")
                    }
                }
            }
            "player_action_buttons" -> {
                view.rightColumn()
                view.removeAttribute("app:layout_constraintTop_toBottomOf")
                view.removeAttribute("app:layout_constraintBottom_toTopOf")
                view.constraint("Top_toTopOf", "parent")
                if (!compact) view.android("layout_marginTop", "12dp")
            }
            "sticky_header_clip_container" -> {
                view.rightColumn()
                view.removeAttribute("app:layout_constraintBottom_toTopOf")
            }
            "recycler_view_gradients", "loading_progress", "no_lyrics_available_message" -> {
                view.rightColumn()
                if (view.getAttribute("app:layout_constraintTop_toBottomOf") == "@id/current_player_item") {
                    view.removeAttribute("app:layout_constraintTop_toBottomOf")
                    view.constraint("Top_toTopOf", "parent")
                }
                if (lyrics) {
                    view.removeAttribute("app:layout_constraintBottom_toBottomOf")
                    view.constraint("Bottom_toTopOf", "@id/$LYRICS_FOOTER")
                    if (view.id() == "recycler_view_gradients") {
                        view.setAttribute("app:gradient_edge", "0")
                        val list = view.children().single { it.id() == "lyrics_main_content" }
                        list.android("requiresFadingEdge", "vertical")
                        list.android("fadingEdgeLength", "12dp")
                    }
                } else {
                    view.removeAttribute("app:layout_constraintBottom_toTopOf")
                    view.constraint("Bottom_toBottomOf", "parent")
                    if (view.id() == "recycler_view_gradients") {
                        view.setAttribute("app:gradient_edge", "0")
                        view.children().firstOrNull { it.id().endsWith("_main_content") }?.apply {
                            android("requiresFadingEdge", "vertical")
                            android("fadingEdgeLength", "12dp")
                        }
                    }
                }
            }
            "controls_tap_target" -> view.android("visibility", "gone")
            "translations_button", "vocal_ctrl", "va_bubble_tip", "translations_bubble_tip" -> {
                view.removeAttribute("app:layout_constraintEnd_toEndOf")
                view.constraint("End_toStartOf", DIVIDER)
                if (view.id() == "translations_button" || view.id() == "vocal_ctrl") {
                    view.removeAttribute("app:layout_constraintTop_toTopOf")
                    view.removeAttribute("app:layout_constraintBottom_toTopOf")
                    view.constraint("Bottom_toBottomOf", "@id/controls")
                    view.android("layout_marginBottom", "4dp")
                    val bias = when {
                        compact && view.id() == "vocal_ctrl" -> "0.96"
                        compact -> "0.04"
                        view.id() == "vocal_ctrl" -> "0.92"
                        else -> "0.08"
                    }
                    view.constraint("Horizontal_bias", bias)
                    if (view.id() == "translations_button") {
                        view.width("48dp")
                        view.height("48dp")
                        view.android("scaleType", "centerInside")
                        view.android("visibility", "visible")
                        view.android("enabled", "false")
                    } else {
                        view.android("minHeight", "48dp")
                        view.android("minWidth", "48dp")
                    }
                    for (edge in listOf("Start", "End", "Top", "Bottom")) view.android("padding$edge", "6dp")
                }
            }
        }
    }
    if (!lyrics) {
        addTranslationsButton(
            startTo = "parent",
            endAttr = "End_toStartOf",
            endTo = DIVIDER,
            bottomTo = "@id/controls",
            marginBottom = "4dp",
            bias = if (compact) "0.04" else "0.08",
        )
    }
    divider()
}

private fun Element.phonePlayer() {
    removeAttribute("android:layout_marginTop")
    for (view in children()) {
        when (view.id()) {
            "artwork_guideline_start" -> view.constraint("Guide_begin", "4dp")
            "artwork_guideline_end", "metadata_guideline_start" -> {
                view.removeAttribute("app:layout_constraintGuide_begin")
                view.removeAttribute("app:layout_constraintGuide_end")
                view.constraint("Guide_percent", "0.5")
            }
            "artwork_container" -> {
                view.constraint("Bottom_toBottomOf", "parent")
                for (edge in listOf("Top", "Bottom", "End")) view.android("layout_margin$edge", "4dp")
            }
            "title", "subtitle" -> {
                view.android("layout_marginStart", "20dp")
                if (view.id() == "subtitle") view.android("layout_marginBottom", "8dp")
            }
            "metadata_barrier_top" -> {
                view.setAttribute("app:barrierMargin", "0dp")
                view.setAttribute("app:constraint_referenced_ids", "title,collaborator_pill")
                view.setAttribute("app:barrierAllowsGoneWidgets", "false")
            }
            "player_controls" -> {
                view.rightColumn()
                view.height("wrap_content")
                view.android("layout_marginStart", "16dp")
                view.android("layout_marginEnd", "16dp")
                view.removeAttribute("app:layout_constraintHeight_default")
                view.removeAttribute("app:layout_constraintHeight_percent")
                view.constraint("Top_toBottomOf", "@id/subtitle")
                view.setAttribute("layout", PHONE_LYRICS_CONTROLS)
            }
            "collaborator_pill" -> view.constraint("Vertical_bias", "1.0")
        }
    }
    val preview = ownerDocument.createElement("FrameLayout")
    preview.android("id", "@+id/voidhack_landscape_lyrics")
    preview.android("tag", "voidhack_landscape_lyrics")
    preview.rightColumn()
    preview.height("0dp")
    preview.constraint("Top_toTopOf", "parent")
    preview.constraint("Bottom_toTopOf", "@id/metadata_barrier_top")
    preview.android("layout_marginStart", "0dp")
    preview.android("layout_marginEnd", "4dp")
    preview.android("layout_marginBottom", "10dp")
    preview.android("clipChildren", "true")
    preview.android("clipToPadding", "true")
    appendChild(preview)
    addTranslationsButton(
        startTo = "@id/player_controls",
        endAttr = "End_toEndOf",
        endTo = "@id/player_controls",
        bottomTo = "@id/player_controls",
        marginBottom = "4dp",
        bias = "0.04",
    )
    addSingSlot("@id/player_controls", "4dp", "0.96")
}

private fun Element.tabletSongPlayer() {
    for (view in children()) {
        if (view.id() == "player_controls") {
            view.setAttribute("layout", TABLET_SONG_CONTROLS)
        }
    }
    addTranslationsButton(
        startTo = "@id/player_controls",
        endAttr = "End_toEndOf",
        endTo = "@id/player_controls",
        bottomTo = "@id/player_controls",
        marginBottom = "@dimen/action_button_space_margin_bottom",
        bias = "0.0",
        size = "44dp",
        padding = "5dp",
    )
    addSingSlot(
        controlsId = "@id/player_controls",
        marginBottom = "@dimen/action_button_space_margin_bottom",
        bias = "1.0",
        size = "44dp",
        padding = "5dp",
    )
}

private fun Element.tabletSongControls() {
    for (view in children()) {
        when (view.id()) {
            "player_lyrics", "player_queue" -> {
                view.width("44dp")
                view.height("44dp")
                view.android("padding", "6dp")
                view.removeAttribute("app:layout_constraintEnd_toStartOf")
                view.removeAttribute("app:layout_constraintStart_toEndOf")
                view.removeAttribute("android:layout_marginStart")
                view.removeAttribute("android:layout_marginEnd")
                view.constraint("Start_toStartOf", "parent")
                view.constraint("End_toEndOf", "parent")
                view.constraint("Horizontal_bias", if (view.id() == "player_lyrics") "0.25" else "0.75")
            }
        }
    }
}

private fun Element.phoneControls(lyricTools: Boolean) {
    height("wrap_content")
    android("paddingBottom", "4dp")
    val timeline = ownerDocument.createElement("androidx.constraintlayout.widget.Barrier")
    timeline.android("id", "@+id/voidhack_timeline_bottom")
    timeline.width("wrap_content")
    timeline.height("wrap_content")
    timeline.setAttribute("app:barrierDirection", "bottom")
    timeline.setAttribute("app:constraint_referenced_ids", "seek_bar_controls,live_radio_container")
    appendChild(timeline)
    for (view in children()) {
        when (view.id()) {
            "play_pause", "previous_rewind", "next_fast_forward",
            "player_lyrics", "media_route_button", "player_queue" -> {
                view.width("48dp")
                view.height("48dp")
                view.android("padding", "9dp")
                when (view.id()) {
                    "player_lyrics", "previous_rewind" -> view.android("layout_marginEnd", "12dp")
                    "player_queue", "next_fast_forward" -> view.android("layout_marginStart", "12dp")
                }
                when (view.id()) {
                    "previous_rewind", "play_pause", "next_fast_forward" -> {
                        view.removeAttribute("app:layout_constraintBottom_toTopOf")
                        view.constraint("Top_toBottomOf", "@id/voidhack_timeline_bottom")
                    }
                    "player_lyrics", "player_queue" -> {
                        view.removeAttribute("app:layout_constraintBottom_toBottomOf")
                        view.removeAttribute("android:layout_marginBottom")
                        view.constraint("Top_toBottomOf", "@id/play_pause")
                        if (lyricTools) {
                            view.removeAttribute("app:layout_constraintEnd_toStartOf")
                            view.removeAttribute("app:layout_constraintStart_toEndOf")
                            view.removeAttribute("android:layout_marginStart")
                            view.removeAttribute("android:layout_marginEnd")
                            view.constraint("Start_toStartOf", "parent")
                            view.constraint("End_toEndOf", "parent")
                            view.constraint("Horizontal_bias", if (view.id() == "player_lyrics") "0.27" else "0.73")
                            view.width("0dp")
                            view.constraint("Width_percent", "0.2")
                            view.constraint("Width_max", "48dp")
                        }
                    }
                }
            }
        }
    }
}

private fun Element.splitControls() {
    for (view in children()) {
        when (view.id()) {
            "player_lyrics", "player_queue" -> {
                view.width("48dp")
                view.height("48dp")
                view.android("padding", "8dp")
                view.android("layout_marginBottom", "4dp")
                view.removeAttribute("app:layout_constraintEnd_toStartOf")
                view.removeAttribute("app:layout_constraintStart_toEndOf")
                view.removeAttribute("android:layout_marginStart")
                view.removeAttribute("android:layout_marginEnd")
                view.constraint("Start_toStartOf", "parent")
                view.constraint("End_toEndOf", "parent")
                view.constraint("Horizontal_bias", if (view.id() == "player_lyrics") "0.29" else "0.71")
            }
        }
    }
}

private val tabletNowPlayingResources = resourcePatch {
    execute {
        fun variant(source: String, destination: String, transform: Element.() -> Unit) {
            val path = "res/$destination.xml"
            val file = get(path, false)
            file.parentFile.mkdirs()
            get("res/layout/$source.xml").copyTo(file)
            document(path).use { it.documentElement.transform() }
        }
        for (sheet in listOf("fragment_player_lyrics_sheet", "fragment_player_queue_sheet", "new_fragment_player_queue_view")) {
            variant(sheet, "$SPLIT_LAYOUT/$sheet") { splitSheet(lyrics = sheet == "fragment_player_lyrics_sheet", compact = false) }
            variant(sheet, "$PHONE_LAYOUT/$sheet") { splitSheet(lyrics = sheet == "fragment_player_lyrics_sheet", compact = true) }
        }
        variant("layout_currently_playing_header", "$SPLIT_LAYOUT/layout_currently_playing_header") { trackHeader(false) }
        variant("layout_currently_playing_header", "$PHONE_LAYOUT/layout_currently_playing_header") { trackHeader(true) }
        variant("constraint_player_media_controls", "layout/voidhack_split_media_controls", Element::splitControls)
        variant("constraint_player_media_controls", "layout/voidhack_compact_lyrics_controls") { phoneControls(true) }
        variant("constraint_player_media_controls", "layout/voidhack_tablet_song_controls", Element::tabletSongControls)
        variant("music_player", "$PHONE_LAYOUT/music_player", Element::phonePlayer)
        variant("fragment_player_main", "layout-land/fragment_player_main") {
            val host = children().single { it.id() == "player_root" }.children().single { it.id() == "player_fragments_host" }
            ownerDocument.renameNode(host, null, "app.voidhack.extension.applemusic.tablet.LandscapePlayerHost")
        }
        // Place On-device vocal separation's Sing button in the controls row alongside playback buttons.
        for ((dir, bias) in listOf(PHONE_LAYOUT to "0.96", SPLIT_LAYOUT to "0.92")) {
            val slot = get("res/$dir/voidhack_sing_slot.xml", false)
            slot.parentFile.mkdirs()
            slot.writeText("""
                <FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
                    xmlns:app="http://schemas.android.com/apk/res-auto"
                    android:id="@+id/voidhack_sing_slot"
                    android:layout_width="48dp"
                    android:layout_height="48dp"
                    android:padding="6dp"
                    android:layout_marginBottom="4dp"
                    app:layout_constraintStart_toStartOf="parent"
                    app:layout_constraintEnd_toStartOf="$DIVIDER"
                    app:layout_constraintBottom_toBottomOf="@id/controls"
                    app:layout_constraintHorizontal_bias="$bias" />
            """.trimIndent())
        }
        // The app's sw600dp text sizes take precedence on tablets.
        val phoneText = get("res/values-w480dp-land/dimens.xml", false)
        phoneText.parentFile.mkdirs()
        phoneText.writeText("""
            <resources>
                <dimen name="lyrics_line_text_size">22sp</dimen>
                <dimen name="lyrics_line_secondary_text_size">16sp</dimen>
            </resources>
        """.trimIndent())
        // The phone qualifier outranks the stock w600dp layout. Keep the tablet song page on its native layout with 5 controls.
        val tabletPlayerPath = "res/layout-sw600dp-land/music_player.xml"
        val tabletPlayer = get(tabletPlayerPath, false)
        tabletPlayer.parentFile.mkdirs()
        get("res/layout-w600dp/music_player.xml").copyTo(tabletPlayer)
        document(tabletPlayerPath).use { it.documentElement.tabletSongPlayer() }
    }
}

@Suppress("unused")
val tabletNowPlayingPatch = bytecodePatch(
    name = "Tablet split-view Now Playing",
    description = "Arranges Now Playing, lyrics and Up Next in two columns on landscape phones, tablets and unfolded devices.",
) {
    dependsOn(tabletNowPlayingResources)
    compatibleWith(appleMusicCompatibility)
    extendWith("extensions/extension.mpe")
    execute {
        val activityCreate = mutableClassDefBy("Lcom/apple/android/music/common/MainActivity;").methods.single {
            it.name == "onCreate" && it.parameterTypes == listOf("Landroid/os/Bundle;")
        }
        val orientation = activityCreate.instructions.withIndex().single { (_, instruction) ->
            val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            ref?.name == "setRequestedOrientation" && ref.parameterTypes == listOf("I")
        }
        // Use the same unspecified orientation as stock tablets so Android honors the user's rotation setting.
        val call = orientation.value as FiveRegisterInstruction
        val target = (orientation.value as ReferenceInstruction).reference
        activityCreate.replaceInstruction(orientation.index, "const/16 v${call.registerD}, -0x1")
        activityCreate.addInstruction(orientation.index + 1, "invoke-virtual {v${call.registerC}, v${call.registerD}}, $target")

        val lyrics = mutableClassDefBy(LYRICS_FRAGMENT)
        // The timed-lyrics spacing calculation uses 8% of the player height above the first line.
        val spacing = lyrics.methods.single { method ->
            method.parameterTypes.isEmpty() && method.returnType == "Z" && method.instructions.any {
                (it as? NarrowLiteralInstruction)?.narrowLiteral == 0.2775f.toRawBits()
            }
        }
        val inset = spacing.instructions.withIndex().single { (_, instruction) ->
            (instruction as? NarrowLiteralInstruction)?.narrowLiteral == 0.08f.toRawBits()
        }
        val reg = (inset.value as OneRegisterInstruction).registerA
        spacing.addInstructionsWithLabels(inset.index, """
            invoke-virtual/range {p0 .. p0}, $LYRICS_FRAGMENT->getView()Landroid/view/View;
            move-result-object v$reg
            invoke-static/range {v$reg .. v$reg}, Lapp/voidhack/extension/applemusic/tablet/SplitControls;->isInstalled(Landroid/view/View;)Z
            move-result v$reg
            if-eqz v$reg, :native_inset
            const v$reg, ${0.015625f.toRawBits()}
            goto :apply_inset
        """, ExternalLabel("native_inset", spacing.getInstruction(inset.index)),
            ExternalLabel("apply_inset", spacing.getInstruction(inset.index + 1)))

        bindLandscapeLyricsPreview(spacing)

        val base = mutableClassDefBy(checkNotNull(lyrics.superclass))
        val create = base.methods.single { it.name == "onCreate" && it.parameterTypes == listOf("Landroid/os/Bundle;") }
        val sizeRead = create.instructions.withIndex().single { (_, instruction) ->
            val method = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            method?.definingClass == "Landroid/content/res/Resources;" && method.name == "getDimensionPixelSize"
        }
        val regs = sizeRead.value as FiveRegisterInstruction
        create.replaceInstruction(sizeRead.index,
            "invoke-static {v${regs.registerC}, v${regs.registerD}}, " +
                "Lapp/voidhack/extension/applemusic/tablet/SplitArtwork;->size(Landroid/content/res/Resources;I)I",
        )
        val fade = base.methods.single { it.returnType == "V" && it.parameterTypes == listOf("I", "[I") }
        fade.addInstructionsWithLabels(0, """
            if-eqz p1, :native_fade
            invoke-virtual {p0}, ${base.type}->getView()Landroid/view/View;
            move-result-object v0
            invoke-static {v0}, Lapp/voidhack/extension/applemusic/tablet/SplitControls;->isInstalled(Landroid/view/View;)Z
            move-result v0
            if-eqz v0, :native_fade
            return-void
        """, ExternalLabel("native_fade", fade.getInstruction(0)))
    }
}
