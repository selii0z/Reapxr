package fr.reapxr.games.neoforge;

import java.util.Objects;
import java.util.Optional;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Diagnostic entrypoint only. No gameplay, inventory or combat hooks installed. */
@Mod(ReapxrMod.ID)
public final class ReapxrMod {
    public static final String ID="reapxr";
    private static volatile MilitaryPayloads.ServerEndpoint militaryServer=(player,listener,bytes)->Optional.empty();
    private static volatile MilitaryPayloads.ClientEndpoint militaryClient=(listener,bytes)->{};
    public static void bindMilitaryServer(MilitaryPayloads.ServerEndpoint endpoint){militaryServer=Objects.requireNonNull(endpoint);}
    public static void bindMilitaryClient(MilitaryPayloads.ClientEndpoint endpoint){militaryClient=Objects.requireNonNull(endpoint);}
    private static volatile MilitaryPayloads.ClientEndpoint trialHud=(listener,bytes)->{};
    public static void bindTrialHud(MilitaryPayloads.ClientEndpoint endpoint){trialHud=Objects.requireNonNull(endpoint);}
    private static volatile ZombieHudPayloads.ClientEndpoint zombieHud = (listener, bytes) -> {};
    private static volatile ZombieShopPayloads.ServerEndpoint zombieShopServer = (player, connection, bytes) -> Optional.empty();
    private static volatile ZombieShopPayloads.ClientEndpoint zombieShopClient = (connection, bytes) -> {};

    public static void bindZombieHud(ZombieHudPayloads.ClientEndpoint endpoint) {
        zombieHud = Objects.requireNonNull(endpoint);
    }

    public static void bindZombieShopServer(ZombieShopPayloads.ServerEndpoint endpoint) {
        zombieShopServer = Objects.requireNonNull(endpoint);
    }

    public static void bindZombieShopClient(ZombieShopPayloads.ClientEndpoint endpoint) {
        zombieShopClient = Objects.requireNonNull(endpoint);
    }

    public ReapxrMod(IEventBus modBus){
        MilitaryEntities.register(modBus);
        modBus.addListener(new MilitaryPayloads((p,l,b)->militaryServer.receive(p,l,b),(l,b)->militaryClient.receive(l,b))::register);
        modBus.addListener(new MilitaryTrialHudPayloads((listener,bytes)->trialHud.receive(listener,bytes))::register);
        modBus.addListener(new ZombieHudPayloads((listener, bytes) -> zombieHud.receive(listener, bytes))::register);
        modBus.addListener(new ZombieShopPayloads(
                (player, connection, bytes) -> zombieShopServer.receive(player, connection, bytes),
                (connection, bytes) -> zombieShopClient.receive(connection, bytes))::register);
        if(ReapxrMod.class.getResource("/reapxr/experimental-build.marker")!=null
                &&net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.DEDICATED_SERVER){
            if(!Boolean.getBoolean("reapxr.experimental"))throw new IllegalStateException(
                "REAPXR experimental build: use only a disposable test server and -Dreapxr.experimental=true");
            try{
                var bootstrap=Class.forName("fr.reapxr.nativetest.DeathmatchTrial");
                bootstrap.getMethod("register").invoke(bootstrap.getConstructor().newInstance());
            }catch(ReflectiveOperationException e){throw new IllegalStateException("Experimental host unavailable",e);}
        }else{
            System.getLogger("REAPXR").log(System.Logger.Level.WARNING,"REAPXR development bootstrap: no local gameplay host");
            new ReapxrDiagnosticHooks().register(NeoForge.EVENT_BUS);
        }
    }
}
