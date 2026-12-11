# My TV — lecteur IPTV pour Android, Android TV et Fire TV

Un lecteur IPTV simple, dans l'esprit d'Airo TV : vous entrez **vos** identifiants
(Xtream Codes ou lien M3U) et l'application affiche les chaînes, films et séries
de votre abonnement. L'application ne fournit aucun contenu elle-même.

## Fonctions (version 2.0)

- Nouvelle charte bordeaux / bleu orage, logo et bannière TV
- Accueil : recherche globale et compte en haut, grandes tuiles Direct / Films / Séries,
  rangée **Favoris** en bas
- **Favoris** : dans une liste, maintenir OK (ou appui long) sur une chaîne, un film, une
  série ou un épisode. Pendant la lecture : bouton **☰** de la télécommande.
  Sur l'accueil, maintenir OK sur un favori pour le retirer.

## Nouveautés 7.2 — format de l'image
- Fiche film / série : les boutons Lire, Bande-annonce et Favoris ne sont plus coupés quand on les sélectionne.
- Lecteur › Options (bouton réglages en bas) › Format de l'image : Automatique, Remplir l'écran (zoom),
  Étirer, 16:9 ou 4:3. Le choix est gardé pour les vidéos suivantes.

## Nouveautés 7.1 — retour à la version d'avant VLC
- Retour exact au lecteur d'avant VLC (celui de la 6.6) : mêmes fichiers, seul le numéro de version change
  pour que la mise à jour s'installe par-dessus.

## Nouveautés 7.0 — correctif films figés
- Films et séries : réserve de lecture ramenée à un niveau sûr pour la mémoire du Fire Stick
  (64 Mo, 50 s d'avance) — la 6.9 / 2.5 pouvait figer l'image ou rester sur écran noir.
  On garde l'amélioration : après un ralentissement, reprise avec 5 s en réserve.
- Plus de mémoire autorisée pour l'appli (largeHeap) : moins de blocages sur les petits Fire Stick.

## Nouveautés 6.9 — films plus fluides
- Films et séries plus fluides : réserve de lecture bien plus grande (jusqu'à 2 min d'avance), et après
  un ralentissement du serveur la lecture attend d'avoir 6 s en réserve avant de repartir (fini le
  « ça tourne, ça repart, ça retourne »). Reconnexion seulement après 25 s bloquées. Le direct ne change pas.

## Nouveautés 6.8 — retour au lecteur d'avant
- Lecteur VLC de secours retiré (il posait problème sur la Fire TV) : retour au lecteur d'avant,
  avec tous ses réglages (HLS puis TS automatique, reconnexion…). L'appli redevient légère.

## Nouveautés 6.7 — VLC en secours
- Lecteur VLC de secours intégré (libVLC) : la lecture démarre comme d'habitude ; si un problème est
  détecté (son ou image non pris en charge — AC3, DTS, HEVC… —, format illisible, flux qui ne démarre pas),
  l'appli bascule toute seule et tout de suite sur le lecteur VLC, à la même position.
- Dans le lecteur VLC : OK = pause, gauche / droite = 10 s, haut / bas = chaîne (direct), Retour = quitter.
- L'appli est plus lourde (environ 60 Mo) car le moteur VLC est dedans.

## Nouveautés 6.6
- Icône remise au format carré (plein cadre, sans déformation) : la Fire TV la met au centre de
  la tuile et ajoute ses propres bandes grises sur les côtés pour les applis hors Appstore.

## Nouveautés 6.5
- Tuile Fire TV : l'icône de l'appli est maintenant elle-même au format large (16:9), dans tous
  les dossiers où la Fire TV va la chercher, pour qu'elle remplisse la tuile.

## Nouveautés 6.4 — tuile Fire TV en grand
- Tuile Fire TV en grand : pour une appli installée hors Appstore, la Fire TV ignore la bannière et
  prend l'icône de l'écran de démarrage. Cette icône est maintenant la bannière 16:9 elle-même,
  donc le logo remplit toute la tuile.

