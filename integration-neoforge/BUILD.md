# Compiler REAPXR pour Minecraft 1.21.1

Le serveur AllTheMons visé utilise NeoForge **21.1.249**. Le projet compile les sources cumulatives de REAPXR avec Java 21, ModDevGradle 2.0.148 et Gradle 8.14.3. Le wrapper et le script vérifient les empreintes de la distribution Gradle et du téléchargement de TaCZ.

## Depuis la racine du dépôt

Installer un JDK 21 complet et Python 3.11 ou plus récent. Le premier build télécharge les dépendances de Minecraft, NeoForge, TaCZ et Curios. La commande suivante compile le noyau, les adaptateurs serveur et client ainsi que les sources des mixins optionnels.

```sh
python3 integration-neoforge/build-native.py
```

Pour produire le paquet de diagnostic, utiliser la commande suivante. Sous Windows, remplacer `python3` par `py -3`.

```sh
python3 integration-neoforge/build-native.py --diagnostic-jar
```

Le script vérifie le contenu de `integration-neoforge/build/libs/REAPXR-diagnostic-0.1.0-dev.jar`. Les mixins optionnels sont compilés séparément. Ils restent absents de ce paquet. Minecraft, NeoForge et TaCZ sont fournis par l’instance. Curios est utilisé à la compilation et dans les tests natifs.

## Dépendances

| Composant | Version de référence |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.249 |
| TaCZ | 1.2.0 NeoForge, fichier Modrinth `O2Pfsh6w` |
| SHA-256 du JAR TaCZ de référence | `b01384895b51a32e65ae9e2de6b99fa92b2f9285c2dafcac2112932fc93bff21` |

Le téléchargement TaCZ est conservé sous `integration-neoforge/.gradle/reapxr/`. L’option `--tacz-jar /chemin/vers/tacz.jar` permet de compiler contre le JAR local de l’instance. Le script vérifie alors ses métadonnées et la présence des classes API. `--neo-version` et `--gradle` permettent de sélectionner une autre version précise de NeoForge 21.1.x ou un exécutable Gradle local.

## Tests

```sh
bash test.sh
python3 integration-neoforge/test-build-native.py
```

La première commande exécute les suites Java du noyau. La seconde vérifie le contrôle des dépendances et la structure du paquet sur des archives de test.

## Vérifier le diagnostic sur un serveur dédié

Dans une instance de test avec NeoForge 21.1.249, placer TaCZ 1.2.0 et le JAR diagnostic REAPXR dans le dossier `mods/`, puis démarrer le serveur sous Java 21. Après le message `Done`, exécuter `reapxr_diagnostic` dans la console, ou `/reapxr_diagnostic` en tant qu’opérateur dans le jeu. La réponse signale que le bootstrap diagnostic est actif. Exécuter ensuite `stop` et vérifier l’arrêt de REAPXR. Les parties multijoueurs nécessitent encore le raccordement et les essais des protections physiques.


## Vérifier le client et la restauration d’inventaire

Sur le client, ouvrir l’accueil via `/reapxr` en jeu ou le bouton de configuration de REAPXR dans la liste des mods. Sélectionner une carte, puis ouvrir **Paramètres** pour consulter le profil HUD du mode choisi.

Après le premier build, le test natif s’exécute depuis `integration-neoforge` avec Gradle. Sous Windows, utiliser `gradlew.bat`.

```sh
./gradlew runGameTestServer -Pneo_version=21.1.249 -Ptacz_jar="$PWD/.gradle/reapxr/tacz-neoforge-1.21.1-1.2.0.jar"
```

Les scénarios natifs couvrent six parcours avec TaCZ et Curios 9.5.1 chargés.

- Capture et restauration de l’inventaire vanilla, avec refus d’un curseur occupé et d’une sauvegarde mal formée.
- Arène Zombies provisoire. Réservation des chunks, entrée avec le kit TaCZ, traversée de la boutique, refus des destinations immergées, première vague terminée avec de vrais dégâts Minecraft. Le scénario vérifie le score des décès NeoForge, le refus des décès annulés ou répétés, la suppression des récompenses vanilla, la restauration des objets et la libération des chunks.
- Combat d’une escouade Zombies. Des projectiles TaCZ créés côté serveur après téléportation vérifient la collision, la cohérence de l’arme, le blocage des tirs à travers la limite de l’arène et le score après un impact amélioré. Des attaques Minecraft vérifient aussi l’absorption, la mise à terre, la réanimation, le passage en spectateur et la restauration des deux joueurs. Avec Curios, la sauvegarde restitue les accessoires, les cosmétiques et les réglages de rendu. Le test vérifie aussi le refus d’une sauvegarde invalide et des changements d’équipement par l’API Curios pendant la partie.
- Paquets Curios 9.5.1 via le registre réseau NeoForge. Les actions normales fonctionnent en survie. Le filtre bloque les mutations pendant la réservation Zombies et la récupération. Une action en attente est vérifiée au moment de son exécution sur le thread serveur.
- Préparation du kit Battle Royale et validation de sa réserve de munitions avec l’API TaCZ.
- Comptoir Zombies. Le scénario vérifie l’achat d’une arme et de munitions, le remboursement si l’inventaire est plein et le refus d’une requête répétée ou envoyée depuis un emplacement inaccessible.

Les scénarios construisent leurs propres ports de test. Le bootstrap de diagnostic laisse les parties désactivées. Les mixins d’inventaire Minecraft et Curios sont activés par le mod de test et s’appuient sur le verrou commun de REAPXR. La compatibilité avec le modpack AllTheMons complet reste à vérifier.

Le fournisseur Curios prend en charge les emplacements de taille fixe dans la version 9.5.1 de Minecraft 1.21.1. Le registre refuse les versions non validées et les configurations dont les modificateurs changent le nombre d’emplacements. Curios reste facultatif pour le JAR de diagnostic.

