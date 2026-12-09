package app.inktag.driver.testsim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One simulated-tag session. The scenarios used for the goldens are listed in {@link #all()}; their
 * names are the golden file names (golden/protocol/NAME.log).
 */
public final class Scenario {
    public final String name;
    /** ScreenType enum constant the phone side selects (vendor and port use the same names). */
    public final String screenType;
    /** ASCII serial stored at page 24 (first 2 chars: panel code, chars 2..6: auth head). */
    public final String serial;
    /** 0 = busy pin reports 0x11 when idle, 1 = 0x22 (EPDInfo.busy of the panel). */
    public final int busyPolarity;
    public final int compressInfo;   // firmware byte 35 (0 = no compression, 0x20 = 1 KiB window)
    public final int measure;        // firmware byte 36 (1 = voltage, 2 = power profile)
    public final int weakSignalReads;
    public final int refreshBusyPolls;
    public final boolean rejectPassword;
    public final int packetLossAtDataFrame; // 0 = never
    public final int cantSyncAtDataFrame;   // 0 = never
    public final int tagLostAtTransceive;   // 0 = never

    private Scenario(String name, String screenType, String serial, int busyPolarity, int compressInfo, int measure,
                     int weakSignalReads, int refreshBusyPolls, boolean rejectPassword, int packetLoss, int cantSync, int tagLost) {
        this.name = name;
        this.screenType = screenType;
        this.serial = serial;
        this.busyPolarity = busyPolarity;
        this.compressInfo = compressInfo;
        this.measure = measure;
        this.weakSignalReads = weakSignalReads;
        this.refreshBusyPolls = refreshBusyPolls;
        this.rejectPassword = rejectPassword;
        this.packetLossAtDataFrame = packetLoss;
        this.cantSyncAtDataFrame = cantSync;
        this.tagLostAtTransceive = tagLost;
    }

    /**
     * Firmware info answered to {BC B1}: name "TNEPDV3", API 1.6.5, auth 1, BLE 0, then the API 1.5+
     * layout: compress, measure, eeprom 0, epd count 1, hw type 0, vmin*10=20, vmax*10=50,
     * cap(uF)=6600, e=0, vLoad*100=80, f*10000=20 (the TNEPDV3 board values).
     */
    public byte[] firmwareInfo() {
        byte[] b = new byte[49];
        byte[] name = "TNEPDV3".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(name, 0, b, 0, name.length);
        b[30] = 1; b[31] = 6; b[32] = 5;
        b[33] = 1;            // auth
        b[34] = 0;            // ble
        b[35] = (byte) compressInfo;
        b[36] = (byte) measure;
        b[37] = 0;            // eeprom
        b[38] = 1;            // epd count
        b[39] = 0;            // hardware type
        b[40] = 20;           // vmin * 10
        b[41] = 50;           // vmax * 10
        b[42] = 0; b[43] = 0; b[44] = (byte) (6600 >> 8); b[45] = (byte) 6600;
        b[46] = 0;            // e * 10000
        b[47] = 80;           // vLoad * 100
        b[48] = 20;           // f * 10000
        return b;
    }

    private static Scenario ok(String name, String type, String serial, int busy, int compress, int measure) {
        return new Scenario(name, type, serial, busy, compress, measure, 3, 8, false, 0, 0, 0);
    }

    public static List<Scenario> all() {
        List<Scenario> l = new ArrayList<>();
        // E0154A66: four-colour BWYR, 2 bits per pixel, compressed stream, power-profile signal check
        l.add(ok("ok_E0154A66_compressed_power", "E0154A66", "11DP11qTNEPD0001ABC", 0, 0x20, 2));
        // same panel, no compression, voltage signal check
        l.add(ok("ok_E0154A66_plain_volt", "E0154A66", "11DP11qTNEPD0001ABC", 0, 0, 1));
        // HINK-E0154A07-A1: BWR two-plane transfer
        l.add(ok("ok_HINKE0154A07A1_compressed_power", "HINKE0154A07A1", "10DP11qTNEPD0002ABC", 1, 0x20, 2));
        // HE0154203Y: 152x152 BWR with MirrorY transform, uncompressed
        l.add(ok("ok_HE0154203Y_plain_power", "HE0154203Y", "00DP00qTNEPD0003ABC", 1, 0, 2));
        // E0154A206: BW unified with MirrorY transform, compressed
        l.add(ok("ok_E0154A206_compressed_volt", "E0154A206", "12DP01qTNEPD0004ABC", 1, 0x20, 1));
        // SN head not in the auth table -> empty password -> the vendor fails on the 1-byte password frame
        l.add(ok("unknown_auth_head", "E0154A206", "12DP12qTNEPD0004ABC", 1, 0x20, 1));
        // phone set to E0154A66, tag is HE0154203Y -> screen type change + CommonError
        l.add(new Scenario("wrong_screen_type", "E0154A66", "00DP00qTNEPD0003ABC", 0, 0x20, 2, 3, 8, false, 0, 0, 0));
        // packet-loss and cannot-sync answers during the image stream -> proxy resend passes
        l.add(new Scenario("packet_loss_and_resync", "E0154A66", "11DP11qTNEPD0001ABC", 0, 0x20, 2, 3, 8, false, 20, 45, 0));
        // tag lost in the middle of the image stream (transceive #60) -> reconnect and resend
        l.add(new Scenario("tag_lost_reconnect", "E0154A66", "11DP11qTNEPD0001ABC", 0, 0x20, 2, 3, 8, false, 0, 0, 60));
        // password rejected -> CommonError "非授权产品"
        l.add(new Scenario("password_rejected", "E0154A66", "11DP11qTNEPD0001ABC", 0, 0x20, 2, 3, 8, true, 0, 0, 0));
        return Collections.unmodifiableList(l);
    }
}
