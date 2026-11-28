package fr.reapxr.games.core;
import java.io.IOException;
import java.util.*;
import static fr.reapxr.games.core.GasZone.*;
import static fr.reapxr.games.core.ArenaDefinition.*;
import static fr.reapxr.games.core.GamesWire.*;
public final class RoyaleTacticsTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("Tactics check "+checks);}
    static void tick(RoyaleMatch m,int n){for(int i=0;i<n;i++)m.tick();}
    static final List<UUID> IDS=java.util.stream.IntStream.range(0,16).mapToObj(i->new UUID(0,i+1)).toList();
    static UUID id(int i){return IDS.get(i);}
    static RoyaleMatch match(GasZone z, int squad){var f=new ArrayList<RoyaleMatch.Fighter>();var p=new HashMap<UUID,Position>();for(int i=0;i<16;i++){f.add(new RoyaleMatch.Fighter(id(i),i/squad,i>=4));p.put(id(i),z.view().current().center());}return new RoyaleMatch(squad,f,p,z);}
    static void rejects(Runnable r){boolean b=false;try{r.run();}catch(IllegalArgumentException e){b=true;}ok(b);}
    public static void main(String[] args)throws Exception{
        for(int fighters:new int[]{16,32,64,100}){
            var g=GasZone.standard(500,fighters,new Random(fighters),new Position(1250,2250));int n=0;boolean moving=false;
            while(!g.view().closed()&&n<50000){var old=g.view();g.tick();n++;if(old.phase()==6&&!old.current().center().equals(g.view().current().center()))moving=true;}
            ok(g.view().closed());ok(g.view().phase()==7);ok(g.view().damagePerSecond()==100);ok(g.view().ticksRemaining()==0);ok(g.outside(g.view().current().center()));ok(moving);ok(n==switch(fighters){case 16->16800;case 32->27600;case 64->37200;default->44400;});
        }
        var z=GasZone.standard(500,16,new Random(42));var ending=match(z,1);ending.start();ending.credit(id(0),2000);ok(ending.purchase(id(0),RoyaleEconomy.Purchase.GAS_MASK,true));
        // Follow every phase, including the moving final circle, then verify no point remains safe.
        for(int i=0;i<16800;i++){for(UUID p:IDS)ending.move(p,z.view().current().center());ending.tick();}
        ok(z.view().closed());ok(ending.status()==RoyaleMatch.Status.FINISHED);ok(ending.result().orElseThrow().winningTeam().isEmpty());ok(ending.result().orElseThrow().placements().size()==16);
        var stable=new GasZone(new Circle(new Position(0,0),100),List.of(new Phase(new Circle(new Position(0,0),50),100000,100,2)));var m=match(stable,2);var bounds=new Bounds(new Block(-100,0,-100),new Block(100,100,100));var t=new RoyaleTactics(m,bounds);var point=new Block(10,20,30);
        ok(!t.ping(id(0),RoyaleTactics.Kind.DESTINATION,point,true));m.start();ok(t.view(id(0)).pings().isEmpty());ok(t.view(id(0)).radar().isEmpty());
        ok(!t.ping(id(0),RoyaleTactics.Kind.ENEMY,point,false));ok(!t.ping(id(0),RoyaleTactics.Kind.DESTINATION,new Block(101,20,30),true));ok(!t.ping(UUID.randomUUID(),RoyaleTactics.Kind.LOOT,point,true));ok(t.ping(id(0),RoyaleTactics.Kind.DESTINATION,point,true));ok(!t.ping(id(0),RoyaleTactics.Kind.LOOT,point,true));ok(t.view(id(1)).pings().size()==1);ok(t.view(id(2)).pings().isEmpty());
        tick(m,20);ok(t.ping(id(0),RoyaleTactics.Kind.ENEMY,point,true));ok(t.view(id(1)).pings().getFirst().kind()==RoyaleTactics.Kind.ENEMY);ok(t.view(id(1)).pings().size()==1);tick(m,199);ok(t.view(id(1)).pings().size()==1);m.tick();ok(t.view(id(1)).pings().isEmpty());
        t.activateUav(id(0));ok(t.view(id(0)).radarTicks()==600);ok(t.view(id(1)).radar().size()==14);ok(t.view(id(2)).radar().isEmpty());ok(t.view(id(1)).radar().stream().noneMatch(r->r.enemy().equals(id(0))||r.enemy().equals(id(1))));m.move(id(2),new Position(11,22));ok(t.view(id(1)).radar().stream().anyMatch(r->r.enemy().equals(id(2))&&r.position().equals(new Position(11,22))));
        m.hit(id(0),id(2),200);ok(m.view(id(2)).life()==RoyaleMatch.Life.DOWNED);ok(t.view(id(1)).radar().size()==13);ok(!t.ping(id(2),RoyaleTactics.Kind.LOOT,point,true));
        tick(m,599);ok(t.view(id(0)).radarTicks()==1);m.tick();ok(t.view(id(0)).radar().isEmpty());ok(t.view(id(0)).radarTicks()==0);
        rejects(()->t.view(id(4)));rejects(()->t.view(UUID.randomUUID()));
        ok(t.ping(id(0),RoyaleTactics.Kind.LOOT,point,true));t.activateUav(id(0));UUID session=UUID.randomUUID();var e=new Envelope(1,new Tactical(session,t.view(id(1))));ok(decodeResponse(encodeResponse(e)).equals(e));var request=new Ping(session,RoyaleTactics.Kind.LOOT,point);ok(decodeRequest(encodeRequest(request)).equals(request));
        byte[] data=encodeResponse(e);for(int i=0;i<data.length;i++){try{decodeResponse(Arrays.copyOf(data,i));throw new AssertionError("Truncated packet accepted");}catch(IOException expected){ok(true);}}
        var client=new GamesNetwork.ClientState();ok(client.accept(encodeResponse(e)));ok(client.tactical().isPresent());ok(client.accept(encodeResponse(new Envelope(2,new ClearHud()))));ok(client.tactical().isEmpty());ok(!client.accept(encodeResponse(e)));
        m.leave(id(0));ok(t.view(id(1)).pings().isEmpty());rejects(()->t.view(id(0)));
        System.out.println("PASS: "+checks+" checks (terminal gas, team pings, UAV and tactical wire)");
    }
}
