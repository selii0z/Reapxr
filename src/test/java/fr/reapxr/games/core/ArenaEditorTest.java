package fr.reapxr.games.core;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static fr.reapxr.games.core.ArenaDefinition.*;
import static fr.reapxr.games.core.ArenaEditor.Marker.*;
import static fr.reapxr.games.core.MapRotation.Variant.*;

public final class ArenaEditorTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Attempt a,Class<? extends Throwable> type)throws Exception{try{a.run();}catch(Exception e){if(!type.isInstance(e))throw new AssertionError("expected "+type,e);checks++;return;}throw new AssertionError("expected "+type);}
    static final Bounds BOUNDS=new Bounds(new Block(0,0,0),new Block(100,100,100));
    static ArenaEditor.Draft add(ArenaEditor e,ArenaEditor.Draft d,ArenaEditor.Marker m,Block p){return e.marker(d.owner(),d.token(),d.revision(),m,p,true);}
    static ArenaEditor.Draft configure(ArenaEditor e,ArenaEditor.Draft d,Set<MapRotation.Variant> v,int min,int max,Bounds b){return e.configure(d.owner(),d.token(),d.revision(),v,min,max,b);}
    static ArenaEditor.Draft objective(ArenaEditor e,ArenaEditor.Draft d,String k,Zone z){return e.objective(d.owner(),d.token(),d.revision(),k,z);}
    static ArenaDefinition publish(ArenaEditor e,ArenaEditor.Draft d)throws IOException{return e.publish(d.owner(),d.token(),d.revision());}
    static List<String> issues(ArenaEditor e,ArenaEditor.Draft d){return e.issues(d.owner(),d.token(),d.revision());}
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("arena-editor");try{
            UUID a=UUID.randomUUID(),b=UUID.randomUUID(),outsider=UUID.randomUUID();var admins=new HashSet<>(Set.of(a,b));var idle=new AtomicBoolean(true);var physical=new AtomicBoolean(false);int[] validations={0};
            var store=new ArenaManifestStore(temp.resolve("manifests"));var e=new ArenaEditor(store,admins::contains,idle::get,def->{validations[0]++;if(!physical.get())throw new IOException("Native verification failed");});
            rejects(()->e.catalog(outsider),SecurityException.class);rejects(()->e.open(outsider,"terminal"),SecurityException.class);rejects(()->e.open(a,"../escape"),IllegalArgumentException.class);
            var d=e.open(a,"terminal");check(d.revision()==0);check(issues(e,d).size()==3);check(store.list().isEmpty());rejects(()->e.open(a,"other"),IllegalStateException.class);
            var empty=d;rejects(()->add(e,empty,SPAWN,new Block(1,1,1)),IllegalArgumentException.class);rejects(()->publish(e,empty),IllegalArgumentException.class);check(validations[0]==0);
            rejects(()->e.issues(b,empty.token(),0),IllegalStateException.class);rejects(()->configure(e,empty,Set.of(ZOMBIES),2,2,BOUNDS),IllegalArgumentException.class);
            d=configure(e,d,Set.of(TEAM,DOMINATION),2,2,BOUNDS);check(d.revision()==1);rejects(()->configure(e,empty,Set.of(TEAM),2,2,BOUNDS),IllegalStateException.class);
            var configured=d;rejects(()->add(e,configured,SPAWN,new Block(101,1,1)),IllegalArgumentException.class);rejects(()->add(e,configured,SPAWN,new Block(1,100,1)),IllegalArgumentException.class);
            d=add(e,d,SPAWN,new Block(10,10,10));var one=d;rejects(()->add(e,one,SPAWN,new Block(10,10,10)),IllegalArgumentException.class);d=add(e,d,SPAWN,new Block(20,10,20));
            check(issues(e,d).size()==3);var two=d;rejects(()->objective(e,two,"F",new Zone(new Block(40,10,40),4)),IllegalArgumentException.class);rejects(()->objective(e,two,"A",new Zone(new Block(1,10,1),3)),IllegalArgumentException.class);
            d=objective(e,d,"A",new Zone(new Block(20,10,30),3));d=objective(e,d,"B",new Zone(new Block(50,10,50),3));d=objective(e,d,"C",new Zone(new Block(80,10,80),3));d=add(e,d,CHEST,new Block(9,10,9));d=add(e,d,DOOR,new Block(8,10,8));
            var complete=d;rejects(()->add(e,complete,STATION,new Block(9,10,9)),IllegalArgumentException.class);check(issues(e,d).isEmpty());check(store.list().isEmpty());
            idle.set(false);rejects(()->publish(e,complete),IllegalStateException.class);check(validations[0]==0);idle.set(true);rejects(()->publish(e,complete),IOException.class);check(store.list().isEmpty());
            admins.remove(a);rejects(()->publish(e,complete),SecurityException.class);admins.add(a);physical.set(true);
            var competitor=e.open(b,"terminal");var published=publish(e,d);check(store.find("terminal").orElseThrow().equals(published));check(store.list().size()==1);check(validations[0]==2);rejects(()->publish(e,complete),IllegalStateException.class);
            // Competing draft cannot overwrite newly published content.
            competitor=configure(e,competitor,Set.of(TEAM),1,1,BOUNDS);competitor=add(e,competitor,SPAWN,new Block(33,10,33));var conflict=competitor;rejects(()->publish(e,conflict),IllegalStateException.class);check(store.find("terminal").orElseThrow().equals(published));e.discard(b,conflict.token(),conflict.revision());
            d=e.open(a,"terminal");check(d.definition().equals(published));d=configure(e,d,Set.of(TEAM,DOMINATION,GRANDE_DOMINATION),2,2,BOUNDS);check(issues(e,d).size()==2);d=objective(e,d,"D",new Zone(new Block(60,10,30),4));d=objective(e,d,"E",new Zone(new Block(30,10,60),4));
            var large=d;check(issues(e,large).isEmpty());d=configure(e,d,Set.of(TEAM,DOMINATION),2,2,new Bounds(new Block(0,0,0),new Block(60,100,60)));check(!issues(e,d).isEmpty());var small=d;rejects(()->publish(e,small),IllegalArgumentException.class);check(store.find("terminal").orElseThrow().equals(published));
            d=configure(e,d,Set.of(TEAM,DOMINATION,GRANDE_DOMINATION),2,2,BOUNDS);var updated=publish(e,d);check(updated.objectives().size()==5);check(new ArenaManifestStore(temp.resolve("manifests")).find("terminal").orElseThrow().equals(updated));
            d=e.open(a,"br");d=configure(e,d,Set.of(BR),1,1,BOUNDS);d=add(e,d,SPAWN,new Block(1,1,1));check(issues(e,d).size()==2);d=add(e,d,CHEST,new Block(2,1,2));d=add(e,d,STATION,new Block(3,1,3));check(issues(e,d).isEmpty());d=e.marker(a,d.token(),d.revision(),CHEST,new Block(2,1,2),false);check(issues(e,d).size()==1);var disconnected=d;e.disconnect(a);rejects(()->publish(e,disconnected),IllegalStateException.class);check(store.find("br").isEmpty());
            Path root=temp.resolve("manifests");try(var files=Files.list(root)){check(files.count()==1);}Files.writeString(root.resolve("bad.properties"),ArenaManifestStore.encode(updated));rejects(()->store.find("bad"),IOException.class);Files.delete(root.resolve("bad.properties"));
            Files.createSymbolicLink(root.resolve("evil.properties"),root.resolve("terminal.properties"));rejects(()->store.find("evil"),IOException.class);Files.delete(root.resolve("evil.properties"));
            // Reload a catalog without resetting map rotation and refuse reload during play.
            Path templates=temp.resolve("templates");ArenaWorkspaceTest.fixture(templates,"terminal");var workspace=new ArenaWorkspace(templates,temp.resolve("sessions"),100000,new ArenaWorkspaceTest.Loader());
            var manager=new ArenaSessionManager(workspace,"fieldorders:arena",List.of());check(manager.idle());check(manager.catalog().isEmpty());manager.replaceDefinitions(store.list());check(manager.catalog().size()==1);check(manager.catalog().getFirst().available());
            var session=new GameCoordinator.Session(UUID.randomUUID(),GameCoordinator.Mode.DOMINATION,Set.of(a),GameCoordinator.Phase.PREPARING);manager.prepare(session,DOMINATION,2,Set.of(),new Random(1));check(!manager.idle());rejects(()->manager.replaceDefinitions(List.of()),IllegalStateException.class);manager.cleanup(session.id());check(manager.idle());manager.replaceDefinitions(List.of());check(manager.catalog().isEmpty());
        }finally{try(var files=Files.walk(temp)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (admin permissions, drafts, validation, atomic publication and catalog reload)");
    }
}
