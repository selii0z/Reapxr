package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import fr.reapxr.games.core.PartyRegistry;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/** Candidate, intentionally not registered by default. Share reservation and recovery with PvP.
 * Register only after the actual factory, inventory gates and scoped combat hooks are validated. */
public final class ZombieRuntimeHooks implements ZombieShopPayloads.ServerEndpoint {
    private static final System.Logger LOG=System.getLogger("REAPXR/Zombies");
    private final Function<MinecraftServer,ZombieServerRuntime> lookup;
    private final ZoneId zone;
    private final Predicate<MinecraftServer> admission;
    private final Function<MinecraftServer,PartyRegistry> parties;
    public ZombieRuntimeHooks(Function<MinecraftServer,ZombieServerRuntime> lookup,Function<MinecraftServer,PartyRegistry> parties,ZoneId zone){this(lookup,parties,zone,server->true);}
    public ZombieRuntimeHooks(Function<MinecraftServer,ZombieServerRuntime> lookup,Function<MinecraftServer,PartyRegistry> parties,ZoneId zone,Predicate<MinecraftServer> admission){this.lookup=Objects.requireNonNull(lookup);this.parties=Objects.requireNonNull(parties);this.zone=Objects.requireNonNull(zone);this.admission=Objects.requireNonNull(admission);}
    /** Unified runtime owns tick, logout and shutdown; register commands only. */
    public void registerCommandsOnly(IEventBus bus){bus.addListener(this::commands);}
    public void register(IEventBus bus){bus.addListener(this::tick);bus.addListener(this::logout);bus.addListener(this::stopping);bus.addListener(this::commands);}
    private ZombieServerRuntime runtime(MinecraftServer server){var r=Objects.requireNonNull(lookup.apply(server),"Missing Zombies runtime");if(!r.hasSharedReservation())throw new IllegalStateException("Missing shared admission");return r;}
    private LocalDate date(Instant now){return now.atZone(zone).toLocalDate();}
    private boolean current(ServerPlayer p){return p!=null&&p.getServer()!=null&&p.getServer().isSameThread()&&p.getServer().getPlayerList().getPlayer(p.getUUID())==p&&admission.test(p.getServer());}
    private void tick(ServerTickEvent.Post e){var now=Instant.now();try{runtime(e.getServer()).tick(now,date(now));}catch(RuntimeException x){LOG.log(System.Logger.Level.ERROR,"Zombies tick failed",x);}}
    private void logout(PlayerEvent.PlayerLoggedOutEvent e){if(e.getEntity() instanceof ServerPlayer p&&p.getServer()!=null){var now=Instant.now();try{runtime(p.getServer()).leave(p.getUUID(),now,date(now));}catch(RuntimeException x){LOG.log(System.Logger.Level.ERROR,"Zombies logout cleanup failed",x);}}}
    private void stopping(ServerStoppingEvent e){var now=Instant.now();try{if(!runtime(e.getServer()).stop(now,date(now)))LOG.log(System.Logger.Level.ERROR,"Zombies recovery remains pending; retain survival snapshots");}catch(RuntimeException x){LOG.log(System.Logger.Level.ERROR,"Zombies shutdown failed",x);}}
    private void commands(RegisterCommandsEvent e){
        registerCommands(e.getDispatcher());
    }
    public void registerCommands(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("reapxr_zombies")
            .then(Commands.literal("start").then(Commands.argument("map",IntegerArgumentType.integer(0,2)).executes(c->start(c.getSource().getPlayerOrException(),IntegerArgumentType.getInteger(c,"map")))))
            .then(Commands.literal("wave").executes(c->action(c.getSource().getPlayerOrException(),"wave")))
            .then(Commands.literal("shop").executes(c->action(c.getSource().getPlayerOrException(),"shop")))
            .then(Commands.literal("arena").executes(c->action(c.getSource().getPlayerOrException(),"arena")))
            .then(Commands.literal("leave").executes(c->action(c.getSource().getPlayerOrException(),"leave"))));
    }
    private int start(ServerPlayer p,int map){if(!current(p))return 0;var now=Instant.now();var result=runtime(p.getServer()).startGroup(p.getUUID(),Objects.requireNonNull(parties.apply(p.getServer())),id->p.getServer().getPlayerList().getPlayer(id)!=null,map,now,date(now));
        p.sendSystemMessage(Component.literal(switch(result){case STARTED->"REAPXR : partie Zombies préparée.";case BLOCKED->"REAPXR : mode ou carte indisponible.";case BUSY->"REAPXR : partie ou restauration déjà en cours.";case FAILED->"REAPXR : entrée refusée, récupération si nécessaire.";case NOT_LEADER->"REAPXR : seul le chef du groupe peut lancer la partie.";case OFFLINE->"REAPXR : tous les membres doivent être connectés.";case GROUP_TOO_LARGE->"REAPXR : quatre joueurs maximum en Zombies.";}));return result==ZombieServerRuntime.Start.STARTED?1:0;}
    private int action(ServerPlayer p,String action){if(!current(p))return 0;var r=runtime(p.getServer());var now=Instant.now();var id=p.getUUID();boolean ok=switch(action){case "wave"->r.wave(id);case "shop"->r.travel(id,true);case "arena"->r.travel(id,false);case "leave"->r.leave(id,now,date(now));default->false;};
        if(!ok)p.sendSystemMessage(Component.literal("REAPXR : action indisponible."));return ok?1:0;}
    @Override public Optional<byte[]> receive(ServerPlayer p,Object connection,byte[] bytes)throws IOException{
        if(!current(p)||connection!=p.connection)return Optional.empty();var request=ZombieShopProtocol.request(bytes);var s=runtime(p.getServer()).session(p.getUUID()).orElse(null);if(s==null)return Optional.empty();var reply=s.buy(p.getUUID(),connection,request);return reply.isPresent()?Optional.of(ZombieShopProtocol.encode(reply.orElseThrow())):Optional.empty();
    }
    /** Only the registered physical machine event may invoke this entry point.
     * Session interaction checks ownership, block, range and line of sight again. */
    void useMachine(ServerPlayer p,int machine){
        if(!current(p))return;
        var s=runtime(p.getServer()).session(p.getUUID()).orElse(null);if(s==null)return;
        var status=s.use(p.getUUID(),ZombieCommerce.Access.MACHINE,machine);
        if(machine!=300){
            var perk=ZombieRules.PERKS.stream().filter(k->k.id()==machine).findFirst().orElse(null);
            if(perk==null)return;
            p.displayClientMessage(Component.literal(perk.name()+" : "+switch(status){
                case OK->perk.description();
                case UNAVAILABLE->"vague "+perk.wave()+", "+perk.price()+" points, achat unique par partie.";
                case DENIED->"interaction indisponible.";
                default->"achat impossible.";
            }),true);
            return;
        }
        p.displayClientMessage(Component.literal(switch(status){
            case OK->"Boîte mystère : tirage lancé ou arme récupérée. Recliquez après 2 secondes pour récupérer votre arme.";
            case WAITING->"Boîte mystère : tirage en cours…";
            case UNAVAILABLE->"Boîte mystère : 950 points nécessaires ou aucune arme disponible.";
            case FAILED->"Boîte mystère : libérez une place dans votre inventaire puis réessayez.";
            case DENIED->"Boîte mystère : interaction indisponible.";
        }),true);
    }
    /** From the validated physical merchant interaction only, not a client-provided target. */
    public void openShop(ServerPlayer p)throws IOException{if(!current(p))return;var s=runtime(p.getServer()).session(p.getUUID()).orElse(null);if(s==null)return;var reply=s.openShop(p.getUUID(),p.connection);if(reply.isPresent())ZombieShopPayloads.open(p,reply.orElseThrow());}
}
