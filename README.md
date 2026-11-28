# REAPXR

Mod multijoueur indépendant pour Minecraft 1.21.1 / NeoForge 21.1 / Java 21, issu du socle 64 de Field Orders.

## Interface validée
- Menu noir et acier, accents rouges, bandeau REAPXR.
- Onglets : Multi, Récompenses, Prestige, Groupe, Quêtes, Paramètres.
- Colonne profil : Opérateur puis Prestige.
- Quatre cartes : Zombies, Battle Royale, Domination, Match à mort.
- Aperçu à droite et bouton Lancer le mode ouvrant le salon correspondant.
- Données de progression fournies par le serveur ; aucun niveau ni récompense fictifs de la maquette.

## Migration
Le socle 64 constitue la base cumulative. Le namespace Java et les ressources sont transférés vers `reapxr`. Le mode Zombies historique doit encore être extrait du mod d'origine : le socle 64 ne contient que son point d'entrée. Les contrats, expéditions, XP Aventurier/Oméga et le wipe SAPHXR ne font pas partie de REAPXR.

## État
Dépôt en initialisation ; le code cumulatif, les ressources et les adaptateurs natifs doivent encore être importés et validés. Ce dépôt n'est pas encore un mod installable. Le build natif nécessite les dépendances NeoForge et TaCZ, puis une validation client/serveur.
