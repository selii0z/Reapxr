import fr.reapxr.games.zombies.ZombieResultRules;
public final class CompareZombieResult {
    public static void main(String[] args)throws Exception {
        var xp=Class.forName("fr.pokecontracts.integration.ZombieEndRewards").getDeclaredMethod("xp",int.class);xp.setAccessible(true);
        var board=Class.forName("fr.pokecontracts.integration.ZombieRecordStore").getDeclaredMethod("board",int.class,boolean.class,boolean.class);board.setAccessible(true);
        int n=0;
        for(int w=-10;w<=10000;w++){if(ZombieResultRules.xp(w)!=(int)xp.invoke(null,w))throw new AssertionError(w);n++;}
        for(int m=0;m<3;m++)for(boolean p:new boolean[]{false,true})for(boolean g:new boolean[]{false,true}){if(ZombieResultRules.board(m,p,g)!=(int)board.invoke(null,m,p,g))throw new AssertionError(m);n++;}
        System.out.println("CompareZombieResult: "+n+" checks passed");
    }
}
