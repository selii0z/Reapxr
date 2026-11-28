# FIELD ORDERS 4.0

**Cahier des charges fonctionnel et technique — référence de développement**  
Minecraft 1.21.1 · NeoForge · TaCZ (arsenal de base) · AllTheMons  
Révision 1.0 — 26 novembre 2026

## 01 — Périmètre et règles de référence

**Statut : conception générale validée, développement 4.0 non commencé.** Ce document consolide les choix de conception disponibles (étapes 1 à 77). Les décisions les plus récentes priment sur les propositions antérieures. Les valeurs marquées « P » sont des réglages proposés, non des engagements définitifs ; « T » signale une vérification technique ou un arbitrage encore nécessaire. Les choix explicites et listes retenues constituent le périmètre à respecter. Les maquettes précédentes ne sont pas des écrans déjà implémentés.

### Vision du produit
- Un seul mod Field Orders, un seul JAR de code, un seul tableau ; remplacer l'onglet Zombies par Jeux, après Expéditions. Ne pas ajouter de tableau séparé ni de second mod militaire obligatoire.
- Quatre modes : Zombies (existant, conservé intégralement), Battle Royale, Domination (classique et grande), Match à mort (individuel et équipe).
- Parties rapides aux règles standard et salons personnalisés ; **une seule partie active à la fois sur tout le serveur**, tous modes confondus. La survie reste accessible aux autres joueurs. Pas d'instances simultanées.
- Groupes persistants entre parties : invitations simples, chef choisissant le mode et lançant la partie. Pas de clans, ni de liste sociale supplémentaire obligatoire.
- Les trois nouveaux modes partagent la progression militaire. Le système Aventurier/Oméga, contrats, expéditions, récompenses et Zombies conserve son fonctionnement et ses données historiques.
- Aucune récompense militaire transférable vers la survie, aucun gain d'XP Aventurier, aucune boutique de récompenses extérieure. Cette décision de l'étape 46 remplace les propositions initiales de récompenses mixtes en Battle Royale. L'argent du BR reste limité à la partie. Aucun système de parties classées, Battle Pass ou microtransactions.
- Une seule publication complète 4.0, pas d'Alpha publique intermédiaire. Développement et tests modulaires en interne.

### Exclusions à respecter
Pas de Killcam, de stand de tir, de Jeu d'armes, de Goulag, de résurgence automatique, de véhicules aériens ou maritimes pilotables en BR, de destruction/pose de blocs en modes militaires, de vote des cartes, de jeton de prestige, de packs d'armes TaCZ supplémentaires dans les nouveaux modes. Pas de commentateur vocal ni de musique dynamique. Les sons TaCZ et le mode Zombies existant restent conservés.

### Base technique à sécuriser (T)
Le dépôt source et le dernier JAR réellement fonctionnel doivent être identifiés et rapprochés avant modification. Ne pas supposer que le dépôt actuel contient tous les correctifs 3.7.x. Vérifier version, commit, dépendances, compilation et tests de non-régression. Aucun JAR 4.0, carte ou compatibilité n'est attesté par ce cahier des charges.

## 02 — Battle Royale : règles et boucle de partie

### Format Warzone
- Formats 16, 32, 64 ou 100 combattants, joueurs réels et bots ; solo, duo, trio, squad (4). Les bots complètent les places et les équipes. Limites réelles dépendantes des tests serveur (T).
- Apparition aléatoire au sol, sans avion ; coéquipiers proches les uns des autres, à distance raisonnable des ennemis. Départ : pistolet commun, deux chargeurs, deux plaques équipées, 100 PV, 0 $.
- Santé : 100 PV + jusqu'à trois plaques de 50 (150 protection, 250 total). P : cinq plaques en réserve, régénération après cinq secondes, pose d'une plaque en deux secondes. Équilibrer selon TaCZ.
- Inventaire Minecraft classique (36 cases), sans limitation particulière du nombre d'armes ni système de sacs supplémentaire. Inventaire de partie isolé de la survie.
- Zone de gaz : cercle initial aléatoire, cercle suivant annoncé, fermeture progressive, dégâts croissants, compte à rebours, masque à gaz, cercle final mobile. Pas de paramètres arbitrairement élargis aux salons sans validation.
- Combat en équipe : mise à terre, réanimation, rachat d'un allié à une station ; pas de Goulag. P : état à terre 30 s, réanimation 5 s ; autoréanimation possible en solo. Élimination complète de l'équipe = fin de partie pour celle-ci.
- Spectateur uniquement de ses coéquipiers survivants, bots inclus ; aucun point de vue ennemi. Après élimination de l'équipe, bilan et retour au monde. Dernier joueur/équipe survivant gagne.
- Communication : contour allié vert en BR, nom et distance, statut à terre, santé/armure/argent de l'équipe, marquage des positions, objets et ennemis. Pas de roue d'ordres ; bots autonomes. Mini-carte et carte tactique, ennemis signalés selon les outils autorisés.

### Cartes et formats (P pour dimensions et durées)
| Format | Carte prévue | Dimension indicative | Durée indicative |
|---|---|---|---|
| 16 | Île militaire | 500 × 500 | 10–15 min |
| 32 | Île militaire / Campagne | 1 000 × 1 000 | 20–25 min |
| 64 | Campagne / Verdansk | 1 500 × 1 500 | 25–35 min |
| 100 | Verdansk | 2 000 × 2 000 | 30–40 min |

Ces dimensions sont des gabarits de conception par format, pas des dimensions mesurées de fichiers existants. Une carte peut être adaptée au format. Véhicules terrestres uniquement (P : quad, voiture, jeep, camion) ; choisir une intégration compatible NeoForge 1.21.1 et vérifier performances, collisions et restauration (T).

## 03 — Battle Royale : butin, économie et contrats

### Butin et largages
Le butin initial se trouve uniquement dans des coffres, jamais dispersé au sol à l'apparition. Coffres à usage unique, positions aléatoires dans les bâtiments. Armes à rareté hybride : prééquipées selon leur rareté, accessoires séparés permettant de modifier l'arme pendant le match.

| Rareté d'arme (P) | Fréquence | Accessoires |
|---|---|---|
| Commune | 40 % | 0 |
| Atypique | 30 % | 1 |
| Rare | 20 % | 2 |
| Épique | 8 % | 3–4 |
| Légendaire | 2 % | Complètement équipée |

Raretés des coffres proposées : standard 60 %, rare 25 %, épique 12 %, légendaire 3 %. Trois types de largage : classe personnalisée achetée, ravitaillement public (P : environ toutes les 5 min), largage légendaire (P : une fois par partie). Les bots peuvent s'y intéresser.

### Stations d'achat
| Achat validé | Prix indicatif (P) |
|---|---:|
| Armes et accessoires | 500–6 000 $ |
| Munitions | 500 $ |
| Plaques d'armure | 750 $ |
| Soins | 1 000 $ |
| Drone de reconnaissance | 4 000 $ |
| Autoréanimation | 3 000 $ |
| Rachat d'un coéquipier | 4 000 $ |
| Largage de classe personnalisée | 10 000 $ |
| Frappe aérienne virtuelle | 6 000 $ |
| Masque à gaz | 2 000 $ |

### Six contrats de partie
Un contrat actif par équipe. Récompenses limitées au BR ; progression militaire selon les règles de gains.
| Contrat | Objectif de jeu | Gain proposé |
|---|---|---:|
| Prime | Éliminer la cible désignée | 4 000 $ |
| Ravitaillement | Récupérer les caches désignées | 3 000 $ |
| Reconnaissance | Tenir le point de reconnaissance | 2 500 $ |
| Most Wanted | Survivre pendant le délai indiqué | 6 000 $ |
| Course au ravitaillement | Atteindre le point avant la fin du délai | 2 000 $ |
| Coffre exceptionnel | Localiser et ouvrir le coffre | 3 500 $ + butin |

