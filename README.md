# Athanor

> L'athanor était le four des alchimistes : il s'alimentait seul et gardait une chaleur constante.

Appli Android pour piloter un poêle à granulés MCZ, à la place d'[Easy Connect](https://play.google.com/store/apps/details?id=com.micronovasrl.ninamcz).
Elle est née du reverse engineering d'Easy Connect : même compte, même serveur, mais une appli entièrement réécrite.

<p>
  <img src="docs/accueil.png" width="24%" alt="Écran principal : poêle en marche, température voulue, interrupteur">
  <img src="docs/programmes.png" width="24%" alt="Programmes : 16° la nuit, 18° le jour">
  <img src="docs/horloge.png" width="24%" alt="Choix de l'heure sur une horloge">
  <img src="docs/alarme.png" width="24%" alt="Alarme A05 expliquée, avec les étapes à suivre">
</p>
<p>
  <img src="docs/refroidissement.png" width="24%" alt="Poêle qui refroidit : allumage verrouillé, 7 minutes restantes">
  <img src="docs/reglages-poele.png" width="24%" alt="Puissance, ventilation et Eco Stop">
  <img src="docs/sombre.png" width="24%" alt="Écran principal en thème sombre">
</p>

> [!WARNING]
> Projet personnel, sans lien avec MCZ ni Micronova, et sans garantie. Conçu pour un seul modèle, le **MCZ Minta Air 8 S1**.
> Les commandes ont été testées sur un faux serveur, pas encore sur le vrai poêle.
> L'appli ne remplace ni la notice, ni l'entretien, ni les sécurités du poêle.

## Ce qui change par rapport à Easy Connect

**Programmation**
- Une température par période, par exemple 16° de 22 h à 7 h puis 18° de 7 h à 22 h. Easy Connect ne règle que les horaires.
- Des programmes qui portent un nom et peuvent passer minuit, avec une vue de la semaine.
- Les heures se choisissent sur une horloge, au toucher ou en glissant.

**Alarmes**
- La cause et les étapes à suivre s'affichent en clair, au lieu d'un simple code comme « A02 ».
- Une notification Android prévient quand le poêle se met en alarme.

**Sécurité**
- L'allumage est impossible tant que le poêle est en alarme.
- Après une alarme, il faut confirmer que le brasier est vidé avant de rallumer : des granulés non brûlés peuvent exploser.
- Après un arrêt, l'allumage reste verrouillé le temps du refroidissement, avec un décompte. Le poêle ne donne pas la durée :
  elle est estimée à 10 minutes d'après la notice, et l'allumage revient quand il se déclare éteint.
- Quand la commande est bloquée, l'interrupteur laisse place à un cadenas et à la raison du blocage.
- L'appli prévient si le poêle ne réagit pas à une commande de marche ou d'arrêt.

<img src="docs/etats.png" width="60%" alt="États du bouton, en clair et en sombre : allumé, refroidissement avec décompte, éteint, allumage bloqué, commande indisponible">

**Confort**
- Les barres d'Android restent visibles : l'appli ne s'ouvre plus en plein écran.
- Thème clair ou sombre selon le réglage du téléphone, grandes polices et lecteurs d'écran pris en charge.
- L'appli signale une horloge de poêle décalée, et la remet à l'heure en un appui.

La puissance, la ventilation, Eco Stop et son délai restent réglables sur l'écran principal. Ils sont masqués pendant une alarme.

## Limites

- Le poêle retient les horaires, mais pas les températures : c'est le téléphone qui les envoie, même appli fermée. S'il est
  éteint ou sans connexion, le poêle garde la dernière température reçue, et l'appli se rattrape à son retour.
- Le poêle accepte 6 programmes, par pas de 10 minutes. Une période qui passe minuit en occupe 2.
- En arrière-plan, le poêle est vérifié toutes les 15 minutes environ : une alarme peut donc être signalée avec ce retard.
- Les horaires suivent l'heure de Paris, même si le téléphone est à l'étranger.

## Installer

Il faut Android 12 ou plus, et un compte Easy Connect auquel le poêle est déjà associé.

1. Sur le téléphone, ouvrir la [dernière release](../../releases/latest) et télécharger le fichier `.apk`.
2. Ouvrir le fichier. Android demande d'autoriser le navigateur à installer des applis inconnues : accepter, puis revenir en arrière.
3. Sur un Samsung, si l'installation est refusée, désactiver le temps de l'installation
   *Paramètres > Sécurité et confidentialité > Bloqueur automatique*.
4. Ouvrir l'appli et se connecter avec l'e-mail et le mot de passe Easy Connect. Ils restent sur le téléphone, chiffrés, et ne sont
   envoyés qu'au serveur de MCZ.
5. Accepter les **notifications**, pour être prévenu des alarmes.
6. Dans *Réglages*, autoriser le **fonctionnement en arrière-plan**, pour que les températures changent à l'heure. Le bloc disparaît
   une fois l'autorisation donnée.

Pour mettre à jour, installer la nouvelle version par-dessus l'ancienne : le compte et les programmes sont conservés.

À partir de 2027, Android limitera peu à peu l'installation d'applis dont le développeur n'est pas vérifié par Google.
`adb install` restera possible depuis un ordinateur.

## Développer

- `core` : protocole MCZ, règles de sécurité, planning. Kotlin pur, testé sans téléphone.
- `app` : interface Compose, notifications, tâches de fond.

```sh
./gradlew :core:test            # tests
./gradlew :app:assembleRelease  # APK, non signé sans la clé
```

Essayer l'appli sans poêle, avec un faux serveur (mot de passe : `secret`) :

```sh
./gradlew :core:fakeCloud
adb reverse tcp:8098 tcp:8098
./gradlew :app:installDebug -PstoveUrl=http://127.0.0.1:8098
curl -d '{"33": 9, "51": 64}' localhost:8098/memory   # simule une alarme A05
```

Lire l'état du vrai poêle, sans rien écrire, avec un fichier `config.json` à la racine (`{"email": "...", "mdp": "..."}`, ignoré par git) :

```sh
./gradlew :core:liveCheck
```

### Publier une version

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Pousser le tag correspondant, par exemple `git tag v2.2.1 && git push origin v2.2.1`.

GitHub Actions lance alors les tests, construit l'APK signé et l'attache à la release. La signature vient de deux secrets du dépôt :
`KEYSTORE` (le fichier `poele.keystore` en base64) et `KEYSTORE_PROPERTIES` (le contenu de `keystore.properties`).
Ces deux fichiers sont à sauvegarder : sans cette clé, une mise à jour ne s'installe plus par-dessus l'ancienne.

## Crédits

- Protocole : [home_assistant_micronova_agua_iot](https://github.com/vincentwolsink/home_assistant_micronova_agua_iot)
- Police : Atkinson Hyperlegible Next, [licence OFL](licenses/atkinson-hyperlegible-next-OFL.txt)

## Licence

[Apache 2.0](LICENSE), sauf la police, sous [licence OFL](licenses/atkinson-hyperlegible-next-OFL.txt).
