#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT
find src/main/java src/test/java -name '*.java' -print0 | xargs -0 javac --release 21 -encoding UTF-8 -Xlint:all -d "$build"
cp -a src/main/resources/. "$build/"
java -ea -cp "$build" fr.reapxr.games.core.CoreTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaMatchTest

java -ea -cp "$build" fr.reapxr.games.core.RoyaleTest

java -ea -cp "$build" fr.reapxr.games.core.BotBrainTest

java -ea -cp "$build" fr.reapxr.games.core.ArmoryTest

java -ea -cp "$build" fr.reapxr.games.core.ChallengesTest

java -ea -cp "$build" fr.reapxr.games.core.StatisticsTest

java -ea -cp "$build" fr.reapxr.games.core.ProfileTest

java -ea -cp "$build" fr.reapxr.games.core.CombatEventsTest

java -ea -cp "$build" fr.reapxr.games.core.RoyaleCombatBridgeTest

java -ea -cp "$build" fr.reapxr.games.core.ServerIntegrationTest

java -ea -cp "$build" fr.reapxr.games.core.PresenceTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaWorkspaceTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaEditorTest

java -ea -cp "$build" fr.reapxr.games.core.GamesLobbyTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryMenuViewsTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryDossierViewsTest

java -ea -cp "$build" fr.reapxr.games.core.HudViewsTest

java -ea -cp "$build" fr.reapxr.games.core.GamesNetworkTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaEffectsTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryMatchControllerTest

java -ea -cp "$build" fr.reapxr.games.core.BotMatchRuntimeTest

java -ea -cp "$build" fr.reapxr.games.core.RoyaleInteractionsTest

java -ea -cp "$build" fr.reapxr.games.core.RoyaleTacticsTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryEventsTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryAdministrationTest

java -ea -cp "$build" fr.reapxr.games.core.NetworkAdmissionTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryRuntimeBindingTest

java -ea -cp "$build" fr.reapxr.games.core.PhysicalIntegrationTest

java -ea -cp "$build" fr.reapxr.games.core.RestorationVerifierTest

java -ea -cp "$build" fr.reapxr.games.core.BotEntityBridgeTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryMenusTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryDossierMenusTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaEditorMenusTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryVisualThemeTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryVisualAssetsTest
java -ea -cp "$build" fr.reapxr.games.core.MilitaryOperatorAssetsTest

java -ea -cp "$build" fr.reapxr.games.core.MilitaryGamesHomeTest

java -ea -cp "$build" fr.reapxr.games.core.HudLayoutEditorTest

java -ea -cp "$build" fr.reapxr.games.core.AllyOverlayTest

java -ea -cp "$build" fr.reapxr.games.core.CombatFeedbackTest

java -ea -cp "$build" fr.reapxr.games.core.SpatialCombatCuesTest
java -ea -cp "$build" fr.reapxr.games.core.ArenaProjectilesTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaPerkProjectionTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaAmmoPolicyTest

java -ea -cp "$build" fr.reapxr.games.core.EquipmentIsolationTest

java -ea -cp "$build" fr.reapxr.games.core.MatchPresenceTest

java -ea -cp "$build" fr.reapxr.games.core.OfflineAvatarsTest

java -ea -cp "$build" fr.reapxr.games.core.ArenaReplacementTest

java -ea -cp "$build" fr.reapxr.games.core.RoyaleBodyBridgeTest
java -ea -cp "$build" fr.reapxr.games.core.PhysicalMatchFrameTest

java -ea -cp "$build" fr.reapxr.games.core.HumanLifeProjectionTest

java -ea -cp "$build" fr.reapxr.games.core.PhysicalSessionAuthorityTest

java -ea -cp "$build" fr.reapxr.games.core.MatchCleanupOrderTest

java -ea -cp "$build" fr.reapxr.games.core.InventoryMutationGateTest

java -ea -cp "$build" fr.reapxr.games.core.ReapxrHomeLayoutTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieRulesTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieShopRulesTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieRunTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieRecordBookTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieCommerceTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieLifeTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieProgressTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieHudTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieHudWireTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieShopSessionTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieInteractionsTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieEffectsTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombiePowerEffectsTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieSpawnBridgeTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieCombatTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieSessionTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieServerRuntimeTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieGroupAdmissionTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieArenaAccessTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieDamageRouterTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieHostAssemblyTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieArenaPlanTest

java -ea -cp "$build" fr.reapxr.games.zombies.ZombieInfrastructureTest

java -ea -cp "$build" fr.reapxr.games.core.ReapxrServerRuntimeTest

java -ea -cp "$build" fr.reapxr.games.core.PvpTrialMapsTest

java -ea -cp "$build" fr.reapxr.games.core.PvpTrialLayoutTest

java -ea -cp "$build" fr.reapxr.games.core.DominationBotSitesTest