Les conditions exactes, durées, génération, distribution de l'argent et règles d'échec restent à équilibrer (P/T). Pas de contrat Sabotage. Bilan BR : classement, éliminations, contrats, dégâts, réanimations, victoire, XP militaire et d'arme, défis et cosmétiques ; aucun gain de survie.

## 04 — Domination, Match à mort et cartes

### Modes et règles
| Variante | Format rapide (P) | Victoire / durée (P) |
|---|---|---|
| Domination classique | 6v6, A/B/C, sans véhicules | 200 points / 10–15 min |
| Grande Domination | 16v16, A–E, véhicules terrestres | 500 points / 20–30 min |
| Match à mort individuel | 12 combattants | 30 éliminations / 10 min |
| Match à mort en équipe | 6v6 | 100 éliminations / 15 min |

- Domination : capture dynamique sans neutralisation préalable ; plusieurs alliés accélèrent la capture ; présence d'un ennemi bloque la progression. Objectifs contrôlés rapportent automatiquement des points. Bots capturent et défendent. P : 1 joueur = 10 s ; 2 = 7 s ; 3 = 5 s ; 4+ = 3 s. Cadence de score à fixer.
- Domination : nombre de combattants personnalisable ; P : classique jusqu'à 16v16, grande jusqu'à 32v32. Match à mort : personnalisation complète (combattants/bots, score, durée, difficulté, santé, armes, atouts, équipements, Killstreaks, dégâts alliés). Limites par carte et serveur à tester.
- Choix libre des équipes par les joueurs ; bots remplissent les places libres. Pas de répartition forcée entre amis.
- Santé 100 PV, aucune plaque d'armure, régénération après 5 s sans dégâts, dégâts alliés désactivés par défaut. Réapparition intelligente après 3 s, emplacement sûr, protection 3 s annulée à l'attaque ; changement de classe possible. Aucun système de réapparition sur allié, pas de Killcam.
- Rotation aléatoire, sans répétition immédiate si plusieurs cartes compatibles ; pas de vote. Cartes mises à l'honneur lors des événements. Introduction immersive (carte, mode, équipes, objectifs, compte à rebours). En BR, ne pas donner une classe gratuite qui contredirait le départ au pistolet.

### Catalogue de cartes retenues
| Carte | Taille indicative (P) | Modes proposés |
|---|---|---|
| Shipment | 50 × 50 | D / M |
| Nuketown | 80 × 80 | D / M |
| Rust | 100 × 100 | D / M |
| Terminal | 150 × 150 | D / M |
| Highrise | 150 × 150 | D / M |
| Crash | 150 × 150 | D / M |
| Firing Range | 120 × 120 | D / M |
| Dome | 120 × 120 | D / M |
| Stade de Verdansk | 300 × 300 | D / G / M |
| Aéroport de Verdansk | 500 × 500 | G / M |
| Campagne | 500 × 500 | G / M / BR |
| Île militaire | 500 × 500 | G / M / BR |
| Verdansk (carte complète) | selon format BR | BR |

D = classique, G = grande, M = Match à mort. 12 cartes multijoueur + 3 configurations BR, avec recouvrement des noms et zones ; cela ne signifie pas 15 fichiers distincts. Catalogue Zombies conservé. Vérifier sources, licences, adaptation, spawns, coffres accessibles et limites (T). Cartes stockées côté serveur, chargées à la demande ; aucun bloc détruit/posé en modes militaires, portes/coffres utilisables, réinitialisation entre parties.

## 05 — Classes, armurerie, atouts et équipements

### Classes et TaCZ
- Arsenal et accessoires TaCZ de base uniquement. Pas de détection/intégration automatique des packs supplémentaires. Ils restent utilisables en survie. Ne pas altérer les armes en dehors des arènes.
- Cinq classes prédéfinies dès le niveau 1, non modifiables : Assaut, Reconnaissance, Soutien, Précision, Intervention (noms et composition proposés). Dix classes personnalisables dès le niveau 4 : arme principale, secondaire, accessoires compatibles, un offensif, un tactique, trois atouts (un par catégorie). Trois Killstreaks sélectionnables avant la partie, communs D/M. Sauvegarder les configurations même après prestige, empêcher l'usage des éléments temporairement verrouillés.
- 50 niveaux par arme, accessoires débloqués par niveau de cette arme. Les niveaux, accessoires et camouflages acquis restent conservés après prestige. Camouflages débloqués exclusivement par défis, sans parcours Or/Diamant/Obsidienne/Matière noire obligatoire ni animations imposées. P : défis d'éliminations, tirs à la tête, doubles éliminations, séries, visée, avec/sans accessoires. Seuils et liste à définir selon l'arsenal réel (T).

### Quinze atouts retenus (effets chiffrés proposés)
| Mobilité | Protection | Spécialisation |
|---|---|---|
| Marathon — sprint | Blindage — explosions | Pillard — munitions |
| Recharge rapide — 25 % | Fantôme — drones classiques | Silence de mort — pas |
| Agilité — +15 % vitesse | Régénération — santé | Ingénieur — équipements |
| Dextérité — changement rapide | Sang-froid — thermique | Détermination — seuil de série −1 |
| Athlète — chutes | Résistance — effets incapacitants | Surarmement — deux principales |

Un seul par catégorie. Détermination exclut la bombe nucléaire. En BR, atouts accessibles via classe personnalisée récupérée. Zombies garde ses propres atouts. Vérifier le fonctionnement des effets TaCZ (T).

### Quatorze équipements retenus
| Offensifs | Tactiques |
|---|---|
| Grenade à fragmentation | Grenade flash |
| Semtex | Grenade paralysante |
| Cocktail Molotov | Grenade fumigène |
| Couteau de lancer | Stimulateur |
| Claymore | Capteur cardiaque |
| Mine de proximité | Grenade leurre |
| C4 | Système Trophy |

Équipements virtuels, effets exclusivement dans les arènes. Un emplacement de chaque type par classe. Vérifier disponibilité native, nécessité d'implémentations propres et compatibilité (T).

### Sept Killstreaks validés (seuils P)
| Bonus | Éliminations consécutives |
|---|---:|
| Drone de reconnaissance | 3 |
| Drone de brouillage | 4 |
| Colis stratégique | 5 |
| Frappe aérienne | 6 |
| Drone avancé | 10 |
| Mastodonte | 12 |
| Bombe nucléaire | 30 |

Killstreaks, pas Scorestreaks. Série remise à zéro à la mort ; bots comptent, éliminations par bonus ne prolongent pas la série, bonus acquis restent utilisables après mort (règles proposées). P : bombe nucléaire toujours accessible hors des trois emplacements et victoire immédiate ; arbitrer effet en individuel et en équipe. Aucun dégât au décor. Déblocages militaires à définir. Les stations BR restent un système d'achat distinct.

## 06 — Progression, collection et IA

### Progression militaire indépendante
| Parcours | Niveaux |
|---|---:|
| Progression initiale | 55 |
| Prestiges I à X | 10 × 55 = 550 |
| Prestige Maître | 1 à 1 000 |
| Total | 1 605 |

Grades militaires durant les 55 niveaux, emblème original pour chacun des dix prestiges et le Prestige Maître. Passage manuel après niveau 55, sans jeton. L'accès aux armes, atouts, équipements et Killstreaks est reverrouillé au passage ; configurations, niveaux d'armes, accessoires, camouflages, statistiques, défis, titres, cartes et médailles restent enregistrés. Prestige Maître : tout accessible, plus de remise à zéro. P : environ 30 h par cycle de 55 niveaux, soit 330 h avant Prestige Maître ; courbe XP à définir.

