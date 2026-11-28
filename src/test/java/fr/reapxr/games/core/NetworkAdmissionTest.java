package fr.reapxr.games.core;
import java.util.*;
import java.util.concurrent.*;
public final class NetworkAdmissionTest {
    private static int checks;
    private static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    public static void main(String[] args)throws Exception{
        var gate=new NetworkAdmission(2,3);
        Object a=new String("same"),b=new String("same"),c=new Object();
        var p=gate.tryAcquire(a).orElseThrow();var q=gate.tryAcquire(a).orElseThrow();
        check(gate.tryAcquire(a).isEmpty());var r=gate.tryAcquire(b).orElseThrow();
        check(gate.connections()==2);check(gate.pending()==3);check(gate.tryAcquire(c).isEmpty());
        p.close();p.close();check(gate.pending()==2);check(gate.connections()==2);
        var s=gate.tryAcquire(c).orElseThrow();check(gate.connections()==3);
        q.close();r.close();s.close();check(gate.pending()==0);check(gate.connections()==0);
        var concurrent=new NetworkAdmission(8,16);var executor=Executors.newFixedThreadPool(32);
        try{
            var start=new CountDownLatch(1);var tasks=new ArrayList<Future<Optional<NetworkAdmission.Permit>>>();
            for(int i=0;i<64;i++){Object key=i%2==0?a:b;tasks.add(executor.submit(()->{start.await();return concurrent.tryAcquire(key);}));}
            start.countDown();var accepted=new ArrayList<NetworkAdmission.Permit>();
            for(var task:tasks)task.get(5,TimeUnit.SECONDS).ifPresent(accepted::add);
            check(accepted.size()==16);check(concurrent.pending()==16);check(concurrent.connections()==2);
            for(var permit:accepted)permit.close();check(concurrent.pending()==0);check(concurrent.connections()==0);
        }finally{executor.shutdownNow();}
        for(int i=0;i<100;i++){try(var lease=gate.tryAcquire(new Object()).orElseThrow()){check(lease!=null&&gate.pending()==1);}check(gate.connections()==0);}
        System.out.println("PASS: "+checks+" checks (bounded admission, physical identity, concurrent saturation and cleanup)");
    }
}
