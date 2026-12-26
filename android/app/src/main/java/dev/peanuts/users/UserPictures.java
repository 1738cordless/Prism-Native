package dev.peanuts.users;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Each user's profile picture, as a reference and never as pixels:
 * - Character / Icon source: "" (none), "mii:<32hex>", "fw:<name>", "sw:<id>" (Switch Online Player Icon), or "xbox:<title>-<pic>"
 * - Background: either one of the 16 solid Switch colors (background index 0..15) OR a patterned Switch Online background image (bgImage "1".."75")
 * - Frame: optional Switch Online border frame overlay (frame "" or "1".."70")
 *
 * Kept in files/users/pictures.tsv (backwards-compatible: 3 columns when plain color + no frame, 5 columns when bgImage or frame is set).
 * No Android classes: UsersJvmTest checks it.
 */
public final class UserPictures {
    private UserPictures() {}

    /**
     * 72 official Nintendo Switch Online solid profile backgrounds (12 hue columns × 6 brightness rows,
     * from Background/1544..1615: Red, Orange, Yellow, Lime, Green, Mint, Cyan, Blue, Purple, Pink, Neutral, Slate).
     * Row 0 = Vivid (default for new users 0..7), Row 1 = Lightest, Row 2 = Pastel, Row 3 = Bright, Row 4 = Deep, Row 5 = Darkest.
     */
    public static final int[] BACKGROUNDS = {
            // Row 0: Vivid (official Switch vibrant primaries — also clean defaults for new users!)
            0xFE0900, 0xFE8400, 0xFEBC00, 0xCCE000, 0x25EB00, 0x00EFA6, 0x00CCFE, 0x2B53FE, 0x9913FE, 0xFE0BF8, 0x858585, 0x6A7287,
            // Row 1: Lightest Pastel
            0xFECFCB, 0xFEE8CB, 0xFFFF8B, 0xF3FE8B, 0xD2FEC4, 0xBBF8E5, 0xBDEBF5, 0xAADEFE, 0xEACFFE, 0xFFCEFE, 0xFAF9F9, 0xECF6F8,
            // Row 2: Soft Pastel
            0xFE9996, 0xFEC592, 0xFEFE06, 0xEBFF12, 0xB1FE94, 0x8BEFD0, 0x8BE6FD, 0x7AC5FE, 0xD8A9FE, 0xFEA7EC, 0xDEDEDE, 0xC6CFDD,
            // Row 3: Bright
            0xFE6564, 0xFEB259, 0xFEE900, 0xD6FB07, 0x7FF460, 0x57F4C5, 0x50E2F9, 0x3DA3FE, 0xC06AFE, 0xFE70E0, 0xB8B8B8, 0x9AA6B9,
            // Row 4: Deep
            0xE50602, 0xCF8330, 0xC7AD35, 0xA4B913, 0x4AB00D, 0x22BB8D, 0x2AA2D1, 0x005AD6, 0x7C1CD8, 0xD701D1, 0x49515B, 0x3E4A60,
            // Row 5: Darkest
            0x7F120F, 0x774B1D, 0x877301, 0x6A7D01, 0x1F8111, 0x077F5C, 0x0F697E, 0x1A4273, 0x4D138B, 0x771488, 0x2D2D2D, 0x132450
    };
    public static final String[] BACKGROUND_NAMES = {
            "Red", "Orange", "Gold", "Chartreuse", "Green", "Mint", "Cyan", "Blue", "Purple", "Magenta", "Gray", "Slate",
            "Blush", "Peach", "Cream Yellow", "Pale Lime", "Pale Green", "Ice Mint", "Ice Blue", "Baby Blue", "Lavender", "Baby Pink", "White", "Cloud",
            "Salmon", "Apricot", "Lemon", "Neon Lime", "Light Green", "Seafoam", "Sky Cyan", "Sky Blue", "Lilac", "Cotton Pink", "Silver", "Mist",
            "Coral", "Tangerine", "Sunflower", "Lime", "Spring Green", "Aqua Mint", "Bright Cyan", "Azure", "Violet", "Bubblegum", "Light Gray", "Steel",
            "Crimson", "Ochre", "Mustard", "Olive Lime", "Leaf Green", "Emerald", "Cerulean", "Cobalt", "Royal Purple", "Orchid", "Charcoal", "Dusk Blue",
            "Burgundy", "Umber", "Bronze", "Moss", "Forest Green", "Pine Teal", "Deep Teal", "Navy", "Indigo", "Plum", "Obsidian", "Midnight"
    };

    public static final class Picture {
        public final String source;
        public final int background;
        /** Optional Switch Online patterned background image ID ("" = use solid color BACKGROUNDS[background]) */
        public final String bgImage;
        /** Optional Switch Online border frame ID ("" = no frame) */
        public final String frame;

        public Picture(String source, int background) {
            this(source, background, "", "");
        }

        public Picture(String source, int background, String bgImage, String frame) {
            this.source = clean(source);
            this.background = Math.floorMod(background, BACKGROUNDS.length);
            this.bgImage = cleanPart(bgImage);
            this.frame = cleanPart(frame);
        }

