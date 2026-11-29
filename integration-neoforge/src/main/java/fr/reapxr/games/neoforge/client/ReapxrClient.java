package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.neoforge.ReapxrMod;
import fr.reapxr.games.zombies.ZombieHudCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = ReapxrMod.ID, dist = Dist.CLIENT)
public final class ReapxrClient {
    private final MilitaryClientEndpoint endpoint = new MilitaryClientEndpoint();

    public ReapxrClient(ModContainer mod) {
        mod.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> home(parent));
        NeoForge.EVENT_BUS.addListener(this::commands);
        var cache = new ZombieHudCache();
        ReapxrMod.bindZombieHud(new ZombieHudEndpoint(cache));
        ReapxrMod.bindZombieShopClient(new ZombieShopScreen.Endpoint());
        new ZombieHudRenderer(cache, endpoint::hudProfiles).register(NeoForge.EVENT_BUS);
        ReapxrMod.bindTrialHud(endpoint);
        ReapxrMod.bindMilitaryClient(endpoint);
        new MilitaryHudRenderer(endpoint).register(NeoForge.EVENT_BUS);
    }

    private Screen home(Screen parent) {
        var connection = Minecraft.getInstance().getConnection();
        var command = connection == null ? null : connection.getCommands().getRoot().getChild("reapxr_zombies");
        boolean zombies = command != null && command.getChild("start") != null && command.getChild("wave") != null;
        return new MilitaryGamesHomeScreen(parent, endpoint, zombies);
    }

    private void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("reapxr").executes(context -> {
            var client = Minecraft.getInstance();
            client.tell(() -> client.setScreen(home(null)));
            return 1;
        }));
    }
}
