package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.neoforge.MilitaryEntities;
import fr.reapxr.games.neoforge.ReapxrMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-only mod bus registration. Dedicated servers never load the renderer. */
@EventBusSubscriber(modid=ReapxrMod.ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class MilitaryEntityRenderers {
    private MilitaryEntityRenderers(){}
    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(MilitaryEntities.BOT.get(),MilitaryBotRenderer::new);
    }
}
