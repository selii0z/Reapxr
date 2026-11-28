package fr.reapxr.games.core;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import javax.imageio.ImageIO;
import static fr.reapxr.games.core.MilitaryVisualAssets.*;
public final class MilitaryVisualAssetsTest {
    private static int n;
    private static void check(boolean b){n++;if(!b)throw new AssertionError("Asset check "+n);}
    public static void main(String[] args)throws Exception{
        check(all().size()==140);var paths=new HashSet<String>();var hashes=new HashSet<String>();long bytes=0;
        for(var t:all()){
            check(paths.add(t.resource()));
            try(var in=MilitaryVisualAssets.class.getResourceAsStream(t.resource())){
                check(in!=null);byte[] data=in.readAllBytes();bytes+=data.length;
                var image=ImageIO.read(new ByteArrayInputStream(data));check(image!=null&&image.getWidth()==t.width()&&image.getHeight()==t.height());
                check(hashes.add(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data))));
                check(find(t.id()).orElseThrow().equals(t));
            }
        }
        check(bytes<2*1024*1024);
        for(int i=1;i<=55;i++)check(rank(new MilitaryRank(0,i,0)).id().equals(String.format(Locale.ROOT,"rank/grade_%02d",i)));
        for(int i=1;i<=10;i++)check(rank(new MilitaryRank(i,55,0)).id().equals(String.format(Locale.ROOT,"rank/prestige_%02d",i)));
        check(rank(new MilitaryRank(11,1000,0)).id().equals("rank/master"));
        for(var c:MilitaryCosmetics.CATALOG)if(c.kind()==MilitaryCosmetics.Kind.CALLING_CARD)check(card(c.id()).isPresent());else check(card(c.id()).isEmpty());
        for(var v:MapRotation.Variant.values())check(mode(v)!=null);
        check(mode(MapRotation.Variant.TEAM).equals(mode(MapRotation.Variant.INDIVIDUAL)));
        check(mode(MapRotation.Variant.DOMINATION).equals(mode(MapRotation.Variant.GRANDE_DOMINATION)));
        check(find("../../secret").isEmpty());check(card(null).isEmpty());check(find(null).isEmpty());
        var row=new MilitaryMenus.Row("Carte","Verrouillé",false,"card/calling_card_050");
        var p=new MilitaryMenus.Page(1,MilitaryMenus.Section.COSMETICS,"Collection","Test",List.of(row),"rank/grade_01");
        var e=new GamesWire.Envelope(1,new GamesWire.Menu(p));check(GamesWire.decodeResponse(GamesWire.encodeResponse(e)).equals(e));
        byte[] bad=GamesWire.encodeResponse(e);byte[] target="card/calling_card_050".getBytes(java.nio.charset.StandardCharsets.UTF_8);int pos=-1;
        for(int i=0;i<=bad.length-target.length;i++)if(Arrays.equals(bad,i,i+target.length,target,0,target.length)){pos=i;break;}
        check(pos>=0);bad[pos]='x';try{GamesWire.decodeResponse(bad);throw new AssertionError("unknown visual accepted");}catch(IOException expected){check(true);}
        try{new MilitaryMenus.Row("x","x",true,"rank/master");throw new AssertionError("wrong type");}catch(IllegalArgumentException expected){check(true);}
        try{new MilitaryMenus.Page(1,MilitaryMenus.Section.RANK,"x","x",List.of(),"card/calling_card_001");throw new AssertionError("wrong type");}catch(IllegalArgumentException expected){check(true);}
        System.out.println("PASS: "+n+" checks (visual assets, exact sizes, distinct resources, budget and wire validation)");
    }
}
