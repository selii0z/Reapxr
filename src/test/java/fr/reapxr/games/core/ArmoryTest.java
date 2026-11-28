package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.MilitaryEquipment.*;
import static fr.reapxr.games.core.MilitaryArmory.*;
public final class ArmoryTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void rejects(Runnable r){boolean caught=false;try{r.run();}catch(IllegalStateException|IllegalArgumentException ex){caught=true;}ok(caught);}
    public static void main(String[] args)throws Exception{
        var catalog=ArmoryCatalog.base();ok(catalog.weapons().size()==70);ok(catalog.accessories().size()==128);rejects(()->catalog.weapon("extra:gun"));
        var random=new Random(42);
        for(var gun:catalog.weapons().values()){
            ok(gun.rank()>=1&&gun.rank()<=55);for(var e:gun.accessories().entrySet())ok(e.getValue()>=2&&e.getValue()<=50&&catalog.accessories().containsKey(e.getKey()));
            var max=catalog.randomAttachments(gun.id(),100,random);catalog.validate(gun.id(),max,50);ok(max.size()==max.stream().map(a->catalog.accessory(a).slot()).distinct().count());
            if(!max.isEmpty()){rejects(()->catalog.validate(gun.id(),max,1));rejects(()->catalog.validate(gun.id(),List.of(max.getFirst(),max.getFirst()),50));}
        }
        var ids=java.util.stream.IntStream.range(0,100).mapToObj(i->"chest"+i).toList();
        var loot=new RoyaleEconomy(ids,100,catalog,new Random(13));
        for(String chest:ids){var item=loot.open(chest).orElseThrow().weapon();catalog.validate(item.id(),item.attachments(),50);ok(item.attachments().size()==item.attachments().stream().map(x->catalog.accessory(x).slot()).distinct().count());ok(loot.open(chest).isEmpty());}
        var a=new MilitaryArmory(catalog);var initial=MilitaryRank.initial();var unlocked=new MilitaryRank(0,4,0);var full=new MilitaryRank(0,55,0);var master=new MilitaryRank(11,1,0);
        ok(a.presets().size()==5);for(var p:a.presets())a.validate(p,initial);var p=a.presets().getFirst();rejects(()->a.save(0,p,initial));a.save(0,p,unlocked);ok(a.select(0,unlocked).equals(p));rejects(()->a.select(0,initial));rejects(()->a.save(10,p,full));
        var id=p.primary().id();var acc=catalog.weapon(id).accessories().keySet().iterator().next();var other=p.secondary().id();
        var attached=new Loadout("custom",new GunChoice(id,List.of(acc)),p.secondary(),p.perks(),p.offensive(),p.tactical(),p.bonuses());
        rejects(()->a.save(1,attached,full));a.awardXp(id,500000,WeaponProgress::proposedCurve);ok(a.progress(id).level()==50);ok(a.progress(other).level()==1);ok(a.unlockedAccessories(id).contains(acc));a.save(1,attached,full);
        for(var c:WeaponProgress.Challenge.values()){ok(!a.progress(id).camouflageUnlocked(c));a.countChallenge(id,c,c.target-1);ok(!a.progress(id).camouflageUnlocked(c));a.countChallenge(id,c,1);ok(a.progress(id).camouflageUnlocked(c));a.countChallenge(id,c,Long.MAX_VALUE);ok(a.progress(id).counters().get(c)==c.target);}
        ok(a.progress(other).unlockedCamouflages().isEmpty());rejects(()->a.awardXp(id,-1,WeaponProgress::proposedCurve));rejects(()->a.countChallenge(id,WeaponProgress.Challenge.AIMED,-1));
        var advanced=new Perks(Set.of(Perk.FAST_RELOAD,Perk.GHOST,Perk.DETERMINATION));ok(advanced.reloadTimeFactor()==.75&&advanced.ordinaryReconHidden());rejects(()->new Perks(Set.of(Perk.MARATHON,Perk.AGILITY,Perk.GHOST)));rejects(()->new Perks(Set.of(Perk.MARATHON)));
        var c=new Loadout("advanced",p.primary(),p.secondary(),advanced,Offensive.C4,Tactical.TROPHY,Set.of(KillstreakTracker.Bonus.JUGGERNAUT));rejects(()->a.save(2,c,unlocked));a.save(2,c,full);var tracker=a.tracker(c,full);for(int i=0;i<10;i++)ok(tracker.elimination(false).isEmpty());ok(tracker.elimination(false).contains(KillstreakTracker.Bonus.JUGGERNAUT));
        var dual=new Loadout("dual",p.primary(),a.presets().get(1).primary(),p.perks(),p.offensive(),p.tactical(),Set.of());rejects(()->a.save(3,dual,full));
        var allowed=new Loadout("dual",dual.primary(),dual.secondary(),new Perks(Set.of(Perk.MARATHON,Perk.GHOST,Perk.OVERKILL)),p.offensive(),p.tactical(),Set.of());a.save(3,allowed,full);ok(a.select(3,master).equals(allowed));
        var restored=MilitaryArmory.restore(catalog,a.snapshot());ok(restored.snapshot().equals(a.snapshot()));ok(restored.progress(id).level()==50);ok(restored.progress(id).unlockedCamouflages().size()==7);ok(restored.saved(2).orElseThrow().equals(c));rejects(()->restored.select(2,new MilitaryRank(1,4,0)));ok(restored.select(2,master).equals(c));ok(restored.select(1,new MilitaryRank(1,4,0)).equals(attached));
        ok(Perk.values().length==15&&Offensive.values().length==7&&Tactical.values().length==7);
        System.out.println("PASS: "+checks+" checks (base catalogue, armory, classes and weapon challenges)");
    }
}
