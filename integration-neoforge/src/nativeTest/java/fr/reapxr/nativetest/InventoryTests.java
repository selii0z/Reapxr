package fr.reapxr.nativetest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import fr.reapxr.games.neoforge.MinecraftModSlotRegistry;
import fr.reapxr.games.neoforge.MinecraftPlayerSnapshot;
import fr.reapxr.games.neoforge.MinecraftSurvivalState;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@Mod("reapxr_native_tests")
@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class InventoryTests {
    public InventoryTests(net.neoforged.bus.api.IEventBus modBus) {
        PvpTestEntities.register(modBus);
        if (Boolean.getBoolean("reapxr.zombies.trial")) new ZombieTrial().register();
        if (Boolean.getBoolean("reapxr.pvp.terrain")) new PvpTerrainTests().register();
    }

    @GameTest(template = "empty")
    public static void vanillaSnapshot(GameTestHelper helper) throws IOException {
        var player = connectedPlayer(helper, "ReapxrTest");
        var slots = new MinecraftModSlotRegistry(Set.of(), Map.of());
        var codec = new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots));
        var inventory = player.getInventory();
        inventory.selected = 3;
        inventory.setItem(3, new ItemStack(Items.EMERALD, 13));
        player.inventoryMenu.setCarried(new ItemStack(Items.APPLE));
        try {
            codec.capture(player);
            helper.fail("Accepted a non-empty cursor");
        } catch (IOException expected) {
            helper.assertTrue(player.inventoryMenu.getCarried().is(Items.APPLE), "Capture displaced the cursor item");
        }
        player.inventoryMenu.setCarried(ItemStack.EMPTY);
        byte[] snapshot = codec.capture(player);
        inventory.setItem(3, new ItemStack(Items.DIRT));
        var tag = NbtIo.readCompressed(new ByteArrayInputStream(snapshot), NbtAccounter.unlimitedHeap());
        var malformed = new ListTag();
        malformed.add(StringTag.valueOf("wrong item type"));
        tag.put("inventory", malformed);
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        try {
            codec.restoreAndVerify(player, out.toByteArray());
            helper.fail("Accepted an invalid inventory list");
        } catch (IOException expected) {
            helper.assertTrue(inventory.getItem(3).is(Items.DIRT), "Invalid snapshot changed the live inventory");
        }
        codec.restoreAndVerify(player, snapshot);
        helper.assertTrue(inventory.selected == 3 && inventory.getItem(3).is(Items.EMERALD)
                && inventory.getItem(3).getCount() == 13, "Hotbar restoration failed");
        helper.succeed();
    }
    static ServerPlayer connectedPlayer(GameTestHelper helper, String name) {
        return connectedPlayer(helper, new GameProfile(UUID.randomUUID(), name));
    }

    static ServerPlayer connectedPlayer(GameTestHelper helper, GameProfile profile) {
        return connectedPlayer(helper.getLevel(), profile);
    }

    static ServerPlayer connectedPlayer(net.minecraft.server.level.ServerLevel level, GameProfile profile) {
        var client = ClientInformation.createDefault();
        var player = new ServerPlayer(level.getServer(), level, profile, client);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        var cookie = new CommonListenerCookie(profile, 0, client, false, ConnectionType.NEOFORGE);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }
}