Le test d’escouade utilise `ZombieNativeFactory` avec les commandes serveur `reapxr_zombies start 0`, `wave` et `leave`. La fabrique raccorde le bail de chunks, le combat et les profils persistants à l’arène fournie par le serveur. L’accueil client détecte les commandes annoncées par le serveur pour ouvrir le salon Zombies.

Le test d’escouade vérifie aussi une déconnexion qui laisse un inventaire en attente sur disque. À la reconnexion, le runtime partagé termine la restauration vanilla et Curios avant l’admission.

## Lancer l’arène Zombies de test

Depuis `integration-neoforge`, lancer le serveur de développement dédié.

```sh
./gradlew runZombieTrialServer -Pneo_version=21.1.249 -Ptacz_jar="$PWD/.gradle/reapxr/tacz-neoforge-1.21.1-1.2.0.jar"
```

L’instance utilise `run/zombie-trial` pour le monde et l’état de récupération. Connecter un client de développement avec TaCZ 1.2.0 et Curios 9.5.1, ouvrir `/reapxr`, puis sélectionner **Zombies**, **Lancer le mode** et **Carte 1**. **Préparer la partie** transfère le joueur dans l’arène avec le kit TaCZ. Rouvrir le salon pour lancer la vague ou quitter la partie.

Entre deux vagues, sélectionner **Zone sécurisée**, puis faire un clic droit sur le comptoir en émeraude avec la main vide. La boutique vend les armes et les munitions TaCZ contre les points gagnés en partie. Pour reprendre le combat, fermer la boutique et sélectionner **Arène** dans le salon. Les machines spéciales et les cartes 2 et 3 restent à raccorder à ce scénario.

Lors de l’essai depuis le client, les tirs TaCZ ont terminé la première vague et le HUD a affiché cinq éliminations et 500 points. Le retour en survie a restauré l’état d’entrée.

Le test de récupération sur serveur dédié enregistre le monde avec cinq zombies actifs et le kit de partie, puis interrompt le processus. À la reconnexion, la position, les niveaux d’expérience, l’inventaire et l’accessoire Curios retrouvent les valeurs d’avant l’entrée. Le serveur archive la sauvegarde restaurée et écarte les entités de l’ancienne vague au chargement de la dimension de test.

## Préparation des arènes PvP de test

Le mod de tests natifs fournit une dimension séparée `reapxr_native_tests:pvp_trial`. Le GameTest `PvpTrialTerrainTests` construit et vérifie les trois plans provisoires Battle Royale, Domination et Match à mort. Il refuse toute autre dimension, impose l'absence de joueurs dans la dimension lors de la construction et vérifie la reconstruction après modification d'un bloc. Les blocs de butin et de stations sont de simples repères inertes ; aucun conteneur ni achat n'est activé. Ce test ne monte pas de carte importée, ne lance pas de partie et ne modifie pas le bootstrap diagnostic. Le scénario doit encore être compilé et exécuté.

## Lancer le Match à mort de test

Après la compilation native, depuis `integration-neoforge` :

```sh
./gradlew runDeathmatchTrialServer -Pneo_version=21.1.249 -Ptacz_jar="$PWD/.gradle/reapxr/tacz-neoforge-1.21.1-1.2.0.jar"
```

Cette instance utilise un monde de test distinct (`run/deathmatch-trial`) et des profils séparés. Connecter un client de développement doté de TaCZ 1.2.0 et Curios 9.5.1. En tant qu'opérateur, conserver quelques objets de survie puis lancer `/reapxr_pvp_trial start`. Le scénario prévu est un duel individuel contre un bot, avec trois secondes d'introduction. Utiliser `/reapxr_pvp_trial stop` pour interrompre et vérifier la restitution exacte des objets, la position et le mode de jeu. Vérifier également l'absence de bot résiduel. Ce parcours n'a pas encore été exécuté. Le JAR de production reste désactivé ; les tests automatisés ne remplacent pas une validation réelle sur AllTheMons.

### Particularité du serveur GameTest

Le serveur GameTest vanilla ne charge que les trois dimensions vanilla. Le test de matérialisation utilise donc exclusivement le Nether jetable du processus GameTest (sans joueur). Cette voie est inaccessible sur un serveur dédié normal. Le scénario dédié Match à mort exige toujours la dimension `reapxr_native_tests:pvp_trial`, et vérifie son terrain au démarrage avant d'autoriser une partie. Les deux parcours restent distincts.

## Scénarios Domination expérimentaux

Les tâches `runDominationTrialServer` et `runLargeDominationTrialServer` réutilisent le port PvP et la commande `/reapxr_pvp_trial start`. Elles démarrent chacune dans un dossier de monde distinct, avec un humain bleu contre un bot rouge et respectivement trois ou cinq objectifs. Les paramètres NeoForge/TaCZ sont identiques au Match à mort. Ces modes ne sont pas encore validés en jeu, ne constituent pas une activation de production et ne présentent pas encore les couleurs d'objectifs dans un HUD natif. Le test de duel reste bloqué par la disponibilité des chunks pour les entités ; le halo de chargement est une correction candidate, pas une preuve de résolution.

## Battle Royale expérimental

`runRoyaleTrialServer` utilise un monde de développement distinct et la commande `/reapxr_pvp_trial start`. Le premier format de test est 16 solos (1 humain et 15 bots), avec pistolet de départ et gaz calculé par le moteur. `RoyaleLifecycleTests` vérifie le déploiement, l'armure, une élimination, le HUD et la restauration après interruption. Le scénario ne valide pas les tirs physiques TaCZ, le largage aérien, les interactions de loot et d'achat, les corps hors ligne ni la victoire complète. La production reste désactivée. Le format cible de 60 joueurs reste à harmoniser avec les formats existants 16/32/64/100.

