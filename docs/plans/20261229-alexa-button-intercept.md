# Intercepter le bouton Alexa de la télécommande

Demande de Thomas dans `home/TODO.md#235` (29/12, 23h49).

## Problème

Le bouton micro envoie la touche `ALEXA` (télécommande BLE, HID). Elle est lue
sur `/dev/input/event5` (« Amazon Fire TV Remote »), comme les autres touches
(DPAD, BACK, App+...). Mais `com_amazon_devicecontrol` (natif, pid fixe, hors
Android normal) la lit au même niveau et déclenche directement
`com.amazon.intent.action.SEARCH` vers `com.amazon.vizzini`
(`amazon.speech.permission.SEND_DATA_TO_ALEXA`, protection `signature`) —
**avant** que l'InputReader standard d'Android ne la distribue aux services
d'accessibilité. C'est pourquoi `InputKeyService` (notre service, confirmé en
place et actif) ne voit jamais passer cette touche : vérifié deux fois, aucune
trace de elle dans ses logs ni dans `dumpsys input` côté app.

Cette protection `signature` est vérifiée par `system_server`, **indépendamment
du root** : avoir `uid=0` ne fait pas accepter un appel à une permission
`signature` par une appli non signée par Amazon. Remplacer `com.amazon.vizzini`
(piste de repli de Thomas) n'y changerait rien : il faudrait soit la clé privée
Amazon (hors de portée), soit patcher `system_server` lui-même (bien plus
risqué qu'utile, et un patch binaire disparaît comme le root à chaque reboot).

## Proposition : intercepter au niveau du périphérique, pas de l'appli

Prendre la touche **avant** qu'un lecteur Android (le nôtre ou celui
d'Amazon) ne la voie, directement sur le nœud noyau, avec le root :

1. Un petit démon root (natif ou Python) ouvre `/dev/input/event5` et pose
   `EVIOCGRAB` dessus : lui seul reçoit alors les événements de cette
   télécommande (DPAD, BACK, App+, ALEXA...), personne d'autre — ni Android,
   ni le démon Amazon.
2. Il recrée un périphérique virtuel avec `/dev/uinput` et **réinjecte telle
   quelle** chaque touche reçue, **sauf** `ALEXA` : celle-ci devient une touche
   libre que `InputKeyService` sait déjà traiter comme `app_keys`/dictée (pas
   besoin de modifier le launcher, juste sa config).
3. Démon à relancer après chaque reboot, comme le root lui-même : à brancher
   sur la même relance en un clic que #289 (root), pas une 3ᵉ procédure à part.

## Étapes

- [ ] Confirmer `EVIOCGRAB` sur `/dev/input/event5` bloque bien la touche côté
      Amazon (pas de `Received Key name: ALEXA` dans `logcat` pendant le grab),
      sans rien casser d'autre (DPAD, BACK, volume) — essai sur la TV, root actif.
- [ ] Écrire le démon (grab + passthrough + remap `ALEXA` → une touche libre),
      binaire statique comme `perfspill`, poussé dans `/data/local/tmp/`.
- [ ] Mapper la touche libre dans `app_keys` (config.xml du launcher ou son
      thème) vers l'action dictée déjà en place (#235).
- [ ] Documenter le lancement du démon à côté de celui du root (#289) et dans
      `docs/TROUBLESHOOTING.md`.

## Fichiers touchés

- Nouveau : démon de grab (dossier à définir, ex. `tools/keygrab/`).
- `launcher/app/src/main/res/values/config.xml` ou le thème (`app_keys`).
- `docs/TROUBLESHOOTING.md`, `launcher/FIRETV.md`.

## Risques

- `EVIOCGRAB` sur le mauvais nœud casse tous les boutons de la télécommande
  tant que le démon tourne : à essayer avec la télécommande d'une autre TV ou
  un plan de repli immédiat (`adb shell` toujours disponible pour tuer le
  démon).
- Démon qui plante sans relâcher le grab : plus aucune touche physique ne
  marche jusqu'à reboot ou `kill`.
- Dépend du root (#289) : pas de root, pas de démon.

## Vérification

Appui sur le bouton micro : plus de barre bleue Alexa, et `InputKeyService`
reçoit la touche (confirmé par son log ou par la dictée elle-même une fois
#235 câblé dessus). Tous les autres boutons inchangés (DPAD, BACK, volume,
App+, Amazon Music).
