package fr.reapxr.games.core;
public final class ArenaAmmoPolicyTest {
    private static int checks;
    private static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    public static void main(String[] args){
        for(int cap:new int[]{1,5,12,30,64,100,1000})for(int reserve:new int[]{0,cap/2,cap,cap+1,2*cap,2*cap+1,Integer.MAX_VALUE})for(int room:new int[]{0,1,cap/2,cap,2*cap,Integer.MAX_VALUE}){
            int n=ArenaAmmoPolicy.grant(cap,reserve,room);check(n>=0&&n<=cap&&n<=room);check(n==Math.min(room,Math.min(cap,Math.max(0,2*cap-reserve))));check(n==0||reserve+n<=2*cap);
        }
        for(int[] v:new int[][]{{0,0,1},{1001,0,1},{30,-1,1},{30,0,-1}}){try{ArenaAmmoPolicy.grant(v[0],v[1],v[2]);throw new AssertionError("invalid accepted");}catch(IllegalArgumentException ex){check(true);}}
        System.out.println("PASS: "+checks+" checks (bounded ammunition reserve and room)");
    }
}
