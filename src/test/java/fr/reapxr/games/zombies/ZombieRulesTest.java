package fr.reapxr.games.zombies;

public final class ZombieRulesTest {
    private static int n;
    private static void check(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
    public static void main(String[] args){
        for(int p=1;p<=4;p++){
            check(ZombieRules.population(1,p)==5+3*(p-1));
            check(ZombieRules.activeLimit(p)==8+4*(p-1));
            for(int w=1;w<=100;w++){
                check(ZombieRules.population(w,p)==5+2*(w-1)+3*(p-1));
                check(ZombieRules.healthMultiplier(w)>=1);
                if(w>1)check(ZombieRules.healthMultiplier(w)>ZombieRules.healthMultiplier(w-1));
            }
        }
        for(int w=1;w<=100;w++)for(int r=0;r<100;r++){
            check((ZombieRules.variant(w,0,r)==ZombieRules.Variant.BOSS)==(w%10==0));
            check(ZombieRules.variant(w,1,r)!=ZombieRules.Variant.BOSS);
        }
        for(int r=-1;r<100;r++)for(int c=-4;c<8;c++){
            check((ZombieRules.power(r,c,true)!=null)==(r>=0&&r<5));
            if(r>=0&&r<5)check(ZombieRules.power(r,c,false)==(c%2==0?ZombieRules.Power.DOUBLE:ZombieRules.Power.NUKE));
        }
        for(var perk:ZombieRules.PERKS){
            check(ZombieRules.canBuy(perk,perk.wave(),perk.price(),false,false));
            check(!ZombieRules.canBuy(perk,perk.wave()-1,perk.price(),false,false));
            check(!ZombieRules.canBuy(perk,perk.wave(),perk.price()-1,false,false));
            check(!ZombieRules.canBuy(perk,perk.wave(),perk.price(),true,false));
            check(ZombieRules.canBuy(perk,perk.wave(),perk.price(),false,true)==(perk.id()!=403));
        }
        check(ZombieRules.population(Integer.MAX_VALUE,4)==Integer.MAX_VALUE);
        check(!ZombieRules.powerActive(600,600));check(ZombieRules.powerActive(599,600));
        check(ZombieRules.points(true)==200&&ZombieRules.points(false)==100);
        System.out.println("ZombieRulesTest: "+n+" checks passed");
    }
}
