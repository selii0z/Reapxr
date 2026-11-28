package fr.reapxr.games.core;

/** Provisional Pillard reserve policy. A grant is limited to one base magazine,
 * two magazines total in reserve, and existing inventory room. No loaded ammo. */
public final class ArenaAmmoPolicy {
    private ArenaAmmoPolicy(){}
    public static int grant(int capacity,int reserve,int room){
        if(capacity<1||capacity>1000||reserve<0||room<0)throw new IllegalArgumentException("Invalid ammunition counts");
        return Math.min(Math.min(capacity,Math.max(0,2*capacity-reserve)),room);
    }
}
