package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.neoforge.MilitaryBotEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import java.util.Locale;

/** Temporary humanoid renderer using the twenty existing 64x64 operator skins.
 * Stable UUID selection avoids appearance changing between frames or reconnects.
 * Operator loadout selection and team markings are independent future projections. */
public final class MilitaryBotRenderer extends HumanoidMobRenderer<MilitaryBotEntity,PlayerModel<MilitaryBotEntity>> {
    private static final ResourceLocation[] SKINS=new ResourceLocation[20];
    static {
        for(int i=0;i<SKINS.length;i++)SKINS[i]=ResourceLocation.fromNamespaceAndPath("reapxr",
            String.format(Locale.ROOT,"textures/entity/military/operator_%03d.png",i+1));
    }
    public MilitaryBotRenderer(EntityRendererProvider.Context context){
        super(context,new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER),false),.5f);
    }
    @Override public ResourceLocation getTextureLocation(MilitaryBotEntity entity){
        return SKINS[Math.floorMod(entity.getUUID().hashCode(),SKINS.length)];
    }
}