### Défis, événements et collection
- Système complet de défis quotidiens (P : 3 actifs, 100 en rotation), hebdomadaires (P : 5 actifs, 50 en rotation, renouvellement lundi), permanents (P : 200). Pas de remise à zéro au prestige. Récompenses : XP militaire, titres, emblèmes et camouflages ; aucune récompense extérieure.
- Opérateurs militaires cosmétiques (P : 20), titres (P : 100) et cartes de visite illustrées (P : 50), débloqués par progression, prestiges et défis. Rétablir le skin normal après partie. Pas d'avantages de combat. Conditions et ressources originales à produire.
- Événements à rotations automatiques : double XP militaire/d'armes, cartes à l'honneur, variantes temporaires. P : un événement par week-end, déclenchable aussi par admin. Les modifications temporaires ne doivent pas altérer les règles permanentes.
- Statistiques détaillées par mode/carte/arme, historique, records, comparaison entre amis, classements du serveur. Séparer éliminations de joueurs et bots. Classements proposés : prestige, victoires, éliminations, série, captures, maîtrise d'armes, défis, bombes nucléaires. Pas de classement compétitif à divisions.

### Bots
Cinq difficultés et comportements avancés. P : profils agressif, prudent, précision, recherche de butin, soutien. Les bots jouent les objectifs, trouvent du butin, achètent, utilisent les soins, réaniment, tiennent compte de la zone, choisissent des couvertures et coopèrent selon le mode. Pas de vision à travers obstacles ni précision parfaite. Tester charge de navigation, réseau et IA, en particulier à 64/100 combattants.
| Difficulté | Multiplicateur XP proposé |
|---|---:|
| Débutant | ×0,50 |
| Normal | ×1 |
| Confirmé | ×1,25 |
| Vétéran | ×1,50 |
| Élite | ×2 |

XP militaire et d'armes proportionnelle à la difficulté. Définir côté serveur les règles anti-farm des salons personnalisés, sans pénaliser les abandons libres. Ne pas modifier arbitrairement la difficulté selon le niveau du joueur. Les seuils de défis, durées de progression, gains d'XP, médailles et limites de salons restent à équilibrer.

## 07 — Interfaces, HUD et déroulement

### Interface de l'onglet Jeux
Style anthracite et doré, cartes illustrées et angles arrondis. Accueil à quatre grandes tuiles Zombies, BR, Domination et Match à mort ; profil, grade/prestige, progression, groupe et état de disponibilité serveur. Accès aux classes/armurerie, opérateurs, défis, statistiques, titres/cartes, Killstreaks et paramètres. Pas d'onglet principal supplémentaire par mode. Afficher les blocages (partie en cours, carte incompatible, matériel non débloqué) clairement.

### HUD et contrôles
- Quatre profils indépendants (Zombies, BR, Domination, MàM). Position, taille, opacité, visibilité réglables individuellement, sauvegarde personnelle et réinitialisation par profil. Mini-carte, carte tactique, objectifs, score, temps, santé, protection BR, munitions, équipe et bonus selon mode.
- Touches modifiables depuis les commandes Minecraft, contextuelles ; aucun raccourci militaire actif en survie. Conserver les commandes natives TaCZ et l'accès Field Orders existant. P : TAB pour tableau des scores, M pour carte tactique ; touches finales à vérifier avec AllTheMons. Pas de menu dédié de raccourcis obligatoire.
- Identification alliés : contour à travers obstacles, nom, distance, santé. En BR, contour vert ; autres modes, couleur d'équipe proposée. Ennemis : nom rouge uniquement visibles et ciblés, pas de contour à travers les murs ; renseignement temporaire sur mini-carte via outils autorisés. Bots alliés inclus.
- Notifications : journal des éliminations avec arme, marqueur de touche, gain XP, médailles, tirs à la tête, séries disponibles. Pas de chiffres de dégâts flottants. Sons minimalistes de capture, élimination, victoire ; pas de voix ni musique dynamique.

### Déroulement d'une partie
1. Chef choisit le mode et règles du salon ; choix des équipes/classe si applicable ; serveur sélectionne une carte aléatoire compatible et réserve l'unique partie active.
2. Sauvegarder les états de survie avant toute modification. Charger la carte, créer les combattants, introduction immersive et compte à rebours (P : 10 s). Bloquer le combat jusqu'au départ officiel.
3. Partie : règles propres au mode, HUD, suivi des scores, progression, bots et gestion des départs. Aucun transfert d'objet de partie vers la survie.
4. Fin : bilan complet, scores, progression militaire/armes, défis et déblocages, médailles, classement BR le cas échéant. Enregistrer résultats une seule fois ; retour au monde et restauration ; décharger/réinitialiser la carte. Groupe conservé, possibilité de rejouer après libération du serveur.

### Tableau des scores et abandon
| Mode | Informations spécifiques |
|---|---|
| BR | Éliminations, dégâts, contrats, réanimations |
| Domination | Éliminations, morts, captures, défenses |
| Match à mort | Éliminations, morts, assistances, ratio |
| Zombies | Éliminations, points, réanimations, mises à terre |

Abandon volontaire libre, XP et défis acquis conservés, aucune pénalité ; retour sécurisé. P : déconnexion accidentelle, fenêtre de reconnexion de 5 min ; remplacement temporaire par bot en D/M, personnage restant en BR ; arrêter si plus aucun humain ne participe. Règles à préciser pour éviter duplication, gain double et blocage de l'instance. Crash : récupération sans pénalité.

## 08 — Administration, architecture et sécurité

### Administration et éditeur de cartes
Interface réservée aux administrateurs : activer/désactiver modes, régler les limites de bots, multiplicateurs XP, gérer parties/joueurs et sauvegardes, arrêter une partie, consulter performances. Contrôler les permissions côté serveur, journaliser les opérations sensibles et confirmer les actions destructives. Éditeur : importer des cartes, définir limites, spawns, objectifs A–E, coffres, stations d'achat et zones nécessaires aux modes. Valider chaque carte avant disponibilité. World Architect peut être étudié comme aide facultative ; ne pas le rendre obligatoire.

### Architecture proposée (T)
- Noyau commun de sessions côté serveur : réservation exclusive, préparation, partie, fin, nettoyage, récupération. Modules par mode, progression indépendante, UI/HUD, intégration TaCZ, catalogue de cartes, IA, administration et migration. Ne pas réécrire les systèmes existants inutilement.
- Cartes stockées serveur, chargement/déchargement à la demande. Les clients reçoivent les données nécessaires au jeu et disposent du mod pour ses interfaces et ressources ; cela ne rend pas les mods clients AllTheMons facultatifs. Vérifier taille des ressources et licences.
- Serveur autoritaire pour inventaires, dégâts, score, XP, achats, contrats, déblocages, événements et permissions. Les données client ne doivent pas permettre de modifier ces valeurs. Valider les paquets réseau et éviter les traitements lourds sur le thread principal.

### Sauvegardes et récupération (exigences)
Avant toute entrée, sauvegarde persistante et vérifiée de l'inventaire, armures, slots Curios compatibles, XP, santé, nourriture, effets, dimension/position d'origine. Préserver équipe et données Cobblemon sans les modifier. Séparer inventaire militaire temporaire des données de survie. Reconnexion à la session si disponible ou restauration sûre si terminée ; récupération après crash et sauvegardes de secours accessibles admin.

