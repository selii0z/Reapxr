package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.io.IOException;
import java.time.*;
import java.util.*;

/** Candidate server Host assembled from the common NBT port, life/effect projection and durable profile lifecycle.
 * The mounted Arena must authenticate physical members and own chunk tickets, kit/mod slots and cleanup.
 * No event registration or enable call here; those require native validation. */
public final class ZombieMinecraftHost implements ZombieSession.Host,ZombieRecovery.VerifiedPort {
    public interface Arena extends ZombieMinecraftPlayerPort.Arena {
        boolean reserve(UUID session,List<UUID> members)throws IOException;
        /** Install isolated starting kit and safely teleport from survival to arena. Must tolerate partial entry cleanup. */
        void enter(ServerPlayer player,UUID session)throws IOException;
        ZombieSession.Presence presence(ServerPlayer player,UUID session);
        void clear(UUID session)throws IOException;
        void release(UUID session)throws IOException;
    }
    private final MinecraftServer server;
    private final UUID session;
    private final int board;
    private final boolean eligible;
    private final Arena arena;
    private final ZombieMinecraftPlayerPort playerPort;
    private final ZombieProfileLifecycle profiles;
    private final ZombieHudSender hud;
    private final ZombieMinecraftLife life;
    private final Set<UUID> entered=new HashSet<>();
    private final Set<UUID> cleaned=new HashSet<>();
    private Set<UUID> members=Set.of();
    private ZombieMinecraftEffects effects;
    private boolean reserved;
    public ZombieMinecraftHost(MinecraftServer server,UUID session,int board,boolean eligible,Arena arena,ZombieMinecraftPlayerPort playerPort,ZombieProfileLifecycle profiles,ZombieHudSender hud,ZombieMinecraftLife life){
        this.server=Objects.requireNonNull(server);this.session=Objects.requireNonNull(session);this.board=board;this.eligible=eligible;
        this.arena=Objects.requireNonNull(arena);this.playerPort=Objects.requireNonNull(playerPort);this.profiles=Objects.requireNonNull(profiles);this.hud=Objects.requireNonNull(hud);this.life=Objects.requireNonNull(life);
    }
    /** Bind only after constructing the corresponding session and before start. */
    public void bind(ZombieSession s){if(reserved||effects!=null||!session.equals(s.id()))throw new IllegalStateException("Host binding");effects=new ZombieMinecraftEffects(s.effects(),session);}
    private void scope(UUID id)throws IOException{if(!server.isSameThread()||!session.equals(id))throw new IOException("Wrong server thread or session");}
    private void member(UUID player)throws IOException{scope(session);if(!reserved||!members.contains(player))throw new IOException("Foreign player");}
    private ServerPlayer online(UUID id)throws IOException{member(id);var p=server.getPlayerList().getPlayer(id);if(p==null||p.isRemoved()||!p.isAlive())throw new IOException("Player unavailable");return p;}
    @Override public boolean reserve(UUID id,List<UUID> roster)throws IOException{
        scope(id);if(reserved||effects==null)return false;var copy=Set.copyOf(roster);
        if(copy.size()!=roster.size()||copy.isEmpty()||copy.size()>4)return false;
        if(!arena.reserve(id,roster))return false;members=copy;reserved=true;return true;
    }
    @Override public byte[] capture(UUID p)throws IOException{member(p);return playerPort.capture(p);}
    @Override public void enter(UUID p,UUID id,long seq,int board,LocalDate date)throws IOException{
        scope(id);var player=online(p);if(this.board!=board||!entered.add(p))throw new IOException("Invalid entry");
        profiles.enter(p,id,seq,board,eligible,date);arena.enter(player,id);
        if(presence(p)!=ZombieSession.Presence.ARENA)throw new IOException("Arena entry unconfirmed");
    }
    @Override public ZombieSession.Presence presence(UUID p){
        if(!server.isSameThread()||!reserved||!entered.contains(p)||cleaned.contains(p))return ZombieSession.Presence.ABSENT;
        var player=server.getPlayerList().getPlayer(p);return player==null||!arena.owns(player,session)?ZombieSession.Presence.ABSENT:Objects.requireNonNullElse(arena.presence(player,session),ZombieSession.Presence.ABSENT);
    }
    @Override public boolean move(UUID p,boolean shop){try{member(p);return entered.contains(p)&&!cleaned.contains(p)&&playerPort.move(p,shop);}catch(IOException ex){throw new IllegalStateException(ex);}}
    @Override public boolean revive(UUID h,UUID t){try{return life.revivePhysical(online(h),online(t));}catch(IOException ex){return false;}}
    @Override public void project(UUID p,UUID id,ZombieRun.Life expected)throws IOException{
        scope(id);var player=online(p);if(!arena.owns(player,id))throw new IOException("Foreign life projection");
        life.tick(player);effects.tick(player,server.getTickCount());
        if(expected==ZombieRun.Life.ELIMINATED&&!player.isSpectator())throw new IOException("Spectator projection failed");
    }
    @Override public void hud(UUID p,UUID id,Optional<ZombieHud.View> view)throws IOException{
        scope(id);member(p);var player=server.getPlayerList().getPlayer(p);
        // Disconnected client has no HUD to close; restoration remains independently pending.
        if(player==null){if(view.isPresent())throw new IOException("HUD player disconnected");return;}
        ZombieHudPayloads.send(player,hud.next(id,p,view));
    }
    @Override public void settle(UUID p,UUID id,long seq,Optional<ZombieRun.Result> result,Instant end,LocalDate date)throws IOException{scope(id);member(p);profiles.settle(p,id,seq,board,result,end,date);}
    @Override public void cleanup(UUID p,UUID id)throws IOException{
        scope(id);member(p);if(cleaned.contains(p))return;
        if(entered.contains(p)){
            var player=online(p);effects.clear(player);
            // Partial entry can fail before arena ownership; clear pose only for physically owned members.
            if(arena.owns(player,id))life.clear(player,id);
            playerPort.cleanup(p,id);
        }
        cleaned.add(p);
    }
    @Override public void restoreVerified(UUID p,byte[] payload)throws IOException{member(p);if(!cleaned.contains(p))throw new IOException("Cleanup not confirmed");playerPort.restoreVerified(p,payload);}
    @Override public void clearArena(UUID id)throws IOException{scope(id);if(reserved)arena.clear(id);}
    @Override public void release(UUID id)throws IOException{scope(id);if(!reserved)return;arena.release(id);reserved=false;members=Set.of();}
}
