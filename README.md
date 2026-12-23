# dBémol

App Android (Kotlin, Jetpack Compose, Material 3 Expressive, Android 12 et plus) qui estime la distance
d'appareils Bluetooth, les déconnecte quand ils s'éloignent et les reconnecte quand ils reviennent.
Le nom cache « dBm », l'unité du signal, dans « bémol ». Anciennement « BT Far », puis « Portée » : l'identifiant `com.alexis.btfar` et les broadcasts n'ont pas changé.

## Aperçu

| Distance (cercles) | Distance (arcs) | Affichage | Appareils | Un appareil | Réglages |
|---|---|---|---|---|---|
| ![](docs/distance.png) | ![](docs/arcs.png) | ![](docs/affichage.png) | ![](docs/appareils.png) | ![](docs/appareil.png) | ![](docs/reglages.png) |

## Les trois sections

- **Distance** : distance de chaque appareil, sa place entre ses limites, signal des 60 dernières secondes,
  activité récente et historique complet. Lancer, mettre en pause une heure, arrêter.
- **Appareils** : les appareils surveillés et la méthode utilisée (Android, Shizuku, MacroDroid, root ou aucune), avec un
  guide pas à pas. Chaque appareil a ses propres limites, ses actions, son calibrage et un essai sans bouger.
- **Réglages** : autorisations, mètres ou dBm, type de lieu, thème auto, clair ou sombre, affichage, économie de batterie, relance au démarrage, tuile des
  réglages rapides, lissage et délais.

## Affichage de la distance

Quatre formes, chacune avec ses propres réglages et un aperçu en direct (icône en haut de **Distance**) :

- **Cercles** : le téléphone au centre, l'appareil s'en éloigne.
- **Arcs** : comme un radar de recul, l'arc où se trouve l'appareil s'allume.
- **Cadran** : un demi-cercle parcouru par l'appareil.
- **Ligne** : la même chose, à plat.

Réglables : taille, nombre de cercles ou d'arcs, épaisseur, espacement, ouverture, trait plein, en tirets ou en points,
extrémités, partie colorée, largeur des zones, couleurs, repère, trajet et légende. L'app et son icône prennent les
couleurs choisies sur le téléphone.

## Distance : mètres ou dBm

Le Bluetooth ne mesure pas une distance, seulement la force du signal reçu (en dBm). Les mètres affichés sont une
estimation : `10 ^ ((signal à 1 m - signal) / (10 × n))`, où `n` dépend du type de lieu (2,0 dégagé, 2,5 maison,
3,2 murs épais). Un corps ou un mur suffit à la fausser. Le calibrage (10 s à 1 m, puis 10 s à l'endroit où
l'appareil doit se déconnecter) l'affine. Les limites sont enregistrées et comparées en dBm : changer d'unité ou de
type de lieu ne modifie pas le déclenchement.

## Règles

- Lissage : médiane des 3 dernières secondes, qui écarte les trous de signal, puis filtre de Kalman, qui suit les
  déplacements.
- Départ : signal sous la limite « loin » (défaut -85 dBm) pendant environ 10 s. Chaque seconde compte selon l'écart à
  la limite : 8 s si l'appareil est nettement trop loin, plus longtemps s'il est juste à la limite.
- Un appareil muet pendant 20 s n'est considéré parti que si son signal faiblissait déjà.
- Retour : signal au-dessus de la limite « proche » (défaut -75 dBm) pendant quelques secondes, après un départ.
- Rien n'est décidé avant trois mesures de suite, au démarrage comme après un silence.
- Un départ au plus toutes les 60 s par appareil. Si l'appareil reste connecté, la déconnexion est retentée.
- Un appareil reconnecté à la main alors qu'il est loin est laissé tranquille jusqu'à son retour (réglable).
- Après un départ, la mesure ralentit tant que l'appareil n'approche pas de sa limite de retour (réglable).
- L'app prévient quand la limite de retour dépasse le meilleur signal mesuré, et en propose une autre.
- Avec « Seulement si l'appareil est connecté », la mesure continue après un départ pour détecter le retour.

Les délais et le lissage se règlent dans Réglages > Réactivité. Le lissage peut être renforcé (« Fort ») ou coupé
(« Aucun ») : moyenne des 5 dernières mesures et délais fixes.

Sur 10 h simulées, avec un appareil immobile 4 dB au-dessus de la limite (`SmoothingTest`) :

| Lissage | Fausses coupures, écran éteint (1 mesure/s) | Écran allumé (3 mesures/s) | Délai de départ |
|---|---|---|---|
| Aucun | 50 | 15 | 17 à 18 s |
| Normal | 4 | 0 | 18 s |
| Fort | 1 | 0 | 23 à 24 s |

## Méthodes de déconnexion

- **Android** (Android 17 et plus, recommandé) : `BluetoothDevice.disconnect()` / `connect()` sont publiques pour une app
  associée à l'appareil (Companion Device Manager). Une fenêtre système à accepter une fois par appareil ; rien à
  installer, et l'autorisation survit aux redémarrages. Choisie d'office, elle remplace Shizuku, qui n'est plus proposé.

Avant Android 17, aucune API publique ne le permet :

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
