package fr.reapxr.games.zombies;

import java.util.List;

/** Standalone catalog and machine/zone rules ported from Field Orders RC1. */
public final class ZombieShopRules {
    private ZombieShopRules() {}
    public record Offer(int id,String label,String taczId,boolean ammo,int unlockWave,int price,int units) {}
    public static final List<Offer> OFFERS=List.of(
        new Offer(100,"Glock 17","tacz:glock_17",false,1,450,1),
        new Offer(101,"M1911","tacz:m1911",false,1,650,1),
        new Offer(102,"MP5A5","tacz:hk_mp5a5",false,5,1600,1),
        new Offer(103,"SPAS-12","tacz:spas_12",false,5,2100,1),
        new Offer(104,"AK-47","tacz:ak47",false,10,3200,1),
        new Offer(105,"M4A1","tacz:m4a1",false,10,3500,1),
        new Offer(106,"M249","tacz:m249",false,15,6500,1),
        new Offer(107,"MK14","tacz:mk14",false,15,5800,1),
        new Offer(200,"9 mm","tacz:9mm",true,1,150,30),
        new Offer(201,".45 ACP","tacz:45acp",true,1,180,30),
        new Offer(202,"Calibre 12","tacz:12g",true,5,250,20),
        new Offer(203,"7.62x39","tacz:762x39",true,10,450,60),
        new Offer(204,"5.56x45","tacz:556x45",true,10,450,60),
        new Offer(205,".308","tacz:308",true,15,500,40));
    public static Offer find(int id){return OFFERS.stream().filter(o->o.id()==id).findFirst().orElse(null);}
    public static long totalPrice(Offer o,int count){return o!=null&&OFFERS.contains(o)&&(count==1||o.ammo()&&(count==5||count==10))?(long)o.price()*count:-1;}
    public static int totalUnits(Offer o,int count){return totalPrice(o,count)<0?-1:o.units()*count;}
    public static boolean canPurchase(int id,int count,int wave,long balance){var o=find(id);long p=totalPrice(o,count);return o!=null&&wave>=o.unlockWave()&&p>=0&&balance>=p;}
    public static final int BOX_PRICE=950,PACK_PRICE=5000,PACK_WAVE=5,BOX_DELAY=40;
    public static final float PACK_MULTIPLIER=1.5f;
    public static int weight(int id){return switch(id){case 100,101->24;case 102,103->16;case 104,105->8;case 106,107->2;default->0;};}
    public static Offer draw(List<Offer> pool,int roll){
        if(roll<0)throw new IllegalArgumentException("negative roll");
        for(var o:pool){if(o==null||!OFFERS.contains(o)||o.ammo())throw new IllegalArgumentException("invalid pool");}
        if(pool.stream().distinct().count()!=pool.size())throw new IllegalArgumentException("duplicate offer");
        for(var o:pool){int w=weight(o.id());if(roll<w)return o;roll-=w;}
        throw new IllegalArgumentException("roll outside pool");
    }
    public static boolean canPack(int wave,long balance,boolean alreadyPacked){return wave>=PACK_WAVE&&balance>=PACK_PRICE&&!alreadyPacked;}
    public record Machine(int id,String label,int price,int wave,String base,String top,int dx,int dz){}
    private static Machine machine(int id,String label,int price,int wave,String name,int x,int z){return new Machine(id,label,price,wave,"reapxr:zombie_"+name+"_base","reapxr:zombie_"+name+"_top",x,z);}
    public static final List<Machine> MACHINES=List.of(
        machine(300,"Boîte mystère",950,1,"mystery",-4,-3),machine(301,"Pack-a-Punch",5000,5,"punch",4,-3),
        machine(400,"Mastodonte",2500,3,"juggernaut",-4,0),machine(401,"Endurance",2000,2,"endurance",4,0),
        machine(402,"Régénération",1500,1,"regen",-4,2),machine(403,"Seconde chance",3000,5,"second_chance",4,2));
    public static boolean inReach(double x,double y,double z,int bx,int by,int bz,double range){
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(range)||range<0)return false;
        double dx=x-bx-.5,dy=y-by-.5,dz=z-bz-.5;return dx*dx+dy*dy+dz*dz<=range*range;
    }
    public static boolean fieldOffer(int id){return id==301||id==400;}
    public static boolean canClick(boolean active,boolean valid,boolean nearby,boolean permitted,boolean ready){return active&&valid&&nearby&&permitted&&ready;}
    public record Zone(int id,String label,int price,int wave,int requiredStage){}
    public static final List<Zone> ZONES=List.of(new Zone(500,"Secteur 2",1250,3,0),new Zone(501,"Secteur 3",2500,6,1));
    public static boolean canBuyZone(Zone zone,int stage,int wave,long balance){return zone!=null&&ZONES.contains(zone)&&stage==zone.requiredStage()&&wave>=zone.wave()&&balance>=zone.price();}
    public static boolean allowed(int map,int stage,double x,double z){
        if(!Double.isFinite(x)||!Double.isFinite(z)||stage<0||stage>2)return false;
        if(map!=1&&map!=2||stage==2)return true;
        int cx=map==1?71:80,cz=map==1?86:62,rx=stage==0?30:53,rz=stage==0?29:53;
        return x>=cx-rx&&x<cx+rx+1&&z>=cz-rz&&z<cz+rz+1;
    }
    public record Gate(int stage,int x,int y,int z,int dx,int dz){}
    public static List<Gate> gates(int map){return switch(map){case 1->List.of(new Gate(0,40,7,87,-1,0),new Gate(1,72,7,32,0,-1));case 2->List.of(new Gate(0,78,8,92,0,1),new Gate(1,79,8,116,0,1));default->List.of();};}
    public static boolean validBoundary(int map,Gate g){return g!=null&&g.stage()>=0&&g.stage()<2&&allowed(map,g.stage(),g.x()-g.dx()+.5,g.z()-g.dz()+.5)&&!allowed(map,g.stage(),g.x()+.5,g.z()+.5)&&allowed(map,g.stage()+1,g.x()+.5,g.z()+.5);}
}
