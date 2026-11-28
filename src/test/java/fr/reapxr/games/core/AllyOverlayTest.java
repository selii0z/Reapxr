package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.GameCoordinator.Mode;
import static fr.reapxr.games.core.HudMatchViews.*;
public final class AllyOverlayTest {
    private static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("Overlay check "+checks);}
    static final UUID self=UUID.randomUUID(),ally=UUID.randomUUID(),enemy=UUID.randomUUID(),session=UUID.randomUUID();
    static Marker m(UUID id,boolean own,boolean down){return new Marker(id,10,20,own,down);}
    static GamesWire.Hud hud(Mode mode,boolean ffa,List<Ally> allies,List<Marker> markers){
        return new GamesWire.Hud(session,new View(mode,1,100,100,0,0,0,0,0,0,0,100,ffa,0,100,0,0,0,List.of(),allies,markers,Optional.empty(),Optional.empty(),Optional.empty(),Map.of(),List.of(),List.of(),List.of()));
    }
    public static void main(String[] args)throws Exception{
        Object conn=new Object(),world=new Object();var ctx=new AllyOverlay.Context(conn,world,self,true);var overlay=new AllyOverlay();
        var a=new Ally(ally,false,65,50,0,false);var mark=List.of(m(self,true,false),m(ally,false,false),m(enemy,false,false));
        var h=hud(Mode.BATTLE_ROYALE,false,List.of(a),mark);
        ok(overlay.tag(ctx,ally,1,0,true).isEmpty());
        // Round-trip the real wire before accepting.
        var bytes=GamesWire.encodeResponse(new GamesWire.Envelope(1,h));
        h=(GamesWire.Hud)GamesWire.decodeResponse(bytes).message();overlay.receive(ctx,h,100);
        var t=overlay.tag(ctx,ally,12.6,100,true).orElseThrow();ok(t.color()==0x55DD88);ok(t.distance()==13);ok(t.label("Ami").equals("Ami · 13 m · 65 PV + 50 ARM"));
        ok(overlay.tag(ctx,enemy,1,100,true).isEmpty());ok(overlay.tag(ctx,self,1,100,true).isEmpty());ok(overlay.tag(ctx,ally,1,100,false).isEmpty());
        ok(overlay.tag(ctx,ally,96,1099,true).isPresent());ok(overlay.tag(ctx,ally,96.01,100,true).isEmpty());ok(overlay.tag(ctx,ally,Double.NaN,100,true).isEmpty());ok(overlay.tag(ctx,ally,-1,100,true).isEmpty());ok(overlay.tag(ctx,ally,1,99,true).isEmpty());
        overlay.receive(ctx,h,900);ok(overlay.tag(ctx,ally,1,1100,true).isEmpty());
        var down=new Ally(ally,true,0,0,0,true);var dh=hud(Mode.BATTLE_ROYALE,false,List.of(down),List.of(m(self,true,false),m(ally,false,true)));overlay.receive(ctx,dh,1200);t=overlay.tag(ctx,ally,4,1200,true).orElseThrow();ok(t.downed()&&t.bot()&&t.color()==0xFFBB55);ok(t.label("Bot").equals("Bot · 4 m · À terre"));
        var arena=hud(Mode.DOMINATION,false,List.of(a),mark);overlay.receive(ctx,arena,1300);ok(overlay.tag(ctx,ally,1,1300,true).orElseThrow().color()==0x55AAFF);
        var other=new AllyOverlay.Context(conn,new Object(),self,true);ok(overlay.tag(other,ally,1,1300,true).isEmpty());overlay.receive(other,arena,1301);ok(overlay.tag(other,ally,1,1301,true).isEmpty());ok(overlay.tag(ctx,ally,1,1302,true).isEmpty());
        overlay.receive(ctx,hud(Mode.MATCH_A_MORT,false,List.of(a),mark),1400);ok(overlay.tag(ctx,ally,1,1400,true).isPresent());
        var foreign=new AllyOverlay.Context(new Object(),world,self,true);ok(overlay.tag(foreign,ally,1,1400,true).isEmpty());
        var outside=new AllyOverlay.Context(conn,world,self,false);overlay.receive(outside,hud(Mode.DOMINATION,false,List.of(a),mark),1500);ok(overlay.tag(outside,ally,1,1500,true).isEmpty());ok(overlay.tag(ctx,ally,1,1500,true).isEmpty());
        for(var invalid:List.of(
            hud(Mode.MATCH_A_MORT,true,List.of(a),mark),hud(Mode.ZOMBIES,false,List.of(a),mark),
            hud(Mode.DOMINATION,false,List.of(a),List.of(m(ally,false,false))),
            hud(Mode.DOMINATION,false,List.of(a),List.of(m(enemy,true,false),m(ally,false,false))),
            hud(Mode.DOMINATION,false,List.of(a),List.of(m(self,true,false),m(ally,false,true))),
            hud(Mode.DOMINATION,false,List.of(a),List.of(m(self,true,false),m(ally,false,false),m(ally,false,false))),
            hud(Mode.DOMINATION,false,List.of(a,a),mark),
            hud(Mode.DOMINATION,false,List.of(new Ally(ally,false,0,0,0,false)),mark),
            hud(Mode.DOMINATION,false,List.of(a),List.of(m(self,true,false),new Marker(ally,Double.NaN,0,false,false))),
            hud(Mode.DOMINATION,false,List.of(a),List.of(m(self,true,false),m(enemy,false,false)))
        )){overlay.receive(ctx,invalid,1600);ok(overlay.tag(ctx,ally,1,1600,true).isEmpty());}
        overlay.receive(ctx,hud(Mode.DOMINATION,false,List.of(a),mark),1700);ok(overlay.tag(ctx,ally,1,1700,true).isPresent());overlay.receive(ctx,null,1701);ok(overlay.tag(ctx,ally,1,1701,true).isEmpty());
        System.out.println("PASS: "+checks+" checks (ally-only projection, colors, downed status, expiry, context isolation and wire roundtrip)");
    }
}
