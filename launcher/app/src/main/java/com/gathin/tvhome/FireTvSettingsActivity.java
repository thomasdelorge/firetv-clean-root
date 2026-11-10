package com.gathin.tvhome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Fire OS settings hub without the stock launcher or root: pages third-party launchers can open on Fire OS 8.
 */
public final class FireTvSettingsActivity extends Activity {
    private static final String FIRE_SETTINGS = "com.amazon.tv.settings.v2";

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_quick_settings);
        if (getResources().getBoolean(R.bool.rtl_menu_bar)) {
            View panel = findViewById(R.id.panel);
            android.widget.FrameLayout.LayoutParams position =
                    (android.widget.FrameLayout.LayoutParams) panel.getLayoutParams();
            position.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
            int inset = position.getMarginEnd();
            position.setMarginEnd(0);
            position.setMargins(inset, position.topMargin, 0, position.bottomMargin);
            panel.setLayoutParams(position);
        }
        findViewById(R.id.scrim).setOnClickListener(v -> finish());
        LinearLayout rows = findViewById(R.id.rows);
        addRow(rows, R.drawable.ic_wifi, R.string.quick_network, component(
                "com.amazon.tv.settings.v2.tv.network.NetworkActivity"));
        Intent bluetooth = SystemSettings.fireBluetoothIntent(this);
        if (bluetooth != null) addRow(rows, R.drawable.ic_settings, R.string.fire_bluetooth, bluetooth);
        Intent display = SystemSettings.fireDisplayAndSoundIntent(this);
        if (display != null) addRow(rows, R.drawable.ic_picture, R.string.fire_display_sound, display);
        addRow(rows, R.drawable.ic_settings, R.string.fire_my_fire_tv, component(
                "com.amazon.tv.settings.v2.tv.device.DeviceActivity"));
        addRow(rows, R.drawable.ic_apps, R.string.quick_apps, new Intent(
                "com.amazon.device.settings.action.APPLICATIONS").setPackage(FIRE_SETTINGS));
        addRow(rows, R.drawable.ic_home_settings, R.string.launcher_settings, new Intent(
                this, MainActivity.class).setAction(MainActivity.ACTION_LAUNCHER_SETTINGS));
        rows.getChildAt(0).requestFocus();
    }

    private static Intent component(String className) {
        return new Intent().setComponent(new ComponentName(FIRE_SETTINGS, className));
    }

    private void addRow(LinearLayout rows, int icon, int title, Intent target) {
        View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        row.findViewById(R.id.dot).setVisibility(View.GONE);
        row.findViewById(R.id.status).setVisibility(View.GONE);
        row.setOnClickListener(v -> {
            if (!PrivilegedStart.open(this, target)) {
                Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
            }
            finish();
        });
        rows.addView(row);
    }
}