## Nouveautés 6.3 — tuile Fire TV pleine
- Icône plein cadre (fond gris uni jusqu'au bord, télé et « My TV ») : la Fire TV prend l'icône
  pour la tuile des applis installées hors Appstore et remplit les côtés avec la couleur du bord.

## Nouveautés 6.2 — réglages par rubrique, bandes-annonces, plusieurs comptes
- Réglages (télé) : rubriques en bulles à gauche (Profil, Lecture, Contrôle parental, Historique,
  Mise à jour des listes, Heure et guide TV, Réseau, Compte), réglages de la rubrique à droite.
- Fiche d'un film ou d'une série : la bande-annonce (si le serveur en fournit une) démarre en fond
  au bout de 2 s, sans le son. Bouton « Bande-annonce avec le son » : plein écran avec le son
  (OK = pause / lecture, gauche / droite = 10 s, Retour = revenir à la fiche).
- Réglages › Lecture › Bandes-annonces : Automatique (sans le son) / Seulement avec le bouton / Désactivées.
- Plusieurs comptes : Réglages › Compte › Ajouter un compte, et Comptes pour passer de l'un
  à l'autre ou en supprimer un. Favoris et historique sont communs à tous les comptes.

## Nouveautés 6.1 — direct : écran noir / chargement sans fin
- Chaînes en direct lues d'abord en HLS (.m3u8), plus fiable avec le lecteur Android, puis en TS si besoin (Réglages › Format des chaînes en direct pour inverser).
- Si l'image ne démarre pas en 12 s, passage immédiat à l'autre format au lieu de recharger le même.
- Lecture des flux TS plus tolérante (images clés mal signalées par certains fournisseurs = écran noir avant).
- Aperçu : même ordre de formats, et abandon propre au bout de 8 s sans image (le logo reste).

## Nouveautés 6.0 — serveur lent ou injoignable
- Chaque demande au serveur est essayée 3 fois (attente 2 s puis 4 s) avant d'abandonner ; délai de connexion 12 s.
- Copie de secours : les dernières listes et fiches reçues sont enregistrées sur l'appareil. Si le serveur ne répond pas, l'appli les affiche (message « dernière liste enregistrée ») au lieu d'un écran vide.
- Écran vide avec « Erreur : connect timed out » remplacé par un message clair et un nouvel essai automatique toutes les 15 s.

## Nouveautés 5.9 — stabilité (trop de requêtes au serveur)
- Cause des « bugs » : en défilant vite dans le Direct, l'appli envoyait au serveur une demande de guide TV par chaîne survolée et ouvrait un flux d'aperçu presque à chaque chaîne. Beaucoup de serveurs IPTV bloquent alors l'abonnement quelques minutes : plus d'aperçu, plus de lecture, fiches de films vides, chargements longs.
- Guide TV : demandé seulement pour les chaînes encore à l'écran une fois le défilement calmé, 2 demandes à la fois maximum ; un échec est réessayé après 1 min.
- Aperçu : démarre quand le curseur est posé (0,5 s), au moins 1,2 s entre deux flux ; si le serveur refuse, aperçus en pause 1 min.
- Lecture : si le serveur refuse (connexion de l'abonnement encore occupée), nouvel essai toutes les 8 s avec un message clair au lieu d'insister chaque seconde.
- Fiches films / séries : 3 essais automatiques si le serveur ne répond pas.
- Listes films / séries : plus de rechargement complet à chaque ouverture ; mise à jour au lancement, au retour sur l'accueil après 1 h, ou avec Réglages › Actualiser maintenant.

## Nouveautés 5.8
- Boutons ⏮ / ⏭ de la barre de lecture (et touches précédent / suivant d'une télécommande qui les a) : recul / avance de 5 minutes dans les films, séries et replay.

## Nouveautés 5.7
- Touche Lecture / Pause (⏯) de la télécommande : met en pause et relance la lecture à coup sûr (direct, films, séries, replay), et affiche la barre de lecture. Le bouton Pause / Lecture à l'écran fait pareil.

## Nouveautés 5.6
- Avance / retour rapide qui grandit : 1er appui 10 s, 2e appui rapproché 20 s, 3e appui 30 s (puis 30 s à chaque appui). Retour à 10 s après 2 s sans appuyer ou en changeant de sens. Fonctionne avec les boutons de la barre de lecture et les touches ⏪ / ⏩ de la télécommande. Le réglage fixe 10 / 20 / 30 s de la 5.4 est remplacé par ce fonctionnement.

## Nouveautés 5.5
- Films, séries, replay : avec la barre de lecture, « Durée · Reste · Fin à » au-dessus de la barre de progression (en plus du temps écoulé à gauche et de la durée totale à droite).

## Nouveautés 5.4 — avance / retour rapide
- Boutons reculer / avancer de chaque côté de Pause / Lecture, avec un saut de 10, 20 ou 30 secondes (Réglages › Avance et retour rapides, ou bouton Menu pendant la lecture). Les touches « avance rapide / retour rapide » de la télécommande font le même saut.
- Barre de progression avec un point (curseur) bien visible : sélectionnez-la et déplacez-vous avec les flèches gauche / droite (par pas de 10, 20 ou 30 s, en continu si on reste appuyé).
- En direct, le saut n'est possible que si le flux de la chaîne le permet (sinon les boutons restent grisés).

## Nouveautés 5.3
- Catégorie Replay de nouveau affichée seulement quand l'abonnement propose le replay (comme au départ). La détection élargie et la connexion Xtream des liens get.php de la 5.1 sont conservées.

## Nouveautés 5.2 — style moderne
- Films / Séries : jaquettes modernes, sans cadre, coins arrondis, ombre douce ; la jaquette sélectionnée grossit, passe devant avec un contour blanc et son titre en gras. Sous l'affiche : titre, puis année · genre quand le serveur les fournit. Note dans une pastille transparente.
- Direct : même style pour les vignettes paysage (plaque du logo arrondie avec ombre), toutes les infos conservées.

## Nouveautés 5.1 — Replay
- Catégorie Replay toujours affichée dans le Direct ; si elle est vide, l'appli explique pourquoi (fournisseur sans replay, ou connexion par lien M3U).
- Détection du replay plus large (serveurs qui indiquent « true », un nombre ou seulement la durée).
- Lien M3U « get.php?username=…&password=… » : l'appli se connecte en Xtream quand c'est possible, ce qui active le guide TV complet et le replay.

## Nouveautés 5.0
- L'heure s'affiche en haut à gauche avec la barre de lecture partout (direct, films, séries) ; le débit (5 barres) seulement pour les chaînes en direct.

## Nouveautés 4.9
- Lecture : l'heure s'affiche en haut à gauche et le débit (5 barres) en haut à droite, en même temps que la barre de lecture (pause / lecture), et disparaissent avec elle.
- Réglages › Lecture : « Afficher l'heure pendant la lecture » et « Afficher le débit pendant la lecture » (Oui / Non) pour les ajouter ou les retirer.

## Nouveautés 4.8
- Lecture : indicateur de débit à 5 barres (rouge = faible, orange = moyen, vert = bon) qui monte et descend avec le débit, à côté du débit et de la résolution (Réglages › Afficher le débit pendant la lecture).

## Nouveautés 4.7
- Films / Séries : jaquettes plus petites, 5 par ligne (au moins) sur télé.
- Flèche retour (Films, Séries, Direct, fiche, Réglages, Replay, épisodes) : n'est plus coupée quand elle est sélectionnée.

## Nouveautés 4.6
- Direct : vignettes en paysage (plus larges que hautes), 3 par ligne, textes un peu plus grands.

## Nouveautés 4.5 — correctif lecture
- Le lecteur relançait le flux au bout de 6 s de chargement, avant même que le serveur ait eu le temps de démarrer : la lecture n'arrivait jamais. Le 1er démarrage a maintenant 25 s, une coupure en cours de lecture 10 s ; délais réseau remis à 15 s / 20 s.
- Direct : l'aperçu est coupé 0,7 s avant d'ouvrir le plein écran, pour que le serveur libère la connexion (abonnements à 1 connexion).

## Nouveautés 4.4
- Réglages › Contrôle parental › Protection des contenus adultes : Activée (code demandé, comme avant) ou Désactivée (accès libre, contenu adulte visible partout, aucun code). Désactiver demande le code actuel ; activer sans code existant fait créer un code.

## Nouveautés 4.3
- Direct en vignettes (télé) : 5 chaînes par ligne entre les catégories et l'aperçu vidéo. Chaque vignette garde toutes les infos : numéro, logo, nom, REPLAY, favori, heure et programme en cours, avancement. Sur téléphone, la liste reste en lignes.

## Nouveautés 4.2
- Aperçu du Direct beaucoup plus rapide : démarre 0,25 s après l'arrêt du curseur (au lieu de 0,7 s), l'image s'affiche dès 0,5 s reçue, et le lecteur est réutilisé d'une chaîne à l'autre (pas de réinitialisation).

## Nouveautés 4.1
- Code parental créé directement à la première ouverture d'une catégorie adulte (code à 4 chiffres + confirmation), puis demandé à chaque fois. Le contenu adulte est toujours masqué tant que le code n'a pas été saisi.

## Nouveautés 4.0 — Code parental
- Réglages › Contrôle parental : créer un code à 4 chiffres (saisi deux fois), le modifier (ancien code puis nouveau code deux fois) ou le supprimer (code actuel demandé).
- Les catégories adultes (Direct, Films, Séries) demandent le code ; elles sont repérées par leur nom (Adult, Adulte, XXX, +18, 18+…). Tant que le code n'est pas saisi, leur contenu n'apparaît ni dans « Tout », ni dans la recherche, ni en zappant. Un favori ou un élément de l'historique adulte demande aussi le code.
- Le code reste valable jusqu'au retour à l'accueil ou à la fermeture de l'appli.

## Nouveautés 3.9
- Réglages › Actualiser maintenant : pourcentage de 0 à 100 % pendant la mise à jour (chaînes, puis films, puis séries).
- Accueil : les ronds marche/arrêt, Réglages et le bouton du compte ne sont plus coupés quand ils sont sélectionnés.

## Nouveautés 3.8
- Accueil : plus de jaquettes de films / logos de chaînes sur les tuiles Direct, Films et Séries (seulement la photo et le titre).

## Nouveautés 3.7
- Accueil : bouton marche / arrêt à côté de l'engrenage (gris, rouge quand il est sélectionné) pour quitter complètement l'appli (plus rien en veille) ; le compte, les favoris, l'historique et les réglages sont gardés.

## Nouveautés 3.6
- Réglages › Historique de visionnage : voir ce qui a été regardé (Direct, Films, Séries, avec la date), retirer un élément (maintenir OK), effacer l'historique Direct, Films, Séries ou tout. Option pour ne plus enregistrer l'historique.
- Mise à jour automatique des listes : à chaque lancement de l'appli, puis toutes les 20 min si elle reste ouverte. Les nouveautés sont annoncées sur l'accueil (« Mis à jour : 12 nouveaux films… »). Réglages › Actualiser maintenant pour forcer.

## Nouveautés 3.5
- Direct : aperçu vidéo de la chaîne sélectionnée dans le panneau de droite (démarre quand le curseur s'arrête, coupé avant le plein écran). Réglage : Désactivé / Image seule / Image et son.
- Coupure réseau : reconnexion beaucoup plus rapide (0,5 s, 1 s, 2 s puis toutes les 3 s au lieu de 1 à 10 s), blocage détecté en 6 s au lieu de 15 s, serveur muet abandonné après 8 s au lieu de 20 s, redémarrage dès 2 s chargées.

## Nouveautés 3.3 / 3.4

- Accueil : jusqu'à 5 favoris **choisis par vous**, dans l'ordre voulu (maintenir OK pour déplacer
  ou retirer) ; carte « Gérer les favoris » vers l'écran Favoris complet, où maintenir OK permet
  d'afficher un favori sur l'accueil ou de l'en retirer
- Astuce d'épinglage mise à jour pour la nouvelle interface Fire TV 2026 (maintenir OK › Déplacer)

## Nouveautés 3.2

- Bouton **Menu** (3 traits) de la télécommande pendant la lecture : ouvre directement les options
  (langue audio, sous-titres, taille, qualité, ajouter / retirer des favoris). La roue crantée à
  l'écran, dans la barre de lecture, ouvre le même menu.

## Nouveautés 3.1

- **Roue crantée pendant la lecture** (barre du bas, bouton OK puis flèches) : langue audio,
  sous-titres, taille des sous-titres, qualité — la liste montre les pistes réellement présentes
- **Replay** (comptes Xtream, si le fournisseur enregistre la chaîne) : dans Direct, catégorie
  « Replay » ; choisir une chaîne affiche les jours disponibles et les émissions passées
  (heure, titre, résumé) ; OK pour revoir
- Toutes les lignes des Réglages sont actives (flèche ›)

## Nouveautés 3.0 — Réglages

Accessibles par la roue crantée en haut de l'accueil (ou en cliquant sur votre pseudo) :

- **Pseudo affiché** en haut de l'accueil, modifiable
- **Langue audio préférée** (films / chaînes en plusieurs langues)
- **Sous-titres** : désactivés, automatiques ou langue au choix ; **taille** réglable
- **Qualité vidéo maximale** (auto, 1080p, 720p, 480p)
- **Afficher le débit** et la résolution pendant la lecture
- **Décalage du guide TV** si les programmes sont en avance / en retard
- **Type de connexion** (Wi-Fi, câble, VPN) et **test de débit**
- Horloge en haut de l'accueil
- Pendant la lecture, la barre (OK) propose aussi un bouton sous-titres et le choix de la piste audio

## Nouveautés 2.7 — lecture plus stable

- Mémoire tampon agrandie (15 à 40 s d'avance, 64 Mo max) pour absorber les micro-coupures
- Direct HLS lu ~10 s derrière le direct pour garder de la marge
- Reconnexion automatique après une coupure (8 essais, de 1 à 10 s d'attente), reprise à la
  même position pour les films et séries
- Relance automatique si l'image reste bloquée en chargement plus de 15 s
- Repli automatique sur un autre décodeur vidéo si le décodeur matériel échoue
- Le fond animé se met en pause pendant la lecture

## Nouveautés 2.5

- Thème neutre graphite / blanc
- Fond animé en photos (nature, espace, animaux, villes) et tuiles de l'accueil en photo.
  Les photos sont chargées par l'appli (connexion internet nécessaire), puis gardées en cache.

### Crédits photo (licence Unsplash, utilisation gratuite)

- Voie lactée sur un lac : Gantavya Bhatt
- Lac de montagne au lever du soleil : Anne Nicole
- Annapurna dans les nuages : mo jiaming
- Sommets dans la brume, Madère : Julien Riedel
- Tigre : Frida Lannerström
- Panda géant : Travis Chen
- La Terre vue de l'espace : NASA
- Vancouver : Luke Lawreszuk
- Désert d'Atacama : Marek Piwnicki

## Nouveautés 2.2

- Films et Séries : grille de jaquettes ; un clic ouvre la fiche (grande affiche, résumé,
  année, durée, genre, note, réalisateur, acteurs) avec **Lire** et **Favori**
- Séries : saisons en onglets, épisodes en vignettes
- Direct : guide TV avec numéros, logos, programme en cours et barre d'avancement,
  panneau d'infos (en cours / à suivre) sur grand écran, programme affiché pendant le zapping

## Fonctions de base

- Connexion **Xtream Codes** (serveur + utilisateur + mot de passe), avec vérification
  du compte et affichage de la date d'expiration
- Connexion par **lien M3U / M3U8**
- Onglets **Direct / Films / Séries**, catégories, recherche, logos des chaînes
- Séries Xtream : liste des épisodes par saison
- Lecteur plein écran (Media3/ExoPlayer) : HLS (.m3u8), flux .ts, mp4, mkv…
  Si un flux ne démarre pas, l'appli réessaie automatiquement dans un autre format.
- **Télécommande** : tout se navigue aux flèches ; en direct, **haut/bas** ou **CH+/CH-**
  pour zapper
- Le compte est mémorisé : l'appli s'ouvre directement sur le catalogue
- Appui long sur un onglet (Direct/Films/Séries) = recharger la liste depuis le serveur

---

## Obtenir l'APK

### Option A — Sans rien installer, avec GitHub (recommandé)

1. Créez un compte gratuit sur github.com puis un **nouveau dépôt** (privé si vous voulez).
2. Sur la page du dépôt : **Add file → Upload files**, glissez **tout le contenu** du dossier
   `MonIPTV` (y compris le dossier caché `.github` — sur Mac, `Cmd+Maj+.` pour l'afficher),
   puis **Commit changes**.
3. Onglet **Actions** : la compilation « Compiler l'APK » démarre seule (3 à 6 minutes).
4. Quand elle est verte, ouvrez-la et téléchargez **MonIPTV-apk** en bas de la page
   (un zip qui contient `MonIPTV.apk`).

### Option B — Avec Android Studio

1. Installez Android Studio (gratuit) puis **File → Open** sur le dossier `MonIPTV`.
2. Attendez la synchronisation Gradle (la première fois, il télécharge ce qu'il faut).
3. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
   L'APK est dans `app/build/outputs/apk/debug/app-debug.apk`.
   Vous pouvez aussi brancher un téléphone et cliquer sur ▶ pour l'installer directement.

---

## Installer l'APK

**Téléphone / tablette Android** : copiez l'APK sur l'appareil, ouvrez-le,
autorisez « Installer des applications inconnues » pour le gestionnaire de fichiers.

**Fire TV / Fire TV Stick** :
1. Paramètres → Ma Fire TV → Options pour les développeurs → activez
   « Applications de sources inconnues » (ou autorisez l'appli *Downloader*).
2. Installez l'appli **Downloader** depuis l'Amazon Appstore.
3. Mettez l'APK en ligne quelque part (Google Drive en lien direct, votre propre site…)
   et entrez l'adresse dans Downloader. Ou bien, depuis un ordinateur :
   `adb connect <IP-de-la-Fire-TV>` puis `adb install MonIPTV.apk`.

**Android TV / Google TV** : même principe, avec une appli comme *Downloader* ou
*Send Files to TV*, ou `adb install` depuis un ordinateur.

L'appli apparaît sous le nom **My TV** (avec sa bannière dans le lanceur TV).

---

## Utilisation

- **Xtream Codes** : adresse du serveur **avec le port** si votre fournisseur en donne un
  (ex. `http://exemple.com:8080`), nom d'utilisateur, mot de passe.
- **M3U** : collez le lien complet. Astuce : un lien M3U de type
  `http://serveur:port/get.php?username=XXX&password=YYY&type=m3u_plus` correspond en fait
  à un compte Xtream ; préférez alors l'option Xtream (plus rapide, séries par épisodes).
- **Déconnexion** (en haut à droite) efface le compte de l'appareil.

## Bon à savoir

- Utilisez uniquement un abonnement auquel vous avez légalement droit : l'application
  n'est qu'un lecteur.
- Les identifiants sont stockés dans l'espace privé de l'application sur l'appareil.
- Les très grosses playlists M3U (plusieurs centaines de milliers de lignes) peuvent être
  lentes à charger sur un vieux Fire TV Stick.
- Le guide des programmes (EPG) n'est pas encore inclus.

## Organisation du code

| Fichier | Rôle |
|---|---|
| `LoginActivity.kt` | Écran de connexion Xtream / M3U |
| `MainActivity.kt` | Catalogue : onglets, catégories, recherche |
| `EpisodesActivity.kt` | Épisodes d'une série |
| `PlayerActivity.kt` | Lecteur plein écran, zapping |
| `XtreamApi.kt` | Appels à l'API `player_api.php` |
| `M3uParser.kt` | Lecture des playlists M3U |
| `Repo.kt` | Cache des listes en mémoire |
| `Models.kt` | Modèles de données et sauvegarde du compte |
