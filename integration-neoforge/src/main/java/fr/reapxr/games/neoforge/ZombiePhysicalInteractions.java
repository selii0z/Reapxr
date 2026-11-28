package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import java.io.IOException;
import java.util.*;

/** Candidate event dispatch, not compiled. Invoke from the central protection hooks before ordinary interaction.
 * Registry lookups must match the actual live block/entity and current arena, not merely a tag or block type. */
public final class ZombiePhysicalInteractions {
    public record Click(ZombieInteractions interactions,ZombieCommerce.Access access,long id){
        public Click{Objects.requireNonNull(interactions);Objects.requireNonNull(access);}
    }
    public interface Registry {
        Optional<Click> block(ServerPlayer p,BlockPos pos);
        Optional<Click> entity(ServerPlayer p,Entity entity);
        void feedback(ServerPlayer p,ZombieCommerce.Status status);
    }
    private final Registry registry;private final ZombieShopEndpoint shop;
    public ZombiePhysicalInteractions(Registry registry,ZombieShopEndpoint shop){this.registry=Objects.requireNonNull(registry);this.shop=Objects.requireNonNull(shop);}
    public boolean block(PlayerInteractEvent.RightClickBlock e)throws IOException{
        if(!(e.getEntity() instanceof ServerPlayer p))return false;
        var c=registry.block(p,e.getPos()).orElse(null);if(c==null)return false;
        e.setCanceled(true);if(e.getHand()==InteractionHand.MAIN_HAND)dispatch(p,c);return true;
    }
    public boolean entity(PlayerInteractEvent.EntityInteract e)throws IOException{
        if(!(e.getEntity() instanceof ServerPlayer p))return false;
        var c=registry.entity(p,e.getTarget()).orElse(null);if(c==null)return false;
        e.setCanceled(true);if(e.getHand()==InteractionHand.MAIN_HAND)dispatch(p,c);return true;
    }
    private void dispatch(ServerPlayer p,Click c)throws IOException{
        if(p.getServer()==null||!p.getServer().isSameThread()||p.getServer().getPlayerList().getPlayer(p.getUUID())!=p)return;
        if(c.access()==ZombieCommerce.Access.SHOP){if(c.id()==0&&c.interactions().authorize(p.getUUID(),c.access(),0))shop.open(p);return;}
        // Pickup is handled separately by the authoritative drop collector, not an ordinary entity click.
        if(c.access()==ZombieCommerce.Access.PICKUP)return;
        registry.feedback(p,c.interactions().use(p.getUUID(),c.access(),c.id()));
    }
}