### Interactions BR expérimentales

Les blocs or des coffres distribuent un butin physique au clic droit ; les blocs émeraude représentent les stations. Le prototype permet `/reapxr_br buy ammo|plates|heal|self_revive|gas_mask`, `/reapxr_br contract bounty|supply|recon|most_wanted|supply_run|exceptional_chest` et `/reapxr_br offer weapon|attachment "<id TaCZ>"`. L'accès est réservé aux combattants vivants à portée d'une station authentifiée. Les offres respectent la capacité d'inventaire et le plafond provisoire de deux armes. Pas encore d'interface graphique de station, de remplacement d'arme, de livraison de largage ni de rachat de coéquipier. Les tests natifs incluent une course de ravitaillement et un achat de plaques ; les autres parcours restent à valider.

### Largages expérimentaux

Les trois types disposent d'un marqueur physique temporaire (bleu classe, orange ravitaillement, violet légendaire) placé dans le gaz sûr, sur une case libre et chargée. Les caisses de butin se récupèrent par clic droit et les classes via `/reapxr_br class preset 1` ou `/reapxr_br class custom 1` à portée de la caisse autorisée. Une classe remplace l'inventaire temporaire, pas la sauvegarde de survie. Achat LOADOUT : 10 000 $. Pas encore de parachute ni d'animation aérienne. Le test natif vérifie directement la pose idempotente et le nettoyage des marqueurs et la livraison de classe ; le parcours achat/claim complet reste à tester séparément des tests moteur.

### Rachat expérimental

`/reapxr_br buyback <UUID>` à portée d'une station demande le rachat d'un allié éliminé pour 4 000 $. La sélection de retour utilise les points du manifeste dans le gaz sûr, vérifie le sol, les collisions, les chunks et une distance minimale de huit blocs des ennemis présents. La transaction remet la vie et l'armure à 100 et le kit de départ ; le sol est provisoire (pas de parachute). Le scénario natif finance un rachat de bot par deux contrats et vérifie les refus, le débit et la réactivation. Le rachat d'un humain réel et le passage aérien restent à valider.

### Déconnexion BR expérimentale

Le port capture l'inventaire temporaire et la position du joueur authentifié au logout. Une entité stationnaire sans équipement est créée par bail unique ; les tirs routés sur son UUID affectent l'état du combattant hors ligne. À la reconnexion, l'entité est consommée, les objets temporaires sont restaurés sans nouveau kit et la vie/armure du modèle est conservée. La sauvegarde durable de survie demeure la seule référence de récupération après arrêt. Le test simule la déconnexion par une sortie physique de l'arène et une admission de login, sans couper le vrai canal réseau. Reconnexion avant création du corps, avatars déjà éliminés au logout, tirs natifs réels, bots ciblant les corps et isolation Curios en production restent à valider.

### Déploiement aérien provisoire

Le serveur BR expérimental active une descente dirigée par le serveur de cinq blocs pendant 30 ticks, pour les humains et les bots. Le combat ne démarre qu'après l'arrivée au sol et le compte à rebours. La géométrie est contrôlée avant chaque déplacement, sans changement des permissions de vol ou de la gravité. Le test ajoute l'atterrissage, le blocage des tirs et l'interruption en l'air. Ce n'est pas encore un avion, un parachute visible ni un saut libre ; la carte technique actuelle ne possède que huit blocs de hauteur utile.

### Format Battle Royale 60

Le format rapide BR est désormais 60 combattants, escouades de quatre par défaut (15 équipes). Le modèle et la validation du lobby acceptent 16/32/60/64/100 ; les anciens formats sont conservés pour compatibilité et essais. La durée de phase du gaz en 60 utilise provisoirement le rythme 64 (150 s attente + 150 s fermeture). Le serveur dédié expérimental utilise 60 combattants par défaut, paramètres système `reapxr.pvp.fighters` et `reapxr.pvp.squad`. Le test natif lance 59 bots et un humain, contrôle les effectifs et équipements puis la récupération. Cela ne constitue pas un benchmark de 60 clients réseau ni une validation des performances AllTheMons.

Le gestionnaire de montage des arènes utilise aussi `RoyaleFormats` afin que le format 60 validé par le lobby ne soit pas rejeté au montage. Le prototype de descente inclut une approche horizontale de quatre blocs, préservant l'espacement des points d'arrivée et revenant exactement aux coordonnées du manifeste. Toujours limité à la carte technique et sans parachute visible.

### HUD PvP natif expérimental

Le canal optionnel `reapxr:trial_military_hud` envoie uniquement des vues HUD/tactiques et leur effacement ; il n'annonce pas les menus ni les actions multijoueur de production. Le serveur de test publie aux membres authentifiés de la session toutes les cinq ticks et efface les vues en fin de session. Le client réutilise le HUD réglable existant : survie, armure, équipe, score, argent, contrat et contours des cercles actuel/suivant dans le radar relatif. Aucun nouvel accès aux coordonnées ennemies non autorisées. Le rendu visuel réel et la réception sur un client connecté restent à vérifier ; pas de texture topographique définitive.

### Menu multijoueur expérimental

Le canal militaire optionnel est enregistré avec une liaison inactive par défaut. Le serveur natif PvP de test annonce explicitement `reapxr_trial_menu`, initialise un salon `GamesLobby` et une liaison `MilitaryRuntimeBinding` par serveur, et relie les demandes de menu à la connexion physique admise. L'ancien envoi HUD indépendant est remplacé par le flux séquencé du même réseau pour éviter les conflits de séquences. Le menu /reapxr permet de sélectionner les variantes compatibles avec la carte chargée ; progression désactivée sur les arènes générées. Le scénario natif simule l'ouverture/configuration/lancement BR60 par les paquets du menu, le HUD et son effacement. Le client graphique réel, les invitations de groupe, le changement de famille de cartes à chaud et le JAR de production restent à valider.