Proposition technique : identifiant unique de session et transaction de restauration, journal d'état persistant, écriture atomique des sauvegardes, restauration idempotente et contrôle d'intégrité. Ne supprimer la sauvegarde qu'après confirmation de restauration. Couvrir les crashs avant/après retrait d'inventaire, téléportation, fin de partie et enregistrement des XP. Bloquer les transferts non autorisés via conteneurs, commandes, autres mods et dimensions. Aucun gain double en cas de reconnexion.

### Migration 3.7.x → 4.0
Tout conserver : Aventurier, Oméga, contrats, expéditions, récompenses, records Zombies, paramètres et autres données existantes. Seule la progression militaire débute au niveau 1. Sauvegarder avant migration, versionner le schéma, migration testée sur copie, réexécution sans duplication, rollback documenté. Aucun wipe automatique. Ne pas modifier le monde de production avant test de restauration et compatibilité.

## 09 — Livraison et critères d'acceptation

### Ordre de travail interne (proposé, une seule publication)
1. Identifier la source 3.7.x de référence, compiler et faire un état de référence des fonctionnalités existantes.
2. Mettre en place sessions exclusives, sauvegarde/migration, catalogue de cartes, interfaces communes et progression militaire.
3. Intégrer TaCZ de base, classes, accessoires, équipements et IA ; développer Match à mort puis Domination comme socle de validation interne.
4. Développer BR (zone, coffres, économie, contrats, réanimation, largages, véhicules), puis finaliser défis, statistiques, cosmétiques et administration.
5. Intégrer cartes et ressources autorisées, tester AllTheMons en multijoueur, corriger, optimiser, compiler le JAR final. Aucun Alpha public ; tous les modules font partie de la livraison 4.0.

### Critères de recette avant publication
| Domaine | Validation minimale attendue |
|---|---|
| Non-régression | Contrats, expéditions, Aventurier/Oméga, Zombies et historiques intacts |
| Sessions | Une seule partie, lancement/fin/abandon/arrêt admin, groupe conservé, survie accessible |
| Inventaires | Tests crash, déconnexion, reconnexion, Curios/Cobblemon, aucune perte ni duplication |
| BR | Formats supportés, victoire, gaz, coffres, achats, contrats, largages, spectateur limité |
| Domination | Objectifs contestés, capture accélérée, score, victoire, spawn sûr |
| Match à mort | Solo/équipe, personnalisation, score, victoire, limites, spawn sûr |
| Progression | XP, prestige manuel, verrouillage, déblocages, niveaux d'armes, défis, anti-farm |
| Interfaces | Toutes les pages, profils HUD, touches contextuelles, aucun blocage |
| Cartes | Licences vérifiées, import, limites/spawns/coffres, réinitialisation, pas de dégâts au décor |
| Performance | Mesures serveur avec AllTheMons, plusieurs formats jusqu'à 100 si validés |
| Livraison | Build reproductible, JAR unique, dépendances, notice d'installation/migration, changelog |

### Points à résoudre avant implémentation ou publication
- Base source réellement à jour ; version exacte de TaCZ et API disponibles ; vérification des correctifs Zombies existants. Le cahier ne prouve pas l'état du code.
- Fichiers et licences des cartes, choix de l'intégration véhicules, ressources cosmétiques originales et capacité d'appliquer les camouflages sur les modèles TaCZ.
- Limites de combattants selon RAM/CPU et cartes ; définir des seuils de performance mesurables après benchmark. Ne pas promettre 100 bots tant que non testé.
- Tables complètes d'XP, déblocages des 55 niveaux, accessoires par arme, 350 défis envisagés, 20 opérateurs/100 titres/50 cartes, seuils et médailles. Aucun de ces catalogues n'est encore intégralement spécifié.
- Arbitrages : cadence de score de Domination, égalités et fin au temps, règles des salons personnalisés et anti-farm, durée de reconnexion, détails des Killstreaks, rotation des événements et équilibrage.

**Consigne pour le développeur / Codex :** utiliser ce document comme référence fonctionnelle. Examiner le dépôt et les fichiers réels avant de coder. Conserver tous les choix validés, signaler toute impossibilité technique plutôt que supprimer discrètement une fonctionnalité, et distinguer les propositions numériques des exigences. Ne pas annoncer une fonctionnalité terminée sans build et tests correspondants. Ne pas lancer le développement tant que l'utilisateur n'a pas donné son accord explicite.

_Source : échanges de conception Field Orders 4.0, choix disponibles jusqu'à l'étape 77 ; consolidation du 26/11/2026. Les premiers échanges sont reconstitués à partir du contexte disponible, et non d'une transcription intégrale vérifiée ligne par ligne. Les propositions d'architecture et de recette sont identifiées comme telles._

### Précision technique HUD (socle 18)
Les quatre profils sont des préférences locales, indépendantes de la progression militaire. Chaque élément a un ancrage normalisé, une taille, une opacité et un état de visibilité. La projection des données de partie est réalisée côté serveur pour le destinataire, sans transmettre les positions brutes des ennemis. Les marqueurs des drones devront avoir leur propre autorisation temporaire. La persistance des préférences et la projection Java sont testées ; les paquets réseau, le rendu, la mini-carte réelle, les pings et le raccordement Zombies ne sont pas encore implémentés. Les réglages initiaux sont provisoires.

### Complément de réalisation — socle 19
- Les échanges client/serveur des salons et HUD passent par un protocole applicatif versionné et borné. Aucun événement de combat ou de progression ne provient du client. L'expéditeur est fourni par la connexion authentifiée, jamais par le contenu des requêtes.
- Le serveur reste autoritaire sur les permissions, révisions et rosters. Le client reçoit exclusivement les instantanés autorisés et ignore les messages périmés. Les quotas, formats de paquets et cadence sont des décisions techniques provisoires, non des règles de progression.
- Le transport NeoForge, la diffusion des modifications aux membres du groupe et les paquets des autres menus restent à implémenter et tester. Voir integration-neoforge/NETWORK.md.

### Avancement interne 20 (implémentation, pas changement des décisions utilisateur)
Noyau d'effets virtuels pour les arènes multijoueurs, paramètres des quinze atouts, charges et commandes temporaires des quatorze équipements, sept Killstreaks, radar filtré et victoire nucléaire. Les valeurs d'équilibrage, effets par vie, port physique et connexion BR restent à vérifier ou finaliser. Voir README, ArenaEffects et ArenaEffectsTest. Les anciens choix de conception priment sur les réglages provisoires.

### Socle 21 — Orchestration (état technique)
Contrôleur central Java avec cycle de vie, snapshots, carte temporaire, modèles, progression et rapports. Le port physique est encore requis. Introduction configurable en ticks, durée finale non fixée ; classe et bonus de départ provisoires. Ne pas considérer le mod comme jouable. Les décisions utilisateur du cahier des charges restent inchangées.

### Précisions d'implémentation — socle 22
Le contrôleur de partie pilote la rotation des décisions des bots et le respawn sécurisé via un port serveur. Budget initial : dix observations/tick ; distance minimale de respawn proposée : huit blocs. Le modèle demeure autoritaire sur les PV, la vie, les équipes, les plaques et le gaz. Aucune commande physique pour un combattant mort/parti ; pas de réapparition avant validation et placement confirmé. Les chiffres seront validés sur un serveur réel. Les hooks de déplacement, tir et équipement doivent encore être implémentés avec Minecraft et TaCZ. Les cartes et le JAR existants ne sont pas modifiés.

