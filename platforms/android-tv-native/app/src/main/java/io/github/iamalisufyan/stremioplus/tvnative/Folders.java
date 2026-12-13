package io.github.iamalisufyan.stremioplus.tvnative;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;

import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The download folder and the folders shown in the Library. Android TV has no folder picker, so the app has
 * its own: a list per folder, Back goes up one. Folders outside the app's own storage need "All files access".
 */
final class Folders {
    private Folders() { }

    private static final String DOWNLOADS = "downloads.folder", LIBRARY = "local.folders";

    interface Picked { void picked(String path); }

    /** null: the app's own storage. */
    static String download() { return App.prefs().getString(DOWNLOADS, null); }
    static void setDownload(String path) { App.prefs().edit().putString(DOWNLOADS, path).apply(); }

    static List<String> library() {
        List<String> out = new ArrayList<>();
        for (String f : App.prefs().getString(LIBRARY, "").split("\n")) if (!f.isEmpty()) out.add(f);
        return out;
    }
    static void setLibrary(List<String> folders) { App.prefs().edit().putString(LIBRARY, String.join("\n", folders)).apply(); }

    // ---- Drives and access ----------------------------------------------------------------------

    private static final class Drive {
        final File root; final String name;
        Drive(File root, String name) { this.root = root; this.name = name; }
    }

    private static List<Drive> drives() {
        List<Drive> out = new ArrayList<>();
        StorageManager sm = App.get().getSystemService(StorageManager.class);
        if (sm != null && Build.VERSION.SDK_INT >= 30) {
            for (StorageVolume v : sm.getStorageVolumes()) {
                File root = v.getDirectory();
                if (root == null || !Environment.MEDIA_MOUNTED.equals(v.getState())) continue;
                String name = v.isPrimary() ? "This TV" : v.getDescription(App.get());
                out.add(new Drive(root, name == null || name.isEmpty() ? "USB drive" : name));
            }
        } else {
            out.add(new Drive(Environment.getExternalStorageDirectory(), "This TV"));
        }
        return out;
    }

    private static Drive driveOf(String path) {
        for (Drive d : drives()) if (path.equals(d.root.getPath()) || path.startsWith(d.root.getPath() + "/")) return d;
        return null;
    }

    /** "USB drive › Movies" */
    static String label(String path) {
        Drive d = driveOf(path);
        if (d == null) return new File(path).getName();
        String rest = path.substring(d.root.getPath().length()).replaceAll("^/+", "");
        return rest.isEmpty() ? d.name : d.name + " › " + rest.replace("/", " › ");
    }

    static boolean hasAccess() {
        return Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager()
            : App.get().checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private static void askAccess(Activity a) {
        if (Build.VERSION.SDK_INT < 30) {
            a.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            return;
        }
        Choice.confirm(a, "Allow access to files", "To use folders on this TV or a USB drive, find " + a.getString(R.string.app_name) + " on the next screen and turn it on. Then press Back.",
            "Cancel", "Open settings", R.drawable.ic_settings, () -> {
                try {
                    a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + a.getPackageName())));
                } catch (Exception e) {
                    Choice.notice(a, "Allow access to files", "This TV doesn't have that screen here. Look for “All files access” in the TV's settings, under Apps and Special app access.");
                }
            });
    }

    // ---- The picker -----------------------------------------------------------------------------

    /** Asks for access first when it's missing; the person then opens the picker again. use: what the choosing line says. */
    static void pick(Activity a, String use, Picked picked) {
        if (!hasAccess()) { askAccess(a); return; }
        List<Drive> drives = drives();
        List<String> names = new ArrayList<>();
        for (Drive d : drives) names.add(d.name + " · " + Download.bytes(d.root.getUsableSpace()) + " free");
        Choice.show(a, "Choose a drive", names, -1, i -> open(a, drives.get(i).root, use, picked));
    }

    private static void open(Activity a, File folder, String use, Picked picked) {
        File[] subs = folder.listFiles(f -> f.isDirectory() && !f.getName().startsWith("."));
        if (subs == null) subs = new File[0];
        Arrays.sort(subs, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
        final File[] list = subs;
        List<String> names = new ArrayList<>(Arrays.asList(use, "New folder…"));
        for (File f : list) names.add(f.getName());
        Dialog d = Choice.show(a, label(folder.getPath()), names, -1, i -> {
            if (i == 0) picked.picked(folder.getPath());
            else if (i == 1) Choice.text(a, "New folder", "In " + label(folder.getPath()), "Make folder", () -> open(a, folder, use, picked), name -> {
                File made = new File(folder, Download.fileName(name, null, null, "").replaceFirst("\\.mp4$", ""));
                if (made.isDirectory() || made.mkdir()) open(a, made, use, picked);
                else Choice.notice(a, "New folder", "Couldn't make a folder here. Choose another place.");
            });
            else open(a, list[i - 2], use, picked);
        });
        // Back: one folder up, then the drives.
        d.setOnCancelListener(x -> {
            Drive drive = driveOf(folder.getPath());
            if (drive == null || folder.equals(drive.root)) pick(a, use, picked);
            else open(a, folder.getParentFile(), use, picked);
        });
    }

    /** True when the app can really save there (some drives are read only). */
    static boolean canSave(String path) {
        File probe = new File(path, ".stremio-plus-write-test");
        try {
            boolean ok = probe.createNewFile() || probe.exists();
            //noinspection ResultOfMethodCallIgnored
            probe.delete();
            return ok;
        } catch (IOException e) { return false; }
    }
}