### Enchaînement des modes PvP

Le serveur dédié expérimental prépare les trois cartes générées et utilise un bail exclusif commun. Les menus peuvent sélectionner BR, Domination, Grande Domination, Match à mort en équipe et Chacun pour soi sans redémarrage. Les commandes BR sont désormais conditionnées à la variante active, et non au paramètre de démarrage (qui conserve uniquement le mode par défaut de la commande opérateur). Les services de bots et réapparition consultent le manifeste actif. Le scénario natif ajoute une succession BR → Domination → Match à mort → BR avec le même contrôleur, la même connexion et le même inventaire de survie. Pas de coexistence simultanée de parties ni de raccordement Zombies dans ce serveur de test. La charge mémoire de la préparation des trois cartes reste à mesurer.

### Hôte commun Zombies + PvP (expérimental)

Le serveur dédié PvP de test compose désormais `ReapxrServerRuntime` avec la vraie fabrique Zombies, les mêmes profils, snapshots, registre de groupe et réservation exclusive. La petite carte Zombies est décalée de 352 blocs dans la dimension technique, hors des trois cartes PvP. Les deux modes utilisent un seul tick, une seule admission et un seul routeur TaCZ ; les protections d'inventaire reconnaissent aussi l'autorité Zombies. La commande et le menu Zombies existants sont raccordés. La version native du scénario de changement de mode corrige le conflit de variable Java et attend la fenêtre de débit réseau. Le lancement réel Zombies → PvP sur serveur dédié reste à tester ; les cartes sont toujours générées, pas des cartes finales.

### Groupes partagés

Le protocole militaire passe à la version 14 pour les actions de groupe authentifiées. L'onglet Groupe permet de consulter son escouade, inviter un joueur connecté, accepter/refuser, exclure (chef uniquement) et quitter. Les invitations expirent après 1 200 ticks (60 s à 20 TPS), et un salon solo implicite ne bloque plus l'acceptation. Limite de quatre membres via ce menu, modifications verrouillées pendant une partie ; les anciennes révisions de salon restent invalides. Le registre est commun à Zombies et PvP. Le test du réseau couvre acceptation, refus, expiration, usurpation, exclusion et verrouillage ; le rendu client et le véritable lancement en groupe restent à tester.

### Porte de validation avant packaging jouable

Le workflow ajoute un démarrage et arrêt du vrai serveur dédié unifié après les GameTests. Le script smoke-dedicated.py crée exclusivement un répertoire de test neuf, lie le serveur et RCON à la boucle locale avec un secret éphémère, vérifie le signal de disponibilité et les commandes PvP/Zombies puis l'arrêt avec libération des baux. Ce test n'utilise aucun monde utilisateur et n'émule pas encore de client Minecraft réel. Le scénario natif ajoute un BR60 duo via les invitations du protocole et contrôle les HUD des deux joueurs ainsi que la récupération des deux inventaires. Aucun JAR jouable n'est encore publié : validation du démarrage, packaging explicite et audit de compatibilité restent nécessaires.

### Préparation alpha1 expérimentale

Après GameTests et démarrage dédié, le CI assemble un JAR candidat distinct, sans embarquer TaCZ, Curios, SAPHXR ni les classes GameTest. Il contient les six classes d'hôte généré et leurs classes internes, la dimension de test et les mixins d'isolation. Le serveur dédié exige `-Dreapxr.experimental=true` ; le client ne lance pas l'hôte local et n'applique pas les mixins d'inventaire au serveur intégré. Curios 9.5.1 devient une dépendance explicite du candidat. Le réglage global de spawn des mobs du serveur unifié est supprimé pour ne pas modifier la survie. Cette étape vérifie la structure de l'archive et publie un artifact CI non libéré : il faut encore démarrer le JAR empaqueté avec NeoForge, TaCZ et Curios, et tester les spawns/isolations sur un monde jetable. Ne pas installer sur un monde de survie principal.

### Validation du JAR installé

Correction de l'import `java.util.List` manquant dans TrialZombieTerrain (échec du premier essai de packaging). La CI installe maintenant NeoForge 21.1.249 dans un répertoire neuf et démarre via le vrai `run.sh`, avec uniquement le candidat REAPXR, TaCZ 1.2.0 et Curios 9.5.1. Le test exige le signal de disponibilité, les commandes communes, l'identité alpha1, l'absence du mod GameTest et l'arrêt propre. L'artifact téléchargeable n'est conservé qu'après cette vérification ; il reste expérimental et ne prouve pas la compatibilité avec tous les mods AllTheMons, le rendu client ou le combat réel à deux clients.

### Sélecteur BR60 et actualisation du salon

Les quatre formats Solo/Duo/Trio/Escouade sont maintenant accessibles dans le salon graphique. Le chef choisit le format, la taille du groupe est vérifiée côté client pour l'affichage et côté serveur avant le lancement. Le salon se rafraîchit toutes les 40 ticks sans effacer les contrôles ni contourner les révisions. Les tests de modèle couvrent la sérialisation des quatre choix, les valeurs interdites et un groupe de deux en duo (30 équipes, 58 bots). Le rendu client reste à vérifier.

### Correctif de démarrage alpha1 : version Curios

Le run 46305170675 a compilé et assemblé le JAR, puis installé NeoForge 21.1.249 avec succès. NeoForge a trouvé les trois mods mais refusé la dépendance Curios : la version déclarée par l'archive officielle est `9.5.1+1.21.1`, pas `9.5.1`. Le descripteur du candidat exige maintenant la version littérale exacte. Le script de démarrage compare les métadonnées des deux JAR et vérifie le SHA-256 du candidat avant copie dans mods. Aucun changement de version réelle de Curios. Le démarrage complet du candidat reste à confirmer.

