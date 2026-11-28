package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import static fr.reapxr.games.core.GamesWire.*;
import static fr.reapxr.games.core.ArenaEditorMenus.Action.*;

public final class ArenaEditorMenusTest {
    static int checks;static long tick;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("Editor network check "+checks);}
    static EditorRequest req(ArenaEditorMenus.Action a,ArenaEditorMenus.View v,String args){return new EditorRequest(a,v==null?null:v.token(),v==null?0:v.revision(),args);}
    static Response send(GamesNetwork net,GamesNetwork.Connection c,EditorRequest r)throws Exception{tick+=20;byte[] b=encodeRequest(r);ok(decodeRequest(b).equals(r));return decodeResponse(net.receive(c,b,tick).orElseThrow()).message();}
    static ArenaEditorMenus.View view(GamesNetwork net,GamesNetwork.Connection c,ArenaEditorMenus.Action a,ArenaEditorMenus.View v,String args)throws Exception{return ((Editor)send(net,c,req(a,v,args))).view();}
    static void error(GamesNetwork net,GamesNetwork.Connection c,ArenaEditorMenus.Action a,ArenaEditorMenus.View v,String args,GamesWire.Error error)throws Exception{ok(send(net,c,req(a,v,args)).equals(new Rejected(error)));}
    public static void main(String[] args)throws Exception{Path root=Files.createTempDirectory("fo-editor-menu");try{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),outsider=UUID.randomUUID();var admins=new HashSet<>(Set.of(a,b));var idle=new AtomicBoolean(true);var physical=new AtomicBoolean(false);var reloads=new AtomicInteger();var latest=new AtomicReference<List<ArenaDefinition>>(List.of());
        var store=new ArenaManifestStore(root);var editor=new ArenaEditor(store,admins::contains,idle::get,d->{if(!physical.get())throw new IOException("Physical verification missing");});
        var menus=new ArenaEditorMenus(editor,defs->{latest.set(defs);reloads.incrementAndGet();});var coord=new GameCoordinator();var lobby=new GamesLobby(new PartyRegistry(),ArmoryCatalog.base(),()->new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),List::of,id->true,()->true,p->UUID.randomUUID());
        var net=new GamesNetwork(lobby,coord::active,null,menus);var ca=net.attach(a);var cb=net.attach(b);var co=net.attach(outsider);
        error(net,co,CATALOG,null,"0",GamesWire.Error.FORBIDDEN);error(net,co,OPEN,null,"terminal",GamesWire.Error.FORBIDDEN);error(net,ca,CATALOG,null,"2147483647",GamesWire.Error.INVALID_SETTINGS);error(net,ca,OPEN,null,"../escape",GamesWire.Error.INVALID_SETTINGS);
        var initial=view(net,ca,OPEN,null,"terminal");ok(initial.token()!=null&&initial.issues().size()==3);ok(view(net,ca,STATUS,null,"").equals(initial));error(net,cb,MARKER,initial,"+ SPAWN 1,1,1",GamesWire.Error.STALE_OR_BUSY);
        var d=view(net,ca,CONFIGURE,initial,"TEAM,DOMINATION,BR 2 2 0,0,0 100,100,100");ok(d.revision()==1);error(net,ca,CONFIGURE,initial,"TEAM 2 2 0,0,0 100,100,100",GamesWire.Error.STALE_OR_BUSY);error(net,ca,MARKER,d,"+ SPAWN 101,10,10",GamesWire.Error.INVALID_SETTINGS);error(net,ca,MARKER,d,"? SPAWN 10,10,10",GamesWire.Error.INVALID_SETTINGS);
        d=view(net,ca,MARKER,d,"+ SPAWN 10,10,10");d=view(net,ca,MARKER,d,"+ SPAWN 20,10,20");d=view(net,ca,MARKER,d,"+ CHEST 30,10,30");d=view(net,ca,MARKER,d,"+ STATION 40,10,40");d=view(net,ca,MARKER,d,"+ DOOR 50,10,50");
        var markers=view(net,ca,MARKER_LIST,d,"SPAWN 0");ok(markers.revision()==d.revision()&&markers.lines().contains("10,10,10")&&markers.lines().contains("20,10,20"));error(net,ca,MARKER_LIST,d,"SPAWN 1",GamesWire.Error.INVALID_SETTINGS);
        d=view(net,ca,OBJECTIVE,d,"+ A 20,10,30 4");d=view(net,ca,OBJECTIVE,d,"+ B 50,10,50 4");d=view(net,ca,OBJECTIVE,d,"+ C 80,10,80 4");ok(d.issues().isEmpty());
        d=view(net,ca,OBJECTIVE,d,"- C");ok(d.issues().size()==1);error(net,ca,PUBLISH,d,"",GamesWire.Error.INVALID_SETTINGS);d=view(net,ca,OBJECTIVE,d,"+ C 80,10,80 4");
        idle.set(false);error(net,ca,PUBLISH,d,"",GamesWire.Error.STALE_OR_BUSY);idle.set(true);error(net,ca,PUBLISH,d,"",GamesWire.Error.UNAVAILABLE);ok(store.list().isEmpty()&&reloads.get()==0);physical.set(true);
        admins.remove(a);error(net,ca,PUBLISH,d,"",GamesWire.Error.FORBIDDEN);admins.add(a);var published=view(net,ca,PUBLISH,d,"");ok(published.token()==null&&reloads.get()==1);ok(latest.get().equals(store.list()));ok(latest.get().getFirst().objectives().size()==3);error(net,ca,PUBLISH,d,"",GamesWire.Error.STALE_OR_BUSY);
        var catalog=view(net,ca,CATALOG,null,"0");ok(catalog.lines().getLast().contains("terminal"));var reopened=view(net,ca,OPEN,null,"terminal");ok(reopened.issues().isEmpty());
        var replacement=net.attach(a);net.detach(ca);ok(view(net,replacement,STATUS,null,"").token()==null);error(net,replacement,PUBLISH,reopened,"",GamesWire.Error.STALE_OR_BUSY);
        var newer=view(net,replacement,OPEN,null,"terminal");ok(!newer.token().equals(reopened.token()));var wire=encodeResponse(new Envelope(1,new Editor(newer)));var client=new GamesNetwork.ClientState();ok(client.accept(wire));ok(client.editor().orElseThrow().equals(newer)&&client.editorSequence()==1);ok(!client.accept(wire));ok(client.accept(encodeResponse(new Envelope(2,new Rejected(GamesWire.Error.FORBIDDEN))))&&client.errorSequence()==2);
        var discarded=view(net,replacement,DISCARD,newer,"");ok(discarded.token()==null&&reloads.get()==1);ok(store.list().size()==1);
        for(int i=0;i<wire.length;i++){try{decodeResponse(Arrays.copyOf(wire,i));throw new AssertionError("Truncated accepted");}catch(IOException e){/* all prefixes rejected */}}ok(true);
        var invalid=encodeRequest(req(STATUS,null,""));invalid[4]=5;try{decodeRequest(invalid);throw new AssertionError("Old wire accepted");}catch(IOException e){ok(true);}
    }finally{try(var files=Files.walk(root)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    System.out.println("PASS: "+checks+" checks (editor wire, authenticated drafts, physical validation, publication and reconnect)");}
}