### Précisions du socle 23 (implémentation interne)
Les classes militaires sont validées par le serveur en introduction et entre deux vies. Le contrôleur demande le remplacement de l'équipement temporaire à un port natif obligatoire, avec vérification du kit avant action. Les restrictions du salon ne donnent pas accès aux armes verrouillées ; une configuration sans arme disponible échoue en sécurité pour l'instant. Les séries et équipements sont désactivables en salon, sans effets résiduels. Le BR démarre avec un pistolet et ne reçoit pas une classe personnalisée automatiquement. L'attribution physique des deux chargeurs, les largages de classe et le raccordement natif restent à implémenter. Voir README pour les limites et tests.

### Précisions du socle 24 (implémentation interne)
Les interactions BR sont validées dans le contrôleur avec un port physique de confiance. Coffres aléatoires à usage unique, tarifs serveur, rachat en zone sûre, largages privés et publics, six contrats alimentés par événements réels du modèle et projection filtrée par équipe. Les taux de sélection des coffres, prix d'armes/accessoires, durées et objectifs des contrats sont provisoires. Les stations servent temporairement de points de départ des contrats. Le chargement physique des cartes, la matérialisation des objets, les atouts BR et le réseau NeoForge restent à réaliser. Voir README pour les limites, dont le cas de fin immédiate de match et la récupération après erreur de livraison.

### Complément de réalisation — Socle 25
Fermeture totale des zones BR standards après une phase finale de 60 s ; aucun point sûr après fermeture. Les valeurs de dégâts terminaux (100 PV/s, masque inopérant) sont provisoires. Les pings d'équipe (destination, butin, ennemi), le radar de station et leurs projections sont bornés et filtrés côté serveur. Les paramètres initiaux sont 10 s par ping, 1 s de délai entre deux pings et 30 s de radar. Protocole Java v2, transport et rendu NeoForge non compilés. La validation physique des pings est obligatoire et refuse par défaut.

### Socle interne 26 — Événements
Le calendrier serveur propose un événement par week-end, avec quatre rotations provisoires (XP militaire ×2, XP armes ×2, priorité Shipment, butin BR enrichi). L'événement est figé au lancement et ne modifie ni la survie, ni Zombies, ni l'éligibilité des salons, ni les compteurs ou récompenses fixes des défis. Override administrateur temporaire en mémoire, permissions à raccorder au serveur natif. L'affichage, la persistance des overrides et le transport Minecraft restent à réaliser. Voir README pour les taux et limites.

### Socle 27 — Administration (noyau)
Politique serveur persistante et contrôle du lancement, consultation des profils et de l'état des parties, arrêt sécurisé d'une session militaire, override des événements persistant. Multiplicateur d'XP militaire de base 0,5 à 5, sans modifier l'XP d'armes ni les récompenses fixes de défis. Choix technique : paramètres figés au lancement, fichier versionné avec révision et checksum. Permissions natives et écran administrateur à raccorder ; pas de réinitialisation de progression automatique, ni de suppression de données existantes. L'arrêt natif Zombies et la gestion de secours des profils restent à développer.

### Socle 28 — État technique
Transport NeoForge candidat, protocole v2, file de tâches bornée par connexion et globalement. Les limites provisoires ne constituent pas une validation en conditions réelles. Préflight local réussi pour les binaires de référence ; compilation native bloquée par l'absence de Gradle et la résolution DNS. Aucun changement fonctionnel aux règles validées de la 4.0.

## Socle 29 — Raccordement du cycle de vie
Le runtime serveur doit utiliser le contrôleur central unique pour récupérer au démarrage, admettre les joueurs, exécuter les ticks et récupérer à l'arrêt. L'admission réseau ne doit suivre qu'une connexion autorisée ; les déconnexions anciennes et messages tardifs ne doivent pas affecter la nouvelle connexion. Une erreur de tick bloque l'admission et le traitement des requêtes jusqu'à récupération explicite ; l'isolation physique et la restauration durable restent obligatoires. Le premier écran natif candidat présente les variantes rapides, les choix d'équipe et le lancement autoritaire. Pas de modification des fonctionnalités validées ni d'autorisation d'installation avant compilation et essais réels. État : logique de liaison testée en Java, hooks et écran natifs non compilés.

### Socle 30 — Port physique (partiel)
Préparer et valider les piles TaCZ avant toute écriture dans l'inventaire temporaire. Vérifier la sauvegarde durable par joueur/session avant et après préparation, puis vérifier le remplacement ; ne jamais supprimer la sauvegarde de survie à ce stade. En cas d'échec, bloquer le jeu et restaurer via le cycle de vie existant. Les dégâts natifs ne doivent pas concurrencer les PV militaires. Interdire les mutations du décor et les transferts d'inventaire non autorisés même pendant l'introduction et la récupération. Le dépôt des sources candidates ne vaut pas validation en jeu. Les deux chargeurs de réserve et l'interdiction des transferts vanilla en arène sont provisoires ; le BR doit garder ses interactions autoritaires de butin. Le port Curios, les vitaux et effets, la persistance du joueur, les protections restantes et le raccordement des bots sont toujours indispensables.

### Socle 31 — Restauration physique (candidat natif)
L'état restauré doit correspondre au snapshot en mémoire et dans le fichier joueur avant acquittement. Les composants de survie ne doivent pas être réinjectés via un chargement NBT complet. Le support Curios nécessite un port validé sur le JAR et la version réels, comprenant la lecture du fichier sauvegardé ; en son absence ne pas activer les modes militaires. La protection des conteneurs impose un chemin autoritaire distinct du menu vanilla. Vérification Java autonome : 34 nouvelles assertions ; 9 848 au total recalculé. Intégration native non compilée.

### Socle 32 — Contrat physique des bots
UUID de l'entité identique au roster, entité dédiée et étiquetée par session, aucune action avant démarrage ni après gel. Un plan consommable par observation monotone. Le port revalide présence, dimension, état, ennemi visible et trajet ; aucun tir de substitution ni dégât calculé en double. Arrêter la navigation pendant l'attente et les actions stationnaires. Nettoyage confirmé avant nouvelle session. Apparence provisoire : casque fer et équipement cuir, sans nouveaux visuels. Les bots doivent rester représentables par un handle valide pendant l'inactivité, et être projetés sans mort/loot vanilla jusqu'au nettoyage ou au respawn. Implémentation Minecraft candidate non compilée ; pas de JAR jouable.

### Socle 33 — contrats de vie et tir des bots

Projection ALIVE/DOWNED/INACTIVE autoritaire, santé et armure du modèle, entité physique conservée avec minimum 1 HP natif pour éviter la mort vanilla ; décisions périmées invalidées au changement de vie. Un échec de projection retire l'autorisation et le contrôleur entre en récupération. Réapparition physique uniquement depuis INACTIVE après validation du site, kit attribué avant autorisation de combattre. Adaptateur candidat TaCZ : arme principale, réserve finie de deux chargeurs, cadence/recharge TaCZ, contrôle de ligne de vue, appel aux hooks serveur sans événement de dégâts artificiel. Armes à alimentation inventaire non prises en charge pour les bots ; rendu et intégration native non compilés.

### Socle 34 — Projection et transport HUD
Le HUD militaire est poussé par connexion authentifiée à 4 Hz (5 ticks). Le tableau arène expose les scores publics, le BR uniquement ceux de l'escouade. Les positions ordinaires sont limitées aux alliés ; le radar UAV reste une projection distincte, temporaire. Les notifications personnelles sont bornées et consommées lors de la projection. Le protocole est désormais v3. Les sources de rendu NeoForge sont candidates : contours physiques, icônes, noms, carte texturée, écran de résultats, éditeur des profils et vérification de TAB restent à intégrer. Le mode Zombies historique reste inchangé. Aucune compilation Minecraft effectuée.

