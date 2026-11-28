package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.util.*;

/** Human-only inventory projection candidate. Requires trusted authority for arena membership,
 * phase, and empty mod slots. Curios must be isolated before this port is enabled. */
public final class MinecraftKitPort implements PhysicalKitInstaller.Port<List<ItemStack>> {
    @FunctionalInterface public interface Authority {boolean allowed(UUID session,ServerPlayer player)throws IOException;}
    private final MinecraftServer server;private final Authority authority;
    public MinecraftKitPort(MinecraftServer server,Authority authority){this.server=Objects.requireNonNull(server);this.authority=Objects.requireNonNull(authority);}
    private ServerPlayer require(UUID id)throws IOException{var p=server.getPlayerList().getPlayer(id);if(p==null)throw new IOException("Player offline");return p;}
    public boolean authorized(UUID session,UUID player)throws IOException{return authority.allowed(session,require(player));}
    public List<ItemStack> stage(MatchLoadouts.Kit kit)throws IOException{return TaCZKitFactory.stage(kit,server.registryAccess());}
    public void replace(UUID player,List<ItemStack> staged)throws IOException{
        var p=require(player);
        if(p.getServer()!=server||!server.isSameThread()||p.isRemoved()||!p.isAlive())throw new IOException("Invalid kit target");
        MinecraftInventoryGuard.requireCleanMenu(p);
        if(staged==null||staged.isEmpty()||staged.size()>36||staged.stream().anyMatch(s->s==null||s.isEmpty()||s.getCount()>s.getMaxStackSize()))throw new IOException("Invalid staged kit");
        var copy=staged.stream().map(ItemStack::copy).toList();
        var inv=p.getInventory();inv.clearContent();
        for(int i=0;i<copy.size();i++)inv.setItem(i,copy.get(i));
        inv.selected=0;inv.setChanged();p.inventoryMenu.broadcastChanges();
    }
    public boolean matches(UUID player,List<ItemStack> staged)throws IOException{
        var inv=require(player).getInventory();if(inv.selected!=0)return false;
        for(int i=0;i<inv.getContainerSize();i++)if(!ItemStack.matches(inv.getItem(i),i<staged.size()?staged.get(i):ItemStack.EMPTY))return false;
        return true;
    }
}
