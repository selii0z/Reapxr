package fr.reapxr.games.zombies;
import fr.reapxr.games.core.ModSlotIsolation;
import java.io.IOException;
import java.util.*;
import fr.reapxr.games.zombies.ZombieArenaPlan.Chunk;
public final class ZombieInfrastructureTest {
    private static int checks;
    private static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Action{void call()throws IOException;}
    private static void fails(Action a){try{a.call();throw new AssertionError("expected IOException");}catch(IOException e){checks++;}}
    static class Tickets implements ZombieChunkLease.Port{
        final Map<Chunk,UUID> actual=new HashMap<>();int adds,failAdd=-1;boolean failRemove,ready=true;
        public void add(UUID id,Chunk c)throws IOException{actual.put(c,id);if(++adds==failAdd)throw new IOException("after add");}
        public boolean ready(Chunk c){return ready;}
        public void remove(UUID id,Chunk c)throws IOException{if(failRemove)throw new IOException("remove");actual.remove(c,id);}
    }
    static class Slots implements ModSlotIsolation.Provider<List<String>>{
        List<String> value=List.of("survival");boolean reject,ignore;int writes;
        public List<String> capture(){return value;}
        public List<String> empty(){return List.of();}
        public void validate(List<String> v)throws IOException{if(reject)throw new IOException("bad slots");}
        public void replace(List<String> v){writes++;if(!ignore)value=List.copyOf(v);}
    }
    public static void main(String[] args)throws Exception{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();var chunks=new LinkedHashSet<Chunk>();for(int i=0;i<32;i++)chunks.add(new Chunk(i,0));
        for(int i=1;i<=32;i++){
            var p=new Tickets();p.failAdd=i;var l=new ZombieChunkLease(p);ok(!l.acquire(a,chunks));ok(!l.blocked());ok(p.actual.isEmpty());
            p.failAdd=-1;ok(l.acquire(a,chunks));ok(l.held().equals(chunks));ok(!l.acquire(b,chunks));ok(!l.release(b));ok(!l.retry());ok(l.release(a));ok(p.actual.isEmpty());
        }
        var p=new Tickets();var l=new ZombieChunkLease(p);p.failAdd=3;p.failRemove=true;fails(()->l.acquire(a,chunks));ok(l.recovering());ok(l.held().size()==3);ok(!l.acquire(b,chunks));ok(!l.retry());p.failRemove=false;ok(l.retry());ok(p.actual.isEmpty());
        p.failAdd=-1;p.ready=false;ok(!l.acquire(a,chunks));ok(p.actual.isEmpty());p.ready=true;ok(l.acquire(a,chunks));p.failRemove=true;ok(!l.release(a));ok(l.recovering());p.failRemove=false;ok(l.retry());ok(!l.blocked());ok(l.release(a));ok(!l.release(b));
        var s1=new Slots();var s2=new Slots();var providers=Map.<String,ModSlotIsolation.Provider<List<String>>>of("a",s1,"b",s2);
        fails(()->new ModSlotIsolation<>(Set.of("a","b","unknown"),providers));var slots=new ModSlotIsolation<>(providers.keySet(),providers);var saved=slots.capture();
        s2.reject=true;fails(slots::clear);ok(s1.writes==0&&s2.writes==0);s2.reject=false;
        fails(()->slots.replace(Map.of("a",List.of())));ok(s1.writes==0);slots.clear();ok(s1.value.isEmpty()&&s2.value.isEmpty());slots.replace(saved);ok(slots.capture().equals(saved));
        s2.ignore=true;fails(slots::clear);ok(s1.value.isEmpty()&&!s2.value.isEmpty());s2.ignore=false;slots.replace(saved);ok(slots.capture().equals(saved));
        System.out.println("ZombieInfrastructureTest: "+checks+" checks OK");
    }
}
