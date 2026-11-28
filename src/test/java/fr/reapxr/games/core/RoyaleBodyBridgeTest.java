package fr.reapxr.games.core;
import java.util.*;
import java.io.*;
public final class RoyaleBodyBridgeTest {
    static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("Body check "+(checks+1));checks++;}
    interface Op {void go()throws IOException;}
    static void fails(Class<? extends Exception> type,Op op)throws Exception{try{op.go();throw new AssertionError("Expected "+type);}catch(Exception e){ok(type.isInstance(e));}}
    static RoyaleMatch.View view(UUID p,RoyaleMatch.Life life,int hp,int armor){return new RoyaleMatch.View(new RoyaleMatch.Fighter(p,0,false),life,hp,armor,0,0,0,false,0,0,0,0,0,0,0,0,-1);}
    static class World implements RoyaleBodyBridge.World<UUID>{
        Set<UUID> entities=new HashSet<>();boolean enabled=true,failCreate,failProject,failDiscard,allowResume=true,leaveBody;RoyaleBodyBridge.Projection projected;boolean spectator;
        public Optional<UUID> create(RoyaleBodyBridge.Lease l,RoyaleBodyBridge.Projection p)throws IOException{if(!enabled)return Optional.empty();entities.add(l.entity());if(failCreate)throw new IOException("create");return Optional.of(l.entity());}
        public boolean valid(RoyaleBodyBridge.Lease l,UUID e){return l.entity().equals(e)&&entities.contains(e);}
        public void project(RoyaleBodyBridge.Lease l,UUID e,RoyaleBodyBridge.Projection p)throws IOException{if(failProject)throw new IOException("project");projected=p;}
        public boolean resume(RoyaleBodyBridge.Lease l,Optional<UUID> body,RoyaleBodyBridge.Projection p){if(!allowResume)return false;spectator=body.isEmpty();if(!leaveBody)body.ifPresent(entities::remove);return true;}
        public void discard(RoyaleBodyBridge.Lease l)throws IOException{if(failDiscard)throw new IOException("discard");entities.remove(l.entity());}
    }
    public static void main(String[] args)throws Exception{
        UUID s=UUID.randomUUID(),p=UUID.randomUUID(),id=UUID.randomUUID(),q=UUID.randomUUID();var w=new World();var b=new RoyaleBodyBridge<UUID>(s,w);var alive=view(p,RoyaleMatch.Life.ALIVE,100,100);var down=view(p,RoyaleMatch.Life.DOWNED,40,0);var dead=view(p,RoyaleMatch.Life.ELIMINATED,0,0);
        ok(b.park(s,p,id,alive));ok(b.owner(s,id).orElseThrow().equals(p));ok(w.projected.armor()==100);ok(w.projected.nativeHealth(20)==20);fails(IllegalArgumentException.class,()->b.park(s,p,q,alive));fails(IllegalArgumentException.class,()->b.project(s,p,q,alive));fails(IllegalArgumentException.class,()->b.project(s,p,id,view(q,RoyaleMatch.Life.ALIVE,100,0)));fails(IllegalArgumentException.class,()->b.owner(q,id));
        b.project(s,p,id,down);ok(w.projected.life()==RoyaleMatch.Life.DOWNED);ok(w.projected.nativeHealth(20)==8);ok(b.owner(s,id).isPresent());w.allowResume=false;ok(!b.resume(s,p,id,down));ok(b.owner(s,id).isPresent());w.allowResume=true;
        b.project(s,p,id,dead);ok(w.entities.isEmpty());ok(b.owner(s,id).isEmpty());b.project(s,p,id,dead);ok(b.resume(s,p,id,dead));ok(w.spectator);fails(IllegalArgumentException.class,()->b.park(s,p,id,alive));
        UUID second=UUID.randomUUID();w.failCreate=true;fails(IOException.class,()->b.park(s,p,second,alive));ok(b.owner(s,second).isEmpty());ok(w.entities.contains(second));w.failDiscard=true;fails(IOException.class,()->b.discard(s,p,second));w.failDiscard=false;b.discard(s,p,second);ok(w.entities.isEmpty());b.discard(s,p,second);w.failCreate=false;
        UUID third=UUID.randomUUID();w.enabled=false;ok(!b.park(s,p,third,alive));ok(w.entities.isEmpty());w.enabled=true;UUID fourth=UUID.randomUUID();ok(b.park(s,p,fourth,alive));w.failProject=true;fails(IOException.class,()->b.project(s,p,fourth,down));ok(b.owner(s,fourth).isEmpty());w.failProject=false;b.project(s,p,fourth,down);ok(b.owner(s,fourth).isPresent());w.leaveBody=true;fails(IOException.class,()->b.resume(s,p,fourth,down));ok(b.owner(s,fourth).isEmpty());b.discard(s,p,fourth);ok(w.entities.isEmpty());
        for(int hp=1;hp<=100;hp++){var state=new RoyaleBodyBridge.Projection(RoyaleMatch.Life.ALIVE,hp,0);ok(state.nativeHealth(20)>=1&&state.nativeHealth(20)<=20);}
        System.out.println("PASS: "+checks+" checks (BR body bridge, projection, spectator handoff and recovery)");
    }
}
