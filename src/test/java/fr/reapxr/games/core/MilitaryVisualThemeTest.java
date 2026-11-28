package fr.reapxr.games.core;
import java.util.HashSet;
import static fr.reapxr.games.core.MilitaryVisualTheme.*;
public final class MilitaryVisualThemeTest {
    private static int n;
    private static void check(boolean b){n++;if(!b)throw new AssertionError("visual check "+n);}
    public static void main(String[] args){
        for(int w:new int[]{0,1,2,3,7,20,144})for(int h:new int[]{0,1,2,5,12,20})for(int r:new int[]{0,1,4,50}){
            var bands=rounded(w,h,r);boolean[][] mask=new boolean[h][w];boolean valid=true;
            for(var b:bands){if(b.x()<0||b.y()<0||b.width()<=0||b.height()<=0||b.x()+b.width()>w||b.y()+b.height()>h){valid=false;break;}
                for(int y=b.y();y<b.y()+b.height();y++)for(int x=b.x();x<b.x()+b.width();x++){if(mask[y][x])valid=false;mask[y][x]=true;}}
            check(valid);boolean symmetry=true;for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(mask[y][x]!=mask[h-1-y][x]||mask[y][x]!=mask[y][w-1-x])symmetry=false;
            check(symmetry);check(w==0||h==0?bands.isEmpty():mask[h/2][w/2]);
        }
        check(rounded(20,20,5).getFirst().width()<20);check(rounded(20,20,0).equals(java.util.List.of(new Band(0,0,20,20))));
        check(opacity(GOLD,0)==(GOLD&0xFFFFFF));check(opacity(GOLD,1)==GOLD);check(opacity(0x80223344,.5)==0x40223344);
        var unique=new HashSet<Emblem>();for(int i=1;i<=55;i++)check(unique.add(emblem(new MilitaryRank(0,i,0))));
        for(int i=1;i<=10;i++)check(unique.add(emblem(new MilitaryRank(i,1,0))));
        check(unique.add(emblem(new MilitaryRank(11,1,0))));check(emblem(new MilitaryRank(11,1000,0)).master());
        check(unique.size()==66);
        System.out.println("PASS: "+n+" checks (visual geometry, opacity and unique emblem families)");
    }
}
