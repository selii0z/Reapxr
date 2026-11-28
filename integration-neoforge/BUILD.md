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

Les scénarios natifs couvrent cinq parcours avec TaCZ et Curios 9.5.1 chargés.

- Capture et restauration de l’inventaire vanilla, avec refus d’un curseur occupé et d’une sauvegarde mal formée.
- Arène Zombies provisoire. Réservation des chunks, entrée avec le kit TaCZ, traversée de la boutique, refus des destinations immergées, première vague terminée avec de vrais dégâts Minecraft. Le scénario vérifie le score des décès NeoForge, le refus des décès annulés ou répétés, la suppression des récompenses vanilla, la restauration des objets et la libération des chunks.
- Combat d’une escouade Zombies. Des projectiles TaCZ créés côté serveur après téléportation vérifient la collision, la cohérence de l’arme, le blocage des tirs à travers la limite de l’arène et le score après un impact amélioré. Des attaques Minecraft vérifient aussi l’absorption, la mise à terre, la réanimation, le passage en spectateur et la restauration des deux joueurs. Avec Curios, la sauvegarde restitue les accessoires, les cosmétiques et les réglages de rendu. Le test vérifie aussi le refus d’une sauvegarde invalide et des changements d’équipement par l’API Curios pendant la partie.
- Paquets Curios 9.5.1 via le registre réseau NeoForge. Les actions normales fonctionnent en survie. Le filtre bloque les mutations pendant la réservation Zombies et la récupération. Une action en attente est vérifiée au moment de son exécution sur le thread serveur.
- Préparation du kit Battle Royale et validation de sa réserve de munitions avec l’API TaCZ.

Les scénarios construisent leurs propres ports de test. Le bootstrap de diagnostic laisse les parties désactivées. Le mixin réseau Curios est activé par le mod de test et s’appuie sur le verrou commun de REAPXR. Le raccordement du serveur de jeu reste à valider. Le scénario de vague utilise des dégâts Minecraft directs. Le déclenchement des tirs depuis un client connecté et la compatibilité avec le modpack AllTheMons complet restent à tester.

Le fournisseur Curios prend en charge les emplacements de taille fixe dans la version 9.5.1 de Minecraft 1.21.1. Le registre refuse les versions non validées et les configurations dont les modificateurs changent le nombre d’emplacements. Curios reste facultatif pour le JAR de diagnostic.

Le test d’escouade utilise `ZombieNativeFactory` avec les commandes serveur `reapxr_zombies start 0`, `wave` et `leave`. La fabrique raccorde le bail de chunks, le combat et les profils persistants à l’arène fournie par le serveur. L’accueil client détecte les commandes annoncées par le serveur pour ouvrir le salon Zombies. Le bootstrap de diagnostic n’expose pas ces commandes. Le lancement depuis un client sur un serveur dédié et le montage de la carte hors du test restent à valider.

Le test d’escouade vérifie aussi une déconnexion qui laisse un inventaire en attente sur disque. À la reconnexion, le runtime partagé termine la restauration vanilla et Curios avant l’admission. Le lancement sur un serveur dédié avec un vrai client et la récupération après arrêt brutal restent à tester.
