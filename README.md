# Portée

App Android (Kotlin, Jetpack Compose, Material 3 Expressive, Android 12 et plus) qui estime la distance
d'appareils Bluetooth, les déconnecte quand ils s'éloignent et les reconnecte quand ils reviennent.
Anciennement « BT Far » : l'identifiant `com.alexis.btfar` et les broadcasts n'ont pas changé.

## Aperçu

| Analyse | Déconnexion | Un appareil | Réglages |
|---|---|---|---|
| ![](docs/analyse.png) | ![](docs/deconnexion.png) | ![](docs/appareil.png) | ![](docs/reglages.png) |

## Les trois sections

- **Analyse** : distance de chaque appareil, position entre ses deux limites, signal des 60 dernières secondes,
  activité récente et historique complet. Lancer, mettre en pause une heure, arrêter.
- **Déconnexion** : les appareils surveillés et la méthode utilisée (Shizuku, MacroDroid, root ou aucune), avec un
  guide pas à pas. Chaque appareil a ses propres limites, ses actions, son calibrage et un essai sans bouger.
- **Réglages** : autorisations, mètres ou dBm, type de lieu, économie de batterie, relance au démarrage, tuile des
  réglages rapides, réactivité.

## Distance : mètres ou dBm

Le Bluetooth ne mesure pas une distance, seulement la force du signal reçu (en dBm). Les mètres affichés sont une
estimation : `10 ^ ((signal à 1 m - signal) / (10 × n))`, où `n` dépend du type de lieu (2,0 dégagé, 2,5 maison,
3,2 murs épais). Un corps ou un mur suffit à la fausser. Le calibrage (10 s à 1 m, puis 10 s à l'endroit où
l'appareil doit se déconnecter) l'affine. Les limites sont enregistrées et comparées en dBm : changer d'unité ou de
type de lieu ne modifie pas le déclenchement.

## Règles

- Moyenne glissante sur les 5 dernières mesures.
- Départ : moyenne sous la limite « loin » (défaut -85 dBm) pendant 10 s, ou aucun signal reçu pendant 10 s.
- Retour : moyenne au-dessus de la limite « proche » (défaut -75 dBm), seulement après un départ.
- Un départ au plus toutes les 60 s par appareil.
- Avec « Seulement si l'appareil est connecté », la mesure continue après un départ pour détecter le retour.

Les délais et la moyenne se règlent dans Réglages > Réactivité.

## Méthodes de déconnexion

Android n'offre pas d'API publique pour déconnecter un appareil Bluetooth.

- **Shizuku** : `BluetoothDevice.disconnect()` / `connect()` sont appelés par réflexion dans un processus lancé par
  Shizuku, qui détient `BLUETOOTH_PRIVILEGED`. Shizuku est à relancer après chaque redémarrage du téléphone.
- **Root** : le même code, lancé par `su -c "app_process ... RootMain"`.
- **MacroDroid** (ou Tasker, Automate...) : l'app envoie seulement les broadcasts.

Les broadcasts implicites `com.alexis.btfar.FAR` et `com.alexis.btfar.NEAR` partent dans tous les cas, avec les extras
`name`, `address`, `rssi`, `threshold` et `simulated`.

## Build

JDK 21 et SDK Android 37.0.

```bash
./gradlew testDebugUnitTest assembleDebug   # APK : app/build/outputs/apk/debug/
```

Les tests comprennent des captures de chaque écran (Robolectric + Roborazzi), écrites dans
`app/build/outputs/roborazzi/`. Sur une machine sans accès à Maven Central pour Robolectric, déposer les jars
`android-all-instrumented` dans un dossier et le désigner par `ROBOLECTRIC_DEPS_DIR`.

La critique qui a guidé la refonte de l'interface est dans [docs/critique-ui.md](docs/critique-ui.md).

## Si un appareil n'apparaît pas

Seuls les appareils qui émettent en Bluetooth LE peuvent être mesurés, et certains cessent d'émettre une fois
connectés. Vérifier avec nRF Connect. Si besoin, retirer `neverForLocation` du manifeste et ajouter
`ACCESS_FINE_LOCATION`.

Icônes : Material Symbols (Google, licence Apache 2.0).
