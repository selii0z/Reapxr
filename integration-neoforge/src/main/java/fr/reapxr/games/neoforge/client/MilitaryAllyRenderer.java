package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import java.util.*;

/** Client-only candidate. Install once with the actual military dimension key.
 * Mixins use this same authorization; never send glow flags or change scoreboard teams. */
public final class MilitaryAllyRenderer {
    private static MilitaryAllyRenderer installed;
    private final MilitaryClientEndpoint endpoint;
    private final ResourceKey<Level> dimension;
    private final AllyOverlay overlay=new AllyOverlay();
    public MilitaryAllyRenderer(MilitaryClientEndpoint endpoint,ResourceKey<Level> dimension){this.endpoint=Objects.requireNonNull(endpoint);this.dimension=Objects.requireNonNull(dimension);}
    public void register(IEventBus bus){if(installed!=null)throw new IllegalStateException("Ally renderer already registered");installed=this;bus.addListener(this::nameTag);}
    private static long now(){return System.nanoTime()/1_000_000L;}
    private AllyOverlay.Context context(){var mc=Minecraft.getInstance();return new AllyOverlay.Context(mc.getConnection(),mc.level,mc.player==null?null:mc.player.getUUID(),mc.level!=null&&dimension.equals(mc.level.dimension()));}
    static void received(MilitaryClientEndpoint source){var r=installed;if(r!=null&&r.endpoint==source)r.overlay.receive(r.context(),source.state().hud().orElse(null),now());}
    public static Optional<AllyOverlay.Tag> tag(Entity entity){
        var r=installed;if(r==null)return Optional.empty();var mc=Minecraft.getInstance();
        if(!mc.isSameThread()||mc.player==null||mc.level==null||entity.level()!=mc.level||!(entity instanceof LivingEntity)||entity.isRemoved()||entity==mc.player)return Optional.empty();
        var context=r.context();var hud=r.endpoint.state().hud().orElse(null);
        if(hud==null){r.overlay.receive(context,null,now());return Optional.empty();}
        var pref=r.endpoint.hudProfiles().view(hud.view().mode()).get(HudProfiles.Element.TEAM);
        return r.overlay.tag(context,entity.getUUID(),mc.player.distanceTo(entity),now(),pref!=null&&pref.visible()&&!mc.options.hideGui);
    }
    private void nameTag(RenderNameTagEvent event){tag(event.getEntity()).ifPresent(t->{
        event.setCanRender(TriState.TRUE);
        event.setContent(Component.literal(t.label(event.getEntity().getDisplayName().getString())).withColor(t.color()));
    });}
}
