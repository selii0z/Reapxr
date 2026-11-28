package fr.reapxr.games.zombies;

import java.io.*;
import java.util.*;

/** Bounded server-to-client HUD protocol. No client-supplied game state. */
public final class ZombieHudWire {
    private ZombieHudWire() {}
    public static final int MAX_BYTES=256, VERSION=1;
    /** A null view is an explicit close. Sequence is per physical connection. */
    public record Packet(long sequence, UUID session, UUID viewer, ZombieHud.View view) {
        public Packet { Objects.requireNonNull(session); Objects.requireNonNull(viewer); if(sequence<=0||view!=null&&view.allies().stream().anyMatch(a->a.id().equals(viewer)))throw new IllegalArgumentException("packet"); }
    }
    public static byte[] encode(Packet p)throws IOException {
        var bytes=new ByteArrayOutputStream(); var o=new DataOutputStream(bytes);
        o.writeByte(VERSION);o.writeLong(p.sequence());uuid(o,p.session());uuid(o,p.viewer());o.writeBoolean(p.view()!=null);
        if(p.view()!=null){var v=p.view();var w=v.wave();o.writeLong(v.tick());o.writeInt(w.wave());o.writeInt(w.completed());o.writeInt(w.remaining());o.writeInt(w.active());o.writeLong(w.points());o.writeByte(w.phase().ordinal());o.writeLong(w.breakTicks());o.writeByte(v.life().ordinal());o.writeLong(v.bleedout());o.writeBoolean(v.shop());o.writeInt(v.kills());o.writeByte(v.stage());int mask=0;for(int id:v.perks())mask|=1<<(id-400);o.writeByte(mask);o.writeLong(v.doubleTicks());o.writeLong(v.instaTicks());o.writeByte(v.allies().size());for(var a:v.allies()){uuid(o,a.id());o.writeByte(a.life().ordinal());o.writeBoolean(a.online());o.writeLong(a.bleedout());}}
        o.flush();if(bytes.size()>MAX_BYTES)throw new IOException("HUD too large");return bytes.toByteArray();
    }
    public static Packet decode(byte[] bytes)throws IOException {
        if(bytes==null||bytes.length>MAX_BYTES)throw new IOException("HUD size");
        try(var i=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(i.readUnsignedByte()!=VERSION)throw new IOException("HUD version");long seq=i.readLong();UUID session=uuid(i),viewer=uuid(i);ZombieHud.View v=null;
            if(bool(i)){long tick=i.readLong();var w=new ZombieRun.View(i.readInt(),i.readInt(),i.readInt(),i.readInt(),i.readLong(),value(i,ZombieRun.Phase.values()),i.readLong());var life=value(i,ZombieRun.Life.values());long bleed=i.readLong();boolean shop=bool(i);int kills=i.readInt(),stage=i.readUnsignedByte(),mask=i.readUnsignedByte();if(mask>15)throw new IOException("perk mask");var perks=new HashSet<Integer>();for(int b=0;b<4;b++)if((mask&(1<<b))!=0)perks.add(400+b);long dbl=i.readLong(),insta=i.readLong();int n=i.readUnsignedByte();if(n>3)throw new IOException("team size");var allies=new ArrayList<ZombieHud.Member>();for(int a=0;a<n;a++)allies.add(new ZombieHud.Member(uuid(i),value(i,ZombieRun.Life.values()),bool(i),i.readLong()));v=new ZombieHud.View(tick,w,life,bleed,shop,kills,stage,perks,dbl,insta,allies);}
            if(i.read()!=-1)throw new IOException("trailing HUD bytes");return new Packet(seq,session,viewer,v);
        }catch(IllegalArgumentException ex){throw new IOException("invalid HUD",ex);}
    }
    private static boolean bool(DataInputStream i)throws IOException{int b=i.readUnsignedByte();if(b>1)throw new IOException("boolean");return b==1;}
    private static <T> T value(DataInputStream i,T[] values)throws IOException{int n=i.readUnsignedByte();if(n>=values.length)throw new IOException("enum");return values[n];}
    private static void uuid(DataOutputStream o,UUID u)throws IOException{o.writeLong(u.getMostSignificantBits());o.writeLong(u.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}

    /** Client thread. Bind exclusively to the current authenticated play connection. */
    public static final class Receiver {
        private final ZombieHudCache cache;
        private Object connection;private UUID viewer,session;private long sequence;
        public Receiver(ZombieHudCache cache){this.cache=Objects.requireNonNull(cache);}
        public void bind(Object current,UUID id){if(connection!=current||!Objects.equals(viewer,id)){connection=current;viewer=id;session=null;sequence=0;cache.clear();}}
        public boolean accept(Object current,Object sender,UUID id,byte[] bytes,long now)throws IOException{
            bind(current,id);if(current==null||sender!=current||id==null||now<0)return false;var p=decode(bytes);
            if(!id.equals(p.viewer())||p.sequence()<=sequence)return false;
            if(p.view()==null){sequence=p.sequence();if(Objects.equals(session,p.session())){session=null;cache.clear();}return true;}
            if(!p.session().equals(session)){session=p.session();cache.begin(session,id);}
            if(!cache.accept(session,id,p.view(),now))return false;sequence=p.sequence();return true;
        }
    }
}
