import fr.reapxr.games.zombies.ZombieShopRules;
import java.lang.reflect.*;
import java.util.*;
public class CompareZombieShop {
 static int n;
 static Class<?> type(String s)throws Exception{return Class.forName("fr.pokecontracts.integration."+s);}
 static Method method(String type,String name,Class<?>... params)throws Exception {var m=type(type).getDeclaredMethod(name,params);m.setAccessible(true);return m;}
 static Object val(Object o,String name)throws Exception{var m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(o);}
 static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 public static void main(String[] args)throws Exception {
  var old=(Object[])method("ZombieTaCZCatalog","offers").invoke(null);eq(old.length,ZombieShopRules.OFFERS.size());
  var price=method("ZombieTaCZCatalog","totalPrice",type("ZombieTaCZCatalog$Offer"),int.class);
  var units=method("ZombieTaCZCatalog","totalUnits",type("ZombieTaCZCatalog$Offer"),int.class);
  var purchase=method("ZombieTaCZCatalog","canPurchase",int.class,int.class,int.class,long.class);
  var weight=method("ZombieSpecialRules","weight",int.class);
  for(int i=0;i<old.length;i++){var o=ZombieShopRules.OFFERS.get(i);var a=old[i];
   for(var name:List.of("id","label","taczId","ammo","unlockWave","price","units"))eq(val(a,name),val(o,name));
   eq(weight.invoke(null,o.id()),ZombieShopRules.weight(o.id()));
   for(int c=-1;c<=12;c++){eq(price.invoke(null,a,c),ZombieShopRules.totalPrice(o,c));eq(units.invoke(null,a,c),ZombieShopRules.totalUnits(o,c));
    for(int w=0;w<=16;w++)for(long b:new long[]{0,(long)o.price()*c-1,(long)o.price()*c,100000})eq(purchase.invoke(null,o.id(),c,w,b),ZombieShopRules.canPurchase(o.id(),c,w,b));}}
  var pack=method("ZombieSpecialRules","canPack",int.class,long.class,boolean.class);
  for(int w=0;w<20;w++)for(long b:new long[]{0,4999,5000,10000})for(boolean p:new boolean[]{false,true})eq(pack.invoke(null,w,b,p),ZombieShopRules.canPack(w,b,p));
  var zones=(Object[])method("ZombieZoneRules","offers").invoke(null);eq(zones.length,ZombieShopRules.ZONES.size());
  for(int i=0;i<zones.length;i++){var z=ZombieShopRules.ZONES.get(i);for(var name:List.of("id","label","price","wave","requiredStage"))eq(val(zones[i],name.equals("label")?"name":name),val(z,name));}
  var allowed=method("ZombieZoneRules","allowed",int.class,int.class,double.class,double.class);
  for(int m=0;m<3;m++)for(int s=0;s<3;s++)for(int x=0;x<160;x+=4)for(int z=0;z<160;z+=4)eq(allowed.invoke(null,m,s,x+.5,z+.5),ZombieShopRules.allowed(m,s,x+.5,z+.5));
  var f=type("ZombieMachineRules").getDeclaredField("ALL");f.setAccessible(true);var ms=(Object[])f.get(null);eq(ms.length,ZombieShopRules.MACHINES.size());
  for(int i=0;i<ms.length;i++){var m=ZombieShopRules.MACHINES.get(i);var oldM=ms[i];for(var name:List.of("id","label","price","wave","dx","dz")){/* machine class exposes fields, not record accessors */ var field=oldM.getClass().getDeclaredField(name.equals("dz")?"z":name);field.setAccessible(true);eq(field.get(oldM),val(m,name));}}
  System.out.println("CompareZombieShop: "+n+" checks passed");
 }
}
