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

## Recherche vocale (voxcast)

Maintenir le bouton micro, parler, relâcher : le texte va dans le champ de recherche au premier plan, sinon dans une
recherche SmartTube. Tant que ce n'est pas configuré, le bouton reste à Alexa. Il faut `InputKeyService` actif
(`INPUT_KEY_SERVICE=1 build-and-install.sh`), puis, à refaire après une désinstallation :

```bash
adb shell pm grant com.gathin.tvhome android.permission.RECORD_AUDIO
adb shell am broadcast -a com.gathin.tvhome.VOICE -n com.gathin.tvhome/.VoiceConfig \
  --es url https://<serveur voxcast>
```

Puis, sur la TV : réglages du launcher → « Recherche vocale ». Elle affiche une adresse et un code ; valide le code sur
cette page (connecté à `voxcast`). La TV reçoit son propre jeton, retirable dans « Mon compte » ; une fois retiré, le
bouton revient à Alexa jusqu'à une nouvelle liaison.

Couper (les guillemets doubles puis simples sont voulus, `adb shell` mange une valeur vide) :
`adb shell am broadcast -a com.gathin.tvhome.VOICE -n com.gathin.tvhome/.VoiceConfig --es token "''"`.

## Paramètres après un reboot

GhostLock est en mémoire : au cold boot, `su` disparaît jusqu’à relance de `preload` / `ghostlock_root` (voir `docs/TROUBLESHOOTING.md` §2). Le launcher ne peut pas regagner les permissions Amazon sans ça.

| Root actif | Paramètres (bouton) | Image / partage d’écran |
|---|---|---|
| Oui | Grille Fire complète | Oui (`DISPLAY_AND_SOUNDS`) |
| Non | Réseau, Ma Fire TV, applis | Non (message dans le menu) |

Themes/add-ons: use cleanyourtv `tools/theme.sh` and `addons/` like on Google TV.

## Touches App+ et Amazon Music

`app_keys` et `InputKeyService` ne reçoivent pas ces touches. Fire OS les lance dans `GenericAppAdapterManager` avant le filtre d'accessibilité : le journal dit `not in filter key list`, puis ouvre l'appli depuis uid 1000. Laisser le service actif ne change pas ces boutons et peut bloquer la répétition du volume.

Télécommande Kumquat (`0171:0427`), layout `Vendor_0171_Product_0427.kl` :

| Touche | Code | Tag | Cible |
|---|---|---|---|
| App+ | `KEYCODE_APP_3` (295), scan 746 | `apps` | `org.jellyfin.androidtv` / `.ui.startup.StartupActivity` |
| Amazon Music | `KEYCODE_APP_4` (299), scan 747 | `amazonmusic` | `com.spotify.tv.android` / `.SpotifyTVActivity` |

Le mapping est `/data/system/GenericAppAdapterPartnerAppConfigSharedPrefs`, pas le lanceur. Seules les entrées `apps` et `amazonmusic` changent : `package` plus un `intent_uri` `amzns://apps/android?p=<package>#Intent;S.intentToFwd=...component=...;end`, comme la touche YouTube. Netflix (`APP_1`) et Prime Video (`APP_2`) restent tels quels.

L'écriture demande root une fois. Le fichier reste après reboot. Ne pas laisser de copie `.bak` à côté : un `system_server` tué restaure ce voisin et annule le changement. Relancer `system_server` pour qu'il relise le fichier. Une synchro Amazon du pref peut remettre les anciennes cibles.

## Versions et mise à jour

Le lanceur cherche une version plus récente dans les releases GitHub, une fois par jour, et propose de l'installer. Android n'accepte que la même clé de signature.

Publier : augmenter `versionCode` et `versionName` (`app/build.gradle`), pousser, puis le tag signé `vX.Y.Z`. La CI signe avec les secrets `SIGNING_KEYSTORE_B64` et `SIGNING_KEYSTORE_PASSWORD` et publie `launcher.apk`.
