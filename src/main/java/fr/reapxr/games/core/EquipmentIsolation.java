package fr.reapxr.games.core;

import java.util.Objects;

/** Policy for ordinary player actions. Native adapters must invoke BEFORE mutation,
 * on the server thread. Trusted kit, loot and restore services have separate authority. */
public final class EquipmentIsolation {
    private EquipmentIsolation(){}
    public enum State { NORMAL, MATCH, LOCKED }
    public enum Action { INTERNAL_MOVE, USE_EQUIPPED, DROP, PICKUP, EXTERNAL_CONTAINER,
        CRAFT, TRADE, MOD_SLOT, DEATH_DROP, PORTAL, UNKNOWN }
    public static boolean allow(State state,Action action){
        Objects.requireNonNull(state);Objects.requireNonNull(action);
        return switch(state){
            case NORMAL -> true;
            case LOCKED -> false;
            case MATCH -> action==Action.INTERNAL_MOVE||action==Action.USE_EQUIPPED;
        };
    }
}
