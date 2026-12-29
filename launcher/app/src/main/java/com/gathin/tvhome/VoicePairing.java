package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.util.Log;
import android.widget.Toast;
import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;

/**
 * Links the TV to voxcast with a code (device flow): shows the address and the code, waits for someone signed in to
 * confirm it there, then keeps the token the server gives to this TV only. Closing the dialog asks one last time,
 * then gives up: a code confirmed just before is not lost.
 */
final class VoicePairing {
    private static final String TAG = "VoicePairing";

    private final Activity activity;
    private final Runnable linked;
    private final AlertDialog dialog;
    private final Thread thread;
    private volatile boolean closed;

    VoicePairing(Activity activity, String url, Runnable linked) {
        this.activity = activity;
        this.linked = linked;
        dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.voice_pair_title)
                .setMessage(activity.getString(R.string.voice_pair_wait))
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        thread = new Thread(() -> run(url), TAG);
        dialog.setOnDismissListener(d -> {
            closed = true;
            thread.interrupt(); // cuts the wait short
        });
        dialog.show();
        thread.start();
    }

    void close() {
        dialog.dismiss();
    }

    private void run(String url) {
        try {
            JSONObject code;
            HttpURLConnection http = VoiceSearch.post(url, "/api/pair/code?name=Fire%20TV");
            try {
                if (http.getResponseCode() != 200) throw new IOException("HTTP " + http.getResponseCode());
                code = VoiceSearch.json(http);
            } finally {
                http.disconnect();
            }
            show(activity.getString(R.string.voice_pair_code,
                    code.getString("verification_uri"), code.getString("user_code")));
            String device = code.getString("device_code");
            long end = System.nanoTime() + code.getLong("expires_in") * 1_000_000_000L;
            long interval = Math.max(1, code.getLong("interval")) * 1000;
            // A flag, not the interrupt: a request in flight can swallow that one.
            for (boolean last = false; !last && System.nanoTime() < end; ) {
                try {
                    if (!closed) Thread.sleep(interval);
                } catch (InterruptedException ignored) {
                }
                last = closed;
                try {
                    http = VoiceSearch.post(url, "/api/pair/token");
                    try {
                        http.setRequestProperty("X-Device-Code", device);
                        int status = http.getResponseCode();
                        if (status == 200) {
                            // Given only once: stored even if the dialog was closed meanwhile.
                            String token;
                            try {
                                token = VoiceSearch.json(http).getString("token");
                            } catch (IOException e) {
                                throw new IllegalStateException(e); // asking again would answer "expired"
                            }
                            VoiceSearch.prefs(activity).edit().putString("token", token).apply();
                            activity.runOnUiThread(() -> {
                                dialog.dismiss();
                                Toast.makeText(activity, R.string.voice_pair_done, Toast.LENGTH_LONG).show();
                                linked.run();
                            });
                            return;
                        }
                        if (status == 404) break;
                    } finally {
                        http.disconnect();
                    }
                } catch (IOException e) {
                    Log.w(TAG, "asking again", e); // a network hiccup must not lose the code
                }
            }
            show(activity.getString(R.string.voice_pair_expired));
        } catch (Exception e) {
            Log.w(TAG, "pairing failed", e);
            show(activity.getString(R.string.voice_pair_failed));
        }
    }

    private void show(String message) {
        activity.runOnUiThread(() -> dialog.setMessage(message));
    }
}
