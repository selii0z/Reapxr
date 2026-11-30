package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.BotBrain.*;
import static fr.reapxr.games.core.BotBrain.Action.*;
import static fr.reapxr.games.core.BotBrain.SiteKind.*;
public final class BotBrainTest {
    private static int checks;
    private static void ok(boolean b){checks++;if(!b)throw new AssertionError("Bot check "+checks);}
    private static void reject(Runnable r){boolean b=false;try{r.run();}catch(IllegalArgumentException e){b=true;}ok(b);}
    private static final UUID ID=new UUID(0,1), ENEMY=new UUID(0,2), ALLY=new UUID(0,3);
    private static final Pos O=new Pos(0,0,0), NEAR=new Pos(1,0,0), FAR=new Pos(10,0,0);
    private static BotBrain brain(Personality p,BotDifficulty d){return new BotBrain(p,d,new Random(44));}
    private static final class Frame {
        long t;Mode m=Mode.DEATHMATCH;Life life=Life.ALIVE;Pos pos=O;int hp=100,armor=150,plates=0,ammo=30,reserve=90;boolean self,busy,hit;
        List<Enemy> enemies=List.of();List<Ally> allies=List.of();List<Site> sites=List.of();Optional<Gas> gas=Optional.empty();
        Perception get(){return get(ID);}
        Perception get(UUID id){return new Perception(id,t,m,life,pos,hp,100,armor,plates,ammo,reserve,self,busy,hit,enemies,allies,sites,gas);}
    }
    private static Site site(String id,SiteKind k,Pos p){return new Site(id,k,p,true);}
    public static void main(String[] args){
        var supply=new ArenaBotAmmo(60);
        ok(supply.recover(0,0,0,false)==0);
        ok(supply.recover(59,0,0,false)==0);
        ok(supply.recover(60,0,0,false)==60);
        ok(supply.recover(61,0,60,false)==0);
        ok(supply.recover(62,0,0,true)==0);
        ok(supply.recover(100,0,0,false)==0);
        supply.reset();ok(supply.recover(160,0,0,false)==0);
        ok(supply.recover(220,0,0,false)==60);
        reject(()->new ArenaBotAmmo(0));
        reject(()->new Pos(Double.NaN,0,0));reject(()->new Gas(O,-1,true));
        double previous=Double.POSITIVE_INFINITY;int reaction=Integer.MAX_VALUE;
        for(BotDifficulty d:BotDifficulty.values()){
            Tuning tune=tuning(d);ok(tune.minAimError()>0&&tune.maxAimError()<previous);ok(tune.reactionTicks()<reaction);previous=tune.maxAimError();reaction=tune.reactionTicks();
            BotBrain b=brain(Personality.AGGRESSIF,d);Frame f=new Frame();f.enemies=List.of(new Enemy(ENEMY,FAR,true));
            ok(b.decide(f.get()).action()==WAIT);f.t=tune.reactionTicks()-1;ok(b.decide(f.get()).action()==WAIT);f.t++;
            Decision shot=b.decide(f.get());ok(shot.action()==FIRE&&shot.target().orElseThrow().equals(ENEMY));ok(shot.aimErrorDegrees()>=tune.minAimError()&&shot.aimErrorDegrees()<=tune.maxAimError());
            f.t++;f.enemies=List.of(new Enemy(ENEMY,FAR,false));ok(b.decide(f.get()).action()!=FIRE);
            f.t++;f.enemies=List.of();Decision hidden=b.decide(f.get());ok(hidden.action()==MOVE&&hidden.target().isEmpty());
            f.t+=tune.memoryTicks()+1;ok(b.decide(f.get()).action()==WAIT);
            f.t++;f.enemies=List.of(new Enemy(ENEMY,FAR,true));ok(b.decide(f.get()).action()==WAIT);
            f.t--;reject(()->b.decide(f.get()));
        }
        // A nearer target entering the field must not reset reaction time every tick.
        var locked=brain(Personality.AGGRESSIF,BotDifficulty.NORMAL);var moving=new Frame();
        moving.enemies=List.of(new Enemy(ENEMY,FAR,true));
        ok(locked.decide(moving.get()).action()==WAIT);
        moving.t=12;moving.enemies=List.of(new Enemy(ENEMY,FAR,true),new Enemy(ALLY,NEAR,true));
        ok(locked.decide(moving.get()).target().orElseThrow().equals(ENEMY));
        var patrol=brain(Personality.AGGRESSIF,BotDifficulty.NORMAL);var walk=new Frame();
        walk.sites=List.of(site("one",PATROL,FAR),site("two",PATROL,new Pos(20,0,0)));
        ok(patrol.decide(walk.get()).site().orElseThrow().equals("one"));
        walk.t=1;walk.pos=new Pos(19,0,0);
        ok(patrol.decide(walk.get()).site().orElseThrow().equals("one"));
        walk.t=2;walk.pos=FAR;
        ok(patrol.decide(walk.get()).site().orElseThrow().equals("two"));
        var approach=brain(Personality.AGGRESSIF,BotDifficulty.NORMAL);var longRange=new Frame();
        longRange.enemies=List.of(new Enemy(ENEMY,new Pos(60,0,0),true));
        longRange.sites=List.of(site("away",PATROL,new Pos(-8,0,0)),site("towards",PATROL,new Pos(20,0,0)));
        var approachPlan=approach.decide(longRange.get());
        ok(approachPlan.action()==MOVE&&approachPlan.site().orElseThrow().equals("towards"));
        // A bot with three or more available waypoints must not ping-pong A/B.
        var exploration=brain(Personality.AGGRESSIF,BotDifficulty.NORMAL);var cycle=new Frame();
        var aSite=site("a",PATROL,new Pos(5,0,0));var bSite=site("b",PATROL,new Pos(10,0,0));
        var cSite=site("c",PATROL,new Pos(20,0,0));var dSite=site("d",PATROL,new Pos(30,0,0));
        cycle.sites=List.of(aSite,bSite,cSite,dSite);
        ok(exploration.decide(cycle.get()).site().orElseThrow().equals("a"));
        cycle.t++;cycle.pos=aSite.pos();ok(exploration.decide(cycle.get()).site().orElseThrow().equals("b"));
        cycle.t++;cycle.pos=bSite.pos();ok(exploration.decide(cycle.get()).site().orElseThrow().equals("c"));
        cycle.t++;cycle.pos=cSite.pos();ok(exploration.decide(cycle.get()).site().orElseThrow().equals("d"));
        cycle.t++;cycle.pos=dSite.pos();ok(exploration.decide(cycle.get()).site().orElseThrow().equals("a"));
        cycle.t++;cycle.life=Life.INACTIVE;ok(exploration.decide(cycle.get()).action()==WAIT);
        cycle.t++;cycle.life=Life.ALIVE;cycle.pos=new Pos(9,0,0);ok(exploration.decide(cycle.get()).site().orElseThrow().equals("a"));
        // A weapon animation must not freeze locomotion. A gameplay action still does.
        var drawing=brain(Personality.AGGRESSIF,BotDifficulty.NORMAL);
        var route=List.of(site("advance",PATROL,FAR));
        ok(drawing.decide(new Perception(ID,0,Mode.DEATHMATCH,Life.ALIVE,O,100,100,0,0,30,60,false,false,false,List.of(),List.of(),route,Optional.empty(),true)).action()==MOVE);
        ok(drawing.decide(new Perception(ID,1,Mode.DEATHMATCH,Life.ALIVE,O,100,100,0,0,0,60,false,false,false,List.of(),List.of(),route,Optional.empty(),true)).action()==MOVE);
        var target=List.of(new Enemy(ENEMY,FAR,true));
        ok(drawing.decide(new Perception(ID,2,Mode.DEATHMATCH,Life.ALIVE,O,100,100,0,0,30,60,false,false,false,target,List.of(),route,Optional.empty(),true)).action()==WAIT);
        ok(drawing.decide(new Perception(ID,14,Mode.DEATHMATCH,Life.ALIVE,O,100,100,0,0,30,60,false,false,false,target,List.of(),route,Optional.empty(),true)).action()!=FIRE);
        ok(drawing.decide(new Perception(ID,15,Mode.DEATHMATCH,Life.ALIVE,O,100,100,0,0,30,60,false,false,false,target,List.of(),route,Optional.empty(),false)).action()==FIRE);
        ok(drawing.decide(new Perception(ID,16,Mode.DEATHMATCH,Life.ALIVE,O,100,100,0,0,30,60,false,true,false,List.of(),List.of(),route,Optional.empty(),false)).action()==WAIT);
        var retreat=brain(Personality.PRUDENT,BotDifficulty.NORMAL);var hurt=new Frame();
        hurt.hp=25;hurt.enemies=List.of(new Enemy(ENEMY,FAR,true));
        hurt.sites=List.of(site("shelter",COVER,new Pos(-6,0,0)));
        ok(retreat.decide(hurt.get()).site().orElseThrow().equals("shelter"));
        hurt.t=5;hurt.enemies=List.of();hurt.sites=List.of();
        ok(retreat.decide(hurt.get()).destination().orElseThrow().equals(new Pos(-6,0,0)));
        hurt.t=15;hurt.pos=new Pos(-6,0,0);
        ok(retreat.decide(hurt.get()).action()==WAIT);
        hurt.t=16;hurt.ammo=2;ok(retreat.decide(hurt.get()).action()==RELOAD);
        hurt.t=17;hurt.hp=65;hurt.ammo=30;hurt.sites=List.of(site("return",PATROL,O));
        ok(retreat.decide(hurt.get()).site().orElseThrow().equals("return"));
        // A rejected or obstructed remembered retreat must not freeze the bot.
        var blocked=brain(Personality.PRUDENT,BotDifficulty.NORMAL);var stuck=new Frame();
        stuck.hp=20;stuck.enemies=List.of(new Enemy(ENEMY,FAR,true));
        stuck.sites=List.of(site("blocked",COVER,new Pos(-6,0,0)));
        ok(blocked.decide(stuck.get()).site().orElseThrow().equals("blocked"));
        stuck.t=30;stuck.enemies=List.of();stuck.sites=List.of(site("escape",PATROL,FAR));
        ok(blocked.decide(stuck.get()).site().orElseThrow().equals("escape"));
        // Recovery duration begins after arrival, not at the first retreat decision.
        var resting=brain(Personality.PRUDENT,BotDifficulty.NORMAL);var shelter=new Frame();
        shelter.hp=20;shelter.enemies=List.of(new Enemy(ENEMY,FAR,true));shelter.sites=List.of(site("safe",COVER,new Pos(-6,0,0)));
        ok(resting.decide(shelter.get()).action()==MOVE);
        shelter.t=50;shelter.pos=new Pos(-6,0,0);shelter.enemies=List.of();shelter.sites=List.of(site("return",PATROL,O));
        ok(resting.decide(shelter.get()).action()==WAIT);
        shelter.t=120;ok(resting.decide(shelter.get()).action()==WAIT);
        shelter.t=190;ok(resting.decide(shelter.get()).site().orElseThrow().equals("return"));
        // A wounded bot interrupted at close range must face the attacker,
        // not start a fresh retreat on each decision.
        var cornered=brain(Personality.PRUDENT,BotDifficulty.ELITE);var ambush=new Frame();
        ambush.hp=25;ambush.enemies=List.of(new Enemy(ENEMY,FAR,true));
        ambush.sites=List.of(site("shelter",COVER,new Pos(-6,0,0)));
        ok(cornered.decide(ambush.get()).action()==MOVE);
        ambush.t=5;ambush.enemies=List.of(new Enemy(ENEMY,new Pos(3,0,0),true));
        ok(cornered.decide(ambush.get()).action()==FIRE);
        ambush.t=6;ambush.enemies=List.of(new Enemy(ENEMY,FAR,true));
        ok(cornered.decide(ambush.get()).action()==FIRE);
        ambush.t=105;ok(cornered.decide(ambush.get()).action()==MOVE);
        var fresh=brain(Personality.PRUDENT,BotDifficulty.ELITE);ambush.t=0;
        ambush.enemies=List.of(new Enemy(ENEMY,NEAR,true));
        ok(fresh.decide(ambush.get()).action()==WAIT);
        ambush.t=4;ok(fresh.decide(ambush.get()).action()==FIRE);
        var searching=brain(Personality.AGGRESSIF,BotDifficulty.NORMAL);var chase=new Frame();
        chase.enemies=List.of(new Enemy(ENEMY,FAR,true));searching.decide(chase.get());
        chase.t=1;chase.enemies=List.of();ok(searching.decide(chase.get()).destination().orElseThrow().equals(FAR));
        chase.t=31;chase.sites=List.of(site("alternate",PATROL,new Pos(-8,0,0)));
        ok(searching.decide(chase.get()).site().orElseThrow().equals("alternate"));
        Frame f=new Frame();f.allies=List.of(new Ally(ALLY,NEAR,false));f.enemies=List.of(new Enemy(ALLY,NEAR,true));reject(f::get);f.enemies=List.of();f.allies=List.of();
        f.ammo=0;ok(brain(Personality.PRUDENT,BotDifficulty.NORMAL).decide(f.get()).action()==RELOAD);
        f.ammo=30;f.hp=20;f.sites=List.of(site("cover",COVER,FAR));ok(brain(Personality.AGGRESSIF,BotDifficulty.NORMAL).decide(f.get()).site().orElseThrow().equals("cover"));
        f.hp=100;f.m=Mode.DOMINATION;f.sites=List.of(site("A",CAPTURE,FAR),site("B",DEFEND,NEAR));
        ok(brain(Personality.AGGRESSIF,BotDifficulty.NORMAL).decide(f.get()).site().orElseThrow().equals("A"));ok(brain(Personality.SOUTIEN,BotDifficulty.NORMAL).decide(f.get()).action()==WAIT);
        var guard=brain(Personality.SOUTIEN,BotDifficulty.NORMAL);
        f.pos=new Pos(-5,0,0);ok(guard.decide(f.get()).site().orElseThrow().equals("B"));
        f.t++;f.pos=NEAR;ok(guard.decide(f.get()).action()==WAIT);
        f.t++;f.ammo=2;ok(guard.decide(f.get()).action()==RELOAD);
        f.t++;f.ammo=30;f.pos=O;
        // Avoid piling onto a crowded objective, keep a viable assignment
        // through small changes, and reconsider when ownership changes.
        var coordinator=brain(Personality.AGGRESSIF,BotDifficulty.NORMAL);var teamFrame=new Frame();
        teamFrame.m=Mode.DOMINATION;
        var closePoint=site("A",CAPTURE,new Pos(8,0,0));
        var otherPoint=site("B",CAPTURE,new Pos(20,0,0));
        teamFrame.sites=List.of(closePoint,otherPoint);
        teamFrame.allies=List.of(new Ally(new UUID(0,11),new Pos(8,0,0),false),
            new Ally(new UUID(0,12),new Pos(9,0,0),false),new Ally(new UUID(0,13),new Pos(7,0,0),false));
        ok(coordinator.decide(teamFrame.get()).site().orElseThrow().equals("B"));
        teamFrame.t++;teamFrame.allies=List.of();teamFrame.pos=new Pos(13,0,0);
        ok(coordinator.decide(teamFrame.get()).site().orElseThrow().equals("B"));
        teamFrame.t++;teamFrame.sites=List.of(closePoint,site("B",DEFEND,otherPoint.pos()));
        ok(coordinator.decide(teamFrame.get()).site().orElseThrow().equals("A"));
        teamFrame.t++;teamFrame.life=Life.INACTIVE;ok(coordinator.decide(teamFrame.get()).action()==WAIT);
        teamFrame.t++;teamFrame.life=Life.ALIVE;teamFrame.pos=O;teamFrame.sites=List.of(closePoint,otherPoint);
        ok(coordinator.decide(teamFrame.get()).site().orElseThrow().equals("A"));
        f.m=Mode.ROYALE;f.pos=new Pos(101,0,0);f.gas=Optional.of(new Gas(O,100,true));f.sites=List.of(site("unsafe",GAS_SAFE,new Pos(102,0,0)),site("safe",GAS_SAFE,FAR),site("loot",LOOT,NEAR));
        ok(brain(Personality.BUTIN,BotDifficulty.NORMAL).decide(f.get()).site().orElseThrow().equals("safe"));f.sites=List.of(site("unsafe",GAS_SAFE,new Pos(102,0,0)));ok(brain(Personality.BUTIN,BotDifficulty.NORMAL).decide(f.get()).action()==WAIT);
        f.pos=O;f.gas=Optional.empty();f.life=Life.DOWNED;f.self=true;ok(brain(Personality.SOUTIEN,BotDifficulty.NORMAL).decide(f.get()).action()==SELF_REVIVE);f.busy=true;ok(brain(Personality.SOUTIEN,BotDifficulty.NORMAL).decide(f.get()).action()==WAIT);
        f.busy=false;f.self=false;f.life=Life.ALIVE;f.armor=50;f.plates=2;ok(brain(Personality.BUTIN,BotDifficulty.NORMAL).decide(f.get()).action()==PLATE);
        f.allies=List.of(new Ally(ALLY,NEAR,true));var revive=brain(Personality.SOUTIEN,BotDifficulty.NORMAL).decide(f.get());ok(revive.action()==REVIVE&&revive.target().orElseThrow().equals(ALLY));
        f.allies=List.of();f.plates=0;f.sites=List.of(site("chest",LOOT,NEAR),site("station",BUY,NEAR),site("contract",CONTRACT,NEAR),site("drop",DROP,NEAR));
        ok(brain(Personality.BUTIN,BotDifficulty.NORMAL).decide(f.get()).site().orElseThrow().equals("chest"));ok(brain(Personality.AGGRESSIF,BotDifficulty.NORMAL).decide(f.get()).site().orElseThrow().equals("contract"));ok(brain(Personality.PRECISION,BotDifficulty.NORMAL).decide(f.get()).site().orElseThrow().equals("station"));
        f.sites=List.of(new Site("closed",LOOT,NEAR,false),site("open",LOOT,FAR));var loot=brain(Personality.BUTIN,BotDifficulty.NORMAL).decide(f.get());ok(loot.action()==MOVE&&loot.site().orElseThrow().equals("open"));
        f.life=Life.INACTIVE;ok(brain(Personality.BUTIN,BotDifficulty.NORMAL).decide(f.get()).action()==WAIT);
        BotScheduler scheduler=new BotScheduler();Set<UUID> all=new HashSet<>();for(int i=0;i<100;i++){UUID id=new UUID(1,i);all.add(id);scheduler.add(id,brain(Personality.values()[i%5],BotDifficulty.NORMAL));}
        ok(scheduler.size()==100);Set<UUID> seen=new HashSet<>();Frame frame=new Frame();for(int i=0;i<10;i++){frame.t=i;var plans=scheduler.tick(i,10,id->Optional.of(frame.get(id)));ok(plans.size()==10);for(var plan:plans){ok(seen.add(plan.bot()));ok(plan.observedTick()==i);}}ok(seen.equals(all));
        UUID removed=new UUID(1,0);scheduler.remove(removed);ok(scheduler.size()==99);frame.t=10;ok(scheduler.tick(10,100,id->Optional.of(frame.get(id))).stream().noneMatch(p->p.bot().equals(removed)));reject(()->scheduler.tick(10,1,id->Optional.empty()));
        frame.t=11;ok(scheduler.tick(11,99,id->Optional.empty()).isEmpty());frame.t=12;reject(()->scheduler.tick(12,1,id->Optional.of(frame.get(ID))));
        System.out.println("PASS: "+checks+" checks (bot decisions and scheduling)");
    }
}
