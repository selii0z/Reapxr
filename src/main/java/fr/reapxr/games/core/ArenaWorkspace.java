package fr.reapxr.games.core;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Copies only terrain region data into disposable, session-specific workspaces.
 * Trusted administrator filesystem; do not expose the source/work roots to clients.
 * Native port must load/unload the exact workspace and never the template. */
public final class ArenaWorkspace implements ArenaSessionManager.Workspace {
    public interface Loader {
        /** On success, the session is mounted and ready. May throw after partial mount. */
        void load(UUID session,Path workspace,ArenaDefinition map)throws IOException;
        /** Idempotent. Return only after all players are out, world is unloaded and writes have stopped. */
        void unloadAndConfirm(UUID session,Path workspace)throws IOException;
    }
    private static final Set<String> TREES=Set.of("region","entities","poi");
    private final Path templates,work;
    private final long limit;
    private final Loader loader;
    private UUID active;
    public ArenaWorkspace(Path templates,Path work,long maxBytes,Loader loader)throws IOException{
        this.templates=directory(templates);this.work=directory(work);if(this.templates.startsWith(this.work)||this.work.startsWith(this.templates)||maxBytes<1)throw new IllegalArgumentException("Unsafe roots or size limit");
        this.limit=maxBytes;this.loader=Objects.requireNonNull(loader);
    }
    private static Path directory(Path p)throws IOException{Files.createDirectories(p);if(Files.isSymbolicLink(p)||!Files.isDirectory(p,NOFOLLOW_LINKS))throw new IOException("Unsafe directory: "+p);return p.toRealPath();}
    private Path sessionPath(UUID id){return work.resolve(Objects.requireNonNull(id).toString());}
    public synchronized boolean available(ArenaDefinition map){try{files(map);return true;}catch(IOException e){return false;}}
    private List<Path> files(ArenaDefinition map)throws IOException{
        Path src=templates.resolve(map.id());if(!Files.isDirectory(src,NOFOLLOW_LINKS))throw new IOException("Missing template: "+map.id());
        List<Path> result=new ArrayList<>();long bytes=0;boolean terrain=false;
        for(String name:TREES){Path folder=src.resolve(name);if(!Files.exists(folder,NOFOLLOW_LINKS))continue;if(!Files.isDirectory(folder,NOFOLLOW_LINKS))throw new IOException("Unsafe region folder");
            try(var children=Files.newDirectoryStream(folder)){
                for(Path f:children){String file=f.getFileName().toString();
                    if(!Files.isRegularFile(f,NOFOLLOW_LINKS)||!file.matches("(?:r\\.-?\\d+\\.-?\\d+\\.mca|c\\.-?\\d+\\.-?\\d+\\.mcc)"))throw new IOException("Unexpected region file: "+f);
                    long size=Files.size(f);if(size>limit-bytes||result.size()>=20000)throw new IOException("Template exceeds resource limit");bytes+=size;result.add(f);
                    if(name.equals("region")&&file.endsWith(".mca")&&size>=8192)terrain=true;
                }
            }
        }
        if(!terrain)throw new IOException("No terrain region");return result;
    }
    @Override public void mount(UUID id,ArenaDefinition map)throws IOException{prepare(id,map);}
    public synchronized Path prepare(UUID id,ArenaDefinition map)throws IOException{
        if(active!=null)throw new IllegalStateException("Workspace already reserved");
        // Boot recovery must clean prior owned session directories before another mount.
        if(!owned().isEmpty())throw new IOException("Pending workspace cleanup");
        var sources=files(map);Path target=sessionPath(id);Files.createDirectory(target);active=id;
        try{
            for(Path f:sources){Path dest=target.resolve(f.getParent().getFileName()).resolve(f.getFileName());Files.createDirectories(dest.getParent());Files.copy(f,dest,NOFOLLOW_LINKS);}
            loader.load(id,target,map);return target;
        }catch(IOException|RuntimeException failure){try{cleanup(id);}catch(IOException|RuntimeException retry){failure.addSuppressed(retry);}throw failure;}
    }
    public synchronized void cleanup(UUID id)throws IOException{
        if(active!=null&&!active.equals(id))throw new IllegalStateException("Stale workspace session");Path target=sessionPath(id);
        if(Files.exists(target,NOFOLLOW_LINKS)){
            if(!Files.isDirectory(target,NOFOLLOW_LINKS))throw new IOException("Unsafe session path");
            loader.unloadAndConfirm(id,target); // never delete a mounted world
            try(var tree=Files.walk(target)){for(Path p:tree.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        }
        if(id.equals(active))active=null;
    }
    private List<UUID> owned()throws IOException{
        List<UUID> result=new ArrayList<>();try(var entries=Files.newDirectoryStream(work)){for(Path p:entries){String name=p.getFileName().toString();UUID id;try{id=UUID.fromString(name);}catch(IllegalArgumentException notSession){continue;}if(id.toString().equals(name))result.add(id);}}return result;
    }
    public synchronized void cleanupOrphans()throws IOException{if(active!=null)throw new IllegalStateException("Live workspace");for(UUID id:owned())cleanup(id);}
}
