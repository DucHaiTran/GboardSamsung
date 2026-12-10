package np;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Copies the bundled settings snapshot into shared_prefs on a fresh install only. */
public final class Seed {
    private Seed() {}

    public static void run(Context context) {
        try {
            Context de = context.createDeviceProtectedStorageContext();
            copy(context, "np_seed/de", new File(de.getDataDir(), "shared_prefs"));
        } catch (Throwable ignored) {
        }
        try {
            copy(context, "np_seed/ce", new File(context.getDataDir(), "shared_prefs"));
        } catch (Throwable ignored) {
        }
    }

    private static void copy(Context context, String dir, File out) throws Exception {
        String[] names = context.getAssets().list(dir);
        if (names == null || names.length == 0) {
            return;
        }
        File marker = new File(out.getParentFile(), "np_seed_done_" + dir.substring(dir.length() - 2));
        if (marker.exists()) {
            return;
        }
        if (!out.isDirectory() && !out.mkdirs()) {
            return;
        }
        for (String name : names) {
            File target = new File(out, name);
            if (target.exists()) {
                continue;
            }
            File tmp = new File(out, name + ".np_tmp");
            try (InputStream in = context.getAssets().open(dir + "/" + name);
                 FileOutputStream os = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                }
            }
            if (!tmp.renameTo(target)) {
                tmp.delete();
            }
        }
        marker.createNewFile();
    }
}
