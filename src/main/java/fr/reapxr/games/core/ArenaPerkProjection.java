package fr.reapxr.games.core;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import static fr.reapxr.games.core.MilitaryEquipment.Perks;

/** Read-only, life-scoped values for trusted game adapters. No persistent player mutation. */
public record ArenaPerkProjection(UUID session, UUID fighter, int life, double movementFactor,
        double reloadTimeFactor, double switchTimeFactor, boolean infiniteSprint,
        int regenDelayTicks, double fallDamageFactor, double footstepVolumeFactor,
        boolean scavenges, boolean equipmentDetection, boolean thermalHidden) {
    public ArenaPerkProjection {
        Objects.requireNonNull(session); Objects.requireNonNull(fighter);
        if(life<0 || !valid(movementFactor,1,1.15) || !valid(reloadTimeFactor,.75,1)
                || !valid(switchTimeFactor,.75,1) || regenDelayTicks<60 || regenDelayTicks>100
                || !valid(fallDamageFactor,.5,1) || !valid(footstepVolumeFactor,.25,1))
            throw new IllegalArgumentException("Invalid perk projection");
    }
    private static boolean valid(double n,double min,double max){return Double.isFinite(n)&&n>=min&&n<=max;}
    static ArenaPerkProjection from(UUID session, UUID fighter,int life,Optional<Perks> p){
        return new ArenaPerkProjection(session,fighter,life,p.map(Perks::movementFactor).orElse(1d),
            p.map(Perks::reloadTimeFactor).orElse(1d),p.map(Perks::switchTimeFactor).orElse(1d),
            p.map(Perks::infiniteSprint).orElse(false),p.map(Perks::regenDelayTicks).orElse(100),
            p.map(Perks::fallDamageFactor).orElse(1d),p.map(Perks::footstepVolumeFactor).orElse(1d),
            p.map(Perks::scavenges).orElse(false),p.map(Perks::equipmentDetection).orElse(false),p.map(Perks::thermalHidden).orElse(false));
    }
    public int reloadTicks(int base){return scaledTicks(base,reloadTimeFactor);}
    public int switchTicks(int base){return scaledTicks(base,switchTimeFactor);}
    private static int scaledTicks(int base,double factor){if(base<0)throw new IllegalArgumentException("Duration");return (int)Math.ceil(base*factor);}
}
