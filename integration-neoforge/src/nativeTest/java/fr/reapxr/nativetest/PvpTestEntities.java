package fr.reapxr.nativetest;

import fr.reapxr.games.neoforge.MilitaryBotEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;

/** Only the dedicated test mod registers this entity; no production activation. */
final class PvpTestEntities {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,"reapxr_native_tests");
    static final Supplier<EntityType<MilitaryBotEntity>> BOT=TYPES.register("trial_bot",()->EntityType.Builder.of(MilitaryBotEntity::new,MobCategory.MISC).sized(.6f,1.8f).build("reapxr_native_tests:trial_bot"));
    static void register(IEventBus bus){
        TYPES.register(bus);
        bus.addListener(PvpTestEntities::attributes);
    }
    private static void attributes(EntityAttributeCreationEvent event){event.put(BOT.get(),MilitaryBotEntity.attributes().build());}
}
