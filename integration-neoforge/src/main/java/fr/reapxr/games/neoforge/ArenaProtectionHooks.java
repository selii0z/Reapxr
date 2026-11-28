package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaIsolation;
import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.core.ArenaProtection.Action;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import fr.reapxr.games.core.EquipmentIsolation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.DoorBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/** Candidate, not compiled. Adds pre-pickup and ordinary interaction gates to native damage and block protection.
 * Do not enable a match until remaining mutation, container, item, travel and mod hooks exist.
 * Lookup must remain available during startup and recovery, not just RUNNING. */
public final class ArenaProtectionHooks {
    private final Function<MinecraftServer,ArenaIsolation> lookup;
    private final Function<MinecraftServer,MinecraftEquipmentGate> equipment;
    public interface EquippedUse { boolean allowed(ServerPlayer player,ItemStack stack); }
    private final EquippedUse equippedUse;
    private final Function<MinecraftServer,ZombieMinecraftDamage> zombies;
    public ArenaProtectionHooks(Function<MinecraftServer,ArenaIsolation> lookup,Function<MinecraftServer,MinecraftEquipmentGate> equipment,EquippedUse equippedUse){this(lookup,equipment,equippedUse,s->null);}
    public ArenaProtectionHooks(Function<MinecraftServer,ArenaIsolation> lookup,Function<MinecraftServer,MinecraftEquipmentGate> equipment,EquippedUse equippedUse,Function<MinecraftServer,ZombieMinecraftDamage> zombies){this.lookup=Objects.requireNonNull(lookup);this.equipment=Objects.requireNonNull(equipment);this.equippedUse=Objects.requireNonNull(equippedUse);this.zombies=Objects.requireNonNull(zombies);}
    private EquipmentIsolation.State state(ServerPlayer p){try{return Objects.requireNonNull(equipment.apply(p.getServer())).state(p);}catch(RuntimeException failure){return EquipmentIsolation.State.LOCKED;}}
    private boolean mayUse(ServerPlayer p,ItemStack item){var st=state(p);if(st==EquipmentIsolation.State.NORMAL)return true;if(st!=EquipmentIsolation.State.MATCH)return false;try{return equippedUse.allowed(p,item);}catch(RuntimeException failure){return false;}}
    private boolean denyEntity(ServerPlayer p,Entity target){return state(p)!=EquipmentIsolation.State.NORMAL||(target instanceof ServerPlayer other&&state(other)!=EquipmentIsolation.State.NORMAL)||gate(p.serverLevel()).scoped(target.getUUID(),target.level().dimension().location().toString());}
    private void pickup(ItemEntityPickupEvent.Pre e){if(e.getPlayer() instanceof ServerPlayer p&&state(p)!=EquipmentIsolation.State.NORMAL)e.setCanPickup(TriState.FALSE);}
    private void interact(PlayerInteractEvent.EntityInteract e){if(e.getEntity() instanceof ServerPlayer p&&denyEntity(p,e.getTarget()))e.setCanceled(true);}
    private void interactSpecific(PlayerInteractEvent.EntityInteractSpecific e){if(e.getEntity() instanceof ServerPlayer p&&denyEntity(p,e.getTarget()))e.setCanceled(true);}
    private void attack(AttackEntityEvent e){if(e.getEntity() instanceof ServerPlayer p&&denyEntity(p,e.getTarget()))e.setCanceled(true);}
    private void rightClickItem(PlayerInteractEvent.RightClickItem e){if(e.getEntity() instanceof ServerPlayer p&&!mayUse(p,e.getItemStack()))e.setCanceled(true);}
    private void leftClickBlock(PlayerInteractEvent.LeftClickBlock e){if(e.getEntity() instanceof ServerPlayer p&&state(p)!=EquipmentIsolation.State.NORMAL)e.setCanceled(true);}

