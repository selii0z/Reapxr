package fr.reapxr.games.core;

import fr.reapxr.games.zombies.ZombieServerRuntime;
import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.function.*;

/** Single composition root on the server thread. Physical factories remain external.
 * Do not register separate PvP/Zombies lifecycle hooks alongside this binding. */
public final class ReapxrServerRuntime {
    private final PartyRegistry parties;
    private final ZombieServerRuntime zombies;
    private final MilitaryRuntimeBinding binding;
    public ReapxrServerRuntime(MilitaryMatchController controller,ArmoryCatalog catalog,
                               Supplier<GamesLobby.Policy> policy,Predicate<UUID> online,
                               ZombieServerRuntime.Factory factory,Clock clock) {
        this(controller,catalog,policy,online,factory,clock,controller);
    }
    /** A development host may restrict launches further, but still uses the shared controller. */
    public ReapxrServerRuntime(MilitaryMatchController controller,ArmoryCatalog catalog,
                               Supplier<GamesLobby.Policy> policy,Predicate<UUID> online,
                               ZombieServerRuntime.Factory factory,Clock clock,GamesLobby.Launcher launcher) {
        Objects.requireNonNull(controller);Objects.requireNonNull(clock);
        parties=new PartyRegistry();
        zombies=new ZombieServerRuntime(factory,ZombieServerRuntime.shared(controller));
        var lobby=new GamesLobby(parties,catalog,policy,controller::catalog,online,controller::available,Objects.requireNonNull(launcher));
        var network=new GamesNetwork(lobby,controller::active,controller);
        var pvp=new MilitaryRuntimeBinding.Lifecycle(){
            public void recoverBoot()throws IOException{controller.recoverBoot();}
            public ServerMatchLifecycle.LoginDisposition login(UUID p)throws IOException{return controller.login(p);}
            public void disconnect(UUID p){controller.disconnect(p);}
            public void tick()throws IOException{controller.tick();}
            public void recover()throws IOException{controller.recover();}
            public boolean faulty(){return controller.faulty();}
        };
        binding=new MilitaryRuntimeBinding(combine(pvp,new ZombieLifecycle(){
            public void suspend(){zombies.suspend();}
            public void enable(){zombies.enable();}
            public boolean recoverLogin(UUID player){return zombies.recoverLogin(player);}
            public void tick(){var now=clock.instant();zombies.tick(now,now.atZone(clock.getZone()).toLocalDate());}
            public void disconnect(UUID p){var now=clock.instant();zombies.leave(p,now,now.atZone(clock.getZone()).toLocalDate());}
            public boolean abort(){var now=clock.instant();return zombies.abortAll(now,now.atZone(clock.getZone()).toLocalDate());}
        }),network);
    }
    public PartyRegistry parties(){return parties;}
    public ZombieServerRuntime zombies(){return zombies;}
    public MilitaryRuntimeBinding binding(){return binding;}
    interface ZombieLifecycle {
        void suspend();
        void enable();
        void tick();
        boolean recoverLogin(UUID player);
        void disconnect(UUID player);
        boolean abort();
    }
    static MilitaryRuntimeBinding.Lifecycle combine(MilitaryRuntimeBinding.Lifecycle pvp,ZombieLifecycle zombie){
        return new MilitaryRuntimeBinding.Lifecycle(){
            private boolean fault;
            public void recoverBoot()throws IOException{zombie.suspend();pvp.recoverBoot();if(pvp.faulty())throw new IOException("PvP boot incomplete");zombie.enable();}
            public ServerMatchLifecycle.LoginDisposition login(UUID player) throws IOException {
                if (!zombie.recoverLogin(player)) return ServerMatchLifecycle.LoginDisposition.BLOCKED;
                return pvp.login(player);
            }
            public void disconnect(UUID p){
                // The binding already checked the current listener; stale logouts never reach here.
                try{zombie.disconnect(p);}catch(RuntimeException e){fault=true;zombie.suspend();}
                try{pvp.disconnect(p);}catch(RuntimeException e){fault=true;zombie.suspend();}
            }
            public void tick()throws IOException{
                try{pvp.tick();if(pvp.faulty())throw new IOException("PvP recovery required");zombie.tick();}
                catch(IOException|RuntimeException e){fault=true;zombie.suspend();throw e;}
            }
            public boolean faulty(){if(fault||pvp.faulty()){zombie.suspend();return true;}return false;}
            public void recover()throws IOException{recoverBoth(true);}
            public void shutdown()throws IOException{recoverBoth(false);}
            private void recoverBoth(boolean resume)throws IOException{
                fault=true;zombie.suspend();IOException failure=null;
                try{if(!zombie.abort())failure=new IOException("Zombies recovery pending");}catch(RuntimeException e){failure=new IOException("Zombies recovery failed",e);}
                try{pvp.recover();if(pvp.faulty())throw new IOException("PvP recovery pending");}
                catch(IOException|RuntimeException e){if(failure==null)failure=new IOException("PvP recovery failed",e);else failure.addSuppressed(e);}
                if(failure!=null)throw failure;
                if(resume)zombie.enable();fault=false;
            }
        };
    }
}