### Alpha 2 — Installation hébergée sans argument Java

Le journal du premier essai utilisateur montre que le serveur AllTheMons s'arrête sur le garde d'activation explicite, avant le démarrage du monde. Le candidat alpha2 active automatiquement l'hôte dédié quand le JAR expérimental est installé, sans `-Dreapxr.experimental=true`. Le marqueur de packaging reste obligatoire, le client ne lance pas d'hôte intégré, et les mixins d'inventaire ainsi que la récupération durable restent inchangés. Le test du JAR installé démarre désormais sans cet argument JVM et vérifie l'identité alpha2. Remplacer l'ancien JAR côté client et serveur, ne pas cumuler les deux. Toujours tester sur une copie de monde sauvegardée ; compatibilité complète AllTheMons non démontrée.

### Alpha 3 — premiers retours AllTheMons

Filtre des entités dans la seule dimension REAPXR (créatures étrangères refusées, combattants et projectiles autorisés), repli de respawn après 40 ticks si aucun point hors vue n'existe, conservation des contrôles de collision et occupation, verrouillage de cible et de destination de patrouille, réutilisation des chemins actifs, hitmarker sans fond et libellés lisibles. Ces corrections sont candidates : les quatre problèmes constatés en jeu devront être retestés sur AllTheMons.

### Alpha 4 — reprise Match à mort, étape 1

Les départs FFA utilisent un espacement maximal progressif au lieu de remplir les premières colonnes de la grille. Les bots réutilisent les chemins actifs, abandonnent pendant 100 ticks une destination impossible ou sans déplacement constaté après 40 ticks, et filtrent ces sites de leurs perceptions. Une cible visible hors portée peut orienter un déplacement FFA vers un point de patrouille rapproché ; aucun tir hors portée. Les orientations visuelles ne subissent plus la dispersion aléatoire du tir. Les perceptions utilisent une seule vue de la liste des combattants par observation. Tests de répartition et de décision ajoutés ; comportement réel et équilibre à confirmer sur client.

### Alpha 5 — validation d'une vraie boucle de combat

Ajout d'un GameTest natif différé après les autres scénarios. Il lance un FFA isolé, laisse le serveur faire ses vrais ticks (navigation, opérateur TaCZ, projectiles), observe le déplacement spontané, puis place un duel à courte distance dans un couloir libre. Le test exige une consommation réelle de munitions, des dégâts via les événements TaCZ, une élimination, une réapparition et la restauration de la survie. Aucun appel de dégâts synthétique. Le test est une nouvelle barrière CI : il peut révéler des défauts de l'IA ou du pont TaCZ. Il ne valide ni le rendu, ni un client réseau réel, ni les combats AllTheMons.

### Alpha 5 — correction des scénarios de validation

Le run 46320484782 a réussi le socle et 12 GameTests sur 13. Le nouveau test échouait en INTRO sur `Missing bot weapon`, car le scénario lisait les munitions avant la distribution des kits au passage RUNNING. L'observation commence maintenant uniquement après la transition et vérifie le chargeur initial. Le diagnostic d'échec inclut la position, la visibilité, les munitions, la santé et le mode spectateur. Le test Domination / Grande Domination reproduit désormais une mort, vérifie le passage spectateur, le délai de réapparition, le retour en aventure, le kit et la protection temporaire. Aucun critère du test de combat réel n'a été supprimé ; les nouveaux résultats restent à confirmer.

### Alpha 5 — correction compilation et retour visuel du respawn

Le run 46371682351 a réussi les tests du socle mais la compilation native a échoué sur un import `GameType` absent dans DominationLifecycleTests. Import ajouté, aucune assertion supprimée. Le HUD PvP différencie désormais le hitmarker blanc du hitmarker rouge d'élimination (320 ms), masque les munitions pendant la mort, affiche au centre le compte à rebours serveur et indique la recherche d'un point libre quand le délai est écoulé sans réapparition. Le fil identifie les bots connus du tableau de scores. Rendu client et résultats des nouveaux tests à confirmer.

### Alpha 5 — résultat du premier combat natif et reprise des patrouilles

Run 46410755648 : 12/13 GameTests réussis, dont Domination et Grande Domination avec mort, respawn, kit et protection. Le test de duel a observé `fired=true, hit=true, died=true, respawned=true`, mais `moved=false` pendant sa fenêtre initiale. La position finale du bot confirme un déplacement après la mise en situation de duel ; cela ne suffit pas à valider la patrouille initiale. Le scénario isole donc la patrouille avec deux adversaires séparés par un mur existant, vérifie l'absence de visibilité, exige un déplacement naturel avant tout déplacement de mise en situation du duel et conserve les critères de tir, dégât, mort et respawn. En Match à mort, les points de patrouille sont maintenant proposés par proximité (12 candidats au lieu de 6, ordre de départ propre à chaque bot), avec maintien du point jusqu'à 2 blocs. Le comportement BR/Domination n'est pas modifié par ce choix de patrouille. Validation native à relancer, rendu et AllTheMons non vérifiés.

### Alpha 6 — test de combat entre bots

Alpha 5 validée par le run 46412915461 : socle, 13 GameTests, démarrage du serveur dédié et démarrage du JAR installé. Le scénario réel est prolongé dans une deuxième partie FFA à trois combattants, après vérification de la restauration de la première partie. Deux bots sont placés dans un couloir libre, le joueur derrière un couvert. Le test exige une élimination TaCZ entre bots visible dans le fil, le crédit au tableau des scores, puis la réapparition native du bot éliminé avec chargeur et avatar actifs. Aucun appel de dégâts synthétique. Le délai GameTest est augmenté pour les deux parties, les critères du duel restent inchangés. Nouvelle validation CI en attente ; aucun changement d'équilibrage des dégâts.

