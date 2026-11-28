package fr.reapxr.games.core;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import static fr.reapxr.games.core.MapRotation.Variant;

/** Server-only calendar. No background job: resolve from the supplied server clock.
 * A match keeps the immutable selection captured at launch. */
public final class MilitaryEvents {
    public enum Kind {
        NONE(1,1,false,Set.of()), DOUBLE_XP(2,1,false,Set.of()),
        DOUBLE_WEAPON_XP(1,2,false,Set.of()), SHIPMENT(1,1,false,Set.of("shipment")),
        RICH_LOOT(1,1,true,Set.of());
        private final int military,weapon; private final boolean rich; private final Set<String> featured;
        Kind(int military,int weapon,boolean rich,Set<String> featured){this.military=military;this.weapon=weapon;this.rich=rich;this.featured=featured;}
        public long militaryXp(long xp){return Math.multiplyExact(xp,military);}
        public long weaponXp(long xp){return Math.multiplyExact(xp,weapon);}
        public boolean richLoot(){return rich;}
        public Set<String> featured(){return featured;}
        public Kind forVariant(Variant variant){return switch(this){
            case NONE -> NONE;
            case SHIPMENT -> switch(variant){case TEAM,INDIVIDUAL,DOMINATION->this;default->NONE;};
            case RICH_LOOT -> variant==Variant.BR?this:NONE;
            default -> variant==Variant.ZOMBIES?NONE:this;
        };}
    }
    public record Window(Kind kind,Instant start,Instant end,boolean manual){
        public Window {Objects.requireNonNull(kind);Objects.requireNonNull(start);Objects.requireNonNull(end);if(!end.isAfter(start))throw new IllegalArgumentException("Event window");}
        boolean contains(Instant instant){return !instant.isBefore(start)&&instant.isBefore(end);}
    }
    private static final LocalDate EPOCH=LocalDate.of(2026,11,28);
    private static final List<Kind> ROTATION=List.of(Kind.DOUBLE_XP,Kind.DOUBLE_WEAPON_XP,Kind.SHIPMENT,Kind.RICH_LOOT);
    private final Clock clock; private Window override;
    public MilitaryEvents(Clock clock){this.clock=Objects.requireNonNull(clock);}
    public Optional<Window> automatic(Instant now){
        var date=now.atZone(clock.getZone()).toLocalDate();
        var saturday=date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY));
        var start=saturday.atStartOfDay(clock.getZone()).toInstant();
        var end=saturday.plusDays(2).atStartOfDay(clock.getZone()).toInstant();
        int index=Math.floorMod(ChronoUnit.WEEKS.between(EPOCH,saturday),ROTATION.size());
        var w=new Window(ROTATION.get(index),start,end,false);
        return w.contains(now)?Optional.of(w):Optional.empty();
    }
    public synchronized Optional<Window> current(){var now=clock.instant();return override!=null&&override.contains(now)?Optional.of(override):automatic(now);}
    public synchronized Kind forMatch(Variant variant){return current().map(w->w.kind().forVariant(variant)).orElse(Kind.NONE);}
    /** Permission must be derived by the native server adapter, never a client payload.
     * NONE temporarily suppresses automatic events. The override is session-local (not persisted). */
    public synchronized void override(boolean administrator,Kind kind,Duration duration){
        if(!administrator)throw new SecurityException("Administrator required");
        Objects.requireNonNull(kind);Objects.requireNonNull(duration);
        if(duration.compareTo(Duration.ofMinutes(1))<0||duration.compareTo(Duration.ofDays(7))>0)throw new IllegalArgumentException("Event duration");
        var now=clock.instant();override=new Window(kind,now,now.plus(duration),true);
    }
    synchronized void restoreManual(Optional<Window> saved){override=saved.orElse(null);}
    public synchronized void clear(boolean administrator){if(!administrator)throw new SecurityException("Administrator required");override=null;}
}
