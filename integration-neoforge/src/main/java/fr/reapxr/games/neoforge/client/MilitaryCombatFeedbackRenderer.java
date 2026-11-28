package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import java.util.Objects;

/** Candidate, client only. Install with the real military dimension, not globally by default. */
public final class MilitaryCombatFeedbackRenderer {
    private static MilitaryCombatFeedbackRenderer installed;
    private final MilitaryClientEndpoint endpoint;
    private final ResourceKey<Level> dimension;
    private final CombatFeedback.Client feedback=new CombatFeedback.Client();
    public MilitaryCombatFeedbackRenderer(MilitaryClientEndpoint endpoint,ResourceKey<Level> dimension){this.endpoint=Objects.requireNonNull(endpoint);this.dimension=Objects.requireNonNull(dimension);}
    public void register(IEventBus bus){if(installed!=null)throw new IllegalStateException("Already registered");installed=this;bus.addListener(this::render);}
    private CombatFeedback.Context context(){var mc=Minecraft.getInstance();return new CombatFeedback.Context(mc.getConnection(),mc.level,mc.player==null?null:mc.player.getUUID(),mc.level!=null&&dimension.equals(mc.level.dimension()));}
    private static long now(){return System.nanoTime()/1_000_000L;}
    static void received(MilitaryClientEndpoint source){var r=installed;if(r==null||r.endpoint!=source)return;var h=source.state().hud().orElse(null);if(!r.feedback.receive(r.context(),h,now()))return;
        var mc=Minecraft.getInstance();if(mc.player!=null&&h.view().health()>0&&h.view().notices().stream().anyMatch(n->n.actor().equals(mc.player.getUUID())&&CombatFeedback.earned(n.key()).isPresent()))mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP,0.5f,1.1f);
    }
    private void render(RenderGuiEvent.Post event){var mc=Minecraft.getInstance();if(endpoint.state().hud().isEmpty()){feedback.clear();return;}var status=feedback.view(context(),now());if(!status.active())return;var g=event.getGuiGraphics();int w=g.guiWidth(),h=g.guiHeight();
        if(status.flashTicks()>0)g.fill(0,0,w,h,(status.flashAlpha()<<24)|0xEDE9DF);
        if(status.stunTicks()>0)g.drawCenteredString(mc.font,"ÉTOURDI",w/2,h/2+24,0xF5D49A);
        if(status.fireTicks()>0)g.drawCenteredString(mc.font,"BRÛLURE",w/2,h/2+36,0xFFA060);
    }
}
