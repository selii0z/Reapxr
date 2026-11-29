package fr.reapxr.games.core;
import java.util.*;
import java.io.*;
import static fr.reapxr.games.core.BotBrain.*;

public final class BotEntityBridgeTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static final UUID S=new UUID(1,1),B=new UUID(1,2),A=new UUID(1,3),H=new UUID(1,4),X=new UUID(1,5);
    static final Pos P=new Pos(0,0,0);
    record Entity(UUID id,UUID session){}
    static class World implements BotEntityBridge.World<Entity>{
        Set<Entity> present=new HashSet<>();boolean visible=true,active=true,path=true,failRemove,badIdentity;int shots,moves,stops,reloads,interacts,projections,placements,deactivations; boolean failProject; UUID failId;
        public void project(Entity e,BotMatchRuntime.LifeProjection l)throws IOException{if(failProject)throw new IOException("projection");projections++;}
        public boolean place(Entity e,Pos p){placements++;return path;}
        public Entity create(UUID s,UUID id,int team,Pos p){var e=new Entity(badIdentity?X:id,s);present.add(e);return e;}
        public boolean valid(Entity e,UUID s,UUID id){return present.contains(e)&&e.id.equals(id)&&e.session.equals(s);}
        public void remove(Entity e,UUID s,UUID id)throws IOException{if(failRemove&&(id.equals(B)||id.equals(failId)))throw new IOException("remove");present.remove(e);}
        public Optional<BotMatchRuntime.Senses> observe(Entity e,long tick){return Optional.of(new BotMatchRuntime.Senses(P,10,20,false,false,List.of(),List.of(),List.of()));}
        public boolean canFight(Entity e){return active;}
        public boolean visibleEnemy(Entity e,UUID t){return visible;}
        public boolean navigate(Entity e,Pos p){moves++;return path;}
        public void stop(Entity e){stops++;}
        public void deactivate(Entity e){deactivations++;stop(e);}
        public void fire(Entity e,UUID t,double error){shots++;}
        public void reload(Entity e){reloads++;}
        public boolean interact(Entity e,String site){interacts++;return true;}
    }
    static GamesLobby.Plan plan(){return new GamesLobby.Plan(null,Set.of(H),List.of(new ArenaMatch.Fighter(B,ArenaMatch.Side.RED,true),new ArenaMatch.Fighter(A,ArenaMatch.Side.RED,true),new ArenaMatch.Fighter(H,ArenaMatch.Side.BLUE,false)),List.of(),true);}
    static BotScheduler.Plan action(long tick,Action a,UUID target,double error){return new BotScheduler.Plan(B,new Decision(a,Optional.ofNullable(target),Optional.of(P),Optional.of("site"),error,"test"),tick);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Attempt a)throws Exception{try{a.run();throw new AssertionError("expected refusal");}catch(IllegalStateException|IOException e){check(true);}}
    static void verifiedStartAndTargetLife()throws Exception{
        var w=new World();var b=new BotEntityBridge<>(w);b.prepare(S,plan());
        b.spawn(S,B,P);b.spawn(S,A,P);var lost=b.entity(S,A).orElseThrow();
        w.present.remove(lost);rejects(()->b.start(S));check(b.observeBot(S,B,1).isEmpty());
        w.present.add(lost);b.start(S);
        var alive=new BotMatchRuntime.LifeProjection(Life.ALIVE,100,100,0);
        var inactive=new BotMatchRuntime.LifeProjection(Life.INACTIVE,0,100,0);
        b.projectBotLife(S,B,alive);b.spawnReplacement(S,H,X,0,P);
        b.observeBot(S,B,1);b.executeBot(S,action(1,Action.FIRE,X,3));check(w.shots==0);
        b.projectBotLife(S,X,alive);b.observeBot(S,B,2);b.executeBot(S,action(2,Action.FIRE,X,3));check(w.shots==1);
        b.observeBot(S,B,3);b.projectBotLife(S,X,inactive);check(w.deactivations==1);
        b.executeBot(S,action(3,Action.FIRE,X,3));check(w.shots==1);
        b.observeBot(S,B,4);b.projectBotLife(S,X,alive);w.present.remove(b.entity(S,X).orElseThrow());
        rejects(()->b.executeBot(S,action(4,Action.FIRE,X,3)));check(w.shots==1);
        w.present.add(b.entity(S,X).orElseThrow());int n=w.deactivations;b.freeze(S);check(w.deactivations==n+3);
        b.cleanup(S);check(w.present.isEmpty());
    }
    static void initialDeployment()throws Exception{
        var w=new World();var b=new BotEntityBridge<>(w);b.prepare(S,plan());
        var second=new Pos(2,0,0);
        try{b.spawnInitial(S,Map.of(B,P,H,second));throw new AssertionError("human positions accepted");}
        catch(IllegalArgumentException ex){check(w.present.isEmpty());}
        try{b.spawnInitial(S,Map.of(B,P,A,P));throw new AssertionError("duplicate positions accepted");}
        catch(IllegalArgumentException ex){check(w.present.isEmpty());}
        b.spawnInitial(S,Map.of(B,P,A,second));check(w.present.size()==2);
        check(b.observeBot(S,B,1).isEmpty());rejects(()->b.spawnInitial(S,Map.of(B,P,A,second)));
        b.start(S);b.freeze(S);check(w.deactivations==2);b.cleanup(S);check(w.present.isEmpty());
        b.prepare(S,plan());w.badIdentity=true;
        rejects(()->b.spawnInitial(S,Map.of(B,P,A,second)));
        check(w.present.size()==1);rejects(()->b.spawnInitial(S,Map.of(B,P,A,second)));
        b.cleanup(S);check(w.present.isEmpty());
    }
    static void freezeMissingHandle()throws Exception{
        var w=new World();var b=new BotEntityBridge<>(w);b.prepare(S,plan());
        b.spawn(S,B,P);b.spawn(S,A,P);b.start(S);
        var lost=b.entity(S,B).orElseThrow();w.present.remove(lost);
        // The default adapter must fail closed on unknown ownership while still
        // freezing the other bot. Native removal may independently recover.
        rejects(()->b.freeze(S));check(w.deactivations==1);
        b.cleanup(S);check(w.present.isEmpty());
    }
    public static void main(String[] args)throws Exception{
        freezeMissingHandle();
        initialDeployment();verifiedStartAndTargetLife();
        var w=new World();var b=new BotEntityBridge<>(w);b.prepare(S,plan());rejects(()->b.spawn(S,H,P));rejects(()->b.spawn(X,B,P));b.spawn(S,B,P);rejects(()->b.spawn(S,B,P));rejects(()->b.start(S));b.spawn(S,A,P);check(w.present.size()==2);check(b.observeBot(S,B,1).isEmpty());b.start(S);check(b.observeBot(S,B,1).isEmpty());var alive=new BotMatchRuntime.LifeProjection(Life.ALIVE,100,100,0);b.projectBotLife(S,B,alive);b.projectBotLife(S,A,alive);check(w.projections==2);b.projectBotLife(S,B,alive);check(w.projections==2);check(b.observeBot(S,B,1).isPresent());b.executeBot(S,action(1,Action.FIRE,H,3));check(w.shots==1);b.executeBot(S,action(1,Action.FIRE,H,3));check(w.shots==1);check(b.observeBot(S,B,1).isEmpty());rejects(()->b.start(S));
        long tick=1;for(var target:List.of(A,B,X)){b.observeBot(S,B,++tick);b.executeBot(S,action(tick,Action.FIRE,target,3));check(w.shots==1);}
        for(double error:new double[]{Double.NaN,0,15,Double.POSITIVE_INFINITY}){b.observeBot(S,B,++tick);b.executeBot(S,action(tick,Action.FIRE,H,error));check(w.shots==1);}
        w.visible=false;b.observeBot(S,B,14);b.executeBot(S,action(14,Action.FIRE,H,3));check(w.shots==1);w.visible=true;w.active=false;b.observeBot(S,B,15);b.executeBot(S,action(15,Action.FIRE,H,3));check(w.shots==1);w.active=true;
        b.observeBot(S,B,16);b.executeBot(S,action(15,Action.MOVE,null,0));check(w.moves==0);b.executeBot(S,action(16,Action.MOVE,null,0));check(w.moves==1);
        int stops=w.stops;w.path=false;b.observeBot(S,B,17);b.executeBot(S,action(17,Action.MOVE,null,0));check(w.stops==stops+1);b.observeBot(S,B,18);b.executeBot(S,action(18,Action.RELOAD,null,0));check(w.reloads==1);b.observeBot(S,B,19);b.executeBot(S,action(19,Action.INTERACT,null,0));check(w.interacts==1);
        b.observeBot(S,B,20);b.idleBot(S,B);b.executeBot(S,action(20,Action.FIRE,H,3));check(w.shots==1);var dead=new BotMatchRuntime.LifeProjection(Life.INACTIVE,0,100,0);var down=new BotMatchRuntime.LifeProjection(Life.DOWNED,100,100,0);
        check(!b.placeBot(S,B,P));b.observeBot(S,B,21);b.projectBotLife(S,B,down);b.executeBot(S,action(21,Action.FIRE,H,3));check(w.shots==1);check(!b.placeBot(S,B,P));check(b.observeBot(S,B,22).isPresent());b.executeBot(S,action(22,Action.RELOAD,null,0));check(w.reloads==1);
        b.projectBotLife(S,B,dead);check(b.observeBot(S,B,23).isEmpty());w.path=false;check(!b.placeBot(S,B,P));w.path=true;check(b.placeBot(S,B,P));check(w.placements==2);w.failProject=true;rejects(()->b.projectBotLife(S,B,alive));check(b.observeBot(S,B,24).isEmpty());w.failProject=false;b.projectBotLife(S,B,alive);check(b.observeBot(S,B,24).isPresent());b.executeBot(S,action(24,Action.FIRE,H,3));check(w.shots==2);check(!b.placeBot(S,B,P));b.observeBot(S,B,25);w.failProject=true;rejects(()->b.projectBotLife(S,B,dead));b.executeBot(S,action(25,Action.FIRE,H,3));check(w.shots==2);check(b.observeBot(S,B,26).isEmpty());w.failProject=false;b.projectBotLife(S,B,dead);
        check(dead.nativeHealth(20)==1);check(alive.nativeHealth(20)==20);check(new BotMatchRuntime.LifeProjection(Life.ALIVE,50,100,0).nativeHealth(20)==10);b.freeze(S);rejects(()->b.start(S));check(b.observeBot(S,B,21).isEmpty());b.executeBot(S,action(21,Action.RELOAD,null,0));check(w.reloads==1);
        w.failRemove=true;rejects(()->b.cleanup(S));check(w.present.size()==1);rejects(()->b.prepare(X,plan()));w.failRemove=false;b.cleanup(S);check(w.present.isEmpty());b.cleanup(S);b.prepare(X,plan());b.cleanup(X);
        b.prepare(S,plan());w.badIdentity=true;rejects(()->b.spawn(S,B,P));check(w.present.size()==1);b.cleanup(S);check(w.present.isEmpty());
        w.badIdentity=false;b.prepare(S,plan());b.spawn(S,B,P);b.spawn(S,A,P);
        rejects(()->b.spawnReplacement(S,H,X,0,P));b.start(S);
        rejects(()->b.spawnReplacement(S,H,X,1,P));rejects(()->b.spawnReplacement(S,B,X,1,P));rejects(()->b.spawnReplacement(S,H,A,0,P));
        b.spawnReplacement(S,H,X,0,P);check(w.present.size()==3);check(b.entity(S,X).isPresent());check(b.observeBot(S,X,1).isEmpty());
        UUID Y=new UUID(1,6);rejects(()->b.spawnReplacement(S,H,Y,0,P));rejects(()->b.discardReplacement(S,B,X));rejects(()->b.discardReplacement(S,H,A));
        b.projectBotLife(S,X,alive);b.projectBotLife(S,B,alive);check(b.observeBot(S,X,1).isPresent());
        int prior=w.shots;var fire=new Decision(Action.FIRE,Optional.of(B),Optional.empty(),Optional.empty(),3,"replacement");
        b.executeBot(S,new BotScheduler.Plan(X,fire,1));check(w.shots==prior+1);
        b.observeBot(S,X,2);b.executeBot(S,new BotScheduler.Plan(X,new Decision(Action.FIRE,Optional.of(H),Optional.empty(),Optional.empty(),3,"ally"),2));check(w.shots==prior+1);
        b.observeBot(S,B,1);b.executeBot(S,action(1,Action.FIRE,X,3));check(w.shots==prior+2);
        b.observeBot(S,X,3);w.failId=X;w.failRemove=true;rejects(()->b.discardReplacement(S,H,X));check(b.entity(S,X).isEmpty());check(w.present.size()==3);check(b.observeBot(S,X,4).isEmpty());
        b.executeBot(S,new BotScheduler.Plan(X,fire,3));check(w.shots==prior+2);rejects(()->b.projectBotLife(S,X,alive));rejects(()->b.spawnReplacement(S,H,Y,0,P));
        b.observeBot(S,B,2);b.executeBot(S,action(2,Action.FIRE,X,3));check(w.shots==prior+2);
        w.failRemove=false;b.discardReplacement(S,H,X);check(w.present.size()==2);b.discardReplacement(S,H,X);rejects(()->b.spawnReplacement(S,H,X,0,P));
        b.spawnReplacement(S,H,Y,0,P);check(w.present.size()==3);b.cleanup(S);check(w.present.isEmpty());
        b.prepare(S,plan());b.spawn(S,B,P);b.spawn(S,A,P);b.start(S);w.badIdentity=true;rejects(()->b.spawnReplacement(S,H,Y,0,P));check(w.present.size()==3);b.discardReplacement(S,H,Y);check(w.present.size()==2);b.cleanup(S);check(w.present.isEmpty());
        System.out.println("PASS: "+checks+" checks (physical bot session ownership, action revalidation, replay and cleanup)");
    }
}
