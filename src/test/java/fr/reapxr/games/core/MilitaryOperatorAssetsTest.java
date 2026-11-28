package fr.reapxr.games.core;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import javax.imageio.ImageIO;
import static fr.reapxr.games.core.MilitaryVisualAssets.*;
public final class MilitaryOperatorAssetsTest {
    private static int n;
    static void check(boolean b){n++;if(!b)throw new AssertionError("Operator asset check "+n);}
    public static void main(String[] args)throws Exception {
        var hashes=new HashSet<String>();long bytes=0;int operators=0;
        for(var c:MilitaryCosmetics.CATALOG){
            if(c.kind()!=MilitaryCosmetics.Kind.OPERATOR){check(skinPath(c.id()).isEmpty());check(portrait(c.id()).isEmpty());continue;}
            operators++;var p=portrait(c.id()).orElseThrow();check(p.width()==96&&p.height()==96);
            var path=skinPath(c.id()).orElseThrow();check(path.equals("textures/entity/military/"+c.id()+".png"));
            try(var in=MilitaryOperatorAssetsTest.class.getResourceAsStream("/assets/reapxr/"+path)){
                check(in!=null);var data=in.readAllBytes();bytes+=data.length;
                check(hashes.add(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data))));
                var im=ImageIO.read(new ByteArrayInputStream(data));check(im.getWidth()==64&&im.getHeight()==64&&im.getColorModel().hasAlpha());
                boolean[][] used=new boolean[64][64];
                // Independent canonical vanilla UV layout: head, torso, two arms, two legs.
                for(int[] part:new int[][]{{0,0,8,8,8},{16,16,8,12,4},{40,16,4,12,4},{0,16,4,12,4},{32,48,4,12,4},{16,48,4,12,4}}){
                    int x=part[0],y=part[1],w=part[2],h=part[3],d=part[4];
                    for(int[] r:new int[][]{{x+d,y,2*w,d},{x,y+d,2*(w+d),h}})for(int yy=r[1];yy<r[1]+r[3];yy++)for(int xx=r[0];xx<r[0]+r[2];xx++)used[xx][yy]=true;
                }
                int opaque=0,unexpected=0;for(int y=0;y<64;y++)for(int x=0;x<64;x++){
                    int alpha=im.getRGB(x,y)>>>24;if(used[x][y]&&alpha==255)opaque++;if(!used[x][y]&&alpha!=0)unexpected++;
                }
                check(opaque==1632);check(unexpected==0);
                // Preview must include the same exact skin head and torso pixels, nearest-neighbour x2.
                try(var pin=MilitaryOperatorAssetsTest.class.getResourceAsStream(p.resource())){
                    check(pin!=null);var prev=ImageIO.read(pin);boolean matches=true;
                    for(int[] r:new int[][]{{8,8,8,8,40,14},{20,20,8,12,40,30}})for(int y=0;y<r[3];y++)for(int x=0;x<r[2];x++)for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++)matches &= im.getRGB(r[0]+x,r[1]+y)==prev.getRGB(r[4]+2*x+dx,r[5]+2*y+dy);
                    check(matches);
                }
            }
            var row=new MilitaryMenus.Row(c.name(),"Verrouillé",false,p.id());var page=new MilitaryMenus.Page(1,MilitaryMenus.Section.COSMETICS,"Collection","Opérateurs",List.of(row));var envelope=new GamesWire.Envelope(1,new GamesWire.Menu(page));check(GamesWire.decodeResponse(GamesWire.encodeResponse(envelope)).equals(envelope));
        }
        check(operators==20);check(bytes<128*1024);check(skinPath(null).isEmpty());check(skinPath("../operator_001").isEmpty());check(skinPath("operator_021").isEmpty());check(find("../../entity/military/operator_001").isEmpty());
        try{new MilitaryMenus.Page(1,MilitaryMenus.Section.RANK,"x","x",List.of(),"operator/operator_001");throw new AssertionError("portrait used as emblem");}catch(IllegalArgumentException expected){check(true);}
        System.out.println("PASS: "+n+" checks (operator UV coverage, transparent unused pixels, matching previews and network registry)");
    }
}
