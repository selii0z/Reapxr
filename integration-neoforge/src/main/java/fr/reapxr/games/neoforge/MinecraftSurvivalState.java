package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.RestorationVerifier;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;

/** Candidate for Minecraft 1.21.1; not compiled. Never load the whole player tag:
 * that would overwrite unrelated mod state, including Cobblemon. */
public final class MinecraftSurvivalState implements MinecraftPlayerSnapshot.Extension {
    /** Version-specific trusted implementation is REQUIRED, including disk decoding.
     * Absence of the exact Curios API or unsupported mod slots must prevent activation.
     * Implementations must not use a destructive capture or silently ignore missing slots. */
    public interface ModSlots {
        CompoundTag capture(ServerPlayer p)throws IOException;
        void validate(ServerPlayer p,CompoundTag state)throws IOException;
        void replace(ServerPlayer p,CompoundTag state)throws IOException;
        CompoundTag fromPlayerFile(ServerPlayer p,CompoundTag fullPlayerTag)throws IOException;
    }
    private static final String[] FLOATS={"Health","AbsorptionAmount","foodSaturationLevel","foodExhaustionLevel","XpP"};
    private static final String[] INTS={"foodLevel","foodTickTimer","XpLevel","XpTotal","playerGameType"};
    private final ModSlots slots;
    public MinecraftSurvivalState(ModSlots slots){this.slots=Objects.requireNonNull(slots);}
    private static CompoundTag projection(CompoundTag raw,CompoundTag mod)throws IOException{
        CompoundTag out=new CompoundTag();
        for(String k:FLOATS){if(!raw.contains(k,Tag.TAG_ANY_NUMERIC))throw new IOException("Missing "+k);out.putFloat(k,raw.getFloat(k));}
        for(String k:INTS){if(!raw.contains(k,Tag.TAG_INT))throw new IOException("Missing "+k);out.putInt(k,raw.getInt(k));}
        if(raw.contains("active_effects")){
            if(!(raw.get("active_effects") instanceof ListTag list))throw new IOException("Invalid effects");
            for(Tag effect:list)if(!(effect instanceof CompoundTag))throw new IOException("Invalid effect entry");
        }
        if(!raw.contains("abilities",Tag.TAG_COMPOUND))throw new IOException("Missing abilities");
        out.put("abilities",raw.getCompound("abilities").copy());
        out.put("active_effects",raw.getList("active_effects",Tag.TAG_COMPOUND).copy());
        out.put("mod_slots",Objects.requireNonNull(mod).copy());return out;
    }
    private static List<MobEffectInstance> effects(CompoundTag state)throws IOException{
        if(!state.contains("active_effects",Tag.TAG_LIST))throw new IOException("Missing effects");
        var list=state.getList("active_effects",Tag.TAG_COMPOUND);var decoded=new ArrayList<MobEffectInstance>();
        var seen=new HashSet<Object>();
        for(Tag item:list){if(!(item instanceof CompoundTag tag))throw new IOException("Invalid effect");var effect=MobEffectInstance.load(tag);if(effect==null||!effect.save().equals(tag)||!seen.add(effect.getEffect()))throw new IOException("Unsupported or duplicate effect");decoded.add(effect);}
        return decoded;
    }
    @Override public CompoundTag capture(ServerPlayer p)throws IOException{
        return projection(p.saveWithoutId(new CompoundTag()),slots.capture(p));
    }
    @Override public void validate(ServerPlayer p,CompoundTag state)throws IOException{
        if(!state.contains("mod_slots",Tag.TAG_COMPOUND)||!projection(state,state.getCompound("mod_slots")).equals(state))throw new IOException("Invalid extension schema");
        for(String k:FLOATS)if(!Float.isFinite(state.getFloat(k))||state.getFloat(k)<0)throw new IOException("Invalid "+k);
        if(state.getFloat("Health")<=0||state.getFloat("XpP")>=1||state.getInt("foodLevel")<0||state.getInt("foodLevel")>20||state.getInt("foodTickTimer")<0||state.getInt("XpLevel")<0||state.getInt("XpTotal")<0||state.getInt("playerGameType")<0||state.getInt("playerGameType")>3)throw new IOException("Invalid survival state");
        effects(state);slots.validate(p,state.getCompound("mod_slots").copy());
    }
    @Override public void restore(ServerPlayer p,CompoundTag state)throws IOException{
        validate(p,state);var decoded=effects(state);
        // Clear military effects first; equipment/effects can alter maximum health.
        p.removeAllEffects();slots.replace(p,state.getCompound("mod_slots").copy());
        p.setGameMode(GameType.byId(state.getInt("playerGameType")));
        p.getAbilities().loadSaveData(state);p.onUpdateAbilities();
        for(var effect:decoded)if(!p.addEffect(effect))throw new IOException("Effect restore refused");
        if(state.getFloat("Health")>p.getMaxHealth())throw new IOException("Original maximum health not restored");
        p.setHealth(state.getFloat("Health"));p.setAbsorptionAmount(state.getFloat("AbsorptionAmount"));
        p.getFoodData().readAdditionalSaveData(state);
        p.experienceLevel=state.getInt("XpLevel");p.totalExperience=state.getInt("XpTotal");p.experienceProgress=state.getFloat("XpP");
    }
    private static CompoundTag fullProjection(CompoundTag raw,CompoundTag mod)throws IOException{
        CompoundTag out=new CompoundTag();out.put("extension",projection(raw,mod));
        for(String key:List.of("UUID","Dimension","Pos","Rotation","Inventory","SelectedItemSlot")){
            Tag t=raw.get(key);if(t==null)throw new IOException("Missing player data "+key);out.put(key,t.copy());
        }return out;
    }
    private static CompoundTag expected(CompoundTag snap){
        var n=new CompoundTag();n.put("extension",snap.getCompound("extension").copy());n.putUUID("UUID",snap.getUUID("player"));n.putString("Dimension",snap.getString("dimension"));
        ListTag pos=new ListTag();for(String k:List.of("x","y","z"))pos.add(DoubleTag.valueOf(snap.getDouble(k)));n.put("Pos",pos);
        ListTag rotation=new ListTag();for(String k:List.of("yaw","pitch"))rotation.add(FloatTag.valueOf(snap.getFloat(k)));n.put("Rotation",rotation);
        n.put("Inventory",snap.getList("inventory",Tag.TAG_COMPOUND).copy());n.putInt("SelectedItemSlot",snap.getInt("selected"));return n;
    }
    @Override public void verifyAndPersist(ServerPlayer p,CompoundTag snap)throws IOException{
        var server=p.getServer();if(server==null||!server.isSameThread())throw new IOException("Restoration requires server thread");
        Path file=server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(p.getUUID()+".dat");
        RestorationVerifier.verifyAndPersist(expected(snap),new RestorationVerifier.Port<CompoundTag>(){
            public CompoundTag readLive()throws IOException{return fullProjection(p.saveWithoutId(new CompoundTag()),slots.capture(p));}
            public void persist()throws IOException{
                server.getPlayerList().saveAll();
                // saveAll may swallow IO errors. Reread the actual file, never trust return alone.
                try(var channel=FileChannel.open(file,StandardOpenOption.WRITE)){channel.force(true);}
            }
            public CompoundTag readPersisted()throws IOException{
                try(var in=Files.newInputStream(file)){var raw=NbtIo.readCompressed(in,NbtAccounter.create(32L*1024*1024));return fullProjection(raw,slots.fromPlayerFile(p,raw.copy()));}
            }
        });
    }
}
