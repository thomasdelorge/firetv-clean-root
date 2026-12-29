package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Where {@link VoiceSearch} sends the recording; an empty token turns voice search off. Kept on the TV only, never
 * in the APK. The token normally comes from {@link VoicePairing}; the address can only be set here.
 * {@code adb shell am broadcast -a com.gathin.tvhome.VOICE -n com.gathin.tvhome/.VoiceConfig --es url https://… --es token …}
 */
public class VoiceConfig extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String url = intent.getStringExtra("url");
        String token = intent.getStringExtra("token");
        // A rejected address saves nothing: the new token must not go to the old server.
        if (url != null && !VoiceSearch.validServer(url)) {
            setResultData("rejected: url must be https://");
            return;
        }
        // A token belongs to the server that gave it: a new address drops the old one.
        if (url != null && !url.equals(VoiceSearch.prefs(context).getString("url", ""))) {
            VoiceSearch.prefs(context).edit().putString("url", url).remove("token").apply();
        }
        if (token != null) VoiceSearch.prefs(context).edit().putString("token", token).apply();
        setResultData("url=" + VoiceSearch.prefs(context).getString("url", "")
                + " token=" + (VoiceSearch.prefs(context).getString("token", "").isEmpty() ? "unset" : "set"));
    }
}
