package fr.reapxr.games.zombies;
import java.util.*;
import java.io.*;
public final class ZombieHudWireTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void reject(byte[] b)throws Exception{try{ZombieHudWire.decode(b);throw new AssertionError("accepted invalid data");}catch(IOException ok){checks++;}}
    public static void main(String[] args)throws Exception{
        UUID a=new UUID(1,2),b=new UUID(3,4),s=new UUID(5,6),t=new UUID(7,8);
        var view=new ZombieHud.View(200,new ZombieRun.View(5,5,0,0,5000,ZombieRun.Phase.BREAK,50),ZombieRun.Life.ACTIVE,0,true,99,1,Set.of(400,403),0,0,List.of(new ZombieHud.Member(b,ZombieRun.Life.DOWNED,true,100)));
        var p=new ZombieHudWire.Packet(1,s,a,view);byte[] bytes=ZombieHudWire.encode(p);check(p.equals(ZombieHudWire.decode(bytes)));
        for(int n=0;n<bytes.length;n++)reject(Arrays.copyOf(bytes,n));reject(Arrays.copyOf(bytes,bytes.length+1));reject(new byte[257]);byte[] bad=bytes.clone();bad[0]=99;reject(bad);bad=bytes.clone();bad[41]=2;reject(bad);
        var cache=new ZombieHudCache();var recv=new ZombieHudWire.Receiver(cache);Object conn=new Object(),old=new Object();
        check(!recv.accept(conn,old,a,bytes,100));check(recv.accept(conn,conn,a,bytes,100));check(cache.current(a,101).orElseThrow().equals(view));check(!recv.accept(conn,conn,a,bytes,102));
        byte[] close=ZombieHudWire.encode(new ZombieHudWire.Packet(2,s,a,null));check(recv.accept(conn,conn,a,close,103));check(cache.current(a,103).isEmpty());check(!recv.accept(conn,conn,a,bytes,104));
        byte[] next=ZombieHudWire.encode(new ZombieHudWire.Packet(3,t,a,view));check(recv.accept(conn,conn,a,next,105));check(!recv.accept(conn,conn,a,close,106));check(cache.current(a,106).isPresent());check(cache.current(a,2200).isEmpty());
        check(!recv.accept(old,conn,a,next,107));check(cache.current(a,107).isEmpty());check(recv.accept(old,old,a,bytes,108));
        var ids=new HashSet<Integer>();for(var o:ZombieShopRules.OFFERS)ids.add(o.id());
        var weapons=ZombieShopView.rows(view,ZombieShopView.Category.WEAPONS,10,ids);check(weapons.size()==8);check(weapons.get(0).units()==1);check(weapons.get(4).state()==ZombieShopView.State.LOCKED_WAVE);
        var ammo=ZombieShopView.rows(view,ZombieShopView.Category.AMMO,10,ids);check(ammo.size()==6);check(ammo.get(0).price()==1500&&ammo.get(0).units()==300);check(ammo.get(2).state()==ZombieShopView.State.READY);check(ZombieShopView.rows(view,ZombieShopView.Category.AMMO,1,Set.of()).stream().allMatch(r->r.state()==ZombieShopView.State.UNAVAILABLE));
        System.out.println("ZombieHudWireTest: "+checks+" checks passed");
    }
}
