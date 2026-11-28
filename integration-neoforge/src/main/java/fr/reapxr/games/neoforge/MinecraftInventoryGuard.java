package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.EquipmentIsolation.State;
import fr.reapxr.games.core.InventoryMutationGate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ClickType;
import java.io.IOException;
import java.util.Objects;
import java.util.function.Function;

/** Server packet guard candidate. Install once before accepting logins; missing registry fails closed.
 * Does not replace mod-specific Curios handlers or validate privileged internal mutations. */
public final class MinecraftInventoryGuard {
    private MinecraftInventoryGuard(){}
    private static volatile Function<MinecraftServer,MinecraftEquipmentGate> lookup;
    private static final ThreadLocal<InventoryMutationGate.Travel> travel = new ThreadLocal<>();
    public static synchronized void install(Function<MinecraftServer,MinecraftEquipmentGate> registry){
        if(lookup!=null)throw new IllegalStateException("Inventory guard already installed");
        lookup=Objects.requireNonNull(registry);
    }
    public static State state(ServerPlayer p){
        try{return Objects.requireNonNull(lookup.apply(p.getServer())).state(p);}
        catch(RuntimeException failure){return State.LOCKED;}
    }
    private static boolean ownMenu(ServerPlayer p){return p.containerMenu==p.inventoryMenu && p.containerMenu.getClass()==InventoryMenu.class;}
    /** Never close a menu during restoration if closing could spill untracked equipment. */
    static void requireCleanMenu(ServerPlayer p)throws IOException{
        if(!ownMenu(p)||!p.inventoryMenu.getCarried().isEmpty())throw new IOException("Unresolved military menu or cursor");
        for(int i=1;i<=4;i++)if(!p.inventoryMenu.getSlot(i).getItem().isEmpty())throw new IOException("Unresolved military crafting grid");
    }
    public static boolean click(ServerPlayer p,int menuId,int slot,int button,ClickType type){
        var st=state(p);if(st==State.NORMAL)return true;
        var menu=p.containerMenu;
        boolean own=ownMenu(p)&&menu.containerId==menuId;
        // InventoryMenu slots 0–4 are output and craft grid. Slots 5–45 are vanilla armor/main/hotbar/offhand.
        boolean ownSlot=own&&slot>=5&&slot<=45&&slot<menu.slots.size()&&menu.getSlot(slot).container==p.getInventory();
        InventoryMutationGate.Click action;
        try{action=InventoryMutationGate.Click.valueOf(type.name());}catch(RuntimeException invalid){action=InventoryMutationGate.Click.UNKNOWN;}
        // Vanilla SWAP can drop the displaced stack when the incoming stack exceeds slot capacity.
        boolean fits=false;
        if(ownSlot && action==InventoryMutationGate.Click.SWAP && ((button>=0&&button<=8)||button==40)){
            var incoming=p.getInventory().getItem(button);
            fits=incoming.isEmpty()||incoming.getCount()<=menu.getSlot(slot).getMaxStackSize(incoming);
        }
        return InventoryMutationGate.click(st,own,ownSlot,menu.getCarried().isEmpty(),action,button,fits);
    }
    public static boolean ordinary(ServerPlayer p){return InventoryMutationGate.ordinaryMutation(state(p));}
    public static boolean offhand(ServerPlayer p){return InventoryMutationGate.offhandSwap(state(p),ownMenu(p),p.containerMenu.getCarried().isEmpty());}
    public static boolean mayTravel(ServerPlayer p,String target,boolean targetProtected){return InventoryMutationGate.travel(state(p),targetProtected,p.getUUID(),target,travel.get());}
    public static boolean mayTravel(ServerPlayer p,String target){
        if(p==null)return false;
        try{return mayTravel(p,target,Objects.requireNonNull(lookup.apply(p.getServer())).protectedDimension(target));}
        // Only the synchronous internal transition is valid without a working gate.
        catch(RuntimeException failure){return InventoryMutationGate.travel(State.LOCKED,true,p.getUUID(),target,travel.get());}
    }
    @FunctionalInterface interface Operation { void run() throws IOException; }
    static void trustedTravel(ServerPlayer p,String target,Operation operation)throws IOException{
        if(p.getServer()==null||!p.getServer().isSameThread()||travel.get()!=null)throw new IOException("Invalid travel context");
        travel.set(new InventoryMutationGate.Travel(p.getUUID(),target));
        try{operation.run();}finally{travel.remove();}
    }
}
