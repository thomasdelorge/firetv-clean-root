# Fire TV (AFTKRT / karat) launcher build notes

Upstream launcher is synced from [cleanyourtv](https://github.com/Gathin23/cleanyourtv) `launcher/`.
Fire-specific defaults live in `app/src/main/res/values/config.xml` and these code touches:

- `FireTvSettingsActivity` — **Paramètres** sans root : réseau, Bluetooth, partage d’écran, Ma Fire TV, applis (+ entrée HUD complète seulement si `su` présent). Pilule cast à gauche du Wi-Fi (`show_mirroring_pill`). Garder les paquets cast de la liste debloat **activés** pour le mirroring.
- `AndroidManifest.xml` — `<package android:name="com.amazon.tv.settings.v2" />` in `<queries>`.
- `MainActivity.java` — SSID pill shows `HOME WIFI` on Amazon devices.
- `config.xml` — `dock_apps` starts with `com.amazon.firebat`; `show_inputs_pill` false; empty `live_tv_package`.

Build and install (signatures differ from older `cleanyourtv-release.apk`; root required on Fire OS):

```bash
./gradlew assembleRelease
adb push app/build/outputs/apk/release/app-release.apk /data/local/tmp/cy.apk
adb shell '/data/local/tmp/su -c "pm uninstall --user 0 com.gathin.tvhome; pm install /data/local/tmp/cy.apk"'
adb shell '/data/local/tmp/su -c "pm grant com.gathin.tvhome android.permission.ACCESS_FINE_LOCATION"'
adb shell '/data/local/tmp/su -c "cmd package set-home-activity --user 0 com.gathin.tvhome/.MainActivity"'
```

## Paramètres après un reboot

GhostLock est en mémoire : au cold boot, `su` disparaît jusqu’à relance de `preload` / `ghostlock_root` (voir `docs/TROUBLESHOOTING.md` §2). Le launcher ne peut pas regagner les permissions Amazon sans ça.

| Root actif | Paramètres (bouton) | Image / partage d’écran |
|---|---|---|
| Oui | Grille Fire complète | Oui (`DISPLAY_AND_SOUNDS`) |
| Non | Réseau, Ma Fire TV, applis | Non (message dans le menu) |

Themes/add-ons: use cleanyourtv `tools/theme.sh` and `addons/` like on Google TV.
