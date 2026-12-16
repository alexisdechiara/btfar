# BT Far

App Android (Kotlin, Jetpack Compose, minSdk 31) : un service au premier plan scanne en BLE (low-latency)
un casque identifié par son adresse MAC et envoie deux broadcasts d'intent selon la distance estimée (RSSI).

## Aperçu

| En direct | Casque (Shizuku) | MacroDroid | Réglages |
|---|---|---|---|
| ![](docs/1-live.png) | ![](docs/2-headset-shizuku.png) | ![](docs/3-headset-macrodroid.png) | ![](docs/5-settings.png) |

## Fonctions

- **En direct** : radar de proximité (zones NEAR / entre-deux / FAR), distance approximative, graphique des
  60 dernières secondes avec les seuils, dernier événement.
- **Casque** : choix du casque dans la liste des appareils BLE proches (plus de MAC à taper), appareil audio à
  déconnecter pris parmi les appairés (trouvé automatiquement s'il porte le même nom), méthode de déconnexion
  (Aucune, Shizuku, Root, MacroDroid) avec guide pas à pas, boutons « Simuler FAR / NEAR ».
- **Historique** : FAR, NEAR, déconnexions et pauses (200 dernières lignes).
- **Réglages** : seuil et calibrage en deux mesures, scan seulement quand le casque est connecté (économie de
  batterie), relance au démarrage du téléphone, tuile des réglages rapides, réglages avancés (délai, anti-rebond,
  fenêtre de moyenne, écart NEAR, délai de perte du signal).
- **Notification** : « Pause 1 h » / « Reprendre » et « Arrêter » ; alerte si Shizuku n'est pas prêt.

## Règles

- Moyenne glissante du RSSI sur les 5 dernières mesures (réglable).
- Moyenne sous le seuil (défaut -85 dBm) pendant 10 s : broadcast `com.alexis.btfar.FAR`.
- Moyenne au-dessus de seuil + 10 dB (défaut -75 dBm), uniquement après un FAR : broadcast `com.alexis.btfar.NEAR`.
- Anti-rebond : un FAR au plus toutes les 60 s (la condition reste en attente si le délai n'est pas écoulé).
- Aucun paquet reçu pendant 10 s = casque hors de portée = compte comme « sous le seuil ».
- Les broadcasts portent les extras `rssi` et `threshold` (Int). Ils sont implicites : un récepteur
  enregistré dynamiquement (Tasker, MacroDroid, Automate...) les reçoit.

## Déconnexion du casque (Shizuku, optionnel)

Android n'offre pas d'API publique pour déconnecter un casque Bluetooth. Avec l'interrupteur
« Déconnecter le casque (Shizuku) », l'app déconnecte le casque au FAR et le reconnecte au NEAR
(`BluetoothDevice.disconnect()` / `connect()`, appelés par réflexion dans un processus lancé par Shizuku,
qui détient `BLUETOOTH_PRIVILEGED`). Prérequis : installer Shizuku, le démarrer (débogage sans fil, à refaire
après chaque redémarrage) puis autoriser l'app. Si l'adresse Bluetooth classique du casque diffère de son
adresse BLE, la renseigner dans le champ « MAC à déconnecter ». Le résultat de la dernière action s'affiche
à l'écran. Les broadcasts FAR/NEAR sont envoyés dans tous les cas.

### Méthode root

Le choix « Root » exécute le même code via `su -c "app_process ... RootMain"` : il faut un appareil rooté
(Magisk, KernelSU...) et accepter la demande root au premier envoi. L'écran propose au choix : Aucune,
Shizuku ou Root.

## Utilisation

1. Saisir l'adresse MAC (`AA:BB:CC:DD:EE:FF`) puis **Enregistrer**.
2. Régler le seuil, activer l'interrupteur, accepter Bluetooth / notifications / exemption batterie.

## Build

```bash
./gradlew testDebugUnitTest assembleDebug   # APK : app/build/outputs/apk/debug/
```

Les tests unitaires comprennent des captures d'écran (Robolectric + Roborazzi), écrites dans
`app/build/outputs/roborazzi/`. Sur une machine sans accès à Maven Central pour Robolectric, déposer les jars
`android-all-instrumented` dans un dossier et le désigner par `ROBOLECTRIC_DEPS_DIR`.

La logique (`ProximityEngine`) ne dépend pas d'Android et est couverte par des tests unitaires.

## Si rien ne s'affiche

Un casque Bluetooth classique n'émet souvent plus de publicité BLE une fois connecté, et peut utiliser une
adresse BLE aléatoire différente de son adresse « classique ». Vérifier d'abord avec nRF Connect quelle
adresse est visible. Si besoin, retirer `neverForLocation` du manifeste et ajouter `ACCESS_FINE_LOCATION`.
