package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** One exclusive session lease across all generated PvP layouts. Child leases
 * retain ownership on partial failure so cleanup can retry without switching maps. */
final class MultiPvpWorkspace implements ArenaSessionManager.Workspace {
    private final Map<ArenaDefinition,GeneratedPvpWorkspace> children=new LinkedHashMap<>();
    private final Set<GeneratedPvpWorkspace> attempted=new LinkedHashSet<>();
    private GeneratedPvpWorkspace current;
    private UUID session;
    MultiPvpWorkspace(ServerLevel level,Path root,boolean gameTest){
        for(var map:PvpTrialMaps.definitions())
            children.put(map,gameTest?GeneratedPvpWorkspace.forGameTest(level,map,root.resolve(map.id()))
                :new GeneratedPvpWorkspace(level,map,root.resolve(map.id())));
    }
    void warm()throws IOException{
        if(!attempted.isEmpty()||current!=null)throw new IOException("Multi-arena warmup already attempted");
        for(var child:children.values()){attempted.add(child);child.warm();}
    }
    boolean ready(){return attempted.size()==children.size()&&children.values().stream().allMatch(GeneratedPvpWorkspace::ready);}
    String readiness(){var out=new StringJoiner("; ");children.forEach((m,c)->out.add(m.id()+": "+c.readiness()));return out.toString();}
    @Override public boolean available(ArenaDefinition map){var child=children.get(map);return child!=null&&child.available(map);}
    @Override public Path prepare(UUID id,ArenaDefinition map)throws IOException{
        if(current!=null||!available(map))throw new IOException("Multi-arena lease unavailable");
        current=children.get(map);session=Objects.requireNonNull(id);
        return current.prepare(id,map);
    }
    @Override public void cleanup(UUID id)throws IOException{
        if(current==null)return;
        if(!session.equals(id))throw new IOException("Foreign multi-arena lease");
        current.cleanup(id);current=null;session=null;
    }
    @Override public void cleanupOrphans()throws IOException{
        if(current!=null)throw new IOException("Live multi-arena lease");
        for(var child:children.values())child.cleanupOrphans();
    }
    void closeWarmup()throws IOException{
        if(current!=null)throw new IOException("Multi-arena still occupied");
        IOException failure=null;
        for(var child:List.copyOf(attempted)){
            try{child.closeWarmup();attempted.remove(child);}
            catch(IOException e){if(failure==null)failure=e;else failure.addSuppressed(e);}
        }
        if(failure!=null)throw failure;
    }
}
