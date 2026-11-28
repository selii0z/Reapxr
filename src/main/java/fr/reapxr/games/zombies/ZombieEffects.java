package fr.reapxr.games.zombies;

import java.util.*;

/** Server-thread only. One instance per arena; the native runtime authenticates physical identities. */
public final class ZombieEffects {
    public record Perks(double speedFactor,double reducibleDamageFactor,boolean regeneration) {}
    private static final Perks NONE=new Perks(1,1,false);
    private final ZombieRun run;
    private final UUID session;
    private final String world;
    private final Map<UUID,Set<String>> upgraded=new HashMap<>();
    private final Map<UUID,Long> lastHeal=new HashMap<>();
    private boolean closed;
    public ZombieEffects(ZombieRun run,UUID session,String world){this.run=Objects.requireNonNull(run);this.session=Objects.requireNonNull(session);this.world=Objects.requireNonNull(world);}
    private boolean scope(UUID s,String w){return !closed&&session.equals(s)&&world.equals(w);}
    private boolean combat(UUID s,String w,UUID player){return scope(s,w)&&run.canInteract(player,false,true);}
    /** Called by the validated commerce port only, with the held gun ID read on the server.
     * Upgrade applies to the player's gun type until the end of this run, not to permanent equipment. */
    public boolean pack(UUID s,String w,UUID player,String gun,boolean available,float multiplier){
        if(!scope(s,w)||!run.canInteract(player,false,false)||!available||!validGun(gun)||Float.compare(multiplier,ZombieShopRules.PACK_MULTIPLIER)!=0)return false;
        return upgraded.computeIfAbsent(player,k->new HashSet<>()).add(gun);
    }
    private static boolean validGun(String gun){return gun!=null&&gun.length()<=256&&gun.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");}
    /** Empty = not owned by this effect handler; native combat protection remains responsible for blocking foreign hits. */
    public OptionalDouble outgoing(UUID s,String w,UUID player,UUID target,long token,String gun,double base){
        if(!combat(s,w,player)||!run.ownsZombie(target,token)||!validGun(gun)||!Double.isFinite(base)||base<=0||base>Float.MAX_VALUE/2)return OptionalDouble.empty();
        if(run.commerce().instantKills())return OptionalDouble.of(Math.max(base,1_000_000d));
        return OptionalDouble.of(base*(upgraded.getOrDefault(player,Set.of()).contains(gun)?ZombieShopRules.PACK_MULTIPLIER:1d));
    }
    public Perks perks(UUID s,String w,UUID player){
        if(!combat(s,w,player))return NONE;
        var p=run.commerce().perks(player);return new Perks(p.contains(401)?1.2:1,p.contains(400)?.8:1,p.contains(402));
    }
    /** A single half-heart per 100 server ticks, no catch-up; caller applies on the server thread. */
    public double healing(UUID s,String w,UUID player,long serverTick,double health,double maximum){
        if(serverTick<=0||serverTick%100!=0||!Double.isFinite(health)||!Double.isFinite(maximum)||health<=0||health>=maximum||!perks(s,w,player).regeneration()||lastHeal.getOrDefault(player,-1L)>=serverTick)return 0;
        lastHeal.put(player,serverTick);return Math.min(1,maximum-health);
    }
    public void close(){closed=true;upgraded.clear();lastHeal.clear();}
}