### Alpha 6 — mémoire de patrouille

Run 46414981321 : socle réussi ; compilation native arrêtée par `verifyRestored()` qui appelle `snapshots.hasPending` sans déclarer IOException. Signature corrigée, aucun critère de combat supprimé. Les cerveaux de bots gardent désormais les quatre dernières destinations terminées ou abandonnées et favorisent les sites nouveaux. Si tous les sites disponibles sont récents, ils reprennent le plus ancien site accessible au lieu de s'immobiliser. Historique effacé entre deux vies. Test de cycle A-B-C-D-A et de réinitialisation ajouté. Validation CI et comportement client à confirmer.

### Alpha 7 — lisibilité du Match à mort

Alpha 6 validée par le run 46418665760 : 13 GameTests, duel joueur/bot et combat bot/bot, respawn natif des bots et démarrage du JAR. Le HUD PvP utilise maintenant une barre de vie proportionnelle (rouge à 30 % ou moins), affiche le score du joueur et du meneur en FFA, et présente un vrai tableau avec colonnes rang, combattant, éliminations, morts et objectifs lorsque pertinents. Le tableau utilise la pagination déjà testée dans HudViewsTest, avance toutes les 2,5 secondes pendant le maintien de TAB et épingle la ligne du joueur si le classement ne tient pas à l'écran. Les scores et noms restent limités aux informations autorisées par le serveur. Aucun changement de protocole ou de dégâts. Rendu client à tester, compilation Alpha 7 en attente.

### Alpha 7 — séparation des états arme / déplacement

