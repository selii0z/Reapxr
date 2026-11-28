package fr.reapxr.nativetest;

import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.item.IGun;
import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.*;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Real native entry/kit/cleanup adapters exercised with a mock network connection.
 * Not a full match: no combat scheduler, XP or client rendering enabled here. */
final class PvpFighterTests {
    private PvpFighterTests(){}
    static void exercise(ServerLevel level,ArenaSessionManager manager,GameCoordinator.Session session,
                         ArenaDefinition map,MapRotation.Variant variant,UUID human)throws IOException{
        var server=level.getServer();
        var player=InventoryTests.connectedPlayer(server.overworld(),new GameProfile(human,"ReapxrTrial"));
        var catalog=ArmoryCatalog.base();
        var rank=MilitaryRank.initial();
        var preset=new MilitaryArmory(catalog).presets().getFirst();
        var quick=GamesLobby.Settings.quick(variant);
        int size=variant==MapRotation.Variant.BR?16:2;
        var settings=new GamesLobby.Settings(variant,GamesLobby.Preset.CUSTOM,size,variant==MapRotation.Variant.BR?4:0,
                quick.difficulty(),true,quick.rules(),Set.of(),true,true,true);
        var arena=new ArrayList<ArenaMatch.Fighter>();
        var royale=new ArrayList<RoyaleMatch.Fighter>();
        var botIds=new ArrayList<UUID>();
        for(int i=0;i<size;i++){
            UUID id=i==0?human:UUID.randomUUID();
            if(i!=0)botIds.add(id);
            if(variant==MapRotation.Variant.BR)royale.add(new RoyaleMatch.Fighter(id,i/4,i!=0));
            else arena.add(new ArenaMatch.Fighter(id,i==0?ArenaMatch.Side.BLUE:ArenaMatch.Side.RED,i!=0));
        }
        var plan=new GamesLobby.Plan(settings,Set.of(human),arena,royale,false,map.id());
        var assigned=MinecraftPvpTrialTerrain.assignments(map,plan);
        var kit=variant==MapRotation.Variant.BR?MatchLoadouts.starter(catalog):MatchLoadouts.project(preset,settings,catalog,rank);
        var slots=MinecraftModSlotRegistry.forInstalledMods(Set.of(),Map.of());
        var codec=new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots));
        var snapshots=new SurvivalSnapshotStore(Files.createTempDirectory("reapxr-pvp-fighters"));
        var installer=new PhysicalKitInstaller<>(snapshots,catalog,new MinecraftKitPort(server,
                (id,p)->session.id().equals(id)&&p==player&&manager.allowsEntry(level.dimension().location().toString(),p.getUUID())));
        var world=new MinecraftWorldPort(server,codec,new MinecraftWorldPort.Arena(){
            public boolean legacyActive(){return false;}
            public void prepare(GameCoordinator.Session s)throws IOException{throw new IOException("Fixture already mounted");}
            public MinecraftWorldPort.Destination spawn(UUID s,UUID p)throws IOException{
                if(!session.id().equals(s)||!human.equals(p))throw new IOException("Foreign player");
                return MinecraftPvpTrialTerrain.destination(level,map,assigned,p,player);
            }
            public void initialize(ServerPlayer p,UUID s)throws IOException{slots.isolate(p);installer.install(s,p.getUUID(),kit);}
            public boolean resume(ServerPlayer p,UUID s){return false;}
            public void depart(UUID p,UUID s){}
            public void quiesce(UUID s){}
            public void cleanup(UUID s){}
            public void cleanupOrphans(){}
        });
        var botWorld=new MinecraftBotWorld(level,map.bounds(),new MinecraftBotWorld.Binding(){
            public MilitaryBotEntity newBot(ServerLevel l)throws IOException{
                var bot=PvpTestEntities.BOT.get().create(l);
                if(bot==null)throw new IOException("Missing bot");
                return bot;
            }
            public boolean authorized(UUID s,UUID id){return session.id().equals(s)&&botIds.contains(id);}
            public boolean canFight(UUID id){return botIds.contains(id);}
            public boolean enemy(UUID actor,UUID target){return false;}
            public Optional<BotMatchRuntime.Senses> senses(PathfinderMob actor,long tick){return Optional.empty();}
            public boolean interact(PathfinderMob actor,String site){return false;}
        });
        var bots=new BotEntityBridge<>(botWorld);
        boolean prepared=false;
        var inv=player.getInventory();
        inv.clearContent();inv.selected=3;inv.setItem(3,new ItemStack(Items.EMERALD,13));
        var origin=player.position();
        byte[] snapshot=world.capture(human);
        snapshots.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(human,session.id(),snapshot));
        try{
            world.enter(human,session.id());
            var main=inv.getItem(0);var gun=IGun.getIGunOrNull(main);
            if(player.serverLevel()!=level||gun==null||!kit.allows(gun.getGunId(main).toString())||gun.getCurrentAmmoCount(main)<=0||inv.selected!=0)
                throw new IOException("Player kit or transfer not confirmed");
            bots.prepare(session.id(),plan);prepared=true;
            for(var id:botIds){
                var pos=assigned.get(id);
                bots.spawn(session.id(),id,new BotBrain.Pos(pos.x()+.5,pos.y(),pos.z()+.5));
                var bot=(MilitaryBotEntity)bots.entity(session.id(),id).orElseThrow();
                TaCZBotWeapons.equip(bot,kit);
                var ammo=TaCZBotWeapons.ammo(bot);
                if(ammo.magazine()<1||ammo.reserve()<1||bot.militaryActive())throw new IOException("Bot kit verification failed");
            }
            bots.start(session.id());
            for(var id:botIds)bots.projectBotLife(session.id(),id,new BotMatchRuntime.LifeProjection(BotBrain.Life.ALIVE,100,100,0));
            for(var id:botIds)if(!((MilitaryBotEntity)bots.entity(session.id(),id).orElseThrow()).militaryActive())throw new IOException("Bot activation failed");
            bots.freeze(session.id());
            for(var id:botIds)if(((MilitaryBotEntity)bots.entity(session.id(),id).orElseThrow()).militaryActive())throw new IOException("Bot freeze failed");
        }finally{
            try{if(prepared)bots.cleanup(session.id());}
            finally{
                if(!world.restoreAndPersist(human,snapshots.read(human).orElseThrow().payload()))throw new IOException("Player restore failed");
                snapshots.acknowledgeRestored(human,session.id());
            }
        }
        if(player.serverLevel()!=server.overworld()||player.position().distanceToSqr(origin)>.01||inv.selected!=3||!inv.getItem(3).is(Items.EMERALD)||inv.getItem(3).getCount()!=13||snapshots.hasPending(human))
            throw new IOException("Survival restoration mismatch");
        for(int i=0;i<inv.getContainerSize();i++)if(i!=3&&!inv.getItem(i).isEmpty())throw new IOException("Temporary kit leaked");
        for(var id:botIds)if(level.getEntity(id)!=null)throw new IOException("Bot leaked");
        server.getPlayerList().remove(player);
        System.getLogger("REAPXR/PvP").log(System.Logger.Level.INFO,"PASS: physical fighter entry and restoration "+map.id()+" ("+botIds.size()+" bots)");
    }
}
