package dev.onyx.keys;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

import dev.nxnative.android.R;
import dev.peanuts.PeanutsPrefs;
import dev.peanuts.ui.Haptics;
import dev.peanuts.ui.ImporterPort;
import dev.peanuts.ui.PUi;

/**
 * Switch prod.keys / firmware profile inspector & multi-profile manager for Onyx Native.
 * Keeps Peanuts Native's active files (<files>/keys/prod.keys and <files>/firmware/fonts) intact so
 * upstream importers, GameEnv and unit tests continue working unchanged, while adding:
 *   1. Exact key-generation / approximate Switch firmware detection from prod.keys & NSP/NSZ/XCI/XCZ NCAs.
 *   2. Multiple saved named Keys & Firmware profiles (switchable globally or per-title).
 *   3. Clear upfront and post-failure diagnostics when a game or update needs newer keys than loaded.
 */
public final class OnyxKeys {
    private OnyxKeys() {}

    private static final String PREFS = "onyx_keys";
    private static final String KEY_ACTIVE_KEYS = "active_key_profile";
    private static final String KEY_ACTIVE_FW = "active_fw_profile";
    private static final String KEY_PENDING_KEYS_NAME = "pending_key_profile_name";
    private static final String KEY_PENDING_FW_NAME = "pending_fw_profile_name";
    private static final String KEY_GAME_PREFIX = "game_key_";
    private static final String KEY_GAME_FW_PREFIX = "game_fw_";

    private static final int MAX_GEN = 32;
    private static final Pattern HEX_KEY_LINE = Pattern.compile("^\\s*([a-z0-9_]+)\\s*=\\s*([0-9a-fA-F]+)\\s*(?:#.*)?$");
    private static final Pattern SUFFIX_GEN = Pattern.compile("^(?:key_area_key_(application|ocean|system)|titlekek|master_key)_([0-9a-f]{2})$");

    // ---- Pure-JVM data models ----

    public static final class KeyInfo {
        public final boolean exists;
        public final long sizeBytes;
        public final boolean hasHeaderKey;
        public final byte[] headerKey;   // 32 bytes or null
        public final int keyCount;
        public final int maxMasterGen;
        public final int maxKaekGen;
        public final int maxTitlekekGen;
        public final boolean[] hasKaekApp;
        public final boolean[] hasKaekOcean;
        public final boolean[] hasKaekSys;
        public final boolean[] hasTitlekek;
        public final boolean[] hasMaster;

        KeyInfo(boolean exists, long sizeBytes, byte[] headerKey, int keyCount,
                int maxMasterGen, int maxKaekGen, int maxTitlekekGen,
                boolean[] hasKaekApp, boolean[] hasKaekOcean, boolean[] hasKaekSys,
                boolean[] hasTitlekek, boolean[] hasMaster) {
            this.exists = exists;
            this.sizeBytes = sizeBytes;
            this.headerKey = headerKey;
            this.hasHeaderKey = headerKey != null && headerKey.length == 32;
            this.keyCount = keyCount;
            this.maxMasterGen = maxMasterGen;
            this.maxKaekGen = maxKaekGen;
            this.maxTitlekekGen = maxTitlekekGen;
            this.hasKaekApp = hasKaekApp;
            this.hasKaekOcean = hasKaekOcean;
            this.hasKaekSys = hasKaekSys;
            this.hasTitlekek = hasTitlekek;
            this.hasMaster = hasMaster;
        }

        public int maxUsableGen() {
            return Math.max(maxKaekGen, Math.max(maxTitlekekGen, maxMasterGen));
        }

        public String firmwareApprox() {
            return firmwareForGen(maxUsableGen());
        }

        public String shortSummary() {
            if (!exists) return "Not added";
            int gen = maxUsableGen();
            if (gen < 0) return hasHeaderKey ? "Header key only (" + keyCount + " keys)" : "Unrecognized key format";
            String fw = firmwareForGen(gen);
            return String.format(Locale.US, "Gen 0x%02X (%s) · %d keys", gen, fw, keyCount);
        }
    }

    public static final class FileCheck {
        public int ncaCount;
        public int maxRequiredGen = -1;
        public int maxMissingGen = -1;
        public int missingTickets;
        public boolean headerKeyMismatch;
        public String error;

        public boolean needsNewerKeys() { return maxMissingGen >= 0; }
        public boolean valid() { return error == null && !headerKeyMismatch; }
    }

    public static final class ProfileEntry {
        public final String id;
        public final String name;
        public final File root;
        public final KeyInfo keyInfo;   // null for firmware entries
        public final String firmwareDesc;

        ProfileEntry(String id, String name, File root, KeyInfo keyInfo, String firmwareDesc) {
            this.id = id;
            this.name = name;
            this.root = root;
            this.keyInfo = keyInfo;
            this.firmwareDesc = firmwareDesc;
        }
    }

    /** Official Switch key generation (0-based hex suffix used in prod.keys & nx_nca.c) -> approximate firmware version */
    public static String firmwareForGen(int gen) {
        switch (gen) {
            case 0x00: return "~FW 1.0–2.3";
            case 0x01: return "~FW 3.0.0";
            case 0x02: return "~FW 3.0.1–3.0.2";
            case 0x03: return "~FW 4.0–4.1";
            case 0x04: return "~FW 5.0–5.1";
            case 0x05: return "~FW 6.0–6.1";
            case 0x06: return "~FW 6.2";
            case 0x07: return "~FW 7.0–8.0";
            case 0x08: return "~FW 8.1";
            case 0x09: return "~FW 9.0";
            case 0x0A: return "~FW 9.1–12.0";
            case 0x0B: return "~FW 12.1";
            case 0x0C: return "~FW 13.0–13.2";
            case 0x0D: return "~FW 14.0–14.1";
            case 0x0E: return "~FW 15.0";
            case 0x0F: return "~FW 16.0–16.1";
            case 0x10: return "~FW 17.0";
            case 0x11: return "~FW 18.0–18.1";
            case 0x12: return "~FW 19.0";
            case 0x13: return "~FW 20.0+";
            case 0x14: return "~FW 21.0+";
            default:
                if (gen > 0x14 && gen < MAX_GEN) return String.format(Locale.US, "~FW %d.0+", 21 + (gen - 0x14));
                return "Unknown FW";
        }
    }

    public static String genLabel(int gen) {
        if (gen < 0) return "unknown";
        return String.format(Locale.US, "gen 0x%02X (%s)", gen, firmwareForGen(gen));
    }

    // ---- Pure-JVM prod.keys & NCA inspection ----