### Socle 35 — navigation et édition authentifiées
Le serveur fournit au plus 10 lignes par page (8 entrées + 2 liens de pagination) avec une révision propre à la connexion. Le client peut ouvrir Grade/Armurerie/Classes/Défis et cliquer une ligne autorisée de la dernière page, sans transmettre de valeurs d'XP, de profil ou de loadout. L'édition hors match et le prestige comparent le profil courant à l'état affiché et utilisent les transactions existantes. Le prestige requiert une page de confirmation. Les modifications de classe sont sauvegardées immédiatement ; sélection en match, renommage, rendu des objets, traductions et écrans dossier avancés restent à intégrer. Protocole v4, sources d'écran NeoForge candidates uniquement.

### Socle 36 — Dossier avancé et rapports
Les statistiques et l'historique privés proviennent exclusivement du profil authentifié. Les trois catégories de cosmétiques peuvent être modifiées hors partie après validation des déblocages et de la révision du profil. Les classements sont informatifs, dix catégories, 100 places, globalement ou par mode si disponible ; lecture bornée et cache temporaire, identifiants provisoires, pas de filtre amis natif. L'historique conserve les résultats durables, et le dernier rapport par joueur peut être enrichi de deltas de progression à partir de checkpoints mémoire fiables et bornés. Aucun gain supplémentaire lors de la lecture ; après redémarrage, détail enrichi indisponible sans checkpoint. Sources natives candidates, protocole v5, aucune compilation Minecraft.

### Socle 37 — Éditeur authentifié de manifestes
Le serveur authentifie chaque consultation et mutation du brouillon, en exige le jeton et la révision pour chaque action d'édition et annule les brouillons à la déconnexion. Les catalogues et listes de positions sont paginés (20 entrées). L'édition configure les variantes, la capacité et les limites, les spawns, coffres, stations, portes et zones A–E. La publication exige une définition complète, un contrôle physique du template par un validateur concret, un contrôleur disponible et une écriture atomique avant actualisation du catalogue de rotation. Les coordonnées manuelles désignent uniquement des marqueurs dans le manifeste ; aucune commande de modification du monde ni import de fichiers client. L'écran candidat et le protocole v6 nécessitent l'intégration et la compilation NeoForge ; le placement par sélection en jeu et le rendu des limites restent à faire.

### Charte graphique 4.0 — socle 38
Anthracite #17191B, panneaux #24272B, or #D5B879, bordures #45484D. Boutons candidats avec rayons de quatre pixels logiques et états actif, survol/focus et désactivé ; HUD à rayon quatre. Les 55 grades sont différenciés par onze familles et cinq barres, les dix prestiges par nombre et marques, le maître par identité distincte. Maquette HTML locale non connectée ; aucune substitution des illustrations finales ni preuve de rendu Minecraft. Le mode Zombies et le tableau de la RC22 ne sont pas modifiés.

### Socle 39 — Ressources graphiques (candidat natif)
Le catalogue local contient 4 bannières provisoires, 66 emblèmes et 50 fonds de cartes de visite. Les ressources sont indépendantes de la progression. Les pages de grade portent un identifiant d'emblème, les entrées de cartes un identifiant de miniature facultatif, limité au registre local. Réseau v7 ; mêmes versions client/serveur obligatoires. Les écrans candidats réservent un emplacement aux textures sur les tailles suffisantes. Les illustrations Minecraft finales, les skins opérateurs et le raccordement au tableau RC22 restent obligatoires ; le rendu natif n'a pas été vérifié.

### Socle 40 — Ressources opérateurs
- Catalogue inchangé : 20 opérateurs, mêmes identifiants et conditions de déblocage. Skins classiques 64×64 et portraits 96×96 associés. Résolution locale par liste blanche uniquement ; le chemin de skin n'est pas une valeur réseau libre. Les portraits peuvent être consultés même pour un opérateur verrouillé, mais la sélection reste autorisée uniquement selon le profil serveur.
- Protocole v8 : portraits `operator/operator_001` à `operator/operator_020` admis en miniature de ligne, jamais comme emblème de grade. Aucun changement de sauvegarde des profils. Menu natif candidat respectant les proportions de la texture, non compilé.
- À réaliser : projection physique des skins pendant les sessions, rendu 3D, restauration de l'apparence et remplacement des quatre bannières provisoires par les illustrations finales. Les ressources seules ne constituent pas une intégration Minecraft jouable.

## Socle 41 — Accueil Jeux et illustrations
Quatre modes représentés par des textures originales de 840×200, noms et identifiants stables, intégration dans le candidat d'accueil du tableau Jeux. Affichage adaptable, pas de déformation des images. Au clic Zombies, délégation obligatoire à l'écran historique fourni par l'intégrateur ; aucune modification des règles ou de la progression. Au clic d'une famille militaire, ouverture du salon et éventuelle présélection après nouvelle réponse autoritaire, uniquement pour le chef et hors partie. Conserver les réglages existants si la famille est déjà sélectionnée. Pas de lancement automatique. Les panoramas sont purement décoratifs. L'intégration native au tableau existant, la compilation NeoForge et la validation en jeu restent nécessaires.

### Socle 42 — Finitions des menus en partie
- Fenêtre de choix de classe réservée à l'introduction et à l'attente de réapparition des modes arène ; contrôle serveur au clic et équipement à la prochaine vie. Pas de changement du kit BR.
- Signal réseau d'autorisation de classe, consultation directe des rapports personnels et notification de fin normale après restauration ; protocole v9. Pas de popup si restauration en attente ; accès durable via l'historique.
- L'écran de rapport automatique et le raccourci de classe non attribué sont des candidats natifs à compiler et raccorder au bootstrap. Le raccourci ne s'ouvre que sur autorisation serveur. Les choix avant lancement et le renommage restent à faire. Les maps finales sont reportées ; aucune illustration remplacée.

### Socle 43 : édition locale des HUD
Le brouillon est indépendant du HUD actif jusqu'à sauvegarde atomique réussie. Chaque mode possède son profil ; taille 50–150 %, opacité 10–100 %, visibilité et position normalisée. L'aperçu utilise des tailles représentatives et permet un déplacement au clic. Annulation et réinitialisation du mode sont distinctes. Le fichier client `config/field-orders/hud.properties` reste local, un fichier corrompu ne doit pas être écrasé automatiquement. Le raccourci de l'éditeur n'a pas de touche par défaut et n'agit que si un HUD militaire est présent. Candidats natifs non compilés ; raccordement au HUD Zombies, contours 3D spécifiques au spectateur et validation Minecraft restent à réaliser.

### Socle 44 — identité des alliés
Seuls les alliés présents dans le HUD et dans les marqueurs actifs du joueur local sont éligibles au rendu. Couleur BR verte, équipe arène bleue, neutralisé orange ; étiquette nom/distance/PV/armure ou « À terre ». Portée initiale 96 blocs, expiration après 1 seconde sans nouveau HUD, masquage via TEAM. Hors arène, sans joueur local ou après changement de connexion/monde, aucun marqueur militaire. Pas de modification des équipes ni du glowing serveur. Le rendu candidat et les mixins client optionnels sont non compilés ; suivi des entités et visibilité réelle derrière les obstacles restent à valider. Maps définitives reportées.

### Entrées militaires en arène — socle 45
Les demandes de raccourcis sont authentifiées par la connexion, liées à un HUD vivant récent (maximum 20 ticks), au match et à la vie. Une seule intention par tick HUD accepté. Le serveur choisit l'équipement effectivement attribué, vérifie les charges et bonus disponibles, puis exige l'accord d'un adaptateur physique. Les commandes spatiales restent des jetons serveur à usage unique ; les callbacks de résolution et de récupération de colis ne sont pas exposés au réseau. Aucun effet physique n'est activé par défaut. Les raccourcis candidats sont non attribués, réservés à Domination et Match à mort. Le scanner, l'intégration physique, les traductions des touches et les essais natifs restent nécessaires.

