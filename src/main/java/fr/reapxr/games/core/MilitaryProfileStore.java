package fr.reapxr.games.core;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static java.nio.file.StandardOpenOption.*;
/** One writer per directory, atomic replacement and checksum. Corruption fails closed;
 * no silent fallback to a stale checkpoint (which could re-award XP). */
public final class MilitaryProfileStore implements AutoCloseable {
    private static final int MAGIC=0x464F4D50, VERSION=1, MAX=16*1024*1024;
    private final Path root;private final FileChannel lockChannel;private final FileLock lock;private boolean closed;
    public MilitaryProfileStore(Path root)throws IOException{
        this.root=Files.createDirectories(root);lockChannel=FileChannel.open(this.root.resolve("writer.lock"),CREATE,WRITE);
        try{lock=lockChannel.tryLock();if(lock==null)throw new IOException("Profile store already open");}catch(IOException|RuntimeException e){lockChannel.close();throw new IOException("Cannot acquire profile store lock",e);}
        try{if(readCounter()==0&&!Files.exists(this.root.resolve("match-counter.bin")))writeEnvelope(this.root.resolve("match-counter.bin"),new byte[8]);}catch(IOException|RuntimeException e){close();throw e;}
    }
    private void check()throws IOException{if(closed||!lock.isValid())throw new IOException("Store closed");}
    private Path path(UUID id){return root.resolve(id+".bin");}
    public synchronized Optional<MilitaryProfile> read(UUID player)throws IOException{check();Path p=path(player);if(!Files.exists(p))return Optional.empty();
        var profile=MilitaryProfileCodec.decode(readEnvelope(p));if(!player.equals(profile.player()))throw new IOException("Profile identity mismatch");return Optional.of(profile);
    }
    /** Bounded scan for informational leaderboards; fail rather than publish a partial ranking. */
    synchronized List<MilitaryProfile> leaderboardProfiles()throws IOException{
        check();var profiles=new ArrayList<MilitaryProfile>();long bytes=0;
        try(var files=Files.newDirectoryStream(root,"*.bin")){for(Path f:files){String name=f.getFileName().toString();if(name.equals("match-counter.bin"))continue;UUID id;
            try{id=UUID.fromString(name.substring(0,name.length()-4));}catch(IllegalArgumentException ex){throw new IOException("Unexpected profile file",ex);}
            if(!name.equals(id+".bin")||profiles.size()>=256)throw new IOException("Leaderboard profile limit");
            bytes=Math.addExact(bytes,Files.size(f));if(bytes>32L*1024*1024)throw new IOException("Leaderboard byte limit");
            profiles.add(read(id).orElseThrow(()->new IOException("Missing leaderboard profile")));
        }}return List.copyOf(profiles);
    }
    /** Compare expected state to the current durable state. An absent profile must use Optional.empty(). */
    public synchronized void commit(Optional<MilitaryProfile> expected,MilitaryProfile next)throws IOException{check();var before=read(next.player());if(!before.equals(expected))throw new IOException("Stale profile transaction");byte[] data=MilitaryProfileCodec.encode(next);if(!MilitaryProfileCodec.decode(data).equals(next))throw new IOException("Profile roundtrip failed");writeEnvelope(path(next.player()),data);}
    /** Server-global monotonic allocation; skipped sequence numbers are harmless after a crash. */
    public synchronized long allocateMatch()throws IOException{check();Path p=root.resolve("match-counter.bin");long old=readCounter();long next=Math.addExact(old,1);var bytes=java.nio.ByteBuffer.allocate(8).putLong(next).array();writeEnvelope(p,bytes);return next;}
    public synchronized long readCounter()throws IOException{check();Path p=root.resolve("match-counter.bin");if(!Files.exists(p)){try(var files=Files.list(root)){if(files.anyMatch(f->f.getFileName().toString().endsWith(".bin")))throw new IOException("Missing match counter; refusing to reset sequence");}return 0;}byte[] b=readEnvelope(p);if(b.length!=8)throw new IOException("Counter length");long n=java.nio.ByteBuffer.wrap(b).getLong();if(n<0)throw new IOException("Invalid counter");return n;}
    private static byte[] digest(byte[] b){try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static byte[] readEnvelope(Path p)throws IOException{try(var i=new DataInputStream(new BufferedInputStream(Files.newInputStream(p)))){if(i.readInt()!=MAGIC||i.readInt()!=VERSION)throw new IOException("Unsupported profile envelope");int n=i.readInt();if(n<1||n>MAX)throw new IOException("Profile length");byte[] hash=i.readNBytes(32),b=i.readNBytes(n);if(b.length!=n||i.read()!=-1||!MessageDigest.isEqual(hash,digest(b)))throw new IOException("Profile checksum failure");return b;}}
    private void writeEnvelope(Path dest,byte[] b)throws IOException{if(b.length<1||b.length>MAX)throw new IOException("Profile length");Path tmp=Files.createTempFile(root,"profile-",".tmp");try{
        try(var o=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp,TRUNCATE_EXISTING)))){o.writeInt(MAGIC);o.writeInt(VERSION);o.writeInt(b.length);o.write(digest(b));o.write(b);}try(var c=FileChannel.open(tmp,WRITE)){c.force(true);}
        if(!Arrays.equals(b,readEnvelope(tmp)))throw new IOException("Write verification failed");Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        // Force directory metadata where the filesystem permits it. If this fails after rename,
        // the transaction outcome is uncertain; reload from disk before attempting any retry.
        try(var c=FileChannel.open(root,READ)){c.force(true);}catch(UnsupportedOperationException|AccessDeniedException e){/* directory fsync not available on all platforms */}
    }finally{Files.deleteIfExists(tmp);}}
    @Override public synchronized void close()throws IOException{if(!closed){closed=true;try{lock.release();}finally{lockChannel.close();}}}
}