    private void travel(EntityTravelToDimensionEvent e){
        if(e.getEntity() instanceof ServerPlayer p){
            try{String target=e.getDimension().location().toString();
                if(!MinecraftInventoryGuard.mayTravel(p,target,!gate(p.serverLevel()).allowWorldMutation(target)))e.setCanceled(true);
            }catch(RuntimeException failure){e.setCanceled(true);}
        }
    }
    public void register(IEventBus gameBus){gameBus.addListener(this::travel);gameBus.addListener(this::breakBlock);gameBus.addListener(this::placeBlock);gameBus.addListener(this::explode);gameBus.addListener(this::damage);gameBus.addListener(this::rightClickBlock);gameBus.addListener(this::rightClickItem);gameBus.addListener(this::leftClickBlock);gameBus.addListener(this::interact);gameBus.addListener(this::interactSpecific);gameBus.addListener(this::attack);gameBus.addListener(this::pickup);}
    private ArenaIsolation gate(ServerLevel l){return Objects.requireNonNull(lookup.apply(l.getServer()),"Missing arena isolation");}
    private static String world(ServerLevel l){return l.dimension().location().toString();}
    private static UUID id(Entity e){return e==null?null:e.getUUID();}
    private static ArenaDefinition.Block pos(BlockPos p){return new ArenaDefinition.Block(p.getX(),p.getY(),p.getZ());}
    private void breakBlock(BlockEvent.BreakEvent e){if(e.getLevel() instanceof ServerLevel l&&((e.getPlayer() instanceof ServerPlayer p&&state(p)!=EquipmentIsolation.State.NORMAL)||!gate(l).allow(id(e.getPlayer()),world(l),pos(e.getPos()),Action.BREAK)))e.setCanceled(true);}
    private void placeBlock(BlockEvent.EntityPlaceEvent e){if(e.getLevel() instanceof ServerLevel l&&((e.getEntity() instanceof ServerPlayer p&&state(p)!=EquipmentIsolation.State.NORMAL)||!gate(l).allow(id(e.getEntity()),world(l),pos(e.getPos()),Action.PLACE)))e.setCanceled(true);}
    // Only configured doors can use native block interaction. BR chest/station requests
    // must use their authoritative controller path, not vanilla container inventories.
    private void rightClickBlock(PlayerInteractEvent.RightClickBlock e){
        if(e.getLevel() instanceof ServerLevel l){var g=gate(l);var player=e.getEntity().getUUID();
            if(e.getEntity() instanceof ServerPlayer p){var st=state(p);if(st==EquipmentIsolation.State.LOCKED){e.setCanceled(true);return;}if(st==EquipmentIsolation.State.MATCH){if(!g.scoped(player,world(l))||!(l.getBlockState(e.getPos()).getBlock() instanceof DoorBlock)||!g.allow(player,world(l),pos(e.getPos()),Action.DOOR)){e.setCanceled(true);return;} // Door use only; no item placement or held-item use on the door.
                    e.setUseItem(TriState.FALSE);return;}}
            if(g.scoped(player,world(l))&&(!(l.getBlockState(e.getPos()).getBlock() instanceof DoorBlock)||!g.allow(player,world(l),pos(e.getPos()),Action.DOOR)))e.setCanceled(true);
        }
    }
    private void explode(ExplosionEvent.Detonate e){if(e.getLevel() instanceof ServerLevel l&&!gate(l).allowWorldMutation(world(l)))e.getAffectedBlocks().clear();}
    private void damage(LivingIncomingDamageEvent e){if(!(e.getEntity().level() instanceof ServerLevel l))return;
        if(e.isCanceled())return;
        try{var z=zombies.apply(l.getServer());if(z!=null){var route=z.route(e.getSource(),e.getEntity());if(route!=fr.reapxr.games.zombies.ZombieDamageRouter.Route.OTHER){if(route==fr.reapxr.games.zombies.ZombieDamageRouter.Route.DENY)e.setCanceled(true);return;}}}catch(RuntimeException ex){e.setCanceled(true);return;}
        var actor=e.getSource().getEntity();var direct=e.getSource().getDirectEntity();var g=gate(l);
        String sourceWorld=actor==null?world(l):actor.level().dimension().location().toString();
        if((actor instanceof ServerPlayer p&&state(p)!=EquipmentIsolation.State.NORMAL)||(e.getEntity() instanceof ServerPlayer victim&&state(victim)!=EquipmentIsolation.State.NORMAL)||!g.allowVanillaDamage(id(actor),sourceWorld,id(e.getEntity()),world(l))||direct!=null&&g.scoped(id(direct),direct.level().dimension().location().toString()))e.setCanceled(true);
    }
}
