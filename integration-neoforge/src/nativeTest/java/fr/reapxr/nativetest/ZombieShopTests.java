package fr.reapxr.nativetest;

import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import fr.reapxr.games.neoforge.ZombieMinecraftShop;
import fr.reapxr.games.zombies.ZombieInteractions;
import fr.reapxr.games.zombies.ZombieRun;
import fr.reapxr.games.zombies.ZombieShopProtocol.Request;
import fr.reapxr.games.zombies.ZombieShopProtocol.Status;
import fr.reapxr.games.zombies.ZombieShopSession;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class ZombieShopTests {
    @GameTest(template = "empty")
    public static void physicalZombieShop(GameTestHelper test) {
        var player = InventoryTests.connectedPlayer(test, "ReapxrShop");
        var level = test.getLevel();
        var counter = test.absolutePos(new BlockPos(1, 2, 3));
        var id = player.getUUID();
        var session = UUID.randomUUID();
        var mystery=counter.offset(3,0,0);
        var regen=counter.offset(-3,0,0);
        var shop = new ZombieMinecraftShop(level,counter,Blocks.EMERALD_BLOCK,java.util.Map.of(
            300,new ZombieMinecraftShop.Machine(mystery,Blocks.GOLD_BLOCK),
            402,new ZombieMinecraftShop.Machine(regen,Blocks.COPPER_BLOCK)));
        var run = new ZombieRun(List.of(id), 0, true, 1);
        var interactions = new ZombieInteractions(session, level.dimension().location().toString(),
                run, shop.bind(session, p -> p == player));
        var purchases = new ZombieShopSession(run, interactions);
        for (int i = 0; i <= 2; i++) {
            level.setBlockAndUpdate(counter.north(i), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(counter.north(i).above(), Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(counter, Blocks.EMERALD_BLOCK.defaultBlockState());
        player.setPos(counter.getX() + .5, counter.getY(), counter.getZ() - 1.5);
        run.presence(id, true, false);
        test.assertTrue(purchases.open(id, player.connection).isEmpty(), "An arena player used the counter");
        test.assertTrue(run.begin() && run.activateDouble(id), "Could not prepare the purchase balance");
        for (var spawn = run.requestSpawn(); spawn.isPresent(); spawn = run.requestSpawn()) {
            var mob = UUID.randomUUID();
            test.assertTrue(run.confirmSpawn(spawn.orElseThrow(), mob) && run.death(mob, spawn.orElseThrow().token(), id),
                    "Could not settle the wave");
        }
        run.presence(id, true, true);
        var start = purchases.open(id, player.connection).orElseThrow();
        test.assertTrue(start.points() == 1000, "Unexpected first wave points");

        var inventory = player.getInventory();
        for (int slot = 0; slot < 36; slot++) inventory.setItem(slot, new ItemStack(Items.STONE, 64));
        var failed = purchases.handle(id, player.connection, new Request(start.token(), 1, 200, 1)).orElseThrow();
        test.assertTrue(failed.status() == Status.FAILED && failed.points() == 1000
                && inventory.getItem(0).getCount() == 64, "A failed delivery consumed points or changed inventory");

        inventory.setItem(0, ItemStack.EMPTY);
        var request = new Request(start.token(), 2, 200, 1);
        var ammo = purchases.handle(id, player.connection, request).orElseThrow();
        var stack = inventory.getItem(0);
        test.assertTrue(ammo.status() == Status.OK && ammo.points() == 850 && stack.getCount() == 30
                && IAmmo.getIAmmoOrNull(stack).getAmmoId(stack).toString().equals("tacz:9mm"),
                "Ammunition was not granted for the configured price");
        test.assertTrue(purchases.handle(id, player.connection, request).isEmpty() && stack.getCount() == 30,
                "A repeated purchase granted ammunition twice");

        level.setBlockAndUpdate(counter.north(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(counter.north().above(), Blocks.STONE.defaultBlockState());
        var closed = purchases.handle(id, player.connection, new Request(start.token(), 3, 100, 1)).orElseThrow();
        test.assertTrue(closed.status() == Status.CLOSED && run.view(id).points() == 850
                && purchases.open(id, player.connection).isEmpty(), "A purchase went through a wall");
        level.setBlockAndUpdate(counter.north(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(counter.north().above(), Blocks.AIR.defaultBlockState());

        player.setPos(counter.getX() + .5, counter.getY(), counter.getZ() - 6.5);
        test.assertTrue(purchases.open(id, player.connection).isEmpty(), "A distant player opened the shop");
        player.setPos(counter.getX() + .5, counter.getY(), counter.getZ() - 1.5);
        var reopened = purchases.open(id, player.connection).orElseThrow();
        inventory.setItem(1, ItemStack.EMPTY);
        var gun = purchases.handle(id, player.connection, new Request(reopened.token(), 1, 100, 1)).orElseThrow();
        var weapon = inventory.getItem(1);
        test.assertTrue(gun.status() == Status.OK && gun.points() == 400
                && IGun.getIGunOrNull(weapon).getGunId(weapon).toString().equals("tacz:glock_17"),
                "Weapon was not granted for the configured price");

        level.setBlockAndUpdate(counter, Blocks.AIR.defaultBlockState());
        test.assertTrue(purchases.open(id, player.connection).isEmpty(), "A removed counter still opened the shop");
        // A separate run tests the physical mystery box with a real TaCZ delivery.
        var boxRun=new ZombieRun(List.of(id),0,true,9);
        var boxSession=UUID.randomUUID();
        var boxInteractions=new ZombieInteractions(boxSession,level.dimension().location().toString(),
            boxRun,shop.bind(boxSession,p->p==player));
        var access=fr.reapxr.games.zombies.ZombieCommerce.Access.MACHINE;
        var ok=fr.reapxr.games.zombies.ZombieCommerce.Status.OK;
        boxRun.presence(id,true,false);
        test.assertTrue(boxRun.begin()&&boxRun.activateDouble(id),"Mystery balance setup failed");
        for(var spawn=boxRun.requestSpawn();spawn.isPresent();spawn=boxRun.requestSpawn()){
            var mob=UUID.randomUUID();
            test.assertTrue(boxRun.confirmSpawn(spawn.orElseThrow(),mob)&&boxRun.death(mob,spawn.orElseThrow().token(),id),"Mystery wave setup failed");
        }
        boxRun.presence(id,true,true);
        level.setBlockAndUpdate(mystery,Blocks.GOLD_BLOCK.defaultBlockState());
        for(int i=1;i<=2;i++){
            level.setBlockAndUpdate(mystery.north(i),Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(mystery.north(i).above(),Blocks.AIR.defaultBlockState());
        }
        player.setPos(mystery.getX()+.5,mystery.getY(),mystery.getZ()-1.5);
        test.assertTrue(boxInteractions.use(id,access,300)==ok&&boxRun.view(id).points()==50,"Mystery draw payment");
        var selected=boxRun.commerce().mystery(id).orElseThrow().offer();
        boxRun.tick();
        test.assertTrue(boxInteractions.use(id,access,300)==fr.reapxr.games.zombies.ZombieCommerce.Status.WAITING,"Claim before draw delay");
        for(int i=1;i<40;i++)boxRun.tick();
        test.assertTrue(boxInteractions.use(id,access,300)==fr.reapxr.games.zombies.ZombieCommerce.Status.FAILED
            &&boxRun.commerce().mystery(id).isPresent()&&boxRun.view(id).points()==50,"Full inventory lost mystery prize");
        inventory.setItem(2,ItemStack.EMPTY);boxRun.tick();
        test.assertTrue(boxInteractions.use(id,access,300)==ok&&boxRun.commerce().mystery(id).isEmpty()
            &&IGun.getIGunOrNull(inventory.getItem(2)).getGunId(inventory.getItem(2)).toString().equals(selected.taczId())
            &&boxRun.view(id).points()==50,"Mystery prize delivery failed");
        boxRun.tick();level.setBlockAndUpdate(mystery,Blocks.AIR.defaultBlockState());
        test.assertTrue(!boxInteractions.authorize(id,access,300),"Removed mystery machine still authorized");
        // Buy regeneration after two waves, then verify actual healing projection.
        var perkRun=new ZombieRun(List.of(id),0,true,17);
        var perkSession=UUID.randomUUID();
        var perkInteractions=new ZombieInteractions(perkSession,level.dimension().location().toString(),
            perkRun,shop.bind(perkSession,p->p==player));
        for(int wave=1;wave<=2;wave++){
            perkRun.presence(id,true,false);
            test.assertTrue(perkRun.begin()&&perkRun.activateDouble(id),"Perk wave setup failed");
            for(var spawn=perkRun.requestSpawn();spawn.isPresent();spawn=perkRun.requestSpawn()){
                var mob=UUID.randomUUID();
                test.assertTrue(perkRun.confirmSpawn(spawn.orElseThrow(),mob)&&perkRun.death(mob,spawn.orElseThrow().token(),id),"Perk wave kill failed");
            }
            for(int i=0;i<100;i++)perkRun.tick();
        }
        perkRun.presence(id,true,true);
        level.setBlockAndUpdate(regen,Blocks.COPPER_BLOCK.defaultBlockState());
        for(int i=1;i<=2;i++){
            level.setBlockAndUpdate(regen.north(i),Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(regen.north(i).above(),Blocks.AIR.defaultBlockState());
        }
        player.setPos(regen.getX()+.5,regen.getY(),regen.getZ()-1.5);
        long balance=perkRun.view(id).points();
        test.assertTrue(perkInteractions.use(id,access,402)==ok&&perkRun.view(id).points()==balance-1500
            &&perkRun.commerce().perks(id).contains(402),"Regeneration purchase failed");
        perkRun.tick();
        test.assertTrue(perkInteractions.use(id,access,402)==fr.reapxr.games.zombies.ZombieCommerce.Status.UNAVAILABLE
            &&perkRun.view(id).points()==balance-1500,"Duplicate perk charged");
        var effects=new fr.reapxr.games.neoforge.ZombieMinecraftEffects(
            new fr.reapxr.games.zombies.ZombieEffects(perkRun,perkSession,level.dimension().location().toString()),perkSession);
        perkRun.presence(id,true,false);test.assertTrue(perkRun.begin(),"Perk combat setup failed");
        player.setHealth(10);effects.tick(player,100);
        test.assertTrue(player.getHealth()==11,"Purchased regeneration not projected");
        effects.tick(player,100);test.assertTrue(player.getHealth()==11,"Regeneration applied twice");
        effects.clear(player);
        test.succeed();
    }
}
