package app.voidhack.patches.applemusic.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class MiniPlayerPreviousButtonPatchTest {
    private fun layout(wide: Boolean): Document {
        val previous = if (wide) """<button android:id="@id/mini_player_back_btn" android:tag="binding_2"/>""" else ""
        val overflow = if (wide) """<button android:id="@id/overflow_button" android:tag="binding_9"/>""" else ""
        val xml = """
            <view xmlns:android="urn:android" xmlns:app="urn:app" android:id="@id/mini_player_content">
                <group android:id="@id/buttons_container">
                    $previous
                    <button android:id="@id/mini_player_play_btn" android:tag="binding_${if (wide) 3 else 6}"
                        app:layout_constraintLeft_toLeftOf="parent"/>
                    <button android:id="@id/mini_player_next_btn" android:layout_marginStart="8dp"/>
                </group>
                $overflow
            </view>
        """.trimIndent()
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
    }

    private fun Document.button(index: Int) = getElementsByTagName("button").item(index) as Element

    @Test fun swipeBindingKeepsTheTwoButtonPhoneLayout() {
        val phone = layout(false)
        phone.useThreeButtonBinding(layout(true))
        assertEquals("@id/mini_player_back_btn", phone.button(0).getAttribute("android:id"))
        assertEquals("gone", phone.button(0).getAttribute("android:visibility"))
        assertEquals("binding_3", phone.button(1).getAttribute("android:tag"))
        assertEquals("parent", phone.button(1).getAttribute("app:layout_constraintLeft_toLeftOf"))
        assertFalse(phone.button(1).hasAttribute("android:layout_marginStart"))
        assertEquals("gone", phone.button(3).getAttribute("android:visibility"))
    }

    @Test fun previousButtonPatchRevealsOnlyPreviousAndReanchorsPlay() {
        val phone = layout(false)
        phone.useThreeButtonBinding(layout(true))
        phone.showPreviousButton()
        assertFalse(phone.button(0).hasAttribute("android:visibility"))
        assertFalse(phone.button(1).hasAttribute("app:layout_constraintLeft_toLeftOf"))
        assertEquals("@id/mini_player_back_btn", phone.button(1).getAttribute("app:layout_constraintLeft_toRightOf"))
        assertEquals("8dp", phone.button(1).getAttribute("android:layout_marginStart"))
        assertEquals("gone", phone.button(3).getAttribute("android:visibility"))
    }
}
