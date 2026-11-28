package fr.reapxr.games.core;
import java.util.*;
import java.io.*;
import javax.imageio.ImageIO;
import static fr.reapxr.games.core.MilitaryGamesHome.*;

public final class MilitaryGamesHomeTest {
    private static int n;
    private static void check(boolean b){n++;if(!b)throw new AssertionError("Games home check "+n);}
    private static GamesLobby.View view(MapRotation.Variant v,boolean leader,boolean busy){
        UUID id=UUID.randomUUID();return new GamesLobby.View(new GamesLobby.Draft(id,id,17,id,List.of(id),GamesLobby.Settings.quick(v),Map.of()),leader,busy,List.of(),List.of());
    }
    public static void main(String[] args)throws Exception{
        check(Mode.values().length==4);check(Mode.ZOMBIES.legacy());check(Arrays.stream(Mode.values()).filter(Mode::legacy).count()==1);
        check(layout(100,200).isEmpty());check(layout(320,90).isEmpty());
        for(int[] size:new int[][]{{160,220},{239,220},{240,104},{320,140},{427,240},{640,360},{854,480},{1920,1080}}){
            int w=size[0],h=size[1];var cards=layout(w,h);check(cards.size()==4);
            var content=new Rect(0,28,w,h-56);
            for(int i=0;i<4;i++){
                var c=cards.get(i);check(c.mode()==Mode.values()[i]);check(content.contains(c.bounds()));
                for(int j=0;j<i;j++)check(!c.bounds().overlaps(cards.get(j).bounds()));
                if(c.image().isPresent()){var r=c.image().orElseThrow();check(c.bounds().contains(r));check(r.y()+r.height()<=c.bounds().y()+c.bounds().height()-20);check(Math.abs(r.width()*200-r.height()*840)<840);}
            }
        }
        var v=view(MapRotation.Variant.TEAM,true,false);
        check(initialSelection(Mode.ROYALE,5,5,v).isEmpty());check(initialSelection(Mode.ROYALE,5,4,v).isEmpty());
        check(initialSelection(Mode.ROYALE,5,6,null).isEmpty());check(initialSelection(Mode.ZOMBIES,5,6,v).isEmpty());
        check(initialSelection(Mode.ROYALE,5,6,view(MapRotation.Variant.TEAM,false,false)).isEmpty());
        check(initialSelection(Mode.ROYALE,5,6,view(MapRotation.Variant.TEAM,true,true)).isEmpty());
        check(initialSelection(Mode.DEATHMATCH,5,6,view(MapRotation.Variant.INDIVIDUAL,true,false)).isEmpty());
        check(initialSelection(Mode.DOMINATION,5,6,view(MapRotation.Variant.GRANDE_DOMINATION,true,false)).isEmpty());
        var configure=initialSelection(Mode.ROYALE,5,6,v).orElseThrow();check(configure.token().equals(v.draft().token()));check(configure.revision()==17);check(configure.settings().equals(GamesLobby.Settings.quick(MapRotation.Variant.BR)));
        check(GamesWire.decodeRequest(GamesWire.encodeRequest(configure)).equals(configure));
        var state=new GamesNetwork.ClientState();check(state.lobbySequence()==0);
        byte[] response=GamesWire.encodeResponse(new GamesWire.Envelope(7,new GamesWire.Lobby(v)));check(state.accept(response));check(state.lobbySequence()==7);check(!state.accept(response));check(state.lobbySequence()==7);
        check(state.accept(GamesWire.encodeResponse(new GamesWire.Envelope(8,new GamesWire.Rejected(GamesWire.Error.FORBIDDEN)))));check(state.lobbySequence()==7);check(state.errorSequence()==8);
        long bytes=0;
        for(var m:Mode.values())try(var in=MilitaryGamesHome.class.getResourceAsStream(m.texture().resource())){
            check(in!=null);byte[] data=in.readAllBytes();bytes+=data.length;check(data.length>50000);var img=ImageIO.read(new ByteArrayInputStream(data));check(img.getWidth()==840&&img.getHeight()==200);
            var colors=new HashSet<Integer>();for(int y=0;y<200;y+=3)for(int x=0;x<840;x+=3)colors.add(img.getRGB(x,y));check(colors.size()>=150);
        }
        check(bytes<600000);
        System.out.println("PASS: "+n+" checks (four modes, compact layout, fresh lobby selection, atlas textures)");
    }
}
