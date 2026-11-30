package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.neoforge.MilitaryBotEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import com.tacz.guns.api.item.IGun;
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
        super(context,new SoldierModel(context.bakeLayer(ModelLayers.PLAYER)),.5f);
    }
    /** Vanilla locomotion and head animation are retained. The upper body uses
     * only synced visual state, never client authority over firing or reloading. */
    private static final class SoldierModel extends PlayerModel<MilitaryBotEntity>{
        SoldierModel(ModelPart root){super(root,false);}
        @Override public void setupAnim(MilitaryBotEntity entity,float limbSwing,float limbSwingAmount,float ageInTicks,float netHeadYaw,float headPitch){
            super.setupAnim(entity,limbSwing,limbSwingAmount,ageInTicks,netHeadYaw,headPitch);
            if(IGun.getIGunOrNull(entity.getMainHandItem())==null)return;
            switch(entity.weaponPose()){
                case AIM -> {
                    rightArm.xRot=-1.52f+head.xRot;leftArm.xRot=-1.44f+head.xRot;
                    rightArm.yRot=-.10f+head.yRot;leftArm.yRot=.45f+head.yRot;
                    rightArm.zRot=0;leftArm.zRot=0;
                }
                case RELOAD -> {
                    rightArm.xRot=-.78f;rightArm.yRot=-.25f;rightArm.zRot=.06f;
                    leftArm.xRot=-.92f+.12f*(float)Math.sin(ageInTicks*.35f);
                    leftArm.yRot=.70f;leftArm.zRot=-.10f;
                }
                case CARRY -> {
                    rightArm.xRot=-.85f+.12f*(float)Math.cos(limbSwing)*limbSwingAmount;
                    leftArm.xRot=-.70f+.08f*(float)Math.cos(limbSwing)*limbSwingAmount;
                    rightArm.yRot=-.20f;leftArm.yRot=.55f;
                    rightArm.zRot=.03f;leftArm.zRot=-.08f;
                }
            }
            rightSleeve.copyFrom(rightArm);leftSleeve.copyFrom(leftArm);
        }
    }
    @Override public ResourceLocation getTextureLocation(MilitaryBotEntity entity){
        return SKINS[Math.floorMod(entity.getUUID().hashCode(),SKINS.length)];
    }
}
