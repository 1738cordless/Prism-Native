package dev.nxnative.android;

/**
 * Dual-engine chain & console routing: Switch 1 (01... titles -> BuildConfig) and Switch 2 (04... titles -> S2Config).
 * A worker process (:pack, game process) selects the active title with {@link #use}; UI code that lists both consoles
 * uses the per-title overloads.
 */
public final class Chains {
    private Chains() {}
    private static volatile boolean s2;

    /** Set the console of the title the current process works on */
    public static void use(String titleId) { s2 = isS2(titleId); }
    public static boolean s2() { return s2; }
    public static boolean isS2(String titleId) {
        if (titleId == null || titleId.length() != 16) return false;
        String id = titleId.toUpperCase(java.util.Locale.ROOT);
        return id.startsWith("04") && Profile.isS2(id);
    }

    public static String VK() { return s2 ? dev.nxnative.android.s2.S2Config.NX_DMSH_VK_CHAIN : BuildConfig.NX_DMSH_VK_CHAIN; }
    public static String CHAIN() { return s2 ? dev.nxnative.android.s2.S2Config.NX_DMSH_CHAIN : BuildConfig.NX_DMSH_CHAIN; }
    public static String ABI() { return s2 ? dev.nxnative.android.s2.S2Config.NX_DMSH_VK_ABI : BuildConfig.NX_DMSH_VK_ABI; }
    public static String ABI_COMPAT() { return s2 ? dev.nxnative.android.s2.S2Config.NX_DMSH_VK_ABI_COMPAT : BuildConfig.NX_DMSH_VK_ABI_COMPAT; }
    public static String REWRITER() { return s2 ? dev.nxnative.android.s2.S2Config.NX_REWRITER : BuildConfig.NX_REWRITER; }
    public static String XLATE_SOURCE() { return s2 ? dev.nxnative.android.s2.S2Config.NX_XLATE_SOURCE : BuildConfig.NX_XLATE_SOURCE; }
    public static String XLATE_LIB() { return s2 ? "libdmsh_xlate_s2.so" : "libdmsh_xlate.so"; }

    private static boolean on(String titleId) { return titleId != null ? isS2(titleId) : s2; }
    public static String VK(String titleId) { return on(titleId) ? dev.nxnative.android.s2.S2Config.NX_DMSH_VK_CHAIN : BuildConfig.NX_DMSH_VK_CHAIN; }
    public static String ABI(String titleId) { return on(titleId) ? dev.nxnative.android.s2.S2Config.NX_DMSH_VK_ABI : BuildConfig.NX_DMSH_VK_ABI; }
    public static String ABI_COMPAT(String titleId) { return on(titleId) ? dev.nxnative.android.s2.S2Config.NX_DMSH_VK_ABI_COMPAT : BuildConfig.NX_DMSH_VK_ABI_COMPAT; }
    public static String CHAIN(String titleId) { return on(titleId) ? dev.nxnative.android.s2.S2Config.NX_DMSH_CHAIN : BuildConfig.NX_DMSH_CHAIN; }
    public static String REWRITER(String titleId) { return on(titleId) ? dev.nxnative.android.s2.S2Config.NX_REWRITER : BuildConfig.NX_REWRITER; }
    public static String XLATE_SOURCE(String titleId) { return on(titleId) ? dev.nxnative.android.s2.S2Config.NX_XLATE_SOURCE : BuildConfig.NX_XLATE_SOURCE; }
    public static String XLATE_LIB(String titleId) { return on(titleId) ? "libdmsh_xlate_s2.so" : "libdmsh_xlate.so"; }

    /** The title a pack folder is for (its pack.tsv title_id row), null when it has none */
    public static String idOf(java.io.File packDir) {
        if (packDir == null) return null;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new java.io.File(packDir, "pack.tsv")))) {
            for (String l; (l = r.readLine()) != null; )
                if (l.startsWith("title_id\t")) return l.substring(9).trim().toUpperCase(java.util.Locale.ROOT);
        } catch (java.io.IOException | RuntimeException ignored) {}
        return null;
    }
}