        public boolean none() { return source.isEmpty(); }
        /** The Mii's create ID (32 hex digits), or null */
        public String mii() { return source.startsWith("mii:") ? source.substring(4) : null; }
        /** The firmware picture's file name, or null */
        public String firmware() { return source.startsWith("fw:") ? source.substring(3) : null; }
        /** The bundled Switch Online Player Icon ID, or null */
        public String switchIcon() { return source.startsWith("sw:") ? source.substring(3) : null; }
        public int color() { return BACKGROUNDS[background]; }
        public boolean hasBgImage() { return !bgImage.isEmpty(); }
        public boolean hasFrame() { return !frame.isEmpty(); }

        /** Picking a solid color clears any patterned Switch background image (colors and Switch backgrounds share the background layer). */
        public Picture withBackground(int b) { return new Picture(source, b, "", frame); }
        public Picture withBgImage(String img) { return new Picture(source, background, img, frame); }
        public Picture withFrame(String f) { return new Picture(source, background, bgImage, f); }
        public Picture withSource(String s) { return new Picture(s, background, bgImage, frame); }
    }

    public static Picture mii(String createId, int background) { return new Picture("mii:" + createId, background); }
    public static Picture firmware(String name, int background) { return new Picture("fw:" + name, background); }
    public static Picture switchIcon(String id, int background) { return new Picture("sw:" + id, background); }

    static String cleanPart(String s) {
        if (s == null) return "";
        String t = s.trim();
        return t.matches("[0-9a-zA-Z_-]{1,32}") ? t : "";
    }

    /** A source as it may be kept: "", mii:, fw:, or sw:; anything else is "" */
    static String clean(String s) {
        if (s == null) return "";
        if (s.startsWith("mii:") && s.substring(4).matches("[0-9a-f]{32}")) return s;
        if (s.startsWith("fw:")) {
            String n = s.substring(3);
            if (!n.isEmpty() && n.length() <= 64 && !n.equals(".") && !n.equals("..") && n.indexOf('/') < 0 && n.indexOf('\\') < 0 && n.indexOf('\t') < 0 && n.indexOf('\n') < 0) return s;
        }
        if (s.startsWith("sw:")) {
            String id = cleanPart(s.substring(3));
            if (!id.isEmpty()) return "sw:" + id;
        }
        return "";
    }

    static File file(File filesDir) { return new File(new File(filesDir, "users"), "pictures.tsv"); }

    static Map<String, Picture> parse(String text) {
        Map<String, Picture> out = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            String[] c = line.split("\t", -1);
            if (c.length < 3 || !c[0].matches("[0-9a-f]{32}")) continue;
            int bg;
            try { bg = Integer.parseInt(c[2].trim()); } catch (NumberFormatException e) { bg = 0; }
            String bgImg = c.length >= 4 ? c[3] : "";
            String fr = c.length >= 5 ? c[4] : "";
            out.put(c[0], new Picture(c[1], bg, bgImg, fr));
        }
        return out;
    }

    static String format(Map<String, Picture> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Picture> e : m.entrySet()) {
            Picture p = e.getValue();
            b.append(e.getKey()).append('\t').append(p.source).append('\t').append(p.background);
            if (p.hasBgImage() || p.hasFrame()) b.append('\t').append(p.bgImage).append('\t').append(p.frame);
            b.append('\n');
        }
        return b.toString();
    }

    static Map<String, Picture> load(File filesDir) {
        File f = file(filesDir);
        if (!f.isFile()) return new LinkedHashMap<>();
        try { return parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); }
        catch (IOException e) { return new LinkedHashMap<>(); }
    }

    /** User uid's picture; a user without one gets none on the background of its place in the list (position 0 to 7), so two new users differ */
    public static Picture of(File filesDir, String uid, int position) {
        Picture p = load(filesDir).get(uid);
        return p != null ? p : new Picture("", position);
    }

    public static void set(File filesDir, String uid, Picture p) throws IOException {
        Map<String, Picture> m = load(filesDir);
        m.put(uid, p);
        store(filesDir, m);
    }

    /** A removed user's picture goes with it */
    public static void remove(File filesDir, String uid) throws IOException {
        Map<String, Picture> m = load(filesDir);
        if (m.remove(uid) != null) store(filesDir, m);
    }

    /** A Mii deleted from the collection: users that showed it keep their background/frame and show none until another picture is picked */
    public static void forgetMii(File filesDir, String createId) throws IOException {
        Map<String, Picture> m = load(filesDir);
        boolean changed = false;
        for (Map.Entry<String, Picture> e : m.entrySet())
            if (createId.equals(e.getValue().mii())) { e.setValue(e.getValue().withSource("")); changed = true; }
        if (changed) store(filesDir, m);
    }

    private static volatile int revision = 0;

    /** Monotonic counter incremented whenever any user's picture is saved or cleared, so Home can refresh avatars immediately on resume. */
    public static int revision() { return revision; }

    private static void store(File filesDir, Map<String, Picture> m) throws IOException {
        File f = file(filesDir), d = f.getParentFile();
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("cannot create " + d);
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), format(m).getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        revision++;
    }
}
