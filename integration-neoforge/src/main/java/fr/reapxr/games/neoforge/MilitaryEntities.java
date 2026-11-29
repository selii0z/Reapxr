package fr.reapxr.games.neoforge;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.minecraft.server.level.ServerLevel;
import java.io.IOException;

/** Registers only the temporary avatar type. No natural spawns, spawn eggs or
 * gameplay activation. Avatars must not persist to a world save. */
public final class MilitaryEntities {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,ReapxrMod.ID);
    public static final DeferredHolder<EntityType<?>,EntityType<MilitaryBotEntity>> BOT=TYPES.register("military_bot",
        ()->EntityType.Builder.<MilitaryBotEntity>of(MilitaryBotEntity::new,MobCategory.MISC)
            .sized(.6f,1.8f).clientTrackingRange(10).updateInterval(2).noSave().noSummon()
            .build("reapxr:military_bot"));
    private MilitaryEntities(){}
    public static void register(IEventBus bus){
        TYPES.register(bus);bus.addListener(MilitaryEntities::attributes);
    }
    private static void attributes(EntityAttributeCreationEvent e){
        e.put(BOT.get(),MilitaryBotEntity.attributes().build());
    }
    /** The caller must enforce mounted session admission before adding the entity. */
    public static MilitaryBotEntity create(ServerLevel level)throws IOException{
        if(!level.getServer().isSameThread())throw new IOException("Foreign entity creation thread");
        var bot=BOT.get().create(level);
        if(bot==null)throw new IOException("Military avatar factory returned null");
        return bot;
    }
}
