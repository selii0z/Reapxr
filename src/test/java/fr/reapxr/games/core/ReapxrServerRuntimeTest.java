package fr.reapxr.games.core;
import java.io.*;
import java.util.*;
import static fr.reapxr.games.core.ServerMatchLifecycle.LoginDisposition.*;
public final class ReapxrServerRuntimeTest {
    static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
    interface Attempt{void run()throws IOException;}
    static void fail(Attempt a)throws IOException{try{a.run();}catch(IOException e){ok(true);return;}throw new AssertionError("Expected failure");}
    static class Z implements ReapxrServerRuntime.ZombieLifecycle{
        boolean enabled,abortOk=true,failTick,loginOk=true;int ticks,aborts,leaves;List<String> order;
        Z(List<String> order){this.order=order;}
        public void suspend(){enabled=false;order.add("suspend");}
        public void enable(){enabled=true;order.add("enable");}
        public void tick(){ticks++;if(failTick)throw new IllegalStateException("tick");}
        public boolean recoverLogin(UUID p){order.add("zombie-login");return loginOk;}
        public void disconnect(UUID p){leaves++;}
        public boolean abort(){aborts++;order.add("abort");return abortOk;}
    }
    static class P extends MilitaryRuntimeBindingTest.Life{
        List<String> order;P(List<String> order){this.order=order;}
        @Override public void recoverBoot()throws IOException{order.add("boot");super.recoverBoot();}
        @Override public ServerMatchLifecycle.LoginDisposition login(UUID player) {
            order.add("shared-login");
            return super.login(player);
        }
        @Override public void recover()throws IOException{order.add("recover");super.recover();}
    }
    public static void main(String[] args)throws Exception{
        var order=new ArrayList<String>();var p=new P(order);var z=new Z(order);
        var r=new MilitaryRuntimeBinding(ReapxrServerRuntime.combine(p,z),MilitaryRuntimeBindingTest.network());
        UUID player=UUID.randomUUID();Object a=new Object(),b=new Object();
        ok(!z.enabled&&!r.ready());r.start();ok(r.ready()&&z.enabled);ok(order.equals(List.of("suspend","boot","enable")));
        order.clear();z.loginOk=false;ok(r.login(player,a)==BLOCKED);ok(order.equals(List.of("zombie-login")));
        order.clear();z.loginOk=true;ok(r.login(player,a)==NORMAL);ok(order.equals(List.of("zombie-login","shared-login")));ok(r.login(player,b)==NORMAL);r.logout(player,a);ok(z.leaves==0&&p.disconnects==0);r.tick();ok(z.ticks==1&&p.ticks==1);
        r.logout(player,b);ok(z.leaves==1&&p.disconnects==1);r.logout(player,b);ok(z.leaves==1);
        p.failTick=true;fail(r::tick);ok(!r.ready()&&!z.enabled&&z.ticks==1);p.failTick=false;
        z.abortOk=false;order.clear();fail(r::recover);ok(!r.ready()&&!z.enabled);ok(order.contains("abort")&&order.contains("recover")&&order.indexOf("abort")<order.indexOf("recover"));
        z.abortOk=true;p.failRecover=true;fail(r::recover);ok(!r.ready()&&!z.enabled);p.failRecover=false;r.recover();ok(r.ready()&&z.enabled);
        z.failTick=true;try{r.tick();throw new AssertionError("tick");}catch(IllegalStateException e){ok(true);}ok(!z.enabled&&!r.ready());z.failTick=false;r.recover();ok(r.ready());
        r.stop();ok(!r.ready()&&!z.enabled);int n=z.aborts;r.stop();ok(z.aborts==n);
        var p2=new P(new ArrayList<>());var z2=new Z(p2.order);p2.failBoot=true;var blocked=new MilitaryRuntimeBinding(ReapxrServerRuntime.combine(p2,z2),MilitaryRuntimeBindingTest.network());fail(blocked::start);ok(!z2.enabled&&!blocked.ready());blocked.stop();ok(z2.aborts==0);
        System.out.println("ReapxrServerRuntimeTest: "+checks+" checks passed");
    }
}
