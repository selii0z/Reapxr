import fr.reapxr.games.zombies.ZombieRules;
import java.lang.reflect.*;
public class CompareZombie {
 static Method method(String type,String name,Class<?>... params)throws Exception {var m=Class.forName("fr.pokecontracts.integration."+type).getDeclaredMethod(name,params);m.setAccessible(true);return m;}
 static int n;
 static void eq(Object a,Object b){n++;if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 public static void main(String[] args)throws Exception {
 var v=method("ZombieVariantRules","choose",int.class,int.class,int.class);
 var p=method("ZombiePowerRules","roll",int.class,int.class,boolean.class);
 var active=method("ZombiePowerRules","active",int.class,int.class);
 for(int w=1;w<=100;w++)for(int i=0;i<2;i++)for(int r=-1;r<=100;r++)eq(v.invoke(null,w,i,r).toString(),ZombieRules.variant(w,i,r).name());
 for(int r=-1;r<=100;r++)for(int c=-8;c<=8;c++)for(boolean b:new boolean[]{false,true}){Object a=p.invoke(null,r,c,b),x=ZombieRules.power(r,c,b);eq(a==null?null:a.toString(),x==null?null:x.toString());}
 for(int t=0;t<100;t++)for(int expiry=0;expiry<100;expiry++)eq(active.invoke(null,t,expiry),ZombieRules.powerActive(t,expiry));
 var find=method("ZombiePerkRules","find",int.class);
 var buy=method("ZombiePerkRules","canBuy",find.getReturnType(),int.class,long.class,boolean.class,boolean.class);
 for(var perk:ZombieRules.PERKS){Object old=find.invoke(null,perk.id());for(String field:new String[]{"id","price","wave"}){var m=old.getClass().getDeclaredMethod(field);m.setAccessible(true);eq(m.invoke(old),switch(field){case "id"->perk.id();case "price"->perk.price();default->perk.wave();});}for(int w=0;w<10;w++)for(long bal:new long[]{0,perk.price()-1,perk.price(),10000})for(boolean own:new boolean[]{false,true})for(boolean used:new boolean[]{false,true})eq(buy.invoke(null,old,w,bal,own,used),ZombieRules.canBuy(perk,w,bal,own,used));}
 System.out.println("Legacy comparison: "+n+" checks passed");
 }
}
