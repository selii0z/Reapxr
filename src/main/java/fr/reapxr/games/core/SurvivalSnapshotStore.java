package fr.reapxr.games.core;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static java.nio.file.StandardOpenOption.*;

/** Durable snapshot envelope. Minecraft serialization/restoration belongs to the adapter.
 * One store per server save. Acknowledgment only after the adapter verifies and persists restoration.
 */
public final class SurvivalSnapshotStore {
    private static final int MAGIC=0x464F3430, VERSION=1, MAX=32*1024*1024;
    private final Path active, archive;
    public record Snapshot(UUID player,UUID session,byte[] payload){
        public Snapshot{Objects.requireNonNull(player);Objects.requireNonNull(session);payload=payload.clone();}
        @Override public byte[] payload(){return payload.clone();}
    }
    public SurvivalSnapshotStore(Path root)throws IOException{
        active=Files.createDirectories(root.resolve("active"));archive=Files.createDirectories(root.resolve("restored"));
    }
    public synchronized void saveBeforeEntry(Snapshot s)throws IOException{
        byte[] payload=s.payload();if(payload.length==0||payload.length>MAX)throw new IOException("Invalid snapshot length");
        Path dest=path(s.player());if(Files.exists(dest))throw new IOException("Unrestored snapshot exists");
        if(Files.exists(archived(s.player(),s.session())))throw new IOException("Session already restored");
        Path tmp=Files.createTempFile(active,"snapshot-",".tmp");
        try{
            try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp,TRUNCATE_EXISTING)))){
                out.writeInt(MAGIC);out.writeInt(VERSION);writeUuid(out,s.player());writeUuid(out,s.session());out.writeInt(payload.length);out.write(digest(s.player(),s.session(),payload));out.write(payload);
            }
            try(var channel=FileChannel.open(tmp,WRITE)){channel.force(true);}
            Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE);
        }finally{Files.deleteIfExists(tmp);}
        // Fail closed on unexpected corruption before Minecraft state may be changed.
        Snapshot read=read(s.player()).orElseThrow();
        if(!read.session().equals(s.session())||!Arrays.equals(read.payload(),payload))throw new IOException("Snapshot verification failed");
    }
    /** Cheap, fail-closed existence probe for inventory authorization. A corrupt file
     * remains pending; unreadable filesystem state must never grant normal access. */
    public synchronized boolean hasPending(UUID player)throws IOException{
        Path file=path(Objects.requireNonNull(player));
        if(Files.exists(file,LinkOption.NOFOLLOW_LINKS))return true;
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS))return false;
        throw new IOException("Cannot determine snapshot status");
    }
    public synchronized Optional<Snapshot> read(UUID player)throws IOException{
        Path file=path(player);if(!Files.exists(file))return Optional.empty();
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
            if(in.readInt()!=MAGIC||in.readInt()!=VERSION)throw new IOException("Unsupported snapshot");
            UUID p=readUuid(in),session=readUuid(in);int n=in.readInt();
            if(!p.equals(player)||n<=0||n>MAX)throw new IOException("Invalid snapshot header");
            byte[] checksum=in.readNBytes(32),bytes=in.readNBytes(n);
            if(bytes.length!=n||in.read()!=-1||!MessageDigest.isEqual(checksum,digest(p,session,bytes)))throw new IOException("Snapshot integrity failure");
            return Optional.of(new Snapshot(p,session,bytes));
        }
    }
    public synchronized List<UUID> pending()throws IOException{
        try(var stream=Files.list(active)){
            List<UUID> ids=new ArrayList<>();
            for(Path p:stream.toList()){String name=p.getFileName().toString();if(name.endsWith(".bin"))ids.add(UUID.fromString(name.substring(0,name.length()-4)));}
            return List.copyOf(ids);
        }
    }
    public synchronized void acknowledgeRestored(UUID player,UUID session)throws IOException{
        Path dest=archived(player,session);var existing=read(player);
        if(existing.isEmpty()){if(Files.exists(dest))return;throw new IOException("No active snapshot");}
        if(!existing.get().session().equals(session)||Files.exists(dest))throw new IOException("Stale or duplicate restoration");
        Files.move(path(player),dest,StandardCopyOption.ATOMIC_MOVE);
    }
    private Path path(UUID p){return active.resolve(p+".bin");}
    private Path archived(UUID p,UUID s){return archive.resolve(p+"-"+s+".bin");}
    private static void writeUuid(DataOutputStream o,UUID id)throws IOException{o.writeLong(id.getMostSignificantBits());o.writeLong(id.getLeastSignificantBits());}
    private static UUID readUuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
    private static byte[] digest(UUID p,UUID s,byte[] bytes){
        try{var md=MessageDigest.getInstance("SHA-256");var b=java.nio.ByteBuffer.allocate(32);b.putLong(p.getMostSignificantBits()).putLong(p.getLeastSignificantBits()).putLong(s.getMostSignificantBits()).putLong(s.getLeastSignificantBits());md.update(b.array());return md.digest(bytes);}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
}