    public static KeyInfo inspectProdKeys(File file) {
        boolean[] kaekApp = new boolean[MAX_GEN], kaekOcean = new boolean[MAX_GEN], kaekSys = new boolean[MAX_GEN];
        boolean[] titlekek = new boolean[MAX_GEN], master = new boolean[MAX_GEN];
        if (file == null || !file.isFile()) {
            return new KeyInfo(false, 0L, null, 0, -1, -1, -1, kaekApp, kaekOcean, kaekSys, titlekek, master);
        }
        byte[] headerKey = null;
        int count = 0, maxMaster = -1, maxKaek = -1, maxTk = -1;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                Matcher m = HEX_KEY_LINE.matcher(line.toLowerCase(Locale.ROOT));
                if (!m.matches()) continue;
                String name = m.group(1), hex = m.group(2);
                count++;
                if ("header_key".equals(name) && hex.length() == 64) {
                    headerKey = fromHex(hex);
                    continue;
                }
                Matcher sm = SUFFIX_GEN.matcher(name);
                if (!sm.matches()) continue;
                int g;
                try { g = Integer.parseInt(sm.group(2), 16); } catch (NumberFormatException e) { continue; }
                if (g < 0 || g >= MAX_GEN) continue;
                String sub = sm.group(1);
                if (name.startsWith("key_area_key_")) {
                    if ("application".equals(sub)) { kaekApp[g] = true; maxKaek = Math.max(maxKaek, g); }
                    else if ("ocean".equals(sub)) { kaekOcean[g] = true; maxKaek = Math.max(maxKaek, g); }
                    else if ("system".equals(sub)) { kaekSys[g] = true; maxKaek = Math.max(maxKaek, g); }
                } else if (name.startsWith("titlekek_")) {
                    titlekek[g] = true;
                    maxTk = Math.max(maxTk, g);
                } else if (name.startsWith("master_key_")) {
                    master[g] = true;
                    maxMaster = Math.max(maxMaster, g);
                }
            }
        } catch (IOException ignored) { /* partial info stays usable */ }
        return new KeyInfo(true, file.length(), headerKey, count, maxMaster, maxKaek, maxTk,
                kaekApp, kaekOcean, kaekSys, titlekek, master);
    }

    public static FileCheck inspectContainers(List<File> files, KeyInfo keys) {
        FileCheck out = new FileCheck();
        if (keys == null || !keys.exists || !keys.hasHeaderKey) {
            out.error = "No valid header_key in prod.keys";
            return out;
        }
        if (files == null || files.isEmpty()) return out;
        for (File f : files) {
            if (f == null || !f.isFile()) continue;
            String low = f.getName().toLowerCase(Locale.ROOT);
            if (!low.endsWith(".nsp") && !low.endsWith(".nsz") && !low.endsWith(".xci") && !low.endsWith(".xcz")) continue;
            inspectOneContainer(f, keys, out);
        }
        return out;
    }

    private static void inspectOneContainer(File f, KeyInfo keys, FileCheck out) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            long len = raf.length();
            if (len < 0x400) return;
            byte[] head = new byte[4];
            raf.seek(0);
            raf.readFully(head);
            if (head[0] == 'P' && head[1] == 'F' && head[2] == 'S' && head[3] == '0') {
                scanPfs0(raf, 0L, len, keys, out);
                return;
            }
            if (len >= 0x200) {
                raf.seek(0x100);
                raf.readFully(head);
                if (head[0] == 'H' && head[1] == 'E' && head[2] == 'A' && head[3] == 'D') {
                    byte[] hOffBuf = new byte[8];
                    raf.seek(0x130);
                    raf.readFully(hOffBuf);
                    long rootOff = u64le(hOffBuf, 0);
                    if (rootOff > 0 && rootOff < len - 16) scanXciRoot(raf, rootOff, len, keys, out);
                }
            }
        } catch (Exception e) {
            if (out.error == null) out.error = e.getMessage();
        }
    }

    private static void scanPfs0(RandomAccessFile raf, long baseOff, long fileLen, KeyInfo keys, FileCheck out) throws Exception {
        if (baseOff + 16 > fileLen) return;
        byte[] hdr = new byte[16];
        raf.seek(baseOff);
        raf.readFully(hdr);
        if (hdr[0] != 'P' || hdr[1] != 'F' || hdr[2] != 'S' || hdr[3] != '0') return;
        int n = u32le(hdr, 4);
        int strSz = u32le(hdr, 8);
        if (n <= 0 || n > 4096 || strSz < 0 || strSz > (1 << 20)) return;
        long tableBytes = (long) n * 24L + strSz;
        if (baseOff + 16L + tableBytes > fileLen) return;
        byte[] table = new byte[(int) tableBytes];
        raf.readFully(table);
        long dataBase = baseOff + 16L + tableBytes;
        int strBase = n * 24;
        for (int i = 0; i < n; i++) {
            int p = i * 24;
            long off = u64le(table, p);
            long sz = u64le(table, p + 8);
            int sOff = u32le(table, p + 16);
            String name = cString(table, strBase + sOff);
            if (name.endsWith(".nca") && sz >= 0xC00 && dataBase + off >= 0 && dataBase + off + 0x400 <= fileLen) {
                inspectNcaHeader(raf, dataBase + off, keys, out);
            }
        }
    }

    private static void scanXciRoot(RandomAccessFile raf, long rootOff, long fileLen, KeyInfo keys, FileCheck out) throws Exception {
        List<HfsEntry> parts = readHfs0(raf, rootOff, fileLen);
        for (HfsEntry part : parts) {
            List<HfsEntry> inner = readHfs0(raf, part.absOff, fileLen);
            for (HfsEntry e : inner) {
                if (e.name.endsWith(".nca") && e.size >= 0xC00 && e.absOff + 0x400 <= fileLen) {
                    inspectNcaHeader(raf, e.absOff, keys, out);
                }
            }
        }
    }

    private static final class HfsEntry {
        final String name;
        final long absOff, size;
        HfsEntry(String name, long absOff, long size) { this.name = name; this.absOff = absOff; this.size = size; }
    }

    private static List<HfsEntry> readHfs0(RandomAccessFile raf, long off, long fileLen) throws IOException {
        List<HfsEntry> out = new ArrayList<>();
        if (off < 0 || off + 16 > fileLen) return out;
        byte[] hdr = new byte[16];
        raf.seek(off);
        raf.readFully(hdr);
        if (hdr[0] != 'H' || hdr[1] != 'F' || hdr[2] != 'S' || hdr[3] != '0') return out;
        int n = u32le(hdr, 4);
        int strSz = u32le(hdr, 8);
        if (n <= 0 || n > 4096 || strSz < 0 || strSz > (1 << 20)) return out;
        long tableBytes = (long) n * 64L + strSz;
        if (off + 16L + tableBytes > fileLen) return out;
        byte[] table = new byte[(int) tableBytes];
        raf.readFully(table);
        long dataBase = off + 16L + tableBytes;
        int strBase = n * 64;
        for (int i = 0; i < n; i++) {
            int p = i * 64;
            long eOff = u64le(table, p);
            long eSz = u64le(table, p + 8);
            int sOff = u32le(table, p + 16);
            out.add(new HfsEntry(cString(table, strBase + sOff), dataBase + eOff, eSz));
        }
        return out;
    }

    private static void inspectNcaHeader(RandomAccessFile raf, long ncaOff, KeyInfo keys, FileCheck out) throws Exception {
        byte[] enc = new byte[0x400];
        raf.seek(ncaOff);
        raf.readFully(enc);
        byte[] dec = aesXtsDecryptSectors(keys.headerKey, 0L, 0x200, enc);
        if (dec[0x200] != 'N' || dec[0x201] != 'C' || dec[0x202] != 'A' || (dec[0x203] != '3' && dec[0x203] != '2')) {
            out.headerKeyMismatch = true;
            return;
        }
        out.ncaCount++;
        int kg = dec[0x206] & 0xFF;
        int kg2 = dec[0x220] & 0xFF;
        if (kg2 > kg) kg = kg2;
        if (kg > 0) kg--;
        out.maxRequiredGen = Math.max(out.maxRequiredGen, kg);
        int kaek = dec[0x207] & 0xFF;
        boolean hasRights = false;
        for (int i = 0; i < 16; i++) if (dec[0x230 + i] != 0) { hasRights = true; break; }
        boolean ok;
        if (kg >= MAX_GEN || kaek > 2) {
            ok = false;
        } else if (hasRights) {
            ok = keys.hasTitlekek[kg];
        } else {
            boolean[] table = kaek == 0 ? keys.hasKaekApp : kaek == 1 ? keys.hasKaekOcean : keys.hasKaekSys;
            ok = table[kg];
        }
        if (!ok) out.maxMissingGen = Math.max(out.maxMissingGen, kg);
    }

    /** Exact match of nx_crypto.c nx_aes_xts_decrypt (big-endian sector number + GF(2^128) tweak) */
    public static byte[] aesXtsDecryptSectors(byte[] headerKey32, long startSector, int sectorSize, byte[] in) throws Exception {
        byte[] k1 = Arrays.copyOfRange(headerKey32, 0, 16);
        byte[] k2 = Arrays.copyOfRange(headerKey32, 16, 32);
        Cipher dec = Cipher.getInstance("AES/ECB/NoPadding");
        dec.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k1, "AES"));
        Cipher twk = Cipher.getInstance("AES/ECB/NoPadding");
        twk.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k2, "AES"));

        byte[] out = new byte[in.length];
        long sector = startSector;
        for (int off = 0; off + sectorSize <= in.length; off += sectorSize, sector++) {
            byte[] tw = new byte[16];
            long s = sector;
            for (int i = 15; i >= 0; i--) { tw[i] = (byte) s; s >>>= 8; }
            byte[] t = twk.doFinal(tw);
            for (int b = 0; b < sectorSize; b += 16) {
                byte[] x = new byte[16];
                for (int i = 0; i < 16; i++) x[i] = (byte) (in[off + b + i] ^ t[i]);
                byte[] d = dec.doFinal(x);
                for (int i = 0; i < 16; i++) out[off + b + i] = (byte) (d[i] ^ t[i]);
                int carry = (t[15] & 0x80) != 0 ? 1 : 0;
                for (int i = 15; i > 0; i--) t[i] = (byte) (((t[i] & 0xFF) << 1) | ((t[i - 1] & 0xFF) >>> 7));
                t[0] = (byte) (((t[0] & 0xFF) << 1) ^ (carry != 0 ? 0x87 : 0));
            }
        }
        return out;
    }

    /** Formats a clear diagnosis when native import aborted due to missing key generation / titlekek */
    public static String diagnoseKeyError(KeyInfo usedKeys, String nativeErr, String gameName) {
        if (nativeErr == null) return null;
        String low = nativeErr.toLowerCase(Locale.ROOT);
        Matcher m = Pattern.compile("(?:titlekek|key_area_key_(?:application|ocean|system))_([0-9a-f]{2})").matcher(low);
        if (m.find()) {
            int need = Integer.parseInt(m.group(1), 16);
            String have = usedKeys != null && usedKeys.exists && usedKeys.maxUsableGen() >= 0
                    ? genLabel(usedKeys.maxUsableGen()) : "older or incomplete keys";
            return (gameName == null || gameName.isEmpty() ? "This game or update" : gameName)
                    + " requires Switch " + genLabel(need) + ", which your active prod.keys does not have (" + have + ").\n\n"
                    + "Dump newer prod.keys from your console (" + firmwareForGen(need) + " or newer), add it as a Key profile in Settings › Console › Keys (or on this game's sheet), and tap Retry.\n\nDetails: " + nativeErr;
        }
        if (low.contains("not an nca") && low.contains("header key")) {
            return "The active prod.keys header_key could not read one of the NCAs in " + (gameName == null ? "this file" : gameName)
                    + ". Check that you picked the right prod.keys profile in Settings › Console › Keys.\n\nDetails: " + nativeErr;
        }
        return null;
    }

    public static String diagnoseImportError(Context c, File keysFile, String nativeErr, String gameName) {
        return diagnoseKeyError(inspectProdKeys(keysFile), nativeErr, gameName);
    }

    // ---- Android Multi-Profile Keys & Firmware Storage ----

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_MULTI_PROCESS);
    }

    private static File keyProfilesDir(Context c) { return new File(new File(c.getFilesDir(), "keys"), "profiles"); }
    private static File fwProfilesDir(Context c) { return new File(new File(c.getFilesDir(), "firmware"), "profiles"); }

    private static String slug(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return s.isEmpty() ? "profile" : s;
    }

    private static Properties readProps(File f) {
        Properties p = new Properties();
        if (!f.isFile()) return p;
        try (FileInputStream in = new FileInputStream(f)) { p.load(in); } catch (IOException ignored) {}
        return p;
    }

    private static void writeProps(File f, Properties p) {
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) { p.store(out, "Onyx Native profile"); } catch (IOException ignored) {}
    }

    private static void copyFile(File src, File dst) throws IOException {
        if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
        File tmp = new File(dst.getPath() + ".tmp");
        try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            throw new IOException("Could not write " + dst);
        }
    }

    private static void copyDirContents(File srcDir, File dstDir) throws IOException {
        if (srcDir == null || !srcDir.isDirectory()) return;
        dstDir.mkdirs();
        File[] children = srcDir.listFiles();
        if (children == null) return;
        for (File ch : children) {
            File target = new File(dstDir, ch.getName());
            if (ch.isDirectory()) copyDirContents(ch, target);
            else if (ch.isFile()) copyFile(ch, target);
        }
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] list = f.listFiles();
            if (list != null) for (File ch : list) deleteTree(ch);
        }
        f.delete();
    }

    /** Seeds "Default" key profile from existing files/keys/prod.keys once so players never lose existing setup. */
    public static synchronized void ensureSeededKeys(Context c) {
        File active = PeanutsPrefs.keysFile(c);
        File root = keyProfilesDir(c);
        if (!active.isFile() || active.length() == 0) return;
        File[] existing = root.listFiles();
        if (existing != null && existing.length > 0) return;
        try {
            saveKeyProfileInternal(c, "default", "Default", active, true);
        } catch (IOException ignored) {}
    }

    public static synchronized void ensureSeededFirmware(Context c) {
        if (!PeanutsPrefs.hasFonts(c)) return;
        File root = fwProfilesDir(c);
        File[] existing = root.listFiles();
        if (existing != null && existing.length > 0) return;
        try {
            saveFirmwareProfileInternal(c, "default", "Default", PeanutsPrefs.firmwareDir(c), true);
        } catch (IOException ignored) {}
    }

    private static ProfileEntry saveKeyProfileInternal(Context c, String requestedId, String name, File sourceKeys, boolean setActive) throws IOException {
        KeyInfo info = inspectProdKeys(sourceKeys);
        String id = requestedId != null ? requestedId : slug(name);
        File dir = new File(keyProfilesDir(c), id);
        if (requestedId == null && dir.exists()) {
            int k = 2;
            while (new File(keyProfilesDir(c), id + "-" + k).exists()) k++;
            id = id + "-" + k;
            dir = new File(keyProfilesDir(c), id);
        }
        File dstKeys = new File(dir, "prod.keys");
        copyFile(sourceKeys, dstKeys);
        Properties p = new Properties();
        p.setProperty("name", name == null || name.trim().isEmpty() ? "Default" : name.trim());
        p.setProperty("maxGen", String.valueOf(info.maxUsableGen()));
        p.setProperty("fw", info.firmwareApprox());
        p.setProperty("updatedAt", String.valueOf(System.currentTimeMillis()));
        writeProps(new File(dir, "meta.properties"), p);
        if (setActive) prefs(c).edit().putString(KEY_ACTIVE_KEYS, id).commit();
        return new ProfileEntry(id, p.getProperty("name"), dir, info, null);
    }

    private static ProfileEntry saveFirmwareProfileInternal(Context c, String requestedId, String name, String sourceDesc, boolean setActive) throws IOException {
        String id = requestedId != null ? requestedId : slug(name);
        File dir = new File(fwProfilesDir(c), id);
        File fonts = PeanutsPrefs.fontsDir(c);
        File mii = PeanutsPrefs.miiModelDir(c);
        if (fonts.isDirectory()) copyDirContents(fonts, new File(dir, "fonts"));
        if (mii.isDirectory()) copyDirContents(mii, new File(dir, "miimodel"));
        Properties p = new Properties();
        p.setProperty("name", name == null || name.trim().isEmpty() ? "Default" : name.trim());
        if (sourceDesc != null) p.setProperty("source", sourceDesc);
        p.setProperty("updatedAt", String.valueOf(System.currentTimeMillis()));
        writeProps(new File(dir, "meta.properties"), p);
        if (setActive) prefs(c).edit().putString(KEY_ACTIVE_FW, id).commit();
        return new ProfileEntry(id, p.getProperty("name"), dir, null, sourceDesc);
    }

    public static List<ProfileEntry> listKeyProfiles(Context c) {
        ensureSeededKeys(c);
        File[] dirs = keyProfilesDir(c).listFiles();
        if (dirs == null) return Collections.emptyList();
        List<ProfileEntry> out = new ArrayList<>();
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            File kf = new File(d, "prod.keys");
            if (!kf.isFile()) continue;
            Properties p = readProps(new File(d, "meta.properties"));
            String name = p.getProperty("name", d.getName());
            out.add(new ProfileEntry(d.getName(), name, d, inspectProdKeys(kf), null));
        }
        Collections.sort(out, (a, b) -> {
            if ("default".equals(a.id) && !"default".equals(b.id)) return -1;
            if (!"default".equals(a.id) && "default".equals(b.id)) return 1;
            return Integer.compare(b.keyInfo.maxUsableGen(), a.keyInfo.maxUsableGen());
        });
        return out;
    }

    public static List<ProfileEntry> listFirmwareProfiles(Context c) {
        ensureSeededFirmware(c);
        File[] dirs = fwProfilesDir(c).listFiles();
        if (dirs == null) return Collections.emptyList();
        List<ProfileEntry> out = new ArrayList<>();
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            if (!new File(d, "fonts/standard.ttf").isFile()) continue;
            Properties p = readProps(new File(d, "meta.properties"));
            out.add(new ProfileEntry(d.getName(), p.getProperty("name", d.getName()), d, null, p.getProperty("source", "")));
        }
        Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    public static String activeKeyProfileId(Context c) {
        ensureSeededKeys(c);
        return prefs(c).getString(KEY_ACTIVE_KEYS, "default");
    }

    public static String activeFirmwareProfileId(Context c) {
        ensureSeededFirmware(c);
        return prefs(c).getString(KEY_ACTIVE_FW, "default");
    }

    public static String gameKeyProfileId(Context c, String titleId) {
        if (titleId == null) return null;
        return prefs(c).getString(KEY_GAME_PREFIX + titleId.toUpperCase(Locale.ROOT), null);
    }

    public static void setGameKeyProfile(Context c, String titleId, String profileId) {
        if (titleId == null) return;
        SharedPreferences.Editor e = prefs(c).edit();
        String k = KEY_GAME_PREFIX + titleId.toUpperCase(Locale.ROOT);
        if (profileId == null || profileId.isEmpty()) e.remove(k);
        else e.putString(k, profileId);
        e.commit();
    }

    /** Returns the prod.keys File that BuildService should use for this title (game override if set, else global active). */
    public static File keysFileForTitle(Context c, String titleId) {
        String gid = gameKeyProfileId(c, titleId);
        if (gid != null) {
            File pf = new File(new File(keyProfilesDir(c), gid), "prod.keys");
            if (pf.isFile() && pf.length() > 0) return pf;
        }
        return PeanutsPrefs.keysFile(c);
    }

    public static String gameFirmwareProfileId(Context c, String titleId) {
        if (titleId == null) return null;
        return prefs(c).getString(KEY_GAME_FW_PREFIX + titleId.toUpperCase(Locale.ROOT), null);
    }

    public static void setGameFirmwareProfile(Context c, String titleId, String profileId) {
        if (titleId == null) return;
        SharedPreferences.Editor e = prefs(c).edit();
        String k = KEY_GAME_FW_PREFIX + titleId.toUpperCase(Locale.ROOT);
        if (profileId == null || profileId.isEmpty()) e.remove(k);
        else e.putString(k, profileId);
        e.commit();
    }

    public static File fontsDirForTitle(Context c, String titleId) {
        String fid = gameFirmwareProfileId(c, titleId);
        if (fid != null) {
            File f = new File(new File(fwProfilesDir(c), fid), "fonts");
            if (new File(f, "standard.ttf").isFile()) return f;
        }
        return PeanutsPrefs.fontsDir(c);
    }

    public static File miiModelDirForTitle(Context c, String titleId) {
        String fid = gameFirmwareProfileId(c, titleId);
        if (fid != null) {
            File m = new File(new File(fwProfilesDir(c), fid), "miimodel");
            if (new File(m, "ShapeHigh.dat").isFile()) return m;
        }
        return PeanutsPrefs.miiModelDir(c);
    }

    public static boolean hasFontsForTitle(Context c, String titleId) {
        return new File(fontsDirForTitle(c, titleId), "standard.ttf").isFile();
    }

    /** Finds a saved Firmware profile matching a Key profile (by exact id/name or shared firmware digits like 19, 20.1, etc.), else null. */
    public static ProfileEntry findMatchingFirmwareProfile(Context c, ProfileEntry keyProfile) {
        if (keyProfile == null) return null;
        List<ProfileEntry> fws = listFirmwareProfiles(c);
        if (fws.size() <= 1) return null;
        String kName = keyProfile.name == null ? "" : keyProfile.name.toLowerCase(Locale.ROOT);
        String kApprox = keyProfile.keyInfo != null ? keyProfile.keyInfo.firmwareApprox().toLowerCase(Locale.ROOT) : "";
        for (ProfileEntry fw : fws) if (fw.id.equals(keyProfile.id)) return fw;
        Matcher km = Pattern.compile("(\\d{2})(?:\\.(\\d+))?").matcher(kName + " " + kApprox);
        String major = null, full = null;
        if (km.find()) {
            major = km.group(1);
            full = km.group(2) != null ? major + "." + km.group(2) : major;
        }
        if (full != null) {
            for (ProfileEntry fw : fws) {
                String fLow = (fw.name + " " + (fw.firmwareDesc == null ? "" : fw.firmwareDesc)).toLowerCase(Locale.ROOT);
                if (fLow.contains(full)) return fw;
            }
        }
        if (major != null) {
            for (ProfileEntry fw : fws) {
                String fLow = (fw.name + " " + (fw.firmwareDesc == null ? "" : fw.firmwareDesc)).toLowerCase(Locale.ROOT);
                if (fLow.contains(major)) return fw;
            }
        }
        return null;
    }

    public static String gameKeysSummary(Context c, String titleId) {
        if (!PeanutsPrefs.hasKeys(c) && listKeyProfiles(c).isEmpty()) return "Not added yet";
        String gid = gameKeyProfileId(c, titleId);
        if (gid == null) {
            ProfileEntry cur = findKeyProfile(c, activeKeyProfileId(c));
            KeyInfo ki = inspectProdKeys(PeanutsPrefs.keysFile(c));
            return "Default (" + (cur != null ? cur.name : "Active") + ", " + ki.firmwareApprox() + ")";
        }
        ProfileEntry p = findKeyProfile(c, gid);
        if (p == null) return "Default";
        return p.name + " (" + p.keyInfo.firmwareApprox() + ")";
    }

    public static String gameFirmwareSummary(Context c, String titleId) {
        if (!hasFontsForTitle(c, titleId)) return "Not added yet";
        String fid = gameFirmwareProfileId(c, titleId);
        if (fid == null) {
            String actId = activeFirmwareProfileId(c);
            for (ProfileEntry e : listFirmwareProfiles(c)) if (e.id.equals(actId)) return "Default (" + e.name + ")";
            return "Default";
        }
        for (ProfileEntry e : listFirmwareProfiles(c)) if (e.id.equals(fid)) return e.name;
        return fid;
    }

    /** Clears any pending profile name if the user cancelled the file/folder picker. */
    public static void clearPending(Context c) {
        prefs(c).edit().remove(KEY_PENDING_KEYS_NAME).remove(KEY_PENDING_FW_NAME).commit();
    }

    /** Called automatically right after LibrarySettings.copyKeys places PeanutsPrefs.keysFile(a). */
    public static void onKeysImported(Context c) {
        File active = PeanutsPrefs.keysFile(c);
        if (!active.isFile()) return;
        String pending = prefs(c).getString(KEY_PENDING_KEYS_NAME, null);
        prefs(c).edit().remove(KEY_PENDING_KEYS_NAME).commit();
        try {
            if (pending != null && !pending.trim().isEmpty()) {
                saveKeyProfileInternal(c, null, pending.trim(), active, true);
            } else {
                String curId = prefs(c).getString(KEY_ACTIVE_KEYS, "default");
                ProfileEntry existing = findKeyProfile(c, curId);
                String name = existing != null ? existing.name : "Default";
                saveKeyProfileInternal(c, curId, name, active, true);
            }
        } catch (IOException ignored) {}
    }

    /** Called automatically right after LibrarySettings.fontsLanded finishes firmware extraction. */
    public static void onFirmwareImported(Context c) {
        if (!PeanutsPrefs.hasFonts(c)) return;
        String pending = prefs(c).getString(KEY_PENDING_FW_NAME, null);
        prefs(c).edit().remove(KEY_PENDING_FW_NAME).commit();
        try {
            String src = PeanutsPrefs.firmwareDir(c);
            if (pending != null && !pending.trim().isEmpty()) {
                saveFirmwareProfileInternal(c, null, pending.trim(), src, true);
            } else {
                String curId = prefs(c).getString(KEY_ACTIVE_FW, "default");
                saveFirmwareProfileInternal(c, curId, "default".equals(curId) ? "Default" : curId, src, true);
            }
        } catch (IOException ignored) {}
    }

    private static ProfileEntry findKeyProfile(Context c, String id) {
        for (ProfileEntry e : listKeyProfiles(c)) if (e.id.equals(id)) return e;
        return null;
    }

    public static void activateKeyProfile(Context c, String profileId) throws IOException {
        File src = new File(new File(keyProfilesDir(c), profileId), "prod.keys");
        if (!src.isFile()) throw new IOException("Profile not found");
        copyFile(src, PeanutsPrefs.keysFile(c));
        prefs(c).edit().putString(KEY_ACTIVE_KEYS, profileId).commit();
        ImporterPort.resetKeysCache();
        ImporterPort.ensureKeys(c);
    }

    public static void activateFirmwareProfile(Context c, String profileId) throws IOException {
        File prof = new File(fwProfilesDir(c), profileId);
        File srcFonts = new File(prof, "fonts");
        if (!new File(srcFonts, "standard.ttf").isFile()) throw new IOException("Firmware profile missing standard.ttf");
        File dstFonts = PeanutsPrefs.fontsDir(c);
        File dstMii = PeanutsPrefs.miiModelDir(c);
        deleteTree(dstFonts);
        copyDirContents(srcFonts, dstFonts);
        deleteTree(dstMii);
        File srcMii = new File(prof, "miimodel");
        if (srcMii.isDirectory()) copyDirContents(srcMii, dstMii);
        Properties p = readProps(new File(prof, "meta.properties"));
        String srcDesc = p.getProperty("source", "");
        if (!srcDesc.isEmpty()) PeanutsPrefs.firmwareDir(c, srcDesc);
        prefs(c).edit().putString(KEY_ACTIVE_FW, profileId).commit();
    }

    public static CharSequence keysRowSummary(Activity a) {
        if (!PeanutsPrefs.hasKeys(a)) return "Needed to build a game. Tap to add your console prod.keys or manage profiles.";
        KeyInfo info = inspectProdKeys(PeanutsPrefs.keysFile(a));
        List<ProfileEntry> list = listKeyProfiles(a);
        ProfileEntry active = findKeyProfile(a, activeKeyProfileId(a));
        String prof = active != null ? active.name : "Active";
        String countSuffix = list.size() > 1 ? list.size() + " profiles" : null;
        return PUi.joined(prof + " · " + info.shortSummary(), countSuffix, ImporterPort.get().available() ? null : "importer not in build");
    }

    public static CharSequence firmwareRowSummary(Activity a, CharSequence fallback) {
        List<ProfileEntry> list = listFirmwareProfiles(a);
        if (list.size() <= 1) return fallback;
        String activeId = activeFirmwareProfileId(a);
        for (ProfileEntry e : list) {
            if (e.id.equals(activeId)) {
                return PUi.joined(e.name + " (" + list.size() + " profiles)", fallback);
            }
        }
        return fallback;
    }

    // ---- Android UI Dialogs ----

    /** Full Keys Manager dialog (Settings › Console › Keys): inspect key gen, switch profiles, or add a new prod.keys profile */
    public static void showKeysManager(Activity a, Runnable pickFileDirect, Runnable onChanged) {
        ensureSeededKeys(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        KeyInfo activeInfo = inspectProdKeys(PeanutsPrefs.keysFile(a));
        List<ProfileEntry> profiles = listKeyProfiles(a);
        String activeId = activeKeyProfileId(a);

        // Active status banner
        LinearLayout card = PUi.card(a);
        if (activeInfo.exists) {
            PUi.add(card, PUi.text(a, "Active keys: " + activeInfo.shortSummary(), 15, R.color.bn_text, 700), 0);
            PUi.add(card, PUi.small(a, (activeInfo.hasHeaderKey ? "header_key valid" : "Missing header_key")
                    + " · Newer Switch games & updates often need gen 0x13+ (~FW 20.0+). Keep separate profiles if needed."), 4);
        } else {
            PUi.add(card, PUi.text(a, "No prod.keys loaded yet", 15, R.color.bn_text, 700), 0);
            PUi.add(card, PUi.small(a, "Pick prod.keys dumped from your own Switch console. Each profile tracks its firmware generation automatically."), 4);
        }
        PUi.add(box, card, 0);

        AlertDialog[] holder = new AlertDialog[1];
        if (!profiles.isEmpty()) {
            PUi.add(box, PUi.text(a, "Saved profiles (" + profiles.size() + ")", 13, R.color.bn_text_2, 700), 14);
            for (ProfileEntry e : profiles) {
                boolean isCur = e.id.equals(activeId);
                String sub = (isCur ? "Active · " : "Tap to switch · ") + e.keyInfo.shortSummary();
                PUi.Setting row = new PUi.Setting(a, isCur ? "✓" : "🔑", e.name, v -> {
                    if (isCur) return;
                    try {
                        activateKeyProfile(a, e.id);
                        Haptics.play(v, Haptics.Word.CLICK);
                        Toast.makeText(a, "Switched keys to " + e.name, Toast.LENGTH_SHORT).show();
                        if (holder[0] != null) holder[0].dismiss();
                        if (onChanged != null) onChanged.run();
                    } catch (IOException ex) {
                        Toast.makeText(a, "Failed: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }).value(sub);
                row.view.setOnLongClickListener(v -> {
                    if (profiles.size() <= 1) return false;
                    PUi.confirmDanger(a, "Remove key profile?", "Delete saved key profile \"" + e.name + "\"?", "Remove", () -> {
                        deleteTree(e.root);
                        if (isCur) {
                            List<ProfileEntry> rem = listKeyProfiles(a);
                            if (!rem.isEmpty()) try { activateKeyProfile(a, rem.get(0).id); } catch (IOException ignored) {}
                        }
                        if (holder[0] != null) holder[0].dismiss();
                        if (onChanged != null) onChanged.run();
                        showKeysManager(a, pickFileDirect, onChanged);
                    });
                    return true;
                });
                PUi.add(box, row.view, 6);
            }
            if (profiles.size() > 1) PUi.add(box, PUi.small(a, "Long-press a profile to remove it."), 4);
        }

        holder[0] = PUi.sheet(a, "Console Keys (prod.keys)", box)
                .setPositiveButton("Add profile…", (d, w) -> promptNewKeyProfile(a, pickFileDirect))
                .setNeutralButton(activeInfo.exists ? "Replace active" : "Choose keys", (d, w) -> {
                    prefs(a).edit().remove(KEY_PENDING_KEYS_NAME).commit();
                    pickFileDirect.run();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private static void promptNewKeyProfile(Activity a, Runnable pickFileDirect) {
        EditText input = new EditText(a);
        input.setHint("e.g. FW 20.1 or FW 19.0");
        input.setSingleLine(true);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(PUi.dp(a, 20), PUi.dp(a, 8), PUi.dp(a, 20), 0);
        PUi.add(wrap, PUi.small(a, "Name this prod.keys profile, then pick its prod.keys file."), 0);
        PUi.add(wrap, input, 10);
        new dev.peanuts.ui.Sheet(a).setTitle("New Key profile").setView(wrap)
                .setPositiveButton("Pick prod.keys", (d, w) -> {
                    String n = input.getText().toString().trim();
                    prefs(a).edit().putString(KEY_PENDING_KEYS_NAME, n.isEmpty() ? "Keys " + (listKeyProfiles(a).size() + 1) : n).commit();
                    pickFileDirect.run();
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Firmware profiles manager dialog (Settings › Console › Firmware) */
    public static void showFirmwareManager(Activity a, Runnable pickFolder, Runnable pickZip, Runnable onChanged) {
        ensureSeededFirmware(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        List<ProfileEntry> profiles = listFirmwareProfiles(a);
        String activeId = activeFirmwareProfileId(a);

        PUi.add(box, PUi.small(a, "Firmware dumps supply system shared fonts, CJK fonts, MiiModel data, and system avatars. Store multiple firmware profiles if different builds need them."), 0);

        AlertDialog[] holder = new AlertDialog[1];
        if (!profiles.isEmpty()) {
            PUi.add(box, PUi.text(a, "Saved firmware profiles (" + profiles.size() + ")", 13, R.color.bn_text_2, 700), 14);
            for (ProfileEntry e : profiles) {
                boolean isCur = e.id.equals(activeId);
                String sub = isCur ? "Active" + (e.firmwareDesc != null && !e.firmwareDesc.isEmpty() ? " · " + e.firmwareDesc : "")
                        : "Tap to activate" + (e.firmwareDesc != null && !e.firmwareDesc.isEmpty() ? " · " + e.firmwareDesc : "");
                PUi.Setting row = new PUi.Setting(a, isCur ? "\u2713" : "", e.name, v -> {
                    if (isCur) return;
                    try {
                        activateFirmwareProfile(a, e.id);
                        Haptics.play(v, Haptics.Word.CLICK);
                        Toast.makeText(a, "Switched firmware to " + e.name, Toast.LENGTH_SHORT).show();
                        if (holder[0] != null) holder[0].dismiss();
                        if (onChanged != null) onChanged.run();
                    } catch (IOException ex) {
                        Toast.makeText(a, "Failed: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }).value(sub);
                row.view.setOnLongClickListener(v -> {
                    if (profiles.size() <= 1) return false;
                    PUi.confirmDanger(a, "Remove firmware profile?", "Delete saved firmware profile \"" + e.name + "\"?", "Remove", () -> {
                        deleteTree(e.root);
                        if (holder[0] != null) holder[0].dismiss();
                        if (onChanged != null) onChanged.run();
                        showFirmwareManager(a, pickFolder, pickZip, onChanged);
                    });
                    return true;
                });
                PUi.add(box, row.view, 6);
            }
        }

        PUi.add(box, PUi.text(a, "Import into " + (profiles.isEmpty() ? "Default" : "current or new profile"), 13, R.color.bn_text_2, 700), 14);
        PUi.add(box, new PUi.Setting(a, "📁", "Folder (replace active)", v -> {
            prefs(a).edit().remove(KEY_PENDING_FW_NAME).commit();
            if (holder[0] != null) holder[0].dismiss();
            pickFolder.run();
        }).chevron(a).view, 4);
        PUi.add(box, new PUi.Setting(a, "🗜️", "Zip file (replace active)", v -> {
            prefs(a).edit().remove(KEY_PENDING_FW_NAME).commit();
            if (holder[0] != null) holder[0].dismiss();
            pickZip.run();
        }).chevron(a).view, 4);
        PUi.add(box, new PUi.Setting(a, "＋", "Add as new named profile…", v -> {
            if (holder[0] != null) holder[0].dismiss();
            promptNewFirmwareProfile(a, pickFolder, pickZip);
        }).chevron(a).view, 4);

        holder[0] = PUi.sheet(a, "Firmware", box).setPositiveButton("Close", null).show();
    }

    private static void promptNewFirmwareProfile(Activity a, Runnable pickFolder, Runnable pickZip) {
        EditText input = new EditText(a);
        input.setHint("e.g. FW 20.1");
        input.setSingleLine(true);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(PUi.dp(a, 20), PUi.dp(a, 8), PUi.dp(a, 20), 0);
        PUi.add(wrap, PUi.small(a, "Name this firmware profile, then pick a folder or firmware .zip."), 0);
        PUi.add(wrap, input, 10);
        new dev.peanuts.ui.Sheet(a).setTitle("New Firmware profile").setView(wrap)
                .setPositiveButton("Folder", (d, w) -> {
                    String n = input.getText().toString().trim();
                    prefs(a).edit().putString(KEY_PENDING_FW_NAME, n.isEmpty() ? "FW " + (listFirmwareProfiles(a).size() + 1) : n).commit();
                    pickFolder.run();
                })
                .setNeutralButton("Zip file", (d, w) -> {
                    String n = input.getText().toString().trim();
                    prefs(a).edit().putString(KEY_PENDING_FW_NAME, n.isEmpty() ? "FW " + (listFirmwareProfiles(a).size() + 1) : n).commit();
                    pickZip.run();
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Per-game Keys profile selector dialog (opened from GameSheet or Y -> Files) */
    public static void showGameKeyProfilePicker(Activity a, String titleId, String titleName, Runnable onPicked) {
        List<ProfileEntry> profiles = listKeyProfiles(a);
        if (profiles.isEmpty()) {
            Toast.makeText(a, "Add prod.keys in Settings › Console › Keys first", Toast.LENGTH_LONG).show();
            return;
        }
        String current = gameKeyProfileId(a, titleId);
        CharSequence[] items = new CharSequence[profiles.size() + 1];
        items[0] = "Use global active keys (" + activeKeyProfileId(a) + ")";
        int checked = 0;
        for (int i = 0; i < profiles.size(); i++) {
            ProfileEntry p = profiles.get(i);
            items[i + 1] = p.name + " · " + p.keyInfo.shortSummary();
            if (p.id.equals(current)) checked = i + 1;
        }
        new dev.peanuts.ui.Sheet(a)
                .setTitle("Keys for " + (titleName == null || titleName.isEmpty() ? titleId : titleName))
                .setSingleChoiceItems(items, checked, (d, w) -> {
                    String chosenId = w == 0 ? null : profiles.get(w - 1).id;
                    setGameKeyProfile(a, titleId, chosenId);
                    d.dismiss();
                    ProfileEntry chosen = w == 0 ? null : profiles.get(w - 1);
                    ProfileEntry matchFw = chosen != null ? findMatchingFirmwareProfile(a, chosen) : null;
                    if (matchFw != null && !matchFw.id.equals(gameFirmwareProfileId(a, titleId))) {
                        new dev.peanuts.ui.Sheet(a)
                                .setTitle("Use matching firmware?")
                                .setMessage("Found Firmware profile \"" + matchFw.name + "\" matching keys \"" + chosen.name + "\". Use it for this game too?")
                                .setPositiveButton("Use both", (d2, w2) -> {
                                    setGameFirmwareProfile(a, titleId, matchFw.id);
                                    dev.peanuts.build.GameEnv.ensureFonts(a, titleId);
                                    if (onPicked != null) onPicked.run();
                                })
                                .setNegativeButton("Keys only", (d2, w2) -> { if (onPicked != null) onPicked.run(); })
                                .show();
                        return;
                    }
                    if (onPicked != null) onPicked.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Per-game Firmware profile selector dialog (opened from Y -> Files) */
    public static void showGameFirmwareProfilePicker(Activity a, String titleId, String titleName, Runnable onPicked) {
        List<ProfileEntry> profiles = listFirmwareProfiles(a);
        if (profiles.isEmpty()) {
            Toast.makeText(a, "Add a firmware dump in Settings › Console › Firmware first", Toast.LENGTH_LONG).show();
            return;
        }
        String current = gameFirmwareProfileId(a, titleId);
        CharSequence[] items = new CharSequence[profiles.size() + 1];
        items[0] = "Use global active firmware (" + activeFirmwareProfileId(a) + ")";
        int checked = 0;
        for (int i = 0; i < profiles.size(); i++) {
            ProfileEntry p = profiles.get(i);
            items[i + 1] = p.name + (p.firmwareDesc != null && !p.firmwareDesc.isEmpty() ? " (" + p.firmwareDesc + ")" : "");
            if (p.id.equals(current)) checked = i + 1;
        }
        new dev.peanuts.ui.Sheet(a)
                .setTitle("Firmware for " + (titleName == null || titleName.isEmpty() ? titleId : titleName))
                .setSingleChoiceItems(items, checked, (d, w) -> {
                    setGameFirmwareProfile(a, titleId, w == 0 ? null : profiles.get(w - 1).id);
                    dev.peanuts.build.GameEnv.ensureFonts(a, titleId);
                    d.dismiss();
                    if (onPicked != null) onPicked.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Inline Keys compatibility & profile row rendered directly in GameSheet */
    public static void attachGameCheck(Activity a, LinearLayout box, String titleId, String titleName,
                                       File baseFile, File updateFile,
                                       List<File> dlcFiles, Runnable onRefresh) {
        if (!PeanutsPrefs.hasKeys(a)) return;
        List<File> targets = new ArrayList<>();
        if (baseFile != null && baseFile.isFile()) targets.add(baseFile);
        if (updateFile != null && updateFile.isFile()) targets.add(updateFile);
        if (dlcFiles != null) for (File d : dlcFiles) if (d != null && d.isFile()) targets.add(d);
        if (targets.isEmpty()) return;

        ensureSeededKeys(a);
        File usedKeys = keysFileForTitle(a, titleId);
        KeyInfo ki = inspectProdKeys(usedKeys);
        String gameOverride = gameKeyProfileId(a, titleId);
        String activeName = gameOverride != null ? gameOverride : activeKeyProfileId(a);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tile = PUi.text(a, "🔑", 18, R.color.bn_text, 400);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(PUi.round(PUi.col(a, R.color.bn_tint), PUi.dp(a, 12), 0, 0));
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(tile, new LinearLayout.LayoutParams(PUi.dp(a, 40), PUi.dp(a, 40)));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView headline = PUi.text(a, "Keys (" + activeName + ")", 14, R.color.bn_text, 700);
        TextView detail = PUi.small(a, "Checking Switch key generation for selected files…");
        col.addView(headline);
        col.addView(detail);

        LinearLayout.LayoutParams clp = PUi.fill();
        clp.setMargins(PUi.dp(a, 12), 0, PUi.dp(a, 8), 0);
        row.addView(col, clp);

        Button pick = new Button(a, null, 0, android.R.style.Widget_Material_Button_Borderless);
        pick.setAllCaps(false);
        pick.setText(listKeyProfiles(a).size() > 1 ? "Profile" : "Keys");
        pick.setTextColor(PUi.col(a, R.color.bn_accent));
        pick.setTextSize(13);
        pick.setOnClickListener(v -> showGameKeyProfilePicker(a, titleId, titleName, onRefresh));
        row.addView(pick, PUi.wrap());
        PUi.add(box, row, 10);

        new Thread(() -> {
            FileCheck fc = inspectContainers(targets, ki);
            ProfileEntry better = null;
            if (fc.needsNewerKeys()) {
                for (ProfileEntry p : listKeyProfiles(a)) {
                    if (p.keyInfo.maxUsableGen() >= fc.maxMissingGen) { better = p; break; }
                }
            }
            ProfileEntry suggested = better;
            box.post(() -> {
                if (!box.isAttachedToWindow()) return;
                if (!fc.valid()) {
                    headline.setText("Keys check (" + activeName + ")");
                    headline.setTextColor(PUi.col(a, R.color.bn_danger));
                    detail.setText(fc.headerKeyMismatch
                            ? "header_key in " + activeName + " does not match these files. Try another Key profile."
                            : "Could not read NCA headers (" + fc.error + ").");
                    return;
                }
                if (fc.ncaCount == 0) {
                    row.setVisibility(View.GONE);
                    return;
                }
                if (fc.needsNewerKeys()) {
                    headline.setText("Newer keys needed (" + genLabel(fc.maxMissingGen) + ")");
                    headline.setTextColor(PUi.col(a, R.color.bn_danger));
                    String msg = "Active profile \"" + activeName + "\" reaches " + genLabel(ki.maxUsableGen()) + ", so this build will fail.";
                    if (suggested != null) {
                        msg += " Tap Use " + suggested.name + " to fix.";
                        pick.setText("Use " + suggested.name);
                        pick.setOnClickListener(v -> {
                            setGameKeyProfile(a, titleId, suggested.id);
                            if (onRefresh != null) onRefresh.run();
                        });
                    } else {
                        msg += " Add " + firmwareForGen(fc.maxMissingGen) + " prod.keys in Settings › Console › Keys.";
                    }
                    detail.setText(msg);
                } else {
                    headline.setText("Keys OK · " + activeName + " (" + firmwareForGen(ki.maxUsableGen()) + ")");
                    headline.setTextColor(PUi.col(a, R.color.bn_leaf));
                    detail.setText("Checked " + fc.ncaCount + " NCA" + (fc.ncaCount == 1 ? "" : "s")
                            + " · requires up to " + genLabel(fc.maxRequiredGen));
                }
            });
        }, "onyx-keys-check").start();
    }

    // ---- Binary Helpers ----

    private static int u32le(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8) | ((b[o + 2] & 0xFF) << 16) | ((b[o + 3] & 0xFF) << 24);
    }

    private static long u64le(byte[] b, int o) {
        return (u32le(b, o) & 0xFFFFFFFFL) | ((u32le(b, o + 4) & 0xFFFFFFFFL) << 32);
    }

    private static String cString(byte[] b, int o) {
        if (o < 0 || o >= b.length) return "";
        int end = o;
        while (end < b.length && b[end] != 0) end++;
        return new String(b, o, end - o, StandardCharsets.UTF_8);
    }

    private static byte[] fromHex(String hex) {
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(2 * i), 16);
            int lo = Character.digit(hex.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
