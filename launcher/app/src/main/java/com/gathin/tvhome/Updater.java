package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Updates from this repository's GitHub releases. Android only installs an APK signed with the same key. */
public final class Updater extends BroadcastReceiver {
    private static final String REPO = "thomasdelorge/firetv-clean-root";
    private static final long DAY_MS = 24 * 60 * 60 * 1000L;

    /** The screen already checking or asking, so one question shows at a time. */
    private static volatile Activity asking;

    /** Once a day, offers the latest release when it is newer. Silent when offline. */
    static void checkDaily(Activity activity) {
        SharedPreferences prefs = activity.getSharedPreferences("update", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (asking == activity || now - prefs.getLong("checked", 0) < DAY_MS) return;
        asking = activity;
        new Thread(() -> {
            try (InputStream in = open("https://api.github.com/repos/" + REPO + "/releases/latest")) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                copy(in, body);
                String tag = new JSONObject(body.toString("UTF-8")).getString("tag_name");
                String current = activity.getPackageManager()
                        .getPackageInfo(activity.getPackageName(), 0).versionName;
                // A newer release counts as checked only once answered: a screen rebuilt under the question asks again.
                Runnable done = () -> {
                    prefs.edit().putLong("checked", now).apply();
                    asking = null;   // Home lives for days: the same screen checks again tomorrow
                };
                if (isNewer(tag, current)) activity.runOnUiThread(() -> offer(activity, tag, done));
                else done.run();
            } catch (Exception ignored) {
                // No network or no release yet: the next Home tries again.
                activity.runOnUiThread(() -> asking = null);
            }
        }).start();
    }

    /** "v1.2.0" against "1.1.3". Anything that is not dotted numbers is never newer. */
    static boolean isNewer(String tag, String current) {
        if (!tag.matches("v\\d{1,6}(\\.\\d{1,6}){0,3}") || !current.matches("\\d{1,6}(\\.\\d{1,6}){0,3}")) return false;
        String[] a = tag.substring(1).split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0;
            int y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static void offer(Activity activity, String tag, Runnable answered) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.update_title, tag.substring(1)))
                .setPositiveButton(R.string.update_install, (d, w) -> install(activity.getApplicationContext(), tag))
                .setNegativeButton(R.string.update_later, null)
                .setOnDismissListener(d -> answered.run())
                .show();
    }

    private static void install(Context context, String tag) {
        new Thread(() -> {
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                id = installer.createSession(
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                try (PackageInstaller.Session session = installer.openSession(id)) {
                    try (InputStream in = open("https://github.com/" + REPO + "/releases/download/" + tag + "/launcher.apk");
                         OutputStream out = session.openWrite("launcher.apk", 0, -1)) {
                        copy(in, out);
                        session.fsync(out);
                    }
                    // Mutable: the installer adds the status to it. The intent is explicit and the receiver private.
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    session.commit(PendingIntent.getBroadcast(context, id,
                            new Intent(context, Updater.class), flags).getIntentSender());
                }
            } catch (IOException | SecurityException e) {
                if (id != -1) try {
                    installer.abandonSession(id);   // or the partial download stays on the TV
                } catch (SecurityException ignored) {
                }
                new android.os.Handler(context.getMainLooper()).post(
                        () -> Toast.makeText(context, R.string.update_failed, Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    /** The installer's answer: show its confirmation screen, or say that it failed. */
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, R.string.update_failed, Toast.LENGTH_LONG).show();
        }
    }

    private static InputStream open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(30_000);
        return connection.getInputStream();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }
}
