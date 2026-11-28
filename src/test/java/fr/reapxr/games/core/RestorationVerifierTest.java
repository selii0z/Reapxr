package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class RestorationVerifierTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Op {void run() throws IOException;}
    static void fails(Op op)throws IOException{try{op.run();throw new AssertionError("expected failure");}catch(IOException e){checks++;}}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("restore-verify");
        try{
            UUID p=UUID.randomUUID(),s=UUID.randomUUID();var store=new SurvivalSnapshotStore(root.resolve("snapshots"));
            store.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(p,s,new byte[]{1,2,3}));
            Path file=root.resolve("player.txt");
            String expected="hp=14;food=12;xp=37;effects=regen;curios=ring;inventory=sword;origin=home";
            class Fake implements RestorationVerifier.Port<String>{String live=expected;boolean saveFail,skipWrite,mutate,readFail;int saves,reads;
                public String readLive(){return live;}
                public void persist()throws IOException{saves++;if(saveFail)throw new IOException("save failed");if(!skipWrite)Files.writeString(file,live);if(mutate)live="modified";}
                public String readPersisted()throws IOException{reads++;if(readFail)throw new IOException("read failed");return Files.readString(file);}}
            var f=new Fake();
            for(String field:expected.split(";")){f.live=expected.replace(field,field+"-wrong");fails(()->RestorationVerifier.verifyAndPersist(expected,f));check(f.saves==0);check(store.read(p).isPresent());}
            f.live=expected;f.saveFail=true;fails(()->RestorationVerifier.verifyAndPersist(expected,f));check(f.reads==0);check(store.read(p).isPresent());f.saveFail=false;
            Files.writeString(file,"stale");f.skipWrite=true;fails(()->RestorationVerifier.verifyAndPersist(expected,f));check(store.read(p).isPresent());f.skipWrite=false;
            f.readFail=true;fails(()->RestorationVerifier.verifyAndPersist(expected,f));check(store.read(p).isPresent());f.readFail=false;
            f.mutate=true;fails(()->RestorationVerifier.verifyAndPersist(expected,f));check(store.read(p).isPresent());f.mutate=false;f.live=expected;
            RestorationVerifier.verifyAndPersist(expected,f);check(Files.readString(file).equals(expected));check(store.read(p).isPresent());
            store.acknowledgeRestored(p,s);check(store.read(p).isEmpty());
            check(Files.exists(root.resolve("snapshots/restored/"+p+"-"+s+".bin")));
        }finally{try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (live and disk restoration verification, failure keeps snapshot)");
    }
}
