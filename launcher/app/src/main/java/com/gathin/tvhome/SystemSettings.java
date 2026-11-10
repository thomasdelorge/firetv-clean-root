package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;

/** The standard settings intent, or, when nothing usable answers it, the first vendor settings entry
 *  from settings_fallback_components that is installed (Xiaomi China, TCL / FFALCON, Fire OS), else the
 *  AOSP TV settings app's main screen where it is installed. */
final class SystemSettings {
    private SystemSettings() {}

    private static final String FIRE_SETTINGS_PKG = "com.amazon.tv.settings.v2";
    private static final String FIRE_LAUNCHER_PKG = "com.amazon.tv.launcher";
    private static final String FIRE_SHOW_HUD = "com.amazon.device.settings.action.SHOW_HUD";
    private static final ComponentName FIRE_MAIN_SETTINGS = new ComponentName(
            FIRE_LAUNCHER_PKG, "com.amazon.tv.launcher.ui.MainSettingsActivity");

    static Intent intent(Context context, String action) {
        PackageManager pm = context.getPackageManager();
        if (Settings.ACTION_WIFI_SETTINGS.equals(action)
                || Settings.ACTION_WIRELESS_SETTINGS.equals(action)) {
            Intent fireNetwork = new Intent().setComponent(new ComponentName(
                    FIRE_SETTINGS_PKG, "com.amazon.tv.settings.v2.tv.network.NetworkActivity"));
            if (pm.resolveActivity(fireNetwork, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                return fireNetwork;
            }
        }
        if (Settings.ACTION_SETTINGS.equals(action) && hasFireSettings(context)) {
            return new Intent(context, FireTvSettingsActivity.class);
        }
        Intent standard = new Intent(action);
        ResolveInfo resolved = pm.resolveActivity(standard, PackageManager.MATCH_DEFAULT_ONLY);
        // Fire OS resolves the standard actions to a CTS compliance stub that opens nothing;
        // treat it as missing so the vendor fallback runs.
        if (resolved != null && !resolved.activityInfo.name.contains("CTSDummy")) return standard;
        Intent vendor = vendorIntent(context);
        if (vendor != null) return vendor;
        // Some firmware ships the AOSP TV settings app with no filter for the standard actions (HY300 Pro+
        // projector, rk3566, Android 14): open its main screen directly. Not a vendor entry, so the Settings
        // menu's "Native settings" row stays as it was.
        Intent aosp = new Intent().setComponent(AOSP_TV_SETTINGS);
        try {
            pm.getPackageInfo(AOSP_TV_SETTINGS.getPackageName(), 0);
            return aosp;
        } catch (PackageManager.NameNotFoundException e) {
            return standard;
        }
    }

    private static final ComponentName AOSP_TV_SETTINGS =
            new ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings");

    /** The first vendor settings entry from settings_fallback_components that is installed, or null
     *  when none is. China-market firmware keeps pages the AOSP TV settings has no row for -
     *  Xiaomi's Account & Security, where the ADB switch lives - in the vendor's own settings app;
     *  MainActivity's Settings menu offers it as "Native settings" while one is installed. */
    static Intent vendorIntent(Context context) {
        PackageManager pm = context.getPackageManager();
        for (String value : context.getResources().getStringArray(R.array.settings_fallback_components)) {
            ComponentName component = ComponentName.unflattenFromString(value);
            if (component == null) continue;
            if (blockedFireSettingsComponent(component)) continue;
            // Explicit resolveActivity() always succeeds, so check the package exists instead.
            try {
                pm.getPackageInfo(component.getPackageName(), 0);
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            return new Intent().setComponent(component);
        }
        return null;
    }

    private static boolean blockedFireSettingsComponent(ComponentName component) {
        if (!FIRE_SETTINGS_PKG.equals(component.getPackageName())) return false;
        String cls = component.getClassName();
        return cls.endsWith(".hud.HudActivity")
                || cls.contains("DisplayAndSounds")
                || cls.contains("PreferencesActivity");
    }

    /** Full Fire settings grid; MainSettings when the stock launcher package is enabled, else SHOW_HUD. */
    static Intent fireFullSettingsIntent(Context context) {
        PackageManager pm = context.getPackageManager();
        if (isPackageEnabledForUser(context, FIRE_LAUNCHER_PKG)) {
            Intent mainSettings = new Intent("amazon.intent.action.MAINSETTINGS")
                    .setPackage(FIRE_LAUNCHER_PKG);
            if (pm.resolveActivity(mainSettings, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                return mainSettings;
            }
            Intent explicit = new Intent().setComponent(FIRE_MAIN_SETTINGS);
            if (pm.resolveActivity(explicit, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                return explicit;
            }
        }
        Intent hud = new Intent(FIRE_SHOW_HUD).setPackage(FIRE_SETTINGS_PKG);
        if (pm.resolveActivity(hud, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            return hud;
        }
        return null;
    }

    /** Picture, sound and mirroring toggles. Needs LAUNCHER_SETTINGS unless started via su. */
    static Intent fireDisplayAndSoundIntent(Context context) {
        if (!hasFireSettings(context)) return null;
        return new Intent().setComponent(new ComponentName(FIRE_SETTINGS_PKG,
                "com.amazon.tv.settings.v2.tv.display_sounds.DisplayAndSoundsActivity"));
    }

    static Intent fireBluetoothIntent(Context context) {
        Intent i = new Intent().setComponent(new ComponentName(FIRE_SETTINGS_PKG,
                "com.amazon.tv.settings.v2.tv.controllers_bluetooth_devices.ControllersAndBluetoothActivity"));
        return context.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY) != null ? i : null;
    }

    /** HUD mirroring tile: connect instructions (cast.sink), not Display & Sound settings. */
    static Intent fireMirroringIntent(Context context) {
        return new Intent().setComponent(new ComponentName(
                "com.amazon.cast.sink", "com.amazon.cast.sink.DisplayMirroringSinkActivity"));
    }

    private static boolean isPackageEnabledForUser(Context context, String packageName) {
        try {
            return context.getPackageManager().getApplicationInfo(packageName, 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static boolean isFireTv(Context context) {
        return hasFireSettings(context);
    }

    private static boolean hasFireSettings(Context context) {
        try {
            context.getPackageManager().getPackageInfo(FIRE_SETTINGS_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** The TV's App info page for pkg, or null where the firmware has none (CVTE's settings app, #1202). */
    static Intent appInfo(Context context, String pkg) {
        Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        return context.getPackageManager().resolveActivity(info, PackageManager.MATCH_DEFAULT_ONLY) != null ? info : null;
    }

    /**
     * The TV's display or picture settings. On Xiaomi sets, the AOSP DISPLAY_SETTINGS action resolves to
     * an empty stub in DroidTvSettings; prefer Xiaomi's own PictureActivity where installed.
     */
    static Intent displayIntent(Context context) {
        if (hasFireSettings(context)) {
            Intent display = fireDisplayAndSoundIntent(context);
            if (display != null) return display;
            return new Intent().setComponent(new ComponentName(FIRE_SETTINGS_PKG,
                    "com.amazon.tv.settings.v2.tv.device.DeviceActivity"));
        }
        ComponentName xiaomi = new ComponentName("com.android.tv.settings",
                "com.xiaomi.mitv.settings.picture.PictureActivity");
        if (context.getPackageManager().resolveActivity(new Intent().setComponent(xiaomi), 0) != null) {
            return new Intent().setComponent(xiaomi);
        }
        return intent(context, Settings.ACTION_DISPLAY_SETTINGS);
    }
}
