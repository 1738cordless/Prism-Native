package dev.peanuts.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import dev.peanuts.PeanutsPrefs;

/**
 * Safely renames legacy hex Title ID build folders ({@code <root>/<TITLE_ID>/}) to their
 * human-readable game names ({@code <root>/<Game Name>/}) and atomically updates every stored
 * launcher path (Game list, picked pack folders, on-device job.json) so already-built games keep
 * playing without rebuilding or losing anything.
 */
final class BuildFolderOrganizer {
    private static final String TAG = "peanuts";

    private BuildFolderOrganizer() {}

    static final class Plan {
        final File from, to;
        final String titleId, gameName;
        final String skipReason;   // non-null when left untouched (e.g. target already exists)

        Plan(File from, File to, String titleId, String gameName, String skipReason) {
            this.from = from;
            this.to = to;
            this.titleId = titleId;
            this.gameName = gameName;
            this.skipReason = skipReason;
        }
    }

    /** Scans all configured Build folders and Game folders for legacy 16-hex Title ID build folders. */
    static List<Plan> scan(Context c) {
        List<Plan> out = new ArrayList<>();
        Set<String> roots = new LinkedHashSet<>();
        for (String p : PeanutsPrefs.buildDirs(c)) addRoot(roots, p);
        for (String p : PeanutsPrefs.allGameDirs(c)) addRoot(roots, p);
        Set<String> seenDirs = new LinkedHashSet<>();
        for (String rootPath : roots) {
            File root = new File(rootPath);
            File[] kids = root.listFiles();
            if (kids == null) continue;
            java.util.Arrays.sort(kids, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File dir : kids) {
                if (!dir.isDirectory()) continue;
                String name = dir.getName();
                if (!PeanutsPrefs.validTitleId(name)) continue;
                String canon = canonPath(dir);
                if (!seenDirs.add(canon)) continue;
                if (!looksLikeBuildFolder(dir, name)) continue;
                String id = name.toUpperCase(Locale.ROOT);
                String folderName = PeanutsPrefs.buildFolderName(c, id);
                if (folderName == null || folderName.equalsIgnoreCase(id)) continue;
                File target = new File(root, folderName);
                if (target.equals(dir)) continue;
                String skip = null;
                if (target.exists() && (!target.isDirectory() || hasEntries(target))) {
                    skip = "A folder named \"" + folderName + "\" already exists";
                }
                out.add(new Plan(dir, target, id, folderName, skip));
            }
        }
        return out;
    }

    private static void addRoot(Set<String> out, String path) {
        if (path == null || path.isEmpty()) return;
        File f = new File(path);
        if (f.isDirectory()) out.add(canonPath(f));
    }

    private static boolean hasEntries(File dir) {
        String[] list = dir.list();
        return list != null && list.length > 0;
    }

    /** True when dir holds Prism Native build artifacts (pack, direct, <id>-work, save-backups, or a .nup). */
    private static boolean looksLikeBuildFolder(File dir, String titleId) {
        String id = titleId.toUpperCase(Locale.ROOT);
        if (new File(dir, "pack").isDirectory() || new File(dir, "direct").isDirectory()
                || new File(dir, id + "-work").isDirectory() || new File(dir, "save-backups").isDirectory()) {
            return true;
        }
        File[] kids = dir.listFiles();
        if (kids == null) return false;
        for (File k : kids) {
            if (k.isFile() && k.getName().toLowerCase(Locale.ROOT).endsWith(".nup")) return true;
        }
        return false;
    }

