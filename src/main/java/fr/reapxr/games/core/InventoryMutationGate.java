package fr.reapxr.games.core;

import java.util.Objects;
import java.util.UUID;
import static fr.reapxr.games.core.EquipmentIsolation.State;

/** Pre-mutation policy. Only the exact vanilla player menu and player-backed slots are trusted.
 * Cursor-based actions are temporarily disabled in matches: closing a menu may spill its cursor. */
public final class InventoryMutationGate {
    private InventoryMutationGate() {}
    public enum Click { SWAP, QUICK_MOVE, PICKUP, QUICK_CRAFT, PICKUP_ALL, THROW, CLONE, UNKNOWN }
    public static boolean click(State state, boolean ownVanillaMenu, boolean ownSlot, boolean emptyCursor, Click click, int button, boolean swapFits) {
        Objects.requireNonNull(state); Objects.requireNonNull(click);
        if (state == State.NORMAL) return true;
        if (state != State.MATCH || !ownVanillaMenu || !ownSlot || !emptyCursor) return false;
        return switch (click) {
            case SWAP -> swapFits && ((button >= 0 && button <= 8) || button == 40);
            case QUICK_MOVE -> button == 0 || button == 1;
            default -> false;
        };
    }
    public static boolean ordinaryMutation(State state) { return state == State.NORMAL; }
    public static boolean offhandSwap(State state, boolean ownVanillaMenu, boolean emptyCursor) {
        return state == State.NORMAL || state == State.MATCH && ownVanillaMenu && emptyCursor;
    }
    /** A single synchronous trusted transition, never a permission from the client. */
    public record Travel(UUID player, String target) {
        public Travel { Objects.requireNonNull(player); if(target==null || target.isBlank()) throw new IllegalArgumentException("target"); }
    }
    public static boolean travel(State state, boolean targetProtected, UUID player, String target, Travel trusted) {
        Objects.requireNonNull(state);
        if (player == null || target == null || target.isBlank()) return false;
        if (trusted != null && trusted.player().equals(player) && trusted.target().equals(target)) return true;
        return state == State.NORMAL && !targetProtected;
    }
}
