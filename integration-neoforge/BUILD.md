# Compilation native REAPXR — socle 24

**Ce projet ne fournit pas encore une version jouable.** Les événements de diagnostic seuls sont enregistrés par le point d'entrée ; aucun gameplay, réseau de jeu, mutation d'inventaire ou mixin n'est activé.

## Prérequis
- JDK 21, `java` et `javac` accessibles dans le PATH.
- Python 3.11 ou supérieur (pour le script de préflight et de vérification du JAR).
- Gradle 8.x compatible avec ModDevGradle 2.0.148 (version effective à confirmer lors du build).
- JAR autonome TaCZ 1.2.0 de Minecraft 1.21.1 / NeoForge, avec métadonnées littérales `tacz` / `1.2.0` et classes API attendues.
- Version exacte NeoForge 21.1.x de l'instance cible, et accès aux dépôts Maven/Gradle.

Ne pas utiliser le JAR Field Orders comme dépendance TaCZ. La vérification autonome du JAR historique reste disponible dans `check-native.sh` ; elle n'est pas nécessaire pour compiler REAPXR.

## Depuis le dossier `integration-neoforge`
Remplacer les exemples de version et de chemin par les valeurs réelles. En Windows, utiliser `py -3` à la place de `python3` si nécessaire.

```sh
python3 build-native.py --neo-version 21.1.123 --tacz-jar /chemin/vers/tacz.jar --preflight-only
python3 build-native.py --neo-version 21.1.123 --tacz-jar /chemin/vers/tacz.jar
python3 build-native.py --neo-version 21.1.123 --tacz-jar /chemin/vers/tacz.jar --diagnostic-jar
```

La première commande vérifie les prérequis locaux seulement ; la deuxième compile tous les candidats natifs et les sources Java autonomes ; la troisième demande explicitement la création de `build/libs/REAPXR-diagnostic-0.1.0-dev.jar`. Un échec de Gradle ou de vérification du paquet renvoie un code non nul. `--gradle` accepte un chemin d'exécutable Gradle local. La version 21.1.123 est un exemple de syntaxe, pas une recommandation pour le serveur.

Le mode diagnostic ne contient pas les dépendances Minecraft, NeoForge, TaCZ ou Field Orders. Le script contrôle l'identité du mod, les classes et ressources attendues, l'absence de configurations de mixins et le marqueur de gameplay désactivé. Les contrôles ZIP ne constituent pas une preuve de compatibilité native ; seul le build effectif peut vérifier les signatures.

## Test en instance jetable, après compilation réussie
Ne pas utiliser le monde de survie principal. Installer le diagnostic avec les dépendances exactes, côté serveur et client. Vérifier la détection de REAPXR dans la liste des mods, l'absence de crash au chargement, les messages serveur de démarrage et d'arrêt, puis la commande opérateur `/reapxr_diagnostic`. Aucun mode ne doit démarrer. Les sessions, protections, inventaires moddés, récupération après crash et événements de combat devront ensuite être assemblés et validés avant un JAR jouable.

## Tests déjà réalisés ici
`bash ../test.sh` : 79 suites autonomes. `python3 test-build-native.py` : 10 tests Python avec archives factices (aucun chargement de classes Java). Aucun Gradle, aucun JAR TaCZ autonome, aucune compilation ni exécution Minecraft dans cet environnement.