    /** Opens the Settings › Library › Organize build folders flow. */
    static void open(Activity a) {
        if (dev.peanuts.build.BuildPipeline.busy()) {
            Toast.makeText(a, "Wait for the current build to finish before organizing folders.", Toast.LENGTH_LONG).show();
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
            LibrarySettings.askAccess(a, "Allow All files access so Prism Native can rename your build folders.");
            return;
        }
        List<Plan> plans = scan(a);
        List<Plan> ready = new ArrayList<>();
        List<Plan> skipped = new ArrayList<>();
        for (Plan p : plans) {
            if (p.skipReason == null) ready.add(p);
            else skipped.add(p);
        }
        if (ready.isEmpty() && skipped.isEmpty()) {
            new android.app.AlertDialog.Builder(a)
                    .setTitle("Organize build folders")
                    .setMessage("Everything is already organized — no numbered build folders were found.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        StringBuilder msg = new StringBuilder();
        if (!ready.isEmpty()) {
            msg.append("Rename ").append(ready.size()).append(ready.size() == 1 ? " folder" : " folders")
                    .append(" to match their game names and update all saved paths so your games keep playing normally:\n\n");
            int shown = Math.min(ready.size(), 12);
            for (int i = 0; i < shown; i++) {
                Plan p = ready.get(i);
                msg.append("• ").append(p.from.getName()).append(" → ").append(p.gameName).append('\n');
            }
            if (ready.size() > shown) msg.append("… and ").append(ready.size() - shown).append(" more\n");
        }
        if (!skipped.isEmpty()) {
            if (msg.length() > 0) msg.append('\n');
            msg.append("Left untouched (to avoid overwriting existing folders):\n");
            int shown = Math.min(skipped.size(), 6);
            for (int i = 0; i < shown; i++) {
                Plan p = skipped.get(i);
                msg.append("• ").append(p.from.getName()).append(" (").append(p.skipReason).append(")\n");
            }
            if (skipped.size() > shown) msg.append("… and ").append(skipped.size() - shown).append(" more\n");
        }
        if (ready.isEmpty()) {
            new android.app.AlertDialog.Builder(a)
                    .setTitle("Organize build folders")
                    .setMessage(msg.toString().trim())
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        new android.app.AlertDialog.Builder(a)
                .setTitle("Organize build folders")
                .setMessage(msg.toString().trim())
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Organize", (d, w) -> run(a, ready))
                .show();
    }

    private static void run(Activity a, List<Plan> ready) {
        int moved = 0;
        List<String> failed = new ArrayList<>();
        for (Plan p : ready) {
            if (p.to.isDirectory() && !hasEntries(p.to)) p.to.delete();
            String oldAbs = p.from.getAbsolutePath();
            String oldCanon = canonPath(p.from);
            if (!p.from.renameTo(p.to)) {
                failed.add(p.from.getName() + " → " + p.gameName);
                continue;
            }
            String newAbs = p.to.getAbsolutePath();
            String newCanon = canonPath(p.to);
            rewriteGamesPrefs(a, oldAbs, newAbs, oldCanon, newCanon);
            rewriteFolderPrefs(a, oldAbs, newAbs, oldCanon, newCanon);
            rewriteJobJson(new File(p.to, p.titleId + "-work/ondevice/job.json"), oldAbs, newAbs, oldCanon, newCanon);
            moved++;
        }
        if (moved > 0) {
            try { dev.peanuts.launch.FrontendFolder.changed(a); } catch (RuntimeException ignored) {}
            Library.rescan(a);
        }
        String summary;
        if (failed.isEmpty()) {
            summary = "Organized " + moved + (moved == 1 ? " folder" : " folders") + ". All saved paths were updated.";
        } else {
            summary = "Organized " + moved + (moved == 1 ? " folder" : " folders")
                    + ", could not rename " + failed.size() + ":\n• " + String.join("\n• ", failed);
        }
        new android.app.AlertDialog.Builder(a)
                .setTitle("Organize build folders")
                .setMessage(summary)
                .setPositiveButton("OK", null)
                .show();
    }

    private static String replacePrefix(String path, String oldAbs, String newAbs, String oldCanon, String newCanon) {
        if (path == null || path.isEmpty()) return path;
        if (path.equals(oldAbs)) return newAbs;
        if (path.startsWith(oldAbs + File.separator)) return newAbs + path.substring(oldAbs.length());
        if (path.equals(oldCanon)) return newCanon;
        if (path.startsWith(oldCanon + File.separator)) return newCanon + path.substring(oldCanon.length());
        return path;
    }

    /** Rewrites gameDir and packDir entries in upstream's "games" SharedPreferences. */
    @SuppressWarnings("deprecation")
    private static void rewriteGamesPrefs(Context c, String oldAbs, String newAbs, String oldCanon, String newCanon) {
        try {
            SharedPreferences sp = c.getSharedPreferences("games", Context.MODE_MULTI_PROCESS);
            String raw = sp.getString("list", "[]");
            JSONArray arr = new JSONArray(raw);
            boolean dirty = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                for (String key : new String[] {"game", "pack"}) {
                    String v = o.optString(key, null);
                    String nv = replacePrefix(v, oldAbs, newAbs, oldCanon, newCanon);
                    if (nv != null && !nv.equals(v)) {
                        o.put(key, nv);
                        dirty = true;
                    }
                }
            }
            if (dirty) sp.edit().putString("list", arr.toString()).commit();
        } catch (Exception e) {
            Log.w(TAG, "organize: rewrite games prefs: " + e);
        }
    }

    /** Rewrites picked pack/folder overrides in upstream's "prefs" SharedPreferences. */
    @SuppressWarnings("deprecation")
    private static void rewriteFolderPrefs(Context c, String oldAbs, String newAbs, String oldCanon, String newCanon) {
        try {
            SharedPreferences sp = c.getSharedPreferences("prefs", Context.MODE_MULTI_PROCESS);
            Map<String, ?> all = sp.getAll();
            SharedPreferences.Editor ed = null;
            for (Map.Entry<String, ?> e : all.entrySet()) {
                if (!e.getKey().startsWith("folder_") || !(e.getValue() instanceof String)) continue;
                String v = (String) e.getValue();
                String nv = replacePrefix(v, oldAbs, newAbs, oldCanon, newCanon);
                if (!nv.equals(v)) {
                    if (ed == null) ed = sp.edit();
                    ed.putString(e.getKey(), nv);
                }
            }
            if (ed != null) ed.commit();
        } catch (Exception e) {
            Log.w(TAG, "organize: rewrite folder prefs: " + e);
        }
    }

    /** Rewrites stored paths inside <newDir>/<TITLE_ID>-work/ondevice/job.json if present. */
    private static void rewriteJobJson(File jobFile, String oldAbs, String newAbs, String oldCanon, String newCanon) {
        if (!jobFile.isFile()) return;
        try {
            String raw = new String(Files.readAllBytes(jobFile.toPath()), StandardCharsets.UTF_8);
            JSONObject o = new JSONObject(raw);
            boolean dirty = false;
            for (String key : new String[] {"dump", "work", "pack", "adopted", "shader_cache"}) {
                if (!o.has(key)) continue;
                String v = o.optString(key, null);
                String nv = replacePrefix(v, oldAbs, newAbs, oldCanon, newCanon);
                if (nv != null && !nv.equals(v)) {
                    o.put(key, nv);
                    dirty = true;
                }
            }
            if (dirty) Files.write(jobFile.toPath(), o.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "organize: rewrite job.json " + jobFile + ": " + e);
        }
    }

    private static String canonPath(File f) {
        try { return f.getCanonicalPath(); }
        catch (IOException e) { return f.getAbsolutePath(); }
    }
}
