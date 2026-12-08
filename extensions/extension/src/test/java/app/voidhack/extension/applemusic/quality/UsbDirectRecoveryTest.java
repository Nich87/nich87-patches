package app.voidhack.extension.applemusic.quality;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class UsbDirectRecoveryTest {
    private static final byte[] DATA_OUT = {7, 5, 1, 5, (byte) 192, 0, 1};

    @Test
    public void recoveryRetainsTargetsAcrossRepeatedFailuresAndIndependentDevices() {
        UsbDirectLifecyclePolicy.RecoveryState state = new UsbDirectLifecyclePolicy.RecoveryState();
        state.recordFailure(7, Set.of(1, 3));
        state.recordFailure(7, Set.of(4));
        state.recordFailure(8, Set.of(0));
        state.recoveredOrDetached(9);
        assertEquals(Set.of(1, 3, 4), state.interfacesFor(7));
        assertEquals(Set.of(7, 8), state.deviceIds());
        state.recoveredOrDetached(8);
        assertTrue(state.needsRecovery(7));
        assertFalse(state.needsRecovery(8));
        state.recoveredOrDetached(7);
        assertTrue(state.deviceIds().isEmpty());
    }

    @Test
    public void volumeUnitFollowsSelectedPlaybackTerminal() {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        raw.writeBytes(new byte[]{9, 4, 0, 0, 0, 1, 1, 0, 0});
        // Two USB input terminals with independent master-volume and per-channel-volume units.
        raw.writeBytes(new byte[]{9, 0x24, 6, 3, 1, 1, 3, 0, 0});
        raw.writeBytes(new byte[]{9, 0x24, 6, 4, 2, 1, 0, 2, 0});
        raw.writeBytes(new byte[]{9, 0x24, 3, 5, 1, 3, 0, 3, 0});
        raw.writeBytes(new byte[]{9, 0x24, 3, 6, 1, 3, 0, 4, 0});
        writeAlt(raw, 1, DATA_OUT);
        writeAlt(raw, 2, DATA_OUT);
        UsbAudioDescriptorParser.ParsedUsbAudioDevice parsed = UsbAudioDescriptorParser.parse(raw.toByteArray());
        UsbAudioDescriptorParser.FeatureUnitInfo second = parsed.featureUnitFor(parsed.playbackAltSettings.get(1));
        assertEquals(3, parsed.featureUnitId);
        assertEquals(3, parsed.featureUnitFor(parsed.playbackAltSettings.get(0)).unitId);
        assertEquals(4, second.unitId);
        assertTrue(second.perChannelVolume);
        assertFalse(second.masterVolume);
        assertFalse(second.supportsMute());
    }

    @Test
    public void captureDataInAndFeedbackOutCannotQualifyAsPlayback() {
        byte[] capture = {7, 5, (byte) 0x81, 5, (byte) 192, 0, 1};
        byte[] feedback = {7, 5, 2, 0x11, 3, 0, 1};
        assertFalse(parseAlt(capture, feedback).isValidPlaybackDevice());
    }

    @Test
    public void playbackWithoutAudioControlDoesNotInventInterfaceZero() {
        UsbAudioDescriptorParser.ParsedUsbAudioDevice parsed = parseAlt(DATA_OUT);
        assertNotNull(UsbAudioDescriptorParser.selectBestAltSetting(parsed, 16, 48_000, 2));
        assertEquals(-1, parsed.audioControlInterfaceId);
    }

    @Test
    public void smallInputEndpointMustBeExplicitFeedbackOrFollowDataOutWithDataUsage() {
        byte[] smallData = {7, 5, (byte) 0x82, 1, 4, 0, 1};
        byte[] implicitFeedbackData = {7, 5, (byte) 0x83, 0x21, 4, 0, 1};
        byte[] explicitFeedback = {7, 5, (byte) 0x84, 0x11, 4, 0, 1};
        assertEquals(0, parseAlt(smallData, DATA_OUT).playbackAltSettings.get(0).endpointFeedback);
        assertEquals(0, parseAlt(DATA_OUT, implicitFeedbackData).playbackAltSettings.get(0).endpointFeedback);
        assertEquals(0x82, parseAlt(DATA_OUT, smallData).playbackAltSettings.get(0).endpointFeedback);
        assertEquals(0x84, parseAlt(explicitFeedback, DATA_OUT).playbackAltSettings.get(0).endpointFeedback);
    }

    private static UsbAudioDescriptorParser.ParsedUsbAudioDevice parseAlt(byte[]... endpoints) {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        writeAlt(raw, 1, endpoints);
        return UsbAudioDescriptorParser.parse(raw.toByteArray());
    }

    private static void writeAlt(ByteArrayOutputStream raw, int terminal, byte[]... endpoints) {
        raw.writeBytes(new byte[]{9, 4, (byte) terminal, 1, (byte) endpoints.length, 1, 2, 0, 0});
        raw.writeBytes(new byte[]{7, 0x24, 1, (byte) terminal, 0, 1, 0});
        raw.writeBytes(new byte[]{11, 0x24, 2, 1, 2, 2, 16, 1, (byte) 0x80, (byte) 0xbb, 0});
        for (byte[] endpoint : endpoints) raw.writeBytes(endpoint);
    }
}
