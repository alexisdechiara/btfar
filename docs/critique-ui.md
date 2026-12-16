# Critique UI/UX de BT Far, et corrections

Établie à partir du code et des captures de la version `d26bc60`, sur le modèle des apps système de Pixel.

## Ce qui bloque l'utilisateur

| # | Problème | Correction |
|---|---|---|
| 1 | **Rien ne guide le premier lancement.** Les autorisations sont dans « Réglages », le casque dans « Casque », l'interrupteur dans « En direct ». Sans casque choisi, la surveillance affiche juste une erreur. | L'accueil affiche ce qui manque, dans l'ordre, avec le bouton pour le faire. |
| 2 | **L'appareil audio n'est pas trouvé automatiquement.** Le casque s'annonce « LE_INZONE H9 II » en BLE et « INZONE H9 II » en audio ; l'app exige deux noms identiques. | Comparaison sans le préfixe « LE_ » / « LE- », testée. |
| 3 | **Les erreurs sont des impasses.** « Bluetooth désactivé », « Aucun casque choisi », « Permission manquante » : du texte sans bouton. | Chaque erreur propose l'action qui la résout. |
| 4 | **« Effacer » vide l'historique sans confirmation.** | Demande de confirmation. |
| 5 | **La pause n'existe que dans la notification.** L'app sait reprendre, mais pas mettre en pause. | « Pause 1 h » et « Arrêter » à côté l'un de l'autre sur l'accueil. |

## Ce qui est difficile à comprendre

| # | Problème | Correction |
|---|---|---|
| 6 | **Vocabulaire de développeur** : FAR, NEAR, dBm, RSSI, MAC, « Déconnexion au FAR, reconnexion au NEAR ». | « Loin » et « Proche », une distance approximative d'abord ; les dBm passent en détail. |
| 7 | **Le radar ment.** Le point est toujours dessiné en haut à droite : l'app connaît une distance, pas une direction. | Une jauge linéaire de proximité, avec les vraies zones. |
| 8 | **La même information est répétée quatre fois** (moyenne, dernière mesure, « Proche », « État : NEAR »). | Un titre, une distance, une jauge. |
| 9 | **Deux adresses de casque à comprendre** (BLE et « classique »), présentées à égalité. | Une seule étape « Ajouter un appareil » ; l'appareil à commander se remplit seul et reste modifiable. |
| 10 | **Quatre onglets qui mélangent usage et configuration.** | Trois sections : Analyse, Déconnexion, Réglages. |
| 10 bis | **Un seul casque, une seule limite.** Le seuil de retour est caché dans les réglages avancés. | Plusieurs appareils, chacun avec ses deux limites sur un même curseur, en mètres estimés ou en dBm. |
| 11 | **Le démarrage du scan s'affiche comme une erreur.** | Un indicateur de chargement. |

## Ce qui ne fait pas natif

| # | Problème | Correction |
|---|---|---|
| 12 | Icône Bluetooth générique du système, pour l'app, la tuile et la notification. | Icône adaptative, avec version monochrome pour les icônes à thème. |
| 13 | Icônes inadaptées : une clé à molette pour « Casque », une épingle de carte pour « En direct ». | Material Symbols arrondis, pleins quand l'onglet est actif. |
| 14 | Aucune barre de titre ; des cartes grises identiques, sans hiérarchie. | Grands titres qui se replient, listes segmentées comme dans les Paramètres Android. |
| 15 | Vert, orange et rouge figés, sans lien avec les couleurs du fond d'écran. | Uniquement les couleurs dynamiques du thème ; l'état est aussi écrit, jamais porté par la couleur seule. |
| 16 | Écran blanc au lancement en mode sombre (thème clair forcé). | Thème de démarrage clair ou sombre. |
| 17 | Curseurs couverts de dizaines de points, donc illisibles. | Curseurs continus, avec la valeur affichée. |
| 18 | Transitions sèches entre les onglets. | Animations à ressort de Material 3 Expressive. |
| 19 | Historique : une liste de textes, tous au même niveau. | Regroupé par jour, avec une icône par type d'événement. |

## Trouvé en refaisant l'app

- Avec MacroDroid et « seulement quand le casque est connecté », la mesure s'arrêtait juste après la déconnexion : le
  retour n'était jamais détecté. Corrigé.
- À chaque ouverture de l'app, la notification revenait à « Démarrage… » et pouvait y rester. Corrigé.
