package fr.reapxr.games.zombies;

import java.util.List;

/** Standalone game rules transcribed from the 3.7.3 RC1 Zombies bytecode. */
public final class ZombieRules {
    private ZombieRules() {}
    public static int population(int wave, int players) {
        requireWave(wave); requirePlayers(players);
        return (int)Math.min(Integer.MAX_VALUE, 5L + 2L*(wave-1) + 3L*(players-1));
    }
    public static double healthMultiplier(int wave) {
        requireWave(wave); return 1 + 2*Math.log1p((wave-1)/10.0);
    }
    public static int activeLimit(int players) { requirePlayers(players); return Math.min(32,8+4*(players-1)); }
    private static void requireWave(int wave) { if(wave<1) throw new IllegalArgumentException("wave"); }
    private static void requirePlayers(int players) { if(players<1||players>4) throw new IllegalArgumentException("players"); }
    public enum Variant {
        NORMAL("Zombie",1,1,0,1,1,100), RUNNER("Sprinteur",.8,1.6,0,1,1,150),
        ARMORED("Blindé",1.5,.8,6,1,1,200), EXPLOSIVE("Explosif",1.1,1.05,0,1,1,200),
        GIANT("Colosse",2.5,.75,2,1.35,1.25,300), BOSS("Boss – Juggernaut",8,.9,8,1.8,1.3,1000);
        public final String label; public final double health,speed,armor,attack,scale; public final int points;
        Variant(String label,double health,double speed,double armor,double attack,double scale,int points){
            this.label=label;this.health=health;this.speed=speed;this.armor=armor;this.attack=attack;this.scale=scale;this.points=points;
        }
        public long reward(long base){return base*points/100;}
    }
    public static Variant variant(int wave,int index,int roll){
        if(wave<1||index<0||roll<0||roll>=100)return Variant.NORMAL;
        if(wave%10==0&&index==0)return Variant.BOSS;
        int a=wave>=3?12:0,b=wave>=5?10:0,c=wave>=7?8:0,d=wave>=9?5:0;
        if(roll<a)return Variant.RUNNER;
        if(roll<a+b)return Variant.ARMORED;
        if(roll<a+b+c)return Variant.EXPLOSIVE;
        if(roll<a+b+c+d)return Variant.GIANT;
        return Variant.NORMAL;
    }
    public static final int DROP_CHANCE=5, POWER_LIFETIME=400, POWER_DURATION=600, POWER_LIMIT=3;
    public enum Power { DOUBLE, INSTA, AMMO, NUKE }
    public static Power power(int roll,int choice,boolean advanced){
        if(roll<0||roll>=DROP_CHANCE)return null;
        return advanced?Power.values()[Math.floorMod(choice,4)]:Math.floorMod(choice,2)==0?Power.DOUBLE:Power.NUKE;
    }
    public static boolean powerActive(int tick,int expiry){return expiry-tick>0;}
    public static long points(boolean doubled){return doubled?200:100;}
    public record Perk(int id,String name,int price,int wave,String description){}
    public static final List<Perk> PERKS=List.of(
        new Perk(400,"Mastodonte",2500,3,"Résistance I : -20 % dégâts réductibles"),
        new Perk(401,"Endurance",2000,2,"Vitesse I : +20 % vitesse"),
        new Perk(402,"Régénération",1500,1,"1/2 cœur récupéré toutes les 5 s"),
        new Perk(403,"Seconde chance",3000,5,"Survie à un coup fatal, une fois par partie"));
    public static boolean canBuy(Perk perk,int wave,long balance,boolean owned,boolean secondChanceUsed){
        return perk!=null&&PERKS.contains(perk)&&wave>=perk.wave()&&balance>=perk.price()&&!owned&&(perk.id()!=403||!secondChanceUsed);
    }
}