Run 46476413597 : socle réussi, compilation réussie, un GameTest sur 13 échoue en patrouille (`busy=true`, chargeur plein, aucune visibilité et navigation terminée). Le pont natif confondait les animations TaCZ (sortie de l'arme, rechargement, culasse) avec une action qui immobilise le combattant. Les perceptions séparent maintenant `busy` et `weaponBusy`. La patrouille reste possible pendant l'animation de l'arme ; aucune autorisation de tir ou rechargement n'est ajoutée pendant cette animation. Les actions de jeu qui immobilisent gardent leur veto. Les vérifications natives TaCZ restent en place. Six assertions de décision ajoutées et diagnostic du cooldown/culasse ajouté au test natif, sans supprimer ni assouplir les conditions de réussite du duel. Validation à relancer.

### Alpha 8 — première passe d'équilibrage des dégâts PvP

Alpha 7 : run 46482199184 entièrement réussi, 13 GameTests et démarrage du JAR installé. L'ancien pont convertissait systématiquement les dégâts TaCZ avec un multiplicateur de 5. La conversion est désormais centralisée dans PvpGunDamage : multiplicateur expérimental 3 en Match à mort et Domination, 5 inchangé en BR. Les dégâts natifs finaux sont préservés proportionnellement, sans second multiplicateur de tête ni changement de cadence, d'armure ou de régénération. Le mode Zombies et les dégâts hors session ne passent pas par ce réglage. Valeurs invalides refusées ; plafonnement existant à 1000 conservé. Tests de conversion et d'un duel à trois impacts de 36 HP ajoutés. Le choix de 3 est provisoire, pas une mesure d'équilibrage de toutes les armes. Validation native des deux combats et essais clients restent nécessaires.

### Alpha 9 — retours de combat sonores et visuels

Le socle Alpha 8 est passé (run 46488092582 ; validation native encore en cours au moment de la modification). Le HUD Match à mort/Domination sélectionne un seul signal par nouvel instantané serveur : touche, élimination, tir à la tête, mort ou réapparition. Les compteurs de kills fournissent une confirmation même si aucune notification d'XP n'arrive ; les médailles de tête et avis d'élimination ont priorité sur les touches. Les anciennes trames et trames répétées n'entraînent pas de nouveau signal. Sons vanilla locaux et volumes/pitch provisoires, pas de diffusion réseau ; aucune modification du moteur de dégâts, du HUD BR ou Zombies. Tests unitaires de sélection des signaux ajoutés dans HudViewsTest. Compilation et rendu/audio sur client restent à confirmer.

### Alpha 10 — postures des soldats

Les tests Alpha 8 sont passés (run 46488092582). Au moment de cette modification, Alpha 9 a passé les étapes de compilation et GameTests ; dernier smoke du JAR en cours. Les avatars militaires possèdent une donnée synchronisée CARRY/AIM/RELOAD, pilotée par le serveur. Le modèle joueur conserve les jambes et la tête vanilla, mais adapte les bras et manches au port d'arme, à la visée temporaire et au rechargement/culasse. Les avatars sans arme, dont les corps BR, gardent le rendu vanilla. Aucun changement de trajectoire, de dégâts ou de cadence. Tests de pose inactive/active et réinitialisation ajoutés à MilitaryEntityTests. Il s'agit d'une première animation visuelle, pas d'une animation spécifique à chaque arme TaCZ ; compilation et rendu sur client à vérifier.

### Alpha 11 — identification des équipes et opérateurs

Alpha 9 validée (run 46488665494), Alpha 10 passée en compilation et GameTests, smoke installé encore en cours lors de la reprise. En Match à mort par équipes et Domination, les bots reçoivent un gilet de cuir teinté bleu/rouge selon leur équipe autoritaire ; le BR et le FFA conservent leurs équipements neutres. Les propriétés d'armure restent identiques. Le HUD emploie des indicatifs déterministes à partir des UUID des bots connus, au lieu de fragments d'UUID ; les noms des joueurs restent inchangés. Aucun marqueur à travers les murs. Correction complémentaire : une mise à jour des PV d'un bot vivant n'efface plus la pose de visée. Tests de l'indicatif et du gilet rouge ajoutés. Les couleurs choisies et le rendu TaCZ/armure restent à vérifier côté client ; compilation et GameTests de cette version en attente.

### Alpha 12 — arène industrielle de test

Alpha 11 validée (run 46490317147 : 13 GameTests et démarrage du JAR installé). Le Match à mort conserve son emprise 64×64 et les 64 points de spawn, mais remplace les rangées répétitives par des murs interrompus, des couverts transversaux, une cour centrale 12×12 et six piles de caisses 2×2×2 en bois sombre. Le contrôle géométrique préalable trouve 3589 cellules debout accessibles sur 3589 et aucun spawn isolé. Le test du socle vérifie la connexité de toutes les cellules debout, la cour, les 64 spawns et la préservation du couloir du test de combat ; le GameTest contrôle aussi les matériaux réellement placés. Domination, BR et Zombies inchangés. Cette arène reste une carte générée provisoire, pas une carte finale importée de World Architect. Nouveau build et essais visuels en attente.

### Alpha 13 — couverts et récupération

Alpha 12 validée par le run 46492047111 (socle, GameTests et démarrage installé). Le Match à mort propose maintenant au bot blessé sous 35 % de PV des positions de couvert proches, seulement face à un adversaire effectivement observé. Recherche bornée à 48 positions, 3 propositions, vérification native du sol, de la collision, des limites et d'un obstacle solide sur le rayon visuel. Le navigateur garde son contrôle indépendant des chemins. Le cerveau retient une destination de repli pendant au plus 100 ticks, peut terminer le déplacement après perte de visibilité, recharger à couvert puis reprendre la patrouille à 60 % de PV ou à échéance. Aucun changement de comportement BR/Domination. Cinq assertions de décision ajoutées ; le comportement réel sur client et le coût de la recherche avec 64 combattants restent à valider.

### Alpha 14 — repli bloqué et récupération

Alpha 13 validée (run 46496610452, deux jobs réussis). Le cerveau du Match à mort garde sa destination de repli pendant le déplacement, abandonne après 30 ticks sans progrès horizontal d'au moins 0,75 bloc et impose un délai de 40 ticks avant de reprendre une recherche de couvert. La recherche d'une ancienne position ennemie est aussi abandonnée si elle n'avance plus. Le temps de récupération à couvert commence à l'arrivée, jusqu'à 140 ticks ou 60 % PV, et cesse si un adversaire redevient visible. Le temps de trajet reste borné à 100 ticks. Les actions et contrôles natifs de déplacement et de tir sont inchangés. Huit assertions supplémentaires couvrent l'abandon de route, la durée de récupération et la poursuite bloquée. Ces seuils sont provisoires et la validation native reste nécessaire.

### Alpha 15 — bilan des parties PvP

Alpha 14 : tests du socle réussis, validation native en cours lors de la reprise (46497507311). Le bilan du Match à mort et de la Domination présente dès la première page les éliminations totales, morts, ratio, précision (— si aucun tir), meilleure série ou captures, durée et statut de progression. Les mesures détaillées, XP, déblocages et historique restent accessibles sur les pages suivantes ; aucun changement d'attribution XP, de stockage ou de protocole. La précision est bornée à 100 % car un tir peut produire plusieurs touches. Le client présente les lignes non interactives du bilan sous forme de panneaux et distingue les victoires/défaites par la couleur du titre. Le test du dossier vérifie les valeurs du rapport et la présence du résumé sur la première page. Validation CI et rendu client en attente.

### Alpha 16 — circulation autour des objectifs de Domination

Alpha 14 validée par le run 46497507311. Socle Alpha 15 réussi, validation native en cours lors de la reprise. Les objectifs de Domination/Grande Domination proposent désormais jusqu'à huit positions périphériques distinctes, dans la sphère de capture, et un centre de secours. L'ordre est déterministe par UUID ; l'adaptateur sélectionne une position réellement libre, avec priorité à une position déjà atteinte. Le cerveau tient sa position à moins de 1,5 bloc et recharge entre deux combats si nécessaire. Les règles de capture, score et progression restent identiques. Les tests vérifient les positions distinctes et leur inclusion dans la zone, la stabilité et les décisions de maintien/rechargement. La répartition est une préférence, pas une réservation exclusive des places ; validation native et essais d'une partie complète à plusieurs bots nécessaires.

### Alpha 17 — HUD Domination et diagnostic des combats

Alpha 15/16 : compilation et socle réussis, échec intermittent du GameTest réel bot/bot (runs 46497972278 et 46498533792), respectivement absence d'élimination dans les 350 ticks et élimination observée sans réapparition confirmée avant la même limite. La cause exacte n'est pas établie. Le scénario distingue désormais un délai de combat de 600 ticks (le repli et la régénération prolongent parfois l'affrontement) et un délai de respawn de 140 ticks à compter de l'élimination, sans supprimer les exigences de vrais tirs, crédit, avatar actif, chargeur et restauration. Diagnostic détaillé des deux bots en cas d'échec. Pas de modification des règles de combat ou de réapparition. HUD Domination/Grande Domination : trois/cinq tuiles teintées selon le propriétaire, barre de capture de la couleur du conquérant et indicateur de contestation, données serveur existantes uniquement, sans changement de protocole. Validation native et rendu client en attente ; dernière version entièrement validée Alpha 14.

### Alpha 18 — réserve de secours des bots en arène

Le socle Alpha 17 a passé (run 46500215872), GameTests en cours lors de la reprise. Un défaut indépendant des échecs intermittents est identifié : lorsque chargeur et réserve sont tous deux épuisés, les bots d'arène n'ont aucune manière de reprendre le combat sans mourir. Une réserve de secours expérimentale rétablit deux chargeurs de réserve après 60 ticks à sec (sans animation d'arme), uniquement pour les bots du Match à mort et de la Domination. Le chargeur n'est jamais rempli directement, le rechargement TaCZ reste obligatoire, aucun item créé, pas de modification BR/humains/Zombies/survie. L'état est réinitialisé à chaque nouvelle vie. Neuf assertions couvrent délais et reset. Ce changement est un choix de gameplay arcade, pas une preuve de résolution de l'échec bot/bot. CI et performance en partie réelle à valider.

### Alpha 19 — récupération du spectateur hors arène

Alpha 17 entièrement validée par le run 46500215872 ; Alpha 18 socle réussi, GameTests en cours lors de la reprise. Un spectateur attendant sa réapparition peut franchir les murs : auparavant, la projection humaine refusait sa position hors limites et déclenchait une récupération de session. La projection conserve maintenant une ancre serveur dans les limites au moment de la mort. Si le même joueur enregistré, dans la même dimension et la même session, est toujours WAITING_RESPAWN mais sort des limites, il est ramené à cette ancre sans changer son mode ni ses PV. La réapparition normale utilise toujours SafeSpawnSelector et les vérifications d'équipement ; l'ancre est supprimée quand la vie reprend. Aucun assouplissement pour un combattant actif, un joueur étranger ou le BR. Le GameTest Domination et Grande Domination reproduit une sortie de limites et vérifie retour, maintien du statut mort, délai normal et restauration. Validation native en attente.

### Alpha 20 — arène Domination

Alpha 17, 18 et 19 entièrement validées (runs 46500215872, 46500737839, 46501213786). La carte Domination/Grande Domination 64×64 reçoit des murs de trois blocs, quatre piles de caisses 2×2×2 et des passages ouverts entre les bandes de couvert. La structure est symétrique gauche/droite ; les cinq zones de capture et les 64 points de spawn sont conservés sans obstacle. Les tests de connexité s'appliquent maintenant aussi à Domination, vérifient chaque cellule des zones de capture, les destinations des bots et la symétrie des couverts. Le GameTest vérifie les matériaux et marqueurs réellement placés. Règles, Match à mort, BR et Zombies inchangés. Carte générée temporaire ; compilation, navigation effective et rendu client à confirmer.

### Alpha 21 — répartition entre objectifs

Alpha 20 : socle réussi, GameTests en cours lors de la reprise (46502252485). Les bots de Domination et Grande Domination pondèrent le choix des points selon distance, rôle capture/défense, encombrement par les alliés visibles et continuité de la destination. Un premier allié ne pénalise pas le point, afin de conserver les captures à plusieurs ; les suivants augmentent progressivement le coût. La préférence de rôle est de 18 blocs équivalents, la continuité de 6, la pénalité de 12 par allié supplémentaire dans un rayon de 7 autour de la destination. Un changement de propriétaire annule le bonus de continuité pour ce point. Aucun effet sur les autres modes, aucune connaissance de positions ennemies cachées, pas de modification des règles de capture. Cinq assertions couvrent encombrement, maintien, changement de rôle et réinitialisation. Valeurs expérimentales ; validation native et partie complète encore nécessaires.

### Alpha 22 — riposte à courte distance

Alpha 20 entièrement validée (46502252485). Alpha 21 : socle réussi, GameTests 12/13 (46502785824), duel bot/bot sans élimination après 600 ticks. Les diagnostics montrent un bot blessé à 27 HP en déplacement, l'autre à 100 HP, proches de deux blocs et tous deux avec chargeur et réserve. Cela ne prouve pas la cause du blocage. Le cerveau Match à mort privilégie désormais la riposte face à un adversaire visible à six blocs ou moins lorsque des munitions sont chargées. Le repli en cours est interrompu, les replis exposés ne sont pas immédiatement relancés pendant 100 ticks. Les contrôles TaCZ, délai de réaction et protection de tir restent inchangés. Six assertions de décision ajoutées ; les détails des échecs du GameTest passent dans le journal serveur pour éviter la limite du livre Minecraft. Aucune relaxation des critères ou délais du test. Validation native nécessaire ; coordination Domination inchangée depuis Alpha 21.

### Alpha 23 — boîte mystère Zombies physique

Alpha 22 entièrement validée par le run 46504140901. La boîte mystère du moteur est maintenant raccordée à un bloc d'or dans la zone sécurisée de la carte Zombies 1. Clic droit serveur sur le bloc configuré uniquement, avec contrôle d'identité, session, portée, visibilité et présence du bloc ; pas de nouvelle requête client. Prix 950 points, attente 40 ticks, nouveau clic pour récupérer une arme TaCZ réellement disponible. Un inventaire plein conserve le tirage payé, sans perte ni duplication. Le GameTest du marchand couvre le paiement, l'attente, le refus sur inventaire plein, la livraison et la disparition du bloc. Le bloc d'or est un marqueur provisoire, pas un modèle de machine définitif. Les autres machines et cartes restent à raccorder. Validation CI et test client nécessaires.

### Alpha 24 — machines d'atouts Zombies

Alpha 23 : socle réussi, validation native en cours lors de la reprise (46508945289). Le registre physique prend désormais en charge les quatre atouts existants, en plus de la boîte mystère. Marqueurs provisoires dans le refuge : redstone Mastodonte, lapis Endurance, cuivre Régénération, diamant Seconde chance. Chaque achat utilise les règles du moteur (vague, prix, possession, seconde chance consommée), les mêmes vérifications de portée/visibilité/session et les effets déjà projetés par le host et le routeur de dégâts. Aucun effet de potion permanent ajouté. Le GameTest vérifie achat Régénération, débit unique, soin effectif et absence de double application. Les autres effets sont couverts par le moteur mais les nouvelles machines doivent encore être essayées en partie réelle. Pack-a-Punch, modèles 3D et secteurs restent à raccorder. Validation CI en attente.
