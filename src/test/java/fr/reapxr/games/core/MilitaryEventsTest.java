package fr.reapxr.games.core;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryEvents.Kind;
import static fr.reapxr.games.core.MapRotation.Variant;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;

public final class MilitaryEventsTest {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("Event check "+checks);}
    static final class MutableClock extends Clock {
        Instant now; final ZoneId zone;
        MutableClock(String time,ZoneId zone){now=Instant.parse(time);this.zone=zone;}
        public ZoneId getZone(){return zone;}
        public Clock withZone(ZoneId z){return Clock.fixed(now,z);}
        public Instant instant(){return now;}
    }
    static void reject(Class<? extends RuntimeException> type,Runnable r){checks++;try{r.run();}catch(RuntimeException e){if(type.isInstance(e))return;throw e;}throw new AssertionError("Expected rejection");}
    static final String GUN="tacz:m4a1";
    static long[] award(MilitaryProfileStore store,MilitaryProgressService service,ArmoryCatalog cat,Kind kind,boolean eligible)throws Exception{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),id=UUID.randomUUID();long match=store.allocateMatch();var date=LocalDate.of(2026,11,28);
        service.loadOrCreate(a,date,42);service.start(a,match,id,MilitaryChallenges.Mode.DEATHMATCH,"shipment",eligible,date);
        var e=new MilitaryCombatEvents(match,id,MilitaryChallenges.Mode.DEATHMATCH,false,BotDifficulty.ELITE,cat,service,List.of(new Fighter(a,false,0,Set.of(),false),new Fighter(b,true,1,Set.of(),false)),kind);
        var action=new Elimination(a,b,Cause.GUN,new Gun(GUN,true,true,false),true);
        var result=e.accept(1,1,date,action);check(result.fresh());var p=store.read(a).orElseThrow();
        check(!e.accept(1,1,date,action).fresh());check(store.read(a).orElseThrow().equals(p));check(e.counts(a).kills()==1);
        check(p.armory().progress().getOrDefault(GUN,WeaponProgress.initial()).counters().getOrDefault(WeaponProgress.Challenge.ELIMINATIONS,0L)==(eligible?1L:0L));
        return new long[]{p.active().militaryXp(),p.active().weaponXp()};
    }
    static Random roll(int n){return new Random(0){@Override public int nextInt(int bound){if(bound!=100)throw new AssertionError();return n;}};}
    public static void main(String[] args)throws Exception{
        var clock=new MutableClock("2026-11-27T22:59:59Z",ZoneId.of("Europe/Paris"));var events=new MilitaryEvents(clock);
        check(events.current().isEmpty());clock.now=Instant.parse("2026-11-27T23:00:00Z");var first=events.current().orElseThrow();check(first.kind()==Kind.DOUBLE_XP&&!first.manual());check(first.end().equals(Instant.parse("2026-11-29T23:00:00Z")));
        check(events.forMatch(Variant.BR)==Kind.DOUBLE_XP);check(events.forMatch(Variant.ZOMBIES)==Kind.NONE);
        clock.now=first.end();check(events.current().isEmpty());clock.now=first.start().plus(Duration.ofDays(7));check(events.current().orElseThrow().kind()==Kind.DOUBLE_WEAPON_XP);
        clock.now=first.start().plus(Duration.ofDays(14));check(events.forMatch(Variant.TEAM)==Kind.SHIPMENT);check(events.forMatch(Variant.BR)==Kind.NONE);
        clock.now=first.start().plus(Duration.ofDays(21));check(events.forMatch(Variant.BR)==Kind.RICH_LOOT);check(events.forMatch(Variant.TEAM)==Kind.NONE);
        clock.now=first.start().plus(Duration.ofDays(28));check(events.forMatch(Variant.BR)==Kind.DOUBLE_XP);
        var dst=events.automatic(Instant.parse("2027-03-27T10:00:00Z")).orElseThrow();check(Duration.between(dst.start(),dst.end()).toHours()==47);
        reject(SecurityException.class,()->events.override(false,Kind.RICH_LOOT,Duration.ofHours(1)));reject(SecurityException.class,()->events.clear(false));
        reject(IllegalArgumentException.class,()->events.override(true,Kind.RICH_LOOT,Duration.ZERO));reject(IllegalArgumentException.class,()->events.override(true,Kind.RICH_LOOT,Duration.ofDays(8)));
        events.override(true,Kind.RICH_LOOT,Duration.ofMinutes(1));check(events.current().orElseThrow().manual());check(events.forMatch(Variant.BR)==Kind.RICH_LOOT);
        clock.now=clock.now.plusSeconds(60);check(events.forMatch(Variant.BR)==Kind.DOUBLE_XP);events.override(true,Kind.NONE,Duration.ofHours(1));check(events.forMatch(Variant.BR)==Kind.NONE);events.clear(true);check(events.forMatch(Variant.BR)==Kind.DOUBLE_XP);
        // A featured map is only preferred if compatible and not the last played map.
        var rotation=new MapRotation();var shipment=new MapRotation.Arena("shipment",Set.of(Variant.TEAM),2,12,true);var other=new MapRotation.Arena("rust",Set.of(Variant.TEAM),2,32,true);var list=List.of(shipment,other);var random=new Random(4);
        check(rotation.select(Variant.TEAM,12,list,Kind.SHIPMENT.featured(),random).equals(shipment));rotation.markPlayed(Variant.TEAM,shipment);check(rotation.select(Variant.TEAM,12,list,Kind.SHIPMENT.featured(),random).equals(other));check(rotation.select(Variant.TEAM,20,list,Kind.SHIPMENT.featured(),random).equals(other));
        int[] tiers=new int[4],rarities=new int[5];for(int i=0;i<100;i++){tiers[RoyaleEconomy.rollChest(roll(i),true).ordinal()]++;rarities[RoyaleEconomy.rollWeapon(roll(i),true).ordinal()]++;check(RoyaleEconomy.rollChest(roll(i),false)==RoyaleEconomy.rollChest(roll(i)));check(RoyaleEconomy.rollWeapon(roll(i),false)==RoyaleEconomy.rollWeapon(roll(i)));}
        check(Arrays.equals(tiers,new int[]{30,35,25,10}));check(Arrays.equals(rarities,new int[]{20,25,30,20,5}));
        Path dir=Files.createTempDirectory("fo-events");try(var store=new MilitaryProfileStore(dir)){
            var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,n->100000,n->100000);
            var normal=award(store,service,cat,Kind.NONE,true);var doubleXp=award(store,service,cat,Kind.DOUBLE_XP,true);var doubleWeapon=award(store,service,cat,Kind.DOUBLE_WEAPON_XP,true);var denied=award(store,service,cat,Kind.DOUBLE_XP,false);
            check(normal[0]>=300&&normal[1]==200);check(doubleXp[0]-normal[0]==300&&doubleXp[1]==normal[1]);check(doubleWeapon[0]==normal[0]&&doubleWeapon[1]==400);check(denied[0]==0&&denied[1]==0);
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (weekend events, permissions, XP, map rotation and loot probabilities)");
    }
}
