package dev.nxnative.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import dev.peanuts.users.UserPictures;

/**
 * Portable User Profile export and import (Settings › Users):
 * - Export: packages a user's profile metadata (name, original UID, picture reference & background color)
 *   and optionally all of that user's game saves (main + device) into a single portable .zip.
 * - Import: reads a profile .zip on another device, creates or updates the user profile, restores their
 *   picture & color, and restores every included game's save safely via SaveStore.restore (backing up any
 *   existing save first so nothing can be lost).
 */
public final class ProfileTransfer {
    private ProfileTransfer() {}

    static final int REQUEST_EXPORT = 40;
    static final int REQUEST_IMPORT = 41;

    private static String pendingExportUid;
    private static String pendingExportName;
    private static boolean pendingIncludeSaves;
    private static Runnable pendingOnDone;

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
    }

    /** Starts the Export profile flow from Settings › Users. */
    public static void exportProfile(Activity a, String uid, String name, Runnable onDone) {
        List<UserSaves.Saved> mine = UserSaves.of(a, uid);
        String withSavesLabel = mine.isEmpty()
                ? "Profile only (no game saves yet)"
                : "Profile + all " + mine.size() + (mine.size() == 1 ? " game save" : " game saves") + " (.zip)";
        String[] choices = mine.isEmpty()
                ? new String[] { "Export profile (.zip)" }
                : new String[] { withSavesLabel, "Profile only (name & picture, .zip)" };
        new PadFocus.Builder(a)
                .setTitle("Export " + name + "'s profile")
                .setItems(choices, (d, w) -> {
                    pendingExportUid = uid;
                    pendingExportName = name;
                    pendingIncludeSaves = !mine.isEmpty() && w == 0;
                    pendingOnDone = onDone;
                    String safeName = name.replaceAll("[^0-9A-Za-z._-]", "_");
                    if (safeName.isEmpty()) safeName = "Player";
                    String fn = "profile-" + safeName + "-" + stamp() + ".zip";
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/zip")
                            .putExtra(Intent.EXTRA_TITLE, fn);
                    Toast.makeText(a, "Pick where to save " + fn, Toast.LENGTH_LONG).show();
                    a.startActivityForResult(i, REQUEST_EXPORT);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Starts the Import profile flow from Settings › Users. */
    public static void importProfile(Activity a, Runnable onDone) {
        pendingOnDone = onDone;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        Toast.makeText(a, "Pick an exported profile .zip", Toast.LENGTH_LONG).show();
        a.startActivityForResult(i, REQUEST_IMPORT);
    }

    /** Handles MainActivity.onActivityResult for profile export/import. */
    static boolean documentResult(MainActivity a, int request, Uri doc) {
        if (request != REQUEST_EXPORT && request != REQUEST_IMPORT) return false;
        if (request == REQUEST_EXPORT) {
            String uid = pendingExportUid;
            String name = pendingExportName;
            boolean incSaves = pendingIncludeSaves;
            Runnable done = pendingOnDone;
            pendingExportUid = null;
            pendingExportName = null;
            pendingOnDone = null;
            if (uid != null) runExport(a, uid, name != null ? name : "Player", incSaves, doc, done);
        } else {
            Runnable done = pendingOnDone;
            pendingOnDone = null;
            runImportStage(a, doc, done);
        }
        return true;
    }

    private static void runExport(MainActivity a, String uid, String name, boolean includeSaves, Uri doc, Runnable onDone) {
        AlertDialog wait = new PadFocus.Builder(a).setMessage("Exporting " + name + "'s profile…").setCancelable(false).show();
        new Thread(() -> {
            String err = null;
            int exportedGames = 0;
            int exportedFiles = 0;
            try {
                List<Users.User> all = Users.list(a);
                int idx = 0;
                for (int i = 0; i < all.size(); i++) if (all.get(i).uid.equals(uid)) { idx = i; break; }
                UserPictures.Picture pic = UserPictures.of(a.getFilesDir(), uid, idx);
                List<UserSaves.Saved> mine = includeSaves ? UserSaves.of(a, uid) : java.util.Collections.emptyList();

                JSONObject meta = new JSONObject();
                meta.put("format", 1);
                meta.put("name", name);
                meta.put("uid", uid);
                meta.put("pic_source", pic.source);
                meta.put("pic_bg", pic.background);
                meta.put("exported_at", stamp());
                meta.put("save_count", mine.size());

                ContentResolver cr = a.getContentResolver();
                try (OutputStream os = cr.openOutputStream(doc, "wt")) {
                    if (os == null) throw new IOException("the picked location could not be opened for writing");
                    ZipOutputStream z = new ZipOutputStream(os);
                    byte[] buf = new byte[1 << 16];
                    z.putNextEntry(new ZipEntry("profile.json"));
                    z.write(meta.toString(2).getBytes(StandardCharsets.UTF_8));
                    z.closeEntry();

                    for (UserSaves.Saved s : mine) {
                        Map<String, File> parts = SaveStore.parts(s.dir);
                        boolean anyPart = false;
                        for (Map.Entry<String, File> pe : parts.entrySet()) {
                            File partDir = pe.getValue();
                            if (!partDir.isDirectory()) continue;
                            Map<String, File> files = PackZip.files(partDir);
                            if (files.isEmpty()) continue;
                            anyPart = true;
                            for (Map.Entry<String, File> fe : files.entrySet()) {
                                String entryName = "saves/" + s.titleId + "/" + pe.getKey() + "/" + fe.getKey();
                                z.putNextEntry(new ZipEntry(entryName));
                                try (InputStream in = new FileInputStream(fe.getValue())) {
                                    for (int k; (k = in.read(buf)) > 0; ) z.write(buf, 0, k);
                                }
                                z.closeEntry();
                                exportedFiles++;
                            }
                        }
                        if (anyPart) exportedGames++;
                    }
                    z.finish();
                    z.flush();
                }
            } catch (Exception e) {
                err = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final String fe = err;
            final int fg = exportedGames;
            final int ff = exportedFiles;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (fe != null) {
                    Ui.explain(a, "Profile not exported", "Could not write the profile zip.", fe).setPositiveButton("OK", null).show();
                } else {
                    String summary = fg > 0
                            ? name + "'s profile and " + fg + (fg == 1 ? " game save" : " game saves") + " (" + ff + " files) were exported. Use Import profile on another device to sync."
                            : name + "'s profile (name & picture) was exported.";
                    Ui.explain(a, "Profile exported", summary, String.valueOf(doc)).setPositiveButton("OK", null).show();
                    if (onDone != null) onDone.run();
                }
            });
        }, "nx-profile-export").start();
    }

    private static void runImportStage(MainActivity a, Uri doc, Runnable onDone) {
        AlertDialog wait = new PadFocus.Builder(a).setMessage("Reading profile zip…").setCancelable(false).show();
        File base = new File(AppStorage.root(a), "profile-import");
        File st = new File(base, stamp());
        new Thread(() -> {
            String err = null;
            String pName = null;
            String pSource = "";
            int pBg = 0;
            int saveDirsCount = 0;
            try {
                SaveStore.deleteTree(base);
                ContentResolver cr = a.getContentResolver();
                try (InputStream in = cr.openInputStream(doc)) {
                    if (in == null) throw new IOException("the zip cannot be opened");
                    SaveZip.unpack(in, st);
                }
                File metaFile = new File(st, "profile.json");
                if (!metaFile.isFile()) throw new IOException("this zip is not an exported Prism Native profile (profile.json missing)");
                String raw = readText(metaFile);
                JSONObject meta = new JSONObject(raw);
                pName = Users.clean(meta.optString("name", "Player"));
                if (pName.isEmpty()) pName = "Player";
                pSource = meta.optString("pic_source", "");
                pBg = meta.optInt("pic_bg", 0);
                File savesRoot = new File(st, "saves");
                File[] dirs = savesRoot.isDirectory() ? savesRoot.listFiles(File::isDirectory) : null;
                if (dirs != null) saveDirsCount = dirs.length;
            } catch (Exception e) {
                err = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final String fe = err;
            final String name = pName;
            final String src = pSource;
            final int bg = pBg;
            final int sc = saveDirsCount;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (fe != null) {
                    SaveStore.deleteTree(st);
                    Ui.explain(a, "Profile not imported", "That file could not be read as a Prism Native profile.", fe).setPositiveButton("OK", null).show();
                    return;
                }
                askImportTarget(a, st, name, src, bg, sc, onDone);
            });
        }, "nx-profile-stage").start();
    }

    private static void askImportTarget(MainActivity a, File st, String name, String picSource, int picBg, int saveCount, Runnable onDone) {
        List<Users.User> existing = Users.list(a);
        Users.User match = null;
        for (Users.User u : existing) {
            if (u.name.equalsIgnoreCase(name)) { match = u; break; }
        }
        String saveNote = saveCount == 0 ? " (no game saves)" : " (" + saveCount + (saveCount == 1 ? " game save)" : " game saves)");
        if (match != null) {
            final Users.User target = match;
            boolean canAdd = existing.size() < Users.MAX;
            String[] opts = canAdd
                    ? new String[] { "Sync into existing \"" + target.name + "\" (backs up current saves first)", "Import as a new user" }
                    : new String[] { "Sync into existing \"" + target.name + "\" (backs up current saves first)" };
            new PadFocus.Builder(a)
                    .setTitle("Import " + name + saveNote)
                    .setItems(opts, (d, w) -> finishImport(a, st, w == 0 ? target.uid : null, name, picSource, picBg, onDone))
                    .setNegativeButton("Cancel", (d, w) -> SaveStore.deleteTree(st))
                    .setOnCancelListener(d -> SaveStore.deleteTree(st))
                    .show();
        } else {
            boolean canAdd = existing.size() < Users.MAX;
            if (!canAdd) {
                SaveStore.deleteTree(st);
                Toast.makeText(a, "Already at the maximum of " + Users.MAX + " users — remove one first.", Toast.LENGTH_LONG).show();
                return;
            }
            new PadFocus.Builder(a)
                    .setTitle("Import profile?")
                    .setMessage("Add user \"" + name + "\"" + saveNote + " to this device?")
                    .setPositiveButton("Import", (d, w) -> finishImport(a, st, null, name, picSource, picBg, onDone))
                    .setNegativeButton("Cancel", (d, w) -> SaveStore.deleteTree(st))
                    .setOnCancelListener(d -> SaveStore.deleteTree(st))
                    .show();
        }
    }

    private static void finishImport(MainActivity a, File st, String existingUid, String name, String picSource, int picBg, Runnable onDone) {
        AlertDialog wait = new PadFocus.Builder(a).setMessage("Importing " + name + "…").setCancelable(false).show();
        new Thread(() -> {
            String err = null;
            int synced = 0;
            String finalUid = existingUid;
            try {
                if (finalUid == null) {
                    Users.User created = Users.add(a, name);
                    if (created == null) throw new IOException("could not create user (limit reached)");
                    finalUid = created.uid;
                } else {
                    Users.rename(a, finalUid, name);
                }
                UserPictures.set(a.getFilesDir(), finalUid, new UserPictures.Picture(picSource, picBg));

                File savesRoot = new File(st, "saves");
                File[] titleDirs = savesRoot.isDirectory() ? savesRoot.listFiles(File::isDirectory) : null;
                if (titleDirs != null) {
                    List<Game> games = Game.load(a);
                    for (File td : titleDirs) {
                        String tid = td.getName().toUpperCase(Locale.ROOT);
                        if (!tid.matches("[0-9A-F]{16}")) continue;
                        File from = SaveZip.importRoot(td);
                        File base = null;
                        for (Game g : games) if (g.titleId.equalsIgnoreCase(tid)) { base = Folders.save(a, g); break; }
                        if (base == null) base = AppStorage.save(a, tid);
                        File targetSave = Users.saveDir(base, finalUid);
                        File backupRoot = SaveZip.appBackups(AppStorage.root(a), tid);
                        if (!SaveStore.inUse(base)) {
                            SaveStore.restore(from, targetSave, backupRoot, stamp());
                            synced++;
                        }
                    }
                }
            } catch (Exception e) {
                err = e.getMessage() != null ? e.getMessage() : e.toString();
            } finally {
                SaveStore.deleteTree(st);
            }
            final String fe = err;
            final int fs = synced;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (fe != null) {
                    Ui.explain(a, "Profile import had an error", "Some items may not have imported.", fe).setPositiveButton("OK", null).show();
                } else {
                    String msg = fs > 0
                            ? "Imported " + name + " with " + fs + (fs == 1 ? " game save synced." : " game saves synced.")
                            : "Imported " + name + "'s profile.";
                    Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                }
                if (onDone != null) onDone.run();
            });
        }, "nx-profile-import").start();
    }

    private static String readText(File f) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
