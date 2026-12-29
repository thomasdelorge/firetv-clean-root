package com.gathin.tvhome;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Replaces the remote's voice button: hold it, speak, and the text recognised by the voxcast server lands in the
 * search field in front, or in a SmartTube search when there is none. Off until {@link VoiceConfig} has stored a
 * server, the TV has a token ({@link VoicePairing}) and RECORD_AUDIO is granted; until then the button stays with the stock assistant.
 */
final class VoiceSearch {
    private static final String TAG = "VoiceSearch";
    private static final String PREFS = "voice";
    private static final String[] SMARTTUBE = {"org.smarttube.custom", "org.smarttube.stable", "org.smarttube.beta"};
    static final int RATE = 16000;
    private static final int BYTES_PER_SECOND = RATE * 2;
    /** Below the server's 30 s / 1 MB limit, and the stop if a key release never arrives. */
    private static final int MAX_BYTES = 15 * BYTES_PER_SECOND;
    private static final int MIN_BYTES = BYTES_PER_SECOND * 3 / 10;

    private final AccessibilityService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean held;
    private volatile boolean cancelled;
    private volatile boolean busy;
    /** The press now going on was taken here, so its release must not reach the assistant either. */
    private boolean taken;

    VoiceSearch(AccessibilityService service) {
        this.service = service;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isVoiceKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || keyCode == KeyEvent.KEYCODE_ASSIST
                || keyCode == KeyEvent.KEYCODE_SEARCH;
    }

    /** The token only ever travels over TLS. */
    static boolean validServer(String url) {
        return url.startsWith("https://") && url.length() > "https://".length();
    }

    boolean onKey(KeyEvent event) {
        if (!isVoiceKey(event.getKeyCode())) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) {
            if (!taken) return false;
            taken = false;
            cancelled = event.isCanceled();
            held = false;
            return true;
        }
        if (event.getRepeatCount() > 0) return taken;
        SharedPreferences prefs = prefs(service);
        String url = prefs.getString("url", "");
        String token = prefs.getString("token", "");
        taken = validServer(url) && !token.isEmpty()
                && service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        if (taken && busy) {
            toast(R.string.voice_busy);
        } else if (taken) {
            busy = true;
            held = true;
            cancelled = false;
            toast(R.string.voice_listening);
            new Thread(() -> listen(url, token), TAG).start();
        }
        return taken;
    }

    /** No release will arrive (keys no longer filtered, service going away): drop the recording, send nothing. */
    void cancel() {
        cancelled = true;
        held = false;
        taken = false;
    }

    private void listen(String url, String token) {
        try {
            byte[] audio = record();
            if (cancelled) return;
            if (audio.length < MIN_BYTES) {
                toast(R.string.voice_hold);
            } else if (silent(audio)) {
                toast(R.string.voice_no_sound);
            } else {
                String text = transcribe(url, token, audio);
                if (!prefs(service).contains("token")) return; // just removed: its own message is up
                if (text.isEmpty()) toast(R.string.voice_nothing);
                else main.post(() -> type(text));
            }
        } catch (Exception e) {
            Log.w(TAG, "voice search failed", e);
            toast(R.string.voice_failed);
        } finally {
            busy = false;
        }
    }

    @SuppressLint("MissingPermission") // checked in onKey
    private byte[] record() throws IOException {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, BYTES_PER_SECOND));
        try {
            if (mic.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException("no microphone");
            mic.startRecording();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[BYTES_PER_SECOND / 10];
            while (held && out.size() < MAX_BYTES) {
                int n = mic.read(chunk, 0, chunk.length);
                if (n <= 0) throw new IOException("microphone read " + n);
                out.write(chunk, 0, n);
            }
            return out.toByteArray();
        } finally {
            mic.release();
        }
    }

    /** All zeroes is what Android hands an app that is not allowed to hear the microphone. */
    static boolean silent(byte[] pcm) {
        for (byte b : pcm) if (b != 0) return false;
        return true;
    }

    private String transcribe(String url, String token, byte[] audio) throws Exception {
        HttpURLConnection http = post(url, "/api/v1/transcribe");
        try {
            http.setReadTimeout(20000);
            http.setDoOutput(true);
            http.setRequestProperty("Authorization", "Bearer " + token);
            http.setRequestProperty("Content-Type", "audio/L16");
            http.setFixedLengthStreamingMode(audio.length);
            try (OutputStream out = http.getOutputStream()) {
                out.write(audio);
            }
            int status = http.getResponseCode();
            // Removed on the server: forget it, so the button goes back to the assistant until linked again.
            if (status == 401) {
                prefs(service).edit().remove("token").apply();
                toast(R.string.voice_unlinked);
                return "";
            }
            if (status != 200) throw new IOException("HTTP " + status);
            return clean(json(http).getString("text"));
        } finally {
            http.disconnect();
        }
    }

    static String endpoint(String url, String path) {
        return url.replaceAll("/+$", "") + path;
    }

    /** A POST to the voxcast server. Redirects are refused: they could carry a secret elsewhere. */
    static HttpURLConnection post(String url, String path) throws IOException {
        HttpURLConnection http = (HttpURLConnection) new URL(endpoint(url, path)).openConnection();
        http.setRequestMethod("POST");
        http.setConnectTimeout(5000);
        http.setReadTimeout(10000);
        http.setInstanceFollowRedirects(false);
        return http;
    }

    static JSONObject json(HttpURLConnection http) throws IOException, JSONException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (InputStream in = http.getInputStream()) {
            byte[] chunk = new byte[4096];
            for (int n; (n = in.read(chunk)) > 0; ) body.write(chunk, 0, n);
        }
        return new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
    }

    /** The model punctuates like a sentence; a search field wants none of the trailing marks. */
    static String clean(String text) {
        return text.trim().replaceAll("[\\s.!?…]+$", "");
    }

    private void type(String text) {
        // The service gets no events, so nothing expires its node cache; setting the info again empties it.
        service.setServiceInfo(service.getServiceInfo());
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root != null) {
            AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (field == null || !field.isEditable() || field.isPassword()) field = editable(root);
            if (field != null) {
                Bundle args = new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
                if (field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return;
            }
        }
        Uri search = Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(text));
        for (String app : SMARTTUBE) {
            try {
                service.startActivity(new Intent(Intent.ACTION_VIEW, search)
                        .setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (ActivityNotFoundException ignored) {
            }
        }
        toast(R.string.not_available);
    }

    private static AccessibilityNodeInfo editable(AccessibilityNodeInfo node) {
        if (node.isEditable() && !node.isPassword() && node.isVisibleToUser()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            AccessibilityNodeInfo found = child == null ? null : editable(child);
            if (found != null) return found;
        }
        return null;
    }

    private void toast(int message) {
        main.post(() -> Toast.makeText(service, message, Toast.LENGTH_SHORT).show());
    }
}
