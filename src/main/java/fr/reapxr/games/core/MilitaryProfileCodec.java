package fr.reapxr.games.core;
import java.io.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import static fr.reapxr.games.core.MilitaryChallenges.*;
import static fr.reapxr.games.core.MilitaryStatistics.*;
import static fr.reapxr.games.core.MilitaryArmory.*;
/** Explicit, bounded binary schema. No Java object deserialization. */
final class MilitaryProfileCodec {
    private MilitaryProfileCodec(){}
    interface Writer<T>{void put(DataOutputStream o,T v)throws IOException;}
    interface Reader<T>{T get(DataInputStream i)throws IOException;}
    static <K,V> void map(DataOutputStream o,Map<K,V> m,Writer<K> k,Writer<V> v)throws IOException{ o.writeInt(m.size());for(var e:m.entrySet()){k.put(o,e.getKey());v.put(o,e.getValue());}}
    static <K,V> Map<K,V> map(DataInputStream i,Reader<K> k,Reader<V> v)throws IOException{int n=size(i,10000);var m=new HashMap<K,V>();for(int j=0;j<n;j++){if(m.put(k.get(i),v.get(i))!=null)throw new IOException("Duplicate key");}return m;}
    static <T> void list(DataOutputStream o,Collection<T> l,Writer<T> w)throws IOException{o.writeInt(l.size());for(T t:l)w.put(o,t);}
    static <T> List<T> list(DataInputStream i,Reader<T> r,int max)throws IOException{int n=size(i,max);var l=new ArrayList<T>();for(int j=0;j<n;j++)l.add(r.get(i));return l;}
    static int size(DataInputStream i,int max)throws IOException{int n=i.readInt();if(n<0||n>max)throw new IOException("Invalid count");return n;}
    static void en(DataOutputStream o,Enum<?> e)throws IOException{o.writeUTF(e.name());}
    static <T extends Enum<T>> T en(DataInputStream i,Class<T> c)throws IOException{return Enum.valueOf(c,i.readUTF());}
    static void uuid(DataOutputStream o,UUID u)throws IOException{o.writeLong(u.getMostSignificantBits());o.writeLong(u.getLeastSignificantBits());}
    static UUID uuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
    static void nullable(DataOutputStream o,String s)throws IOException{o.writeBoolean(s!=null);if(s!=null)o.writeUTF(s);}
    static String nullable(DataInputStream i)throws IOException{return i.readBoolean()?i.readUTF():null;}
    static void place(DataOutputStream o,OptionalInt p)throws IOException{o.writeInt(p.orElse(0));}
    static OptionalInt place(DataInputStream i)throws IOException{int p=i.readInt();return p==0?OptionalInt.empty():OptionalInt.of(p);}
    static void rank(DataOutputStream o,MilitaryRank r)throws IOException{o.writeInt(r.prestige());o.writeInt(r.level());o.writeLong(r.xp());}
    static MilitaryRank rank(DataInputStream i)throws IOException{return new MilitaryRank(i.readInt(),i.readInt(),i.readLong());}
    static void challenges(DataOutputStream o,MilitaryChallenges.Snapshot s)throws IOException{o.writeLong(s.date().toEpochDay());o.writeLong(s.seed());rank(o,s.rank());map(o,s.progress(),DataOutputStream::writeUTF,DataOutputStream::writeLong);map(o,s.completed(),MilitaryProfileCodec::en,DataOutputStream::writeLong);map(o,s.medals(),MilitaryProfileCodec::en,DataOutputStream::writeLong);o.writeLong(s.match());o.writeLong(s.sequence());o.writeBoolean(s.open());o.writeInt(s.highestRank());}
    static MilitaryChallenges.Snapshot challenges(DataInputStream i)throws IOException{return new MilitaryChallenges.Snapshot(LocalDate.ofEpochDay(i.readLong()),i.readLong(),rank(i),map(i,x->x.readUTF(),DataInputStream::readLong),map(i,x->en(x,Period.class),DataInputStream::readLong),map(i,x->en(x,Medal.class),DataInputStream::readLong),i.readLong(),i.readLong(),i.readBoolean(),i.readInt());}
    static void weapon(DataOutputStream o,WeaponProgress w)throws IOException{o.writeInt(w.level());o.writeLong(w.xp());map(o,w.counters(),MilitaryProfileCodec::en,DataOutputStream::writeLong);}
    static WeaponProgress weapon(DataInputStream i)throws IOException{return new WeaponProgress(i.readInt(),i.readLong(),map(i,x->en(x,WeaponProgress.Challenge.class),DataInputStream::readLong));}
    static void gun(DataOutputStream o,GunChoice g)throws IOException{o.writeUTF(g.id());list(o,g.attachments(),DataOutputStream::writeUTF);}
    static GunChoice gun(DataInputStream i)throws IOException{return new GunChoice(i.readUTF(),list(i,x->x.readUTF(),128));}
    static void loadout(DataOutputStream o,Loadout l)throws IOException{o.writeUTF(l.name());gun(o,l.primary());gun(o,l.secondary());list(o,l.perks().selected(),MilitaryProfileCodec::en);en(o,l.offensive());en(o,l.tactical());list(o,l.bonuses(),MilitaryProfileCodec::en);}
    static Loadout loadout(DataInputStream i)throws IOException{return new Loadout(i.readUTF(),gun(i),gun(i),new MilitaryEquipment.Perks(Set.copyOf(list(i,x->en(x,MilitaryEquipment.Perk.class),3))),en(i,MilitaryEquipment.Offensive.class),en(i,MilitaryEquipment.Tactical.class),Set.copyOf(list(i,x->en(x,KillstreakTracker.Bonus.class),3)));}
    static void armory(DataOutputStream o,MilitaryArmory.Snapshot a)throws IOException{map(o,a.progress(),DataOutputStream::writeUTF,MilitaryProfileCodec::weapon);map(o,a.classes(),DataOutputStream::writeInt,MilitaryProfileCodec::loadout);}
    static MilitaryArmory.Snapshot armory(DataInputStream i)throws IOException{return new MilitaryArmory.Snapshot(map(i,x->x.readUTF(),MilitaryProfileCodec::weapon),map(i,DataInputStream::readInt,MilitaryProfileCodec::loadout));}
    static void counts(DataOutputStream o,Counts c)throws IOException{map(o,c.values(),MilitaryProfileCodec::en,DataOutputStream::writeLong);}
    static Counts counts(DataInputStream i)throws IOException{return new Counts(map(i,x->en(x,MilitaryStatistics.Metric.class),DataInputStream::readLong));}
    static void summary(DataOutputStream o,Summary s)throws IOException{for(long n:new long[]{s.played(),s.wins(),s.losses(),s.draws(),s.left(),s.interrupted(),s.ticks()})o.writeLong(n);counts(o,s.counts());o.writeLong(s.bestKills());o.writeLong(s.bestStreak());o.writeLong(s.bestDamage());place(o,s.bestPlacement());o.writeLong(s.militaryXp());o.writeLong(s.weaponXp());}
    static Summary summary(DataInputStream i)throws IOException{return new Summary(i.readLong(),i.readLong(),i.readLong(),i.readLong(),i.readLong(),i.readLong(),i.readLong(),counts(i),i.readLong(),i.readLong(),i.readLong(),place(i),i.readLong(),i.readLong());}
    static void report(DataOutputStream o,Report r)throws IOException{o.writeLong(r.sequence());uuid(o,r.matchId());uuid(o,r.player());en(o,r.mode());o.writeUTF(r.mapId());o.writeLong(r.endedAt().getEpochSecond());o.writeInt(r.endedAt().getNano());o.writeLong(r.ticks());en(o,r.outcome());o.writeBoolean(r.eligible());place(o,r.placement());counts(o,r.counts());o.writeLong(r.bestStreak());map(o,r.weapons(),DataOutputStream::writeUTF,MilitaryProfileCodec::counts);o.writeLong(r.militaryXp());o.writeLong(r.weaponXp());}
    static Report report(DataInputStream i)throws IOException{return new Report(i.readLong(),uuid(i),uuid(i),en(i,Mode.class),i.readUTF(),Instant.ofEpochSecond(i.readLong(),i.readInt()),i.readLong(),en(i,MilitaryStatistics.Outcome.class),i.readBoolean(),place(i),counts(i),i.readLong(),map(i,x->x.readUTF(),MilitaryProfileCodec::counts),i.readLong(),i.readLong());}
    static void stats(DataOutputStream o,MilitaryStatistics.Snapshot s)throws IOException{uuid(o,s.player());o.writeLong(s.lastSequence());summary(o,s.global());map(o,s.modes(),MilitaryProfileCodec::en,MilitaryProfileCodec::summary);map(o,s.maps(),(x,k)->{en(x,k.mode());x.writeUTF(k.mapId());},MilitaryProfileCodec::summary);map(o,s.weapons(),DataOutputStream::writeUTF,MilitaryProfileCodec::counts);list(o,s.history(),MilitaryProfileCodec::report);}
    static MilitaryStatistics.Snapshot stats(DataInputStream i)throws IOException{return new MilitaryStatistics.Snapshot(uuid(i),i.readLong(),summary(i),map(i,x->en(x,Mode.class),MilitaryProfileCodec::summary),map(i,x->new MapKey(en(x,Mode.class),x.readUTF()),MilitaryProfileCodec::summary),map(i,x->x.readUTF(),MilitaryProfileCodec::counts),list(i,MilitaryProfileCodec::report,HISTORY_LIMIT));}
    static byte[] encode(MilitaryProfile p)throws IOException{var b=new ByteArrayOutputStream();try(var o=new DataOutputStream(b)){uuid(o,p.player());challenges(o,p.challenges());armory(o,p.armory());stats(o,p.statistics());nullable(o,p.cosmetics().operator());nullable(o,p.cosmetics().title());nullable(o,p.cosmetics().callingCard());var a=p.active();o.writeBoolean(a!=null);if(a!=null){uuid(o,a.id());en(o,a.mode());o.writeUTF(a.map());o.writeBoolean(a.eligible());o.writeLong(a.militaryXp());o.writeLong(a.weaponXp());}}return b.toByteArray();}
    static MilitaryProfile decode(byte[] b)throws IOException{try(var i=new DataInputStream(new ByteArrayInputStream(b))){var p=new MilitaryProfile(uuid(i),challenges(i),armory(i),stats(i),new MilitaryCosmetics.Selection(nullable(i),nullable(i),nullable(i)),i.readBoolean()?new MilitaryProfile.Active(uuid(i),en(i,Mode.class),i.readUTF(),i.readBoolean(),i.readLong(),i.readLong()):null);if(i.read()!=-1)throw new IOException("Trailing bytes");return p;}catch(RuntimeException e){throw new IOException("Invalid profile",e);}}
}
