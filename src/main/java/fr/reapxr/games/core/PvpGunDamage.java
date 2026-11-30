package fr.reapxr.games.core;

/** Converts the final TaCZ event amount to REAPXR HP. TaCZ has already
 * accounted for weapon properties and hit location; do not multiply headshots twice.
 * Arena tuning is deliberately independent of Royale and the Zombies adapter. */
public final class PvpGunDamage {
    private PvpGunDamage(){}
    public static int convert(GameCoordinator.Mode mode,float nativeDamage){
        if(mode==null||mode==GameCoordinator.Mode.ZOMBIES||!Float.isFinite(nativeDamage)||nativeDamage<=0)return 0;
        double scale=mode==GameCoordinator.Mode.BATTLE_ROYALE?5.0:3.0;
        return (int)Math.max(1,Math.min(1000,Math.round(nativeDamage*scale)));
    }
}
