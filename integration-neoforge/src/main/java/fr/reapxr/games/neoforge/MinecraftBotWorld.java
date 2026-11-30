package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.util.*;

/** Candidate, not registered or compiled. Factory must create a dedicated goal-free
 * registered mob, never repurpose an existing survival entity. */
public final class MinecraftBotWorld implements BotEntityBridge.World<PathfinderMob> {
    public interface Binding {
        MilitaryBotEntity newBot(ServerLevel level)throws IOException;
        boolean authorized(UUID session,UUID id);
        boolean canFight(UUID id);
        boolean enemy(UUID actor,UUID target);
        default boolean smokeObscures(BotBrain.Pos from,BotBrain.Pos to){return false;}
        Optional<BotMatchRuntime.Senses> senses(PathfinderMob actor,long tick)throws IOException;
        boolean interact(PathfinderMob actor,String site)throws IOException;
    }
    private final ServerLevel level;private final ArenaDefinition.Bounds bounds;private final Binding binding;private final boolean teamUniforms;
    private static final String TAG="reapxr.military_bot";
    private record Route(BlockPos target, double x, double z, int checkedAt){}
    private final Map<UUID,Route> routes=new HashMap<>();
    private final Map<UUID,Map<BlockPos,Integer>> rejected=new HashMap<>();
    private void rejectRoute(PathfinderMob e,BlockPos target){
        routes.remove(e.getUUID());
        rejected.computeIfAbsent(e.getUUID(),id->new HashMap<>()).put(target,e.tickCount+100);
        e.getNavigation().stop();
    }
    private boolean routeRejected(PathfinderMob e,BlockPos target){
        var failures=rejected.get(e.getUUID());if(failures==null)return false;
        failures.entrySet().removeIf(entry->entry.getValue()<=e.tickCount);
        return failures.containsKey(target);
    }
    private void resetRoute(PathfinderMob e){routes.remove(e.getUUID());rejected.remove(e.getUUID());}
    public MinecraftBotWorld(ServerLevel level,ArenaDefinition.Bounds bounds,Binding binding){this(level,bounds,binding,false);}
    public MinecraftBotWorld(ServerLevel level,ArenaDefinition.Bounds bounds,Binding binding,boolean teamUniforms){this.level=Objects.requireNonNull(level);this.bounds=Objects.requireNonNull(bounds);this.binding=Objects.requireNonNull(binding);this.teamUniforms=teamUniforms;}
    private boolean inside(BlockPos p){return bounds.contains(new ArenaDefinition.Block(p.getX(),p.getY(),p.getZ()))&&level.hasChunkAt(p);}
    private static String tag(UUID session){return "reapxr.session."+session;}
    @Override public PathfinderMob create(UUID session,UUID id,int team,BotBrain.Pos spawn)throws IOException{
        var p=BlockPos.containing(spawn.x(),spawn.y(),spawn.z());
        if(!inside(p)||!inside(p.above())||!inside(p.below())||!binding.authorized(session,id)||level.getEntity(id)!=null)throw new IOException("Invalid bot spawn");
        var bot=Objects.requireNonNull(binding.newBot(level));
        if(bot.level()!=level||bot.isRemoved()||level.getEntity(bot.getUUID())!=null)throw new IOException("Factory must supply a new bot");
        bot.setUUID(id);bot.militaryActive(false);bot.addTag(TAG);bot.addTag(tag(session));bot.setPersistenceRequired();bot.setCanPickUpLoot(false);bot.setSilent(true);
        // Keep the existing equipment properties; only tint the leather vest in team arenas.
        bot.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        var vest=new ItemStack(Items.LEATHER_CHESTPLATE);
        if(teamUniforms&&(team==0||team==1))
            vest.set(DataComponents.DYED_COLOR,new DyedItemColor(team==0?0x2868C4:0xB62D36,false));
        bot.setItemSlot(EquipmentSlot.CHEST,vest);
        bot.setItemSlot(EquipmentSlot.LEGS,new ItemStack(Items.LEATHER_LEGGINGS));
        bot.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.LEATHER_BOOTS));
        for(var slot:EquipmentSlot.values())bot.setDropChance(slot,0f);
        bot.moveTo(spawn.x(),spawn.y(),spawn.z(),0f,0f);
        if(!MinecraftArenaSpawn.safe(level,bounds,bot,bot.getBoundingBox(),spawn.x(),spawn.y(),spawn.z())){bot.discard();throw new IOException("Bot spawn obstructed or unsafe");}
        try{if(!level.addFreshEntity(bot))throw new IOException("Bot spawn refused");}
        catch(IOException|RuntimeException ex){bot.discard();throw ex;}
        return bot;
    }
    @Override public boolean valid(PathfinderMob e,UUID session,UUID id){
        boolean valid=e.level()==level&&!e.isRemoved()&&id.equals(e.getUUID())&&e.getTags().contains(TAG)
                &&e.getTags().contains(tag(session))&&level.getEntity(id)==e;
        if(!valid)System.getLogger(MinecraftBotWorld.class.getName()).log(System.Logger.Level.WARNING,
            "Bot identity verification failed: sameLevel="+(e.level()==level)+", removed="+e.isRemoved()
            +", uuid="+id.equals(e.getUUID())+", tags="+e.getTags().contains(TAG)+"/"+e.getTags().contains(tag(session))
            +", registered="+(level.getEntity(id)==e)+", loaded="+level.hasChunkAt(e.blockPosition())
            +", ticking="+level.isPositionEntityTicking(e.blockPosition()));
        return valid;
    }
    private void requireOwned(PathfinderMob e,UUID session,UUID id)throws IOException{
        var registered=level.getEntity(id);
        if(!(e instanceof MilitaryBotEntity)||!id.equals(e.getUUID())||!e.getTags().contains(TAG)
                ||!e.getTags().contains(tag(session))||e.level()!=level
                ||(registered!=null&&registered!=e))
            throw new IOException("Foreign bot handle: "+id);
    }
    @Override public void freezeOwned(PathfinderMob e,UUID session,UUID id)throws IOException{
        requireOwned(e,session,id);
        if(e.isRemoved())return; // verified owned handle, no active entity to freeze
        if(level.getEntity(id)!=e){
            // A no-save avatar can be unloaded. Revoke its retained handle before
            // restoring players; it cannot be reintroduced by a later chunk load.
            e.discard();
            if(!e.isRemoved())throw new IOException("Detached bot removal failed: "+id);
            return;
        }
        deactivate(e);
    }
    @Override public void remove(PathfinderMob e,UUID session,UUID id)throws IOException{
        requireOwned(e,session,id);resetRoute(e);
        if(!e.isRemoved()){if(e instanceof MilitaryBotEntity bot){bot.militaryActive(false);TaCZBotWeapons.suspend(bot);}e.getNavigation().stop();e.discard();}if(!e.isRemoved())throw new IOException("Bot removal not confirmed");
    }
    @Override public Optional<BotMatchRuntime.Senses> observe(PathfinderMob e,long tick)throws IOException{var sensed=binding.senses(e,tick);if(sensed.isEmpty())return sensed;var s=sensed.get();var a=TaCZBotWeapons.observeAmmo((MilitaryBotEntity)e);return Optional.of(new BotMatchRuntime.Senses(s.position(),a.magazine(),a.reserve(),s.busy(),s.recentlyHit(),s.enemies(),s.allies(),s.sites().stream().filter(site->!routeRejected(e,BlockPos.containing(site.pos().x(),site.pos().y(),site.pos().z()))).toList(),a.busy()));}
    @Override public boolean canFight(PathfinderMob e){return e instanceof MilitaryBotEntity bot&&bot.militaryActive()&&e.isAlive()&&inside(e.blockPosition())&&binding.canFight(e.getUUID());}
    @Override public boolean visibleEnemy(PathfinderMob e,UUID id){return level.getEntity(id) instanceof LivingEntity t&&t.isAlive()&&(!(t instanceof MilitaryBotEntity bot)||!bot.isInvisible())&&inside(t.blockPosition())&&binding.enemy(e.getUUID(),id)&&e.distanceToSqr(t)<=90*90&&e.hasLineOfSight(t)&&!binding.smokeObscures(new BotBrain.Pos(e.getX(),e.getEyeY(),e.getZ()),new BotBrain.Pos(t.getX(),t.getEyeY(),t.getZ()));}
    @Override public boolean navigate(PathfinderMob e,BotBrain.Pos dest){
        var p=BlockPos.containing(dest.x(),dest.y(),dest.z());if(!inside(p)||!inside(p.above()))return false;
        var nav=e.getNavigation();
        if(routeRejected(e,p))return false;
        if(e.distanceToSqr(dest.x(),dest.y(),dest.z())<2.25){nav.stop();routes.remove(e.getUUID());return true;}
        var previous=routes.get(e.getUUID());
        if(previous==null||!previous.target().equals(p)){
            routes.put(e.getUUID(),new Route(p,e.getX(),e.getZ(),e.tickCount));
        }else if(e.tickCount-previous.checkedAt()>=40){
            if(Math.hypot(e.getX()-previous.x(),e.getZ()-previous.z())<.75){rejectRoute(e,p);return false;}
            routes.put(e.getUUID(),new Route(p,e.getX(),e.getZ(),e.tickCount));
        }
        var existing=nav.getPath();
        if(existing!=null&&!nav.isDone()&&existing.getTarget().equals(p))return true;
        var path=nav.createPath(p,0);
        if(path==null||!path.canReach()){rejectRoute(e,p);return false;}
        for(int i=0;i<path.getNodeCount();i++){var node=path.getNode(i);var b=new BlockPos(node.x,node.y,node.z);if(!inside(b)||!inside(b.above())){rejectRoute(e,p);return false;}}
        if(!nav.moveTo(path,1.0)){rejectRoute(e,p);return false;}
        return true;
    }
    @Override public void project(PathfinderMob e,BotMatchRuntime.LifeProjection life)throws IOException{
        if(!(e instanceof MilitaryBotEntity bot)||!e.isAlive())throw new IOException("Bot entity invalid");
        if(!life.canFight()){bot.militaryActive(false);resetRoute(bot);stop(bot);TaCZBotWeapons.suspend(bot);}
        bot.setHealth(life.nativeHealth(bot.getMaxHealth()));bot.setInvisible(!life.visible());
        bot.militaryActive(life.canFight());
    }
    @Override public boolean place(PathfinderMob e,BotBrain.Pos dest){
        if(!(e instanceof MilitaryBotEntity bot)||bot.militaryActive()||!bot.isInvisible())return false;
        var target=e.getBoundingBox().move(dest.x()-e.getX(),dest.y()-e.getY(),dest.z()-e.getZ());
        if(!MinecraftArenaSpawn.safe(level,bounds,e,target,dest.x(),dest.y(),dest.z()))return false;
        e.moveTo(dest.x(),dest.y(),dest.z(),e.getYRot(),e.getXRot());return e.distanceToSqr(dest.x(),dest.y(),dest.z())<.01;
    }
    @Override public void stop(PathfinderMob e){e.getNavigation().stop();routes.remove(e.getUUID());}
    @Override public void deactivate(PathfinderMob e)throws IOException{
        if(!(e instanceof MilitaryBotEntity bot)||e.level()!=level)throw new IOException("Foreign bot deactivation");
        bot.militaryActive(false);
        e.getNavigation().stop();
        e.setDeltaMovement(0,0,0);
        TaCZBotWeapons.suspend(bot);
    }
    @Override public void fire(PathfinderMob e,UUID target,double error)throws IOException{if(canFight(e)&&visibleEnemy(e,target)&&level.getEntity(target) instanceof LivingEntity t)TaCZBotWeapons.fire((MilitaryBotEntity)e,t,error);}
    @Override public void reload(PathfinderMob e)throws IOException{if(canFight(e))TaCZBotWeapons.reload((MilitaryBotEntity)e);}
    @Override public boolean interact(PathfinderMob e,String site)throws IOException{return canFight(e)&&binding.interact(e,site);}
}
