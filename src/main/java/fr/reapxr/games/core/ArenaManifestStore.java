package fr.reapxr.games.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static fr.reapxr.games.core.ArenaDefinition.*;

/** Private, server-owned manifest directory; no concurrent external writers supported. */
public final class ArenaManifestStore {
    private final Path root;
    public ArenaManifestStore(Path root)throws IOException{
        Files.createDirectories(root);if(!Files.isDirectory(root,NOFOLLOW_LINKS))throw new IOException("Unsafe manifest directory");this.root=root.toRealPath();
    }
    static void validateId(String id){if(id==null||!id.matches("[a-z0-9][a-z0-9_-]{0,63}"))throw new IllegalArgumentException("Invalid arena id");}
    private Path file(String id){validateId(id);return root.resolve(id+".properties");}
    public synchronized Optional<ArenaDefinition> find(String id)throws IOException{
        var p=file(id);if(!Files.exists(p,NOFOLLOW_LINKS))return Optional.empty();var def=ArenaManifest.read(p);if(!def.id().equals(id))throw new IOException("Manifest ID mismatch");return Optional.of(def);
    }
    public synchronized List<ArenaDefinition> list()throws IOException{
        var result=new ArrayList<ArenaDefinition>();try(var files=Files.newDirectoryStream(root,"*.properties")){for(var p:files){String n=p.getFileName().toString();result.add(find(n.substring(0,n.length()-11)).orElseThrow(()->new IOException("Manifest disappeared")));}}
        result.sort(Comparator.comparing(ArenaDefinition::id));return List.copyOf(result);
    }
    public synchronized void publish(ArenaDefinition def,ArenaDefinition expected)throws IOException{
        Objects.requireNonNull(def);if(!Objects.equals(find(def.id()).orElse(null),expected))throw new IllegalStateException("Manifest changed since editing started");
        byte[] bytes=encode(def).getBytes(StandardCharsets.UTF_8);if(bytes.length>262144)throw new IOException("Manifest too large");
        var tmp=Files.createTempFile(root,".arena-",".tmp");try{
            try(var channel=FileChannel.open(tmp,StandardOpenOption.WRITE)){var buffer=ByteBuffer.wrap(bytes);while(buffer.hasRemaining())channel.write(buffer);channel.force(true);}
            if(!ArenaManifest.read(tmp).equals(def))throw new IOException("Manifest round trip failed");
            Files.move(tmp,file(def.id()),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
    private static String block(Block b){return b.x()+","+b.y()+","+b.z();}
    private static String blocks(Collection<Block> c){return String.join(";",c.stream().map(ArenaManifestStore::block).toList());}
    private static String sortedBlocks(Set<Block> c){return blocks(c.stream().sorted(Comparator.comparingInt(Block::x).thenComparingInt(Block::y).thenComparingInt(Block::z)).toList());}
    static String encode(ArenaDefinition d){var b=new StringBuilder();
        b.append("id=").append(d.id()).append('\n').append("variants=").append(String.join(",",d.variants().stream().map(Enum::name).sorted().toList())).append('\n');
        b.append("min=").append(d.min()).append('\n').append("max=").append(d.max()).append('\n');
        b.append("bounds.min=").append(block(d.bounds().min())).append('\n').append("bounds.max=").append(block(d.bounds().max())).append('\n');
        b.append("spawns=").append(blocks(d.spawns())).append('\n');
        for(var e:new TreeMap<>(d.objectives()).entrySet())b.append("objective.").append(e.getKey()).append('=').append(block(e.getValue().center())).append(',').append(e.getValue().radius()).append('\n');
        b.append("chests=").append(sortedBlocks(d.chests())).append('\n').append("stations=").append(sortedBlocks(d.stations())).append('\n').append("doors=").append(sortedBlocks(d.doors())).append('\n');return b.toString();
    }
}