### Retours de combat (socle 46)
- Le serveur transmet uniquement les durées personnelles des effets flash, étourdissement et brûlure dans le HUD v11. Le client les efface en cas de mort, fin de match ou perte du contexte, et expire l'affichage après une seconde sans actualisation. Voile progressif sans clignotement, maximum provisoire 185/255. Aucun nouvel effet de dégâts ou mouvement.
- Les bonus gagnés déclenchent un signal sonore personnel candidat. Particules ponctuelles décoratives, bornées et réservées au roster proche (32 blocs). Raccordement physique et validation native encore nécessaires ; aucune destruction de l'arène. Les cartes définitives restent reportées.

## Socle 47
La bombe nucléaire se déclenche automatiquement sur la 30e élimination admissible (si la partie n'a pas déjà été terminée par son score). Protocole HUD v12 : renseignement radar/scanner privé, séparé des marqueurs alliés. Portée scanner provisoire 32 blocs horizontaux, écho de 2 s, délai 5 s déjà existant. Les positions proviennent uniquement de la frame serveur ; aucune cible fournie par le client. Le brouillage bloque le radar mais pas le scanner cardiaque selon le modèle existant ; à confirmer en jeu. Le candidat NeoForge reste non compilé.

## Socle 48
Effets spatiaux gérés par session : fumée décorative pendant 200 ticks, cadence de 10 ticks, au plus 64 nuages, paramètres provisoires. Sons localisés à l'impact et filtrés par roster, instance, limites et portée 32 blocs. Aucun changement de protocole ; l'adaptateur physique doit toujours valider l'impact avant résolution. Le moteur de projectile, l'occultation et le branchement natif restent à réaliser.

## Socle 49
Simulation des vols exclusivement côté serveur, commandés par jetons existants. Un adaptateur de confiance doit fournir origine, mouvement, durée, collision sur segment, cibles et rendu. Les vols sont annulés à la sortie des limites, sur terrain indisponible ou après invalidation du jeton. L'impact utilise la dernière position valide avant une collision ; le rebond et les entités natives ne sont pas implémentés. Sans adaptateur de vol, l'ancien chemin natif reste inchangé. Fumée : rayon provisoire de 3 blocs, occultation géométrique des perceptions des bots, sans effet sur la détection radar ou scanner. Le contrôle final de tir natif nécessite le branchement de `smokeObscures`. Aucune compilation NeoForge ni validation en jeu.

## Socle 50 — Atouts physiques
Projection serveur en lecture seule, recalculée par action pour la vie en cours. Aucun atout de classe hors arène, en introduction, en Battle Royale, après la mort ou pour une session/dimension différente. Si les atouts du salon sont désactivés, tous les facteurs sont neutres. Les valeurs de MilitaryEquipment restent inchangées. Le candidat natif de déplacement n'est pas branché ; son modificateur transitoire doit être retiré avant restauration. Les raccordements effectifs à TaCZ et à l'endurance restent à faire. La régénération reste autoritaire dans ArenaMatch, sans ajout de potion native. Aucun changement des maps ou du JAR 3.7.3.

## Socle 51 — Récupération temporaire des munitions
Pillard : récupération directe provisoire après élimination ennemie par tir validé, uniquement pour un joueur humain en vie dans Domination ou Match à mort encore en cours, avec atout actif, arme de classe autorisée et sauvegarde de survie correspondant à la session. Une attribution au plus par élimination traitée, limitée au calibre de l'arme et à la place disponible. Quantité provisoire : un chargeur de base, maximum deux chargeurs en réserve ; les stocks déjà supérieurs ne sont pas supprimés. Pas de modification du chargeur en cours, pas de dépôt au sol, pas d'attribution en Battle Royale, pas d'attribution à la fin de partie. Le port est désactivé par défaut, le raccordement natif TaCZ doit être compilé et validé avant activation ; les transferts temporaires, Curios et les autres effets des atouts restent à finaliser.

## Socle 52 — Isolement des équipements temporaires
Les équipements de match ne doivent pas transiter vers le monde normal. La politique serveur distingue état normal, partie active physiquement vérifiée, et récupération verrouillée. En partie, les mouvements internes et l'usage des objets équipés restent permis ; les transferts externes et actions non classées sont refusés par défaut. Les services serveur autoritaires de kit, loot et restauration restent distincts. Tant qu'une sauvegarde de survie reste en attente hors match, l'accès normal est refusé. Une erreur de restauration individuelle ne doit pas empêcher les autres restaurations, et une session avec une erreur ne peut être libérée avant reprise. Ce socle fournit la politique et un helper natif candidat ; les hooks natifs pré-mutation, le curseur, les slots Curios et la validation en jeu restent nécessaires. Aucun nouveau JAR.

## Socle 53 — Présence et reprise de session
Le serveur mémorise une absence après fermeture authentifiée et dispose de 6 000 ticks de grâce (cinq minutes nominales ; durée réelle dépendante du TPS). La reconnexion doit passer par l'admission et restaurer l'état militaire existant, non le kit initial. L'introduction attend ou expire ; les actions et respawns d'arène du joueur absent sont interdits, ses commandes d'équipement pendantes sont annulées sans remboursement. Un départ expiré suit la restauration persistante, avec récupération à la prochaine connexion si nécessaire. Arrêt de la session lorsque plus aucun humain connecté ne reste, hors fin normale déjà déterminée. La substitution physique par bot en D/M et le corps persistant en BR ne sont pas encore implémentés ; prévoir une identité distincte, un transfert atomique et aucune récompense personnelle pour les actions autonomes d'un remplaçant. Les tests autonomes ne valident pas les événements natifs ni le comportement en jeu.

## Socle 54 — Transfert d'identité à la déconnexion
Identité de remplacement distincte, réservée pendant l'absence en arène ; aucun gain personnel par ce remplaçant, actuellement non admis au combat. Le roster dynamique et les entités natives restent à intégrer. En BR, un port serveur optionnel peut matérialiser un corps vulnérable sans kit supplémentaire ; seules les liaisons de session actives sont acceptées. L'état du modèle (PV, armure, vie) reste autoritaire, la reconnexion doit transférer cet état ou rester bloquée. Les actions commencées sont annulées à la déconnexion et le rachat hors ligne est provisoirement interdit. Suppression idempotente du corps avant restauration ; en cas d'erreur, garder la sauvegarde et exiger la récupération. Le port par défaut ne matérialise aucun corps. Tests Java sur adaptateur simulé uniquement.

## Socle 55 — Remplaçants actifs dans le modèle d'arène
Les bots de remplacement prennent une identité indépendante et l'équipe de l'absent, avec un kit standard et la difficulté du salon. Leurs actions alimentent le score de leur équipe, sans XP ou statistiques personnelles attribuées à l'absent. Les éliminations contre eux comptent comme des éliminations de bots. L'humain conserve son état et ses statistiques ; son remplaçant est retiré à la reprise ou au départ. Le score individuel du bot est retiré avec lui. La création physique exige une confirmation serveur, un spawn sûr et le respect du plafond de bots et des limites du HUD ; le retrait doit être idempotent et sans loot. Par défaut, le port n'active pas ces entités. Implémentation physique Minecraft et TaCZ, validation de leur équipement et comportement en jeu encore nécessaires. Pas de changement du corps déconnecté BR du socle 54.

## Socle 56 — Bridge physique des remplaçants
- Autoriser uniquement dans un roster d'arène actif, pour un humain et son équipe réelle, avec une identité distincte non utilisée. Une seule réservation par absent. Ne pas admettre au roster physique tant que la création et la validation ne sont pas confirmées. La projection de vie reste nécessaire avant toute observation/action.
- À la suppression, révoquer roster, projection, observations et commandes avant retrait physique. Conserver le handle et la réservation en cas d'échec, puis réessayer la suppression. Ne jamais réutiliser un UUID retiré pendant la session. Le monde doit garantir l'annulation d'une création qui échoue avant retour d'un handle. Ne pas supprimer une entité étrangère.
- Le candidat NeoForge délègue le spawn à une autorité de session et les kits de bots à TaCZ ; le bootstrap doit implémenter les autorisations de réservation, le choix du spawn, l'enregistrement de l'entité et l'isolation native. Le corps BR reste inchangé. Pas de modification des règles ou du protocole réseau.

## Socle 57 — Corps déconnectés en Battle Royale
Le corps utilise un jeton unique par absence et une projection de vie autoritaire, jamais un second profil ou inventaire. Après élimination, supprimer le corps et révoquer son ciblage tout en conservant la réservation nécessaire à la reconnexion en spectateur. Un échec de création, de projection ou de suppression bloque le match pour récupération. Le port natif doit maintenir les chunks nécessaires jusqu'à suppression confirmée, empêcher les dégâts vanilla et le loot, et assurer le transfert authentifié et atomique sans nouveau kit. La silhouette stationnaire, la synchronisation du modèle et la délégation sont des candidats non compilés ; pose à terre et renderer restent à intégrer. Aucun changement de réseau ni d'équilibrage.

## Socle 58 — Routage des tirs natifs vers les corps BR
Le hook TaCZ doit annuler les dégâts natifs des événements dans le périmètre militaire avant traitement. Un corps tagué est un candidat, jamais une preuve d'identité. Le contrôleur exige que le propriétaire fourni par le registre physique de la session corresponde au propriétaire vivant/à terre du bail actif du modèle. Toute divergence, dimension étrangère, corps retiré ou hit direct vers un humain absent est refusé. Un projectile déjà traité pour ce combattant dans le même tick n'est pas réappliqué. Le contrôleur projette l'état du corps ; le hook ne reprojette pas la santé sous son identifiant natif. Aucun tir émis par le corps n'est accepté. Port de vérification désactivé par défaut ; bootstrap, collision et émission effective des événements TaCZ à vérifier en jeu.

## Socle 59 — Synchronisation physique
Le modèle reste propriétaire de la santé et de la vie ; le monde fournit uniquement les positions des entités authentifiées de la session. Une observation de corps est projetée sous l'identité de son combattant, jamais sous les deux identités. Exclure les spectateurs, absents sans corps, entités étrangères et positions hors limites. Les points Domination sont ordonnés A–E ; distance 3D au centre du bloc, rayon du manifeste, un seul objectif par combattant (plus proche, puis ordre alphabétique), choix provisoire. La santé native est proportionnelle à celle du modèle, avec un minimum de 1 pour ne pas déclencher une mort vanilla ; transitions de vie humaines et armure physique restent à intégrer via l'autorité centrale. Ne pas activer le candidat natif avant compilation et validation en jeu.

## Socle 60 — Cycle de vie humain
Distinguer le spectateur temporaire d'arène du spectateur éliminé en BR. Seul un humain présent, authentifié et dans la bonne session reçoit une projection de vie. Le modèle autorise le respawn d'arène uniquement après son délai et une confirmation du spawn physique ; aucune réapparition BR par ce chemin. Si aucun spawn n'est sûr, rester en attente. Le port natif ne doit jamais accorder de kit ou tuer le joueur vanilla pour une transition de vie militaire. Les joueurs à terre restent dans le mode de jeu militaire, leur pose et l'arrêt des actions sont projetés par le serveur ; le moteur valide les réanimations. Le candidat NeoForge propose le mode aventure, la pose de nage et le mode spectateur ; l'autorité centrale doit valider et appliquer les restrictions natives, la caméra, les limites, la reprise et le nettoyage avant restauration. Aucune modification du protocole réseau.

### Socle 61 — Contrat commun de projection physique
Pour chaque frame, le port monté construit une vue immuable du roster actuel (session et dimension exactes). Une autorisation exige la phase RUNNING, la même session, le membre intégral du roster, son type physique et une preuve indépendante d'inscription. Les membres humains et les corps doivent appartenir aux humains de la session, les bots ne doivent pas appartenir à cet ensemble ; un corps est réservé au Battle Royale. Une preuve absente ou divergente est refusée. Les positions et objectifs conservent les règles du socle 59 et les états de vie celles du socle 60. Le candidat MinecraftSessionProjection centralise ces délégations sans dupliquer les ticks, les kits ni les dégâts. Il doit être créé pour chaque session montée et retiré lors du nettoyage ; il ne fournit pas encore le port complet, la suspension des actions TaCZ, le validateur de respawn, ni la restauration native. Compilation et tests Minecraft obligatoires avant activation.

### Socle 62 — Ordre de fermeture d'une session
Après arrêt normal ou abandon global, interdire les nouvelles actions, neutraliser la simulation et les effets différés, demander au port de confirmer l'arrêt physique, puis restaurer et vérifier chaque sauvegarde, puis nettoyer les entités et décharger la carte. Si l'arrêt physique échoue, retenir la session et toutes ses sauvegardes ; si une restauration échoue, tenter les autres restaurations indépendantes. Les restaurations déjà confirmées ne sont pas rejouées ; les absents gardent une sauvegarde active pour le login. La confirmation d'arrêt est propre à la session et ne doit pas être rejouée après restauration réussie. La préparation qui échoue pendant la capture, avant tout montage, ne demande pas le nettoyage d'un monde inexistant. Le port natif doit implémenter l'arrêt, même après préparation partielle, et prouver le retour en survie dans Minecraft avant activation. Aucune modification du protocole ou des règles d'XP.

### Socle 63 — Autorité des interactions natives
Les actions d'équipement ordinaires sont admises en partie uniquement si le joueur vivant appartient à l'instance vérifiée et si son état de récupération est compatible. Les joueurs à terre ou spectateurs n'utilisent ni objets ni portes natives ; les actions BR autorisées passent par le contrôleur dédié. Le candidat NeoForge refuse le ramassage et les interactions vanilla interdites avant mutation. Les clics des menus d'inventaire, dépôts avant retrait, slots Curios, actions TaCZ et transports restent à raccorder et valider avant activation. Aucun changement de règles de progression.

### Socle 64 — Isolation des mutations d'inventaire et voyages
Le serveur décide avant mutation selon NORMAL / MATCH / LOCKED. Dans MATCH, le menu vanilla personnel exact et ses slots d'inventaire joueur uniquement permettent SWAP (0–8 ou 40, capacité cible suffisante) et QUICK_MOVE (bouton 0 ou 1), avec curseur vide ; les autres clics sont refusés. Les transferts Curios ne sont pas encore validés. En LOCKED, aucune action d'inventaire ordinaire. Les voyages ordinaires d'un joueur protégé et l'entrée non autorisée vers la dimension militaire sont refusés ; seul le port de confiance peut ouvrir un contexte temporaire correspondant à l'identité et la dimension. Une restauration ne ferme pas un menu suspect, mais conserve le verrou et la sauvegarde pour récupération. Les hooks NeoForge et mixins sont des candidats non compilés, et les voies de mutation non couvertes doivent être vérifiées avant activation. Java : 55 suites, 21 210 vérifications annoncées.
