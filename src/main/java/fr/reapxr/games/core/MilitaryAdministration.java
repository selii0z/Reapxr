package fr.reapxr.games.core;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.function.Predicate;

/** Server-thread only. The caller identity and permission predicate must come from the trusted native adapter. */
public final class MilitaryAdministration {
    public record Settings(long revision, GamesLobby.Policy policy, int xpPercent, Optional<MilitaryEvents.Window> manualEvent) {
        public Settings {
            Objects.requireNonNull(policy); Objects.requireNonNull(manualEvent);
            if(revision<0 || xpPercent<50 || xpPercent>500)throw new IllegalArgumentException("Settings limits");
            manualEvent.ifPresent(w->{if(!w.manual()||Duration.between(w.start(),w.end()).compareTo(Duration.ofMinutes(1))<0||Duration.between(w.start(),w.end()).compareTo(Duration.ofDays(7))>0)throw new IllegalArgumentException("Manual event");});
        }
        public static Settings defaults(){return new Settings(0,new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),100,Optional.empty());}
    }
    public record View(Settings settings, Optional<GameCoordinator.Session> active, boolean legacyActive, boolean available, boolean recoveryRequired, Optional<MilitaryEvents.Window> event, List<MapRotation.Arena> maps) {public View{maps=List.copyOf(maps);}}
    private final Path file; private final Predicate<UUID> permitted; private final Clock clock; private final MilitaryMatchController controller; private final MilitaryProfileStore profiles;
    private final Thread owner=Thread.currentThread(); private Settings settings;
    public MilitaryAdministration(Path file, Predicate<UUID> permitted, Clock clock, MilitaryMatchController controller, MilitaryProfileStore profiles)throws IOException{
        this.file=Objects.requireNonNull(file).toAbsolutePath();this.permitted=Objects.requireNonNull(permitted);this.clock=Objects.requireNonNull(clock);this.controller=Objects.requireNonNull(controller);this.profiles=Objects.requireNonNull(profiles);
        settings=Files.exists(this.file,LinkOption.NOFOLLOW_LINKS)?read(this.file):Settings.defaults();controller.attachAdministration(settings);
    }
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    private void authorize(UUID actor){thread();if(actor==null||!permitted.test(actor))throw new SecurityException("Administrator required");}
    public GamesLobby.Policy policy(){thread();return settings.policy();} // internal lobby supplier; no private data
    public View view(UUID actor){authorize(actor);return new View(settings,controller.active(),controller.legacyActive(),controller.available(),controller.faulty(),controller.currentEvent(),controller.catalog());}
    public Optional<MilitaryProfile> profile(UUID actor,UUID target)throws IOException{authorize(actor);return profiles.read(Objects.requireNonNull(target));}
    public void configure(UUID actor,long expected,GamesLobby.Policy policy,int xpPercent)throws IOException{authorize(actor);commit(expected,new Settings(Math.addExact(expected,1),policy,xpPercent,settings.manualEvent()));}
    public void override(UUID actor,long expected,MilitaryEvents.Kind kind,Duration duration)throws IOException{authorize(actor);Objects.requireNonNull(kind);Objects.requireNonNull(duration);if(duration.compareTo(Duration.ofMinutes(1))<0||duration.compareTo(Duration.ofDays(7))>0)throw new IllegalArgumentException("Event duration");var now=clock.instant();commit(expected,new Settings(Math.addExact(expected,1),settings.policy(),settings.xpPercent(),Optional.of(new MilitaryEvents.Window(kind,now,now.plus(duration),true))));}
    public void clear(UUID actor,long expected)throws IOException{authorize(actor);commit(expected,new Settings(Math.addExact(expected,1),settings.policy(),settings.xpPercent(),Optional.empty()));}
    /** Explicit confirmation by current session UUID. No penalty or fabricated victory. */
    public void stop(UUID actor,UUID session)throws IOException{authorize(actor);if(controller.active().filter(s->s.id().equals(session)).isEmpty())throw new IllegalStateException("Stale session");controller.recover();}
    private void commit(long expected,Settings next)throws IOException{
        if(expected!=settings.revision())throw new IllegalStateException("Stale administration revision");
        write(file,next);settings=next;controller.updateAdministration(next);
    }
    private static byte[] hash(byte[] b){try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static byte[] encode(Settings s)throws IOException{var bytes=new ByteArrayOutputStream();try(var o=new DataOutputStream(bytes)){o.writeInt(1);o.writeLong(s.revision());int mask=0;for(var m:s.policy().enabled())mask|=1<<m.ordinal();o.writeInt(mask);o.writeInt(s.policy().maxFighters());o.writeInt(s.policy().maxBots());o.writeInt(s.xpPercent());o.writeBoolean(s.manualEvent().isPresent());if(s.manualEvent().isPresent()){var w=s.manualEvent().get();o.writeUTF(w.kind().name());for(var t:List.of(w.start(),w.end())){o.writeLong(t.getEpochSecond());o.writeInt(t.getNano());}}}return bytes.toByteArray();}
    private static Settings read(Path file)throws IOException{
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>1024)throw new IOException("Invalid administration file");
        try(var in=new DataInputStream(Files.newInputStream(file))){int n=in.readInt();if(n<1||n>960)throw new IOException("Settings size");byte[] checksum=in.readNBytes(32),body=in.readNBytes(n);if(body.length!=n||in.read()!=-1||!MessageDigest.isEqual(checksum,hash(body)))throw new IOException("Settings checksum");try(var i=new DataInputStream(new ByteArrayInputStream(body))){if(i.readInt()!=1)throw new IOException("Settings version");long revision=i.readLong();int mask=i.readInt();var modes=EnumSet.noneOf(GameCoordinator.Mode.class);for(var m:GameCoordinator.Mode.values())if((mask&(1<<m.ordinal()))!=0)modes.add(m);if((mask>>>GameCoordinator.Mode.values().length)!=0)throw new IOException("Unknown mode");var policy=new GamesLobby.Policy(modes,i.readInt(),i.readInt());int xp=i.readInt();Optional<MilitaryEvents.Window> event=Optional.empty();if(i.readBoolean()){var kind=MilitaryEvents.Kind.valueOf(i.readUTF());var start=Instant.ofEpochSecond(i.readLong(),i.readInt());var end=Instant.ofEpochSecond(i.readLong(),i.readInt());event=Optional.of(new MilitaryEvents.Window(kind,start,end,true));}if(i.read()!=-1)throw new IOException("Trailing settings");return new Settings(revision,policy,xp,event);}}
        catch(IllegalArgumentException|DateTimeException e){throw new IOException("Invalid settings",e);}
    }
    private static void write(Path file,Settings s)throws IOException{Path dir=Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(dir,"admin-",".tmp");try{byte[] body=encode(s);try(var out=new DataOutputStream(Files.newOutputStream(tmp))){out.writeInt(body.length);out.write(hash(body));out.write(body);}try(var ch=FileChannel.open(tmp,StandardOpenOption.WRITE)){ch.force(true);}if(!read(tmp).equals(s))throw new IOException("Settings roundtrip");Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}}
}
