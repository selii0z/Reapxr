package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ModSlotIsolation;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import java.io.IOException;
import java.util.*;

/** Registry for the exact set of installed inventory providers. Required IDs must be established by a
 * server-side compatibility audit. Unsupported inventories prevent admission. Providers must read
 * only their own data and must supply a lossless disk projection. No whole-player NBT replacement. */
public final class MinecraftModSlotRegistry implements MinecraftSurvivalState.ModSlots {
    public interface Provider {
        CompoundTag capture(ServerPlayer p)throws IOException;
        CompoundTag empty(ServerPlayer p)throws IOException;
        void validate(ServerPlayer p,CompoundTag state)throws IOException;
        void replace(ServerPlayer p,CompoundTag state)throws IOException;
        CompoundTag fromPlayerFile(ServerPlayer p,CompoundTag raw)throws IOException;
    }
    private final Set<String> required;
    private final Map<String,Provider> providers;
    public MinecraftModSlotRegistry(Set<String> required,Map<String,Provider> providers)throws IOException{
        this.required=Set.copyOf(required);this.providers=Map.copyOf(providers);
        if(!this.required.equals(this.providers.keySet()))throw new IOException("Unsupported mod inventory providers");
    }
    /** Add the built-in provider to the inventory providers selected by the runtime. */
    public static MinecraftModSlotRegistry forInstalledMods(Set<String> required,
                                                            Map<String, Provider> additional) throws IOException {
        var providers = new HashMap<>(additional);
        var ids = new HashSet<>(required);
        var curios = ModList.get().getModContainerById(CuriosModSlots.ID);
        if (curios.isPresent()) {
            if (!CuriosModSlots.VERSION.equals(curios.orElseThrow().getModInfo().getVersion().toString())) {
                throw new IOException("Unsupported Curios version");
            }
            if (providers.putIfAbsent(CuriosModSlots.ID, new CuriosModSlots()) != null) {
                throw new IOException("Duplicate Curios provider");
            }
            ids.add(CuriosModSlots.ID);
        }
        return new MinecraftModSlotRegistry(ids, providers);
    }
    private ModSlotIsolation<CompoundTag> bound(ServerPlayer p)throws IOException{
        if(p.getServer()==null||!p.getServer().isSameThread())throw new IOException("Not server thread");
        var bound=new HashMap<String,ModSlotIsolation.Provider<CompoundTag>>();
        providers.forEach((id,provider)->bound.put(id,new ModSlotIsolation.Provider<>(){
            public CompoundTag capture()throws IOException{return provider.capture(p).copy();}
            public CompoundTag empty()throws IOException{return provider.empty(p).copy();}
            public void validate(CompoundTag value)throws IOException{provider.validate(p,value.copy());}
            public void replace(CompoundTag value)throws IOException{provider.replace(p,value.copy());}
        }));return new ModSlotIsolation<>(required,bound);
    }
    private Map<String,CompoundTag> decode(CompoundTag tag)throws IOException{
        if(!tag.getAllKeys().equals(required))throw new IOException("Mod slot schema mismatch");
        var out=new HashMap<String,CompoundTag>();for(String id:required){if(!tag.contains(id,Tag.TAG_COMPOUND))throw new IOException("Invalid provider: "+id);out.put(id,tag.getCompound(id).copy());}return out;
    }
    private static CompoundTag encode(Map<String,CompoundTag> values){var tag=new CompoundTag();values.forEach((id,value)->tag.put(id,value.copy()));return tag;}
    public CompoundTag capture(ServerPlayer p)throws IOException{return encode(bound(p).capture());}
    public void validate(ServerPlayer p,CompoundTag state)throws IOException{bound(p).validate(decode(state));}
    public void replace(ServerPlayer p,CompoundTag state)throws IOException{bound(p).replace(decode(state));}
    /** Caller must have saved the survival snapshot and locked all provider writes. */
    public void isolate(ServerPlayer p)throws IOException{bound(p).clear();}
    public CompoundTag fromPlayerFile(ServerPlayer p,CompoundTag raw)throws IOException{
        var slots=bound(p);var out=new HashMap<String,CompoundTag>();for(var e:providers.entrySet())out.put(e.getKey(),e.getValue().fromPlayerFile(p,raw.copy()).copy());slots.validate(out);return encode(out);
    }
}
