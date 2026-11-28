package fr.reapxr.games.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reapxr.games.core.GamesWire;
import fr.reapxr.games.core.GameCoordinator;
import fr.reapxr.games.core.KillstreakTracker;
import java.util.EnumMap;
import java.util.Locale;
import fr.reapxr.games.core.MilitaryMenus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.Objects;

/** Candidate client-only registration. Wire both listeners from the future native bootstrap.
 * Unbound by default to avoid stealing survival or modpack shortcuts. */
public final class MilitaryClassShortcut {
    private final MilitaryClientEndpoint endpoint;
    private final KeyMapping key=new KeyMapping("key.reapxr.military_classes",InputConstants.Type.KEYSYM,InputConstants.UNKNOWN.getValue(),"key.categories.reapxr");
    private final KeyMapping hudKey=new KeyMapping("key.reapxr.military_hud",InputConstants.Type.KEYSYM,InputConstants.UNKNOWN.getValue(),"key.categories.reapxr");
    private final KeyMapping offensive=unbound("military_offensive"),tactical=unbound("military_tactical");
    private final EnumMap<KillstreakTracker.Bonus,KeyMapping> bonuses=new EnumMap<>(KillstreakTracker.Bonus.class);
    private static KeyMapping unbound(String name){return new KeyMapping("key.reapxr."+name,InputConstants.Type.KEYSYM,InputConstants.UNKNOWN.getValue(),"key.categories.reapxr");}
    public MilitaryClassShortcut(MilitaryClientEndpoint endpoint){this.endpoint=Objects.requireNonNull(endpoint);for(var b:KillstreakTracker.Bonus.values())if(b!=KillstreakTracker.Bonus.NUKE)bonuses.put(b,unbound("military_bonus_"+b.name().toLowerCase(Locale.ROOT)));}
    public void registerKeys(RegisterKeyMappingsEvent event){event.register(key);event.register(hudKey);event.register(offensive);event.register(tactical);bonuses.values().forEach(event::register);}
    public void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();boolean pressed=false;while(key.consumeClick())pressed=true;
        boolean hudPressed=false;while(hudKey.consumeClick())hudPressed=true;
        if(hudPressed&&mc.player!=null&&mc.getConnection()!=null&&mc.screen==null){
            endpoint.state().hud().ifPresent(h->mc.setScreen(new MilitaryHudSettingsScreen(null,endpoint,h.view().mode())));
        }
        // Drain even in menus/survival: never queue a combat action for later.
        boolean off=false,tac=false;while(offensive.consumeClick())off=true;while(tactical.consumeClick())tac=true;
        KillstreakTracker.Bonus bonus=null;for(var e:bonuses.entrySet())while(e.getValue().consumeClick())if(bonus==null)bonus=e.getKey();
        if(mc.player!=null&&mc.getConnection()!=null&&mc.screen==null){var h=endpoint.state().hud().orElse(null);
            if(h!=null&&h.view().health()>0&&(h.view().mode()==GameCoordinator.Mode.DOMINATION||h.view().mode()==GameCoordinator.Mode.MATCH_A_MORT)){
                var kind=off?GamesWire.ArenaActionKind.OFFENSIVE:tac?GamesWire.ArenaActionKind.TACTICAL:bonus!=null&&h.view().available().getOrDefault(bonus,0)>0?GamesWire.ArenaActionKind.BONUS:null;
                if(kind!=null)try{endpoint.send(new GamesWire.ArenaAction(h.session(),h.view().tick(),h.view().deaths(),kind,kind==GamesWire.ArenaActionKind.BONUS?bonus:null));}catch(java.io.IOException ex){mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("REAPXR : action non envoyée."),true);}
            }
        }
        // Intro has no live HUD yet. Ask the authenticated server for the available class page.
        if(pressed&&mc.player!=null&&mc.getConnection()!=null&&mc.screen==null&&endpoint.state().classWindow().isPresent())
            mc.setScreen(new MilitaryProgressScreen(null,endpoint,new GamesWire.MenuOpen(MilitaryMenus.Section.CLASSES)));
    }
}
