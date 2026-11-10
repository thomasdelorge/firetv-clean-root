package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.util.concurrent.TimeUnit;

/** Fire OS: several settings activities reject third-party callers; GhostLock su is volatile after reboot. */
final class PrivilegedStart {
    private static final String[] SU_CANDIDATES = {"/data/local/tmp/su", "/data/local/tmp/gl/su"};

    private PrivilegedStart() {}

    static boolean hasSu() {
        for (String path : SU_CANDIDATES) {
            if (new File(path).canExecute()) return true;
        }
        return false;
    }

    static boolean open(Context context, Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException denied) {
            return startViaSu(intent);
        }
    }

    private static boolean startViaSu(Intent intent) {
        String command = amStartCommand(intent);
        if (command == null) return false;
        for (String path : SU_CANDIDATES) {
            File su = new File(path);
            if (!su.canExecute()) continue;
            try {
                Process process = new ProcessBuilder(su.getAbsolutePath(), "-c", command)
                        .redirectErrorStream(true)
                        .start();
                if (!process.waitFor(8, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    continue;
                }
                if (process.exitValue() == 0) return true;
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private static String amStartCommand(Intent intent) {
        if (intent.getComponent() != null) {
            return "am start -n " + intent.getComponent().flattenToShortString();
        }
        if (intent.getAction() == null) return null;
        StringBuilder cmd = new StringBuilder("am start -a ").append(intent.getAction());
        if (intent.getPackage() != null) cmd.append(' ').append(intent.getPackage());
        return cmd.toString();
    }
}
