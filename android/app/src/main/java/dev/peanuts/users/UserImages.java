package dev.peanuts.users;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * The users' pictures as a game sees them: files/users/images/<uid>.jpg, 256 x 256 JPEG compositing
 * the user's background (solid color or Switch Online background image), foreground character/icon,
 * and optional Switch Online frame.
 */
public final class UserImages {
    private UserImages() {}

    static final int SIZE = 256;

    public static File dir(Context c) { return new File(new File(c.getFilesDir(), "users"), "images"); }

    /** Composites user uid's layered picture and saves it as its 256x256 JPEG (off the main thread). */
    public static void write(Context c, String uid, UserPictures.Picture p) {
        Context app = c.getApplicationContext();
        File f = new File(dir(app), uid + ".jpg");
        if (p.none()) { if (f.exists() && !f.delete()) Log.w("peanuts", "user picture: cannot remove " + f); return; }
        UserFace.picture(app, p, SIZE, b -> {
            if (b == null) return;
            new Thread(() -> {
                Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(out);
                Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                Rect full = new Rect(0, 0, SIZE, SIZE);
                // 1. Background (Switch background image or solid Switch color)
                Bitmap bgBm = p.hasBgImage()
                        ? SwitchPlayerIcons.decodeSync(app, SwitchPlayerIcons.DIR_BACKGROUNDS, p.bgImage) : null;
                if (bgBm != null) cv.drawBitmap(bgBm, null, full, paint);
                else cv.drawColor(0xff000000 | p.color());
                // 2. Character / Icon
                int pad = (p.switchIcon() != null && p.hasFrame()) ? Math.round(SIZE * 0.08f) : 0;
                cv.drawBitmap(b, null, new Rect(pad, pad, SIZE - pad, SIZE - pad), paint);
                // 3. Optional Frame overlay
                if (p.hasFrame()) {
                    Bitmap frBm = SwitchPlayerIcons.decodeSync(app, SwitchPlayerIcons.DIR_FRAMES, p.frame);
                    if (frBm != null) cv.drawBitmap(frBm, null, full, paint);
                }
                save(f, out);
                out.recycle();
            }, "user-image").start();
        });
    }

    private static void save(File f, Bitmap b) {
        File d = f.getParentFile(), tmp = new File(f.getPath() + "." + Thread.currentThread().getId() + ".tmp");   // its own: two saves of one user at once never share it
        try {
            if (!d.isDirectory() && !d.mkdirs()) throw new IOException("cannot create " + d);
            try (FileOutputStream o = new FileOutputStream(tmp)) { if (!b.compress(Bitmap.CompressFormat.JPEG, 90, o)) throw new IOException("JPEG"); }
            if (!tmp.renameTo(f)) throw new IOException("cannot replace " + f);
        } catch (IOException e) { Log.w("peanuts", "user picture " + f.getName() + ": " + e.getMessage()); if (tmp.exists() && !tmp.delete()) Log.w("peanuts", "user picture: " + tmp + " left behind"); }
    }

    /** A Mii was edited: every user whose picture it is gets the new face */
    public static void miiChanged(Context c, String createId) {
        List<UsersPort.User> users = UsersPort.list(c);
        for (int i = 0; i < users.size(); i++) {
            UserPictures.Picture p = UserPictures.of(c.getFilesDir(), users.get(i).uid, i);
            if (createId.equals(p.mii())) write(c, users.get(i).uid, p);
        }
    }

    /** A Mii was deleted: the users whose picture it was have none now */
    public static void miiGone(Context c, String createId) {
        List<UsersPort.User> users = UsersPort.list(c);
        for (int i = 0; i < users.size(); i++)
            if (createId.equals(UserPictures.of(c.getFilesDir(), users.get(i).uid, i).mii())) removed(c, users.get(i).uid);
    }

    /** A removed user's picture file goes too */
    public static void removed(Context c, String uid) {
        File f = new File(dir(c), uid + ".jpg");
        if (f.exists() && !f.delete()) Log.w("peanuts", "user picture: cannot remove " + f);
    }
}
