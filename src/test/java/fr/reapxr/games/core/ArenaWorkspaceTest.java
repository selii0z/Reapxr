package fr.reapxr.games.core;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static fr.reapxr.games.core.ArenaProtection.Action.*;
import static fr.reapxr.games.core.MapRotation.Variant.*;
import static fr.reapxr.games.core.ArenaDefinition.*;

public final class ArenaWorkspaceTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Attempt a,Class<? extends Throwable> type)throws Exception{try{a.run();}catch(Exception e){check(type.isInstance(e));return;}throw new AssertionError("expected "+type);}
    static ArenaDefinition map(String id){return new ArenaDefinition(id,Set.of(TEAM,DOMINATION),2,2,new Bounds(new Block(0,0,0),new Block(100,100,100)),List.of(new Block(10,10,10),new Block(20,10,20)),Map.of("A",new Zone(new Block(20,10,30),3),"B",new Zone(new Block(50,10,50),3),"C",new Zone(new Block(80,10,80),3)),Set.of(new Block(9,10,9)),Set.of(),Set.of(new Block(8,10,8)));}
    static class Loader implements ArenaWorkspace.Loader {
        final Set<UUID> mounted=new HashSet<>();boolean failLoad,failUnload;int loads,unloads;
        public void load(UUID id,Path p,ArenaDefinition m)throws IOException{loads++;if(!Files.isRegularFile(p.resolve("region/r.0.0.mca")))throw new IOException("missing terrain");mounted.add(id);if(failLoad)throw new IOException("partial mount");}
        public void unloadAndConfirm(UUID id,Path p)throws IOException{unloads++;if(failUnload)throw new IOException("still mounted");mounted.remove(id);}
    }
    static void fixture(Path root,String id)throws IOException{Path d=root.resolve(id);Files.createDirectories(d.resolve("region"));Files.write(d.resolve("region/r.0.0.mca"),new byte[8192]);Files.createDirectories(d.resolve("playerdata"));Files.writeString(d.resolve("playerdata/private.dat"),"not for copying");Files.writeString(d.resolve("level.dat"),"not for copying");}
    static ArenaProtection.Context ctx(String dim,Block b,UUID p){return new ArenaProtection.Context(dim,b,p);}
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("arena-workspace");try{
            Path templates=temp.resolve("templates"),work=temp.resolve("sessions");fixture(templates,"one");fixture(templates,"two");var loader=new Loader();var storage=new ArenaWorkspace(templates,work,100000,loader);var one=map("one");var two=map("two");
            check(storage.available(one));check(!storage.available(map("missing")));rejects(()->map("../escape"),IllegalArgumentException.class);
            rejects(()->new ArenaWorkspace(templates,templates.resolve("bad"),100000,loader),IllegalArgumentException.class);
            var small=new ArenaWorkspace(templates,temp.resolve("small"),8191,loader);check(!small.available(one));
            var id=UUID.randomUUID();Path p=storage.prepare(id,one);check(loader.mounted.contains(id));check(Files.exists(p.resolve("region/r.0.0.mca")));check(!Files.exists(p.resolve("playerdata")));check(!Files.exists(p.resolve("level.dat")));
            Files.writeString(p.resolve("region/r.0.0.mca"),"changed");check(Files.size(templates.resolve("one/region/r.0.0.mca"))==8192);
            rejects(()->storage.prepare(UUID.randomUUID(),two),IllegalStateException.class);rejects(()->storage.cleanup(UUID.randomUUID()),IllegalStateException.class);
            loader.failUnload=true;rejects(()->storage.cleanup(id),IOException.class);check(Files.exists(p));check(loader.mounted.contains(id));loader.failUnload=false;storage.cleanup(id);check(!Files.exists(p));check(!loader.mounted.contains(id));storage.cleanup(id);
            Path fresh=storage.prepare(UUID.randomUUID(),one);check(Files.size(fresh.resolve("region/r.0.0.mca"))==8192);UUID freshId=UUID.fromString(fresh.getFileName().toString());storage.cleanup(freshId);
            loader.failLoad=true;var fail=UUID.randomUUID();rejects(()->storage.prepare(fail,one),IOException.class);check(!Files.exists(work.resolve(fail.toString())));check(!loader.mounted.contains(fail));
            loader.failUnload=true;var partial=UUID.randomUUID();rejects(()->storage.prepare(partial,one),IOException.class);check(Files.exists(work.resolve(partial.toString())));loader.failUnload=false;loader.failLoad=false;storage.cleanup(partial);
            var orphan=UUID.randomUUID();Files.createDirectory(work.resolve(orphan.toString()));Files.writeString(work.resolve("leave-me.txt"),"safe");rejects(()->storage.prepare(UUID.randomUUID(),one),IOException.class);storage.cleanupOrphans();check(!Files.exists(work.resolve(orphan.toString())));check(Files.exists(work.resolve("leave-me.txt")));
            Files.createSymbolicLink(templates.resolve("one/region/r.1.1.mca"),templates.resolve("two/region/r.0.0.mca"));check(!storage.available(one));Files.delete(templates.resolve("one/region/r.1.1.mca"));
            Path manifest=temp.resolve("one.properties");String config="""
                id=one
                variants=TEAM,DOMINATION
                min=2
                max=2
                bounds.min=0,0,0
                bounds.max=100,100,100
                spawns=10,10,10;20,10,20
                objective.A=20,10,30,3
                objective.B=50,10,50,3
                objective.C=80,10,80,3
                chests=9,10,9
                doors=8,10,8
                """;
            Files.writeString(manifest,config);check(ArenaManifest.read(manifest).equals(one));
            for(String invalid:List.of(config+"id=two\n",config+"unknown=x\n",config.replace("objective.C=80,10,80,3",""),config.replace("max=2","max=101"),config.replace("doors=8,10,8","doors=9,10,9"),config.replace("objective.C=80,10,80,3","objective.C=99,10,99,3"),config.replace("spawns=10,10,10;20,10,20","spawns=10,10,10;10,10,10"),config.replace("variants=TEAM,DOMINATION","variants=BR"))){Files.writeString(manifest,invalid);rejects(()->ArenaManifest.read(manifest),IOException.class);}
            var player=UUID.randomUUID();var other=UUID.randomUUID();var manager=new ArenaSessionManager(storage,"fieldorders:arena",List.of(one,two,map("missing")));check(manager.catalog().stream().filter(MapRotation.Arena::available).count()==2);check(!manager.allowsEntry("fieldorders:arena",player));
            var session=new GameCoordinator.Session(UUID.randomUUID(),GameCoordinator.Mode.DOMINATION,Set.of(player),GameCoordinator.Phase.PREPARING);
            rejects(()->manager.prepare(session,TEAM,2,Set.of(),new Random(2)),IllegalArgumentException.class);
            var a=manager.prepare(session,DOMINATION,2,Set.of("one"),new Random(2));check(a.map().id().equals("one"));check(manager.allowsEntry("fieldorders:arena",player));check(!manager.allowsEntry("fieldorders:arena",other));
            var door=new Block(8,10,8);check(!manager.allowed(ctx("fieldorders:arena",door,player),DOOR));manager.start(session.id());
            check(manager.allowed(ctx("fieldorders:arena",door,player),DOOR));check(!manager.allowed(ctx("fieldorders:arena",door,other),DOOR));check(!manager.allowed(ctx("fieldorders:arena",new Block(7,10,8),player),DOOR));check(manager.allowed(ctx("fieldorders:arena",new Block(9,10,9),player),CHEST));check(!manager.allowed(ctx("fieldorders:arena",door,player),CHEST));
            for(var action:List.of(BREAK,PLACE,EXPLOSION_BLOCK,FIRE_SPREAD,PISTON,FLUID,MOB_GRIEF,OTHER_INTERACTION))check(!manager.allowed(ctx("fieldorders:arena",door,player),action));
            check(!manager.allowed(ctx("fieldorders:arena",new Block(101,10,8),player),PICKUP));check(!manager.allowed(ctx("minecraft:overworld",door,player),DROP));check(manager.allowed(ctx("minecraft:overworld",door,other),BREAK));check(!manager.allowsWorldMutation("fieldorders:arena"));check(manager.allowsWorldMutation("minecraft:overworld"));
            manager.releasePlayer(session.id(),player);check(manager.allowed(ctx("minecraft:overworld",door,player),BREAK));check(!manager.allowsEntry("fieldorders:arena",player));manager.cleanup(session.id());check(manager.active().isEmpty());
            var next=new GameCoordinator.Session(UUID.randomUUID(),GameCoordinator.Mode.DOMINATION,Set.of(player),GameCoordinator.Phase.PREPARING);check(manager.prepare(next,DOMINATION,2,Set.of("one"),new Random(2)).map().id().equals("two"));manager.start(next.id());manager.freeze(next.id());check(!manager.allowed(ctx("fieldorders:arena",door,player),DOOR));manager.cleanup(next.id());
            var chosen=new GameCoordinator.Session(UUID.randomUUID(),GameCoordinator.Mode.DOMINATION,Set.of(player),GameCoordinator.Phase.PREPARING);
            rejects(()->manager.prepare(chosen,DOMINATION,2,Set.of("one"),new Random(2),"missing"),IllegalStateException.class);check(manager.idle());
            rejects(()->manager.prepare(chosen,DOMINATION,2,Set.of("one"),new Random(2),"unknown"),IllegalStateException.class);check(manager.idle());
            rejects(()->manager.prepare(chosen,DOMINATION,4,Set.of("one"),new Random(2),"two"),IllegalStateException.class);check(manager.idle());
            check(manager.prepare(chosen,DOMINATION,2,Set.of("one"),new Random(2),"two").map().id().equals("two"));manager.start(chosen.id());manager.cleanup(chosen.id());check(manager.idle());
        }finally{try(var files=Files.walk(temp)){for(Path f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
        System.out.println("PASS: "+checks+" checks (map validation, workspace isolation, recovery, rotation, protection policy)");
    }
}
