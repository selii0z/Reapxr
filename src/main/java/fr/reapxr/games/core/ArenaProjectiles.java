package fr.reapxr.games.core;

import java.util.*;
import java.io.IOException;
import static fr.reapxr.games.core.BotBrain.Pos;

/** Virtual projectile animation for disposable Minecraft arenas. No block edits or native damage. */
public final class ArenaProjectiles {
    public static final int CAPACITY=64;
    public enum Contact { CLEAR, BLOCKED, UNAVAILABLE }
    public enum End { CONTACT, TIMER }
    public record Launch(Pos origin,Pos motion,int lifetime,boolean contactEnds) {}
    public record Flight(ArenaEffects.Command command, Pos position, Pos motion, int ticksLeft, boolean resting, boolean contactEnds) {}
    public record Impact(ArenaEffects.Command command, Pos position, End reason) {}
    @FunctionalInterface public interface Collision {
        /** Inspect the entire segment in the active, loaded arena; never load chunks. */
        Contact trace(Pos start, Pos end) throws IOException;
    }
    @FunctionalInterface public interface Validity { boolean valid(UUID token); }
    private final UUID session;
    private final ArenaDefinition.Bounds bounds;
    private final Map<UUID,Flight> active=new LinkedHashMap<>();
    private long clock=-1;
    private boolean closed;
    public ArenaProjectiles(UUID session,ArenaDefinition.Bounds bounds){this.session=Objects.requireNonNull(session);this.bounds=Objects.requireNonNull(bounds);}
    public static boolean supported(ArenaEffects.WorldAction a){return switch(a){case FRAG,SEMTEX,MOLOTOV,THROWING_KNIFE,FLASH,STUN,SMOKE,DECOY->true;default->false;};}
    public static ArenaDefinition.Block block(Pos p){return new ArenaDefinition.Block((int)Math.floor(p.x()),(int)Math.floor(p.y()),(int)Math.floor(p.z()));}
    private boolean inside(Pos p){return p!=null&&p.x()>=bounds.min().x()&&p.x()<bounds.max().x()+1.0&&p.y()>=bounds.min().y()&&p.y()<bounds.max().y()+1.0&&p.z()>=bounds.min().z()&&p.z()<bounds.max().z()+1.0;}
    /** All inputs originate from trusted server geometry, never a client packet. */
    public boolean launch(UUID id,long tick,ArenaEffects.Command c,Pos origin,Pos motion,int lifetime,boolean contactEnds){
        if(closed||!session.equals(id)||tick<0||tick<clock||c==null||c.token()==null||c.owner()==null||c.expiresAt()<=tick||!supported(c.action())||!inside(origin)||motion==null||motion.distance(new Pos(0,0,0))>2||lifetime<1||lifetime>100||active.size()>=CAPACITY||active.containsKey(c.token()))return false;
        active.put(c.token(),new Flight(c,origin,motion,lifetime,false,contactEnds));return true;
    }
    public List<Impact> tick(UUID id,long tick,Collision collision,Validity validity)throws IOException{
        Objects.requireNonNull(collision);Objects.requireNonNull(validity);
        if(closed||!session.equals(id)||tick<0||tick<=clock)return List.of();clock=tick;
        var out=new ArrayList<Impact>();
        for(var it=active.entrySet().iterator();it.hasNext();){var entry=it.next();var f=entry.getValue();
            if(f.command().expiresAt()<=tick||!validity.valid(entry.getKey())){it.remove();continue;}
            Pos p=f.position();Pos m=f.motion();boolean resting=f.resting();int left=f.ticksLeft()-1;
            if(!resting){var next=new Pos(p.x()+m.x(),p.y()+m.y(),p.z()+m.z());
                if(!inside(next)){it.remove();continue;}
                var hit=Objects.requireNonNull(collision.trace(p,next));
                if(hit==Contact.UNAVAILABLE){it.remove();continue;}
                if(hit==Contact.BLOCKED){if(f.contactEnds()){it.remove();out.add(new Impact(f.command(),p,End.CONTACT));continue;}resting=true;m=new Pos(0,0,0);}
                else {p=next;m=new Pos(m.x()*.98,m.y()*.98-.035,m.z()*.98);}
            }
            if(left==0){it.remove();out.add(new Impact(f.command(),p,End.TIMER));}
            else entry.setValue(new Flight(f.command(),p,m,left,resting,f.contactEnds()));
        }
        return List.copyOf(out);
    }
    public List<Flight> flights(){return List.copyOf(active.values());}
    public void close(){closed=true;active.clear();}
}
