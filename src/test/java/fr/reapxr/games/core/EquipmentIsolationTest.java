package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static fr.reapxr.games.core.EquipmentIsolation.*;
public final class EquipmentIsolationTest {
    private static int checks;
    private static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("fo-equipment");
        try{
            var store=new SurvivalSnapshotStore(dir);var world=new ServerIntegrationTest.FakeWorld(store);
            var life=new ServerMatchLifecycle(store,world);UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),wrong=UUID.randomUUID();
            world.inv.put(a,new byte[]{1,2});world.inv.put(b,new byte[]{3});
            for(var st:State.values())for(var action:Action.values())check(allow(st,action)==(st==State.NORMAL||st==State.MATCH&&(action==Action.INTERNAL_MOVE||action==Action.USE_EQUIPPED)));
            check(life.equipmentState(c,null,false)==State.LOCKED);life.recoverBoot();
            check(life.equipmentState(a,null,false)==State.NORMAL);check(life.equipmentState(c,null,true)==State.LOCKED);
            var session=life.prepare(GameCoordinator.Mode.DOMINATION,Set.of(a,b));UUID id=session.id();
            check(store.hasPending(a));check(life.equipmentState(a,id,true)==State.LOCKED);life.start(id);
            check(life.equipmentState(a,id,true)==State.MATCH);check(life.equipmentState(b,id,true)==State.MATCH);
            check(life.equipmentState(a,wrong,true)==State.LOCKED);check(life.equipmentState(a,id,false)==State.LOCKED);
            check(life.equipmentState(a,null,false)==State.LOCKED);check(life.equipmentState(c,id,true)==State.LOCKED);
            check(life.equipmentState(c,null,false)==State.NORMAL);
            world.offline.add(b);world.failRestore=true;
            try{life.finish(id);throw new AssertionError("expected failure");}catch(IOException expected){check(true);}
            check(life.equipmentState(a,id,true)==State.LOCKED);check(life.equipmentState(a,null,false)==State.LOCKED);
            world.failRestore=false;life.cleanup(id);
            check(life.equipmentState(a,null,false)==State.NORMAL);check(Arrays.equals(world.inv.get(a),new byte[]{1,2}));
            check(store.hasPending(b));check(life.equipmentState(b,null,false)==State.LOCKED);
            var restarted=new ServerMatchLifecycle(store,world);restarted.recoverBoot();check(restarted.equipmentState(b,null,false)==State.LOCKED);
            world.offline.clear();check(restarted.admitLogin(b)==ServerMatchLifecycle.LoginDisposition.NORMAL);
            check(!store.hasPending(b));check(restarted.equipmentState(b,null,false)==State.NORMAL);check(Arrays.equals(world.inv.get(b),new byte[]{3}));
            // One broken restore must not prevent the other player's recovery.
            var independent=new ServerIntegrationTest.FakeWorld(store){
                @Override public boolean restoreAndPersist(UUID player,byte[] snapshot)throws IOException{
                    if(player.equals(a)&&failRestore)throw new IOException("individual failure");
                    if(offline.contains(player))return false;inv.put(player,snapshot.clone());entered.remove(player);return true;
                }
            };
            independent.inv.put(a,new byte[]{4});independent.inv.put(b,new byte[]{5});
            var retry=new ServerMatchLifecycle(store,independent);retry.recoverBoot();
            var next=retry.prepare(GameCoordinator.Mode.MATCH_A_MORT,Set.of(a,b));retry.start(next.id());independent.failRestore=true;
            try{retry.finish(next.id());throw new AssertionError("expected failure");}catch(IOException expected){check(expected.getSuppressed().length==1);}
            check(store.hasPending(a));check(!store.hasPending(b));check(Arrays.equals(independent.inv.get(b),new byte[]{5}));
            check(retry.active().orElseThrow().phase()==GameCoordinator.Phase.CLEANUP);
            independent.failRestore=false;retry.cleanup(next.id());check(!store.hasPending(a));check(Arrays.equals(independent.inv.get(a),new byte[]{4}));
            // Corrupt snapshot must remain locked, even after an unsuccessful boot recovery.
            store.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(a,wrong,new byte[]{1}));Files.write(dir.resolve("active").resolve(a+".bin"),new byte[]{0});
            check(store.hasPending(a));check(restarted.equipmentState(a,null,false)==State.LOCKED);
            var bad=new ServerMatchLifecycle(store,world);try{bad.recoverBoot();throw new AssertionError("expected failure");}catch(IOException expected){check(true);}
            check(bad.equipmentState(a,null,false)==State.LOCKED);
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (equipment isolation, pending restore, offline recovery, corruption)");
    }
}
