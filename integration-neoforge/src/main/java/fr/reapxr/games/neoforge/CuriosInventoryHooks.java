package fr.reapxr.games.neoforge;

import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.TriState;
import top.theillusivec4.curios.api.event.CurioCanEquipEvent;
import top.theillusivec4.curios.api.event.CurioCanUnequipEvent;

/** Blocks ordinary Curios equip/unequip when the common inventory guard owns the player. */
public final class CuriosInventoryHooks {
    private final Predicate<ServerPlayer> ordinary;

    public CuriosInventoryHooks() {
        this(MinecraftInventoryGuard::ordinary);
    }

    public CuriosInventoryHooks(Predicate<ServerPlayer> ordinary) {
        this.ordinary = Objects.requireNonNull(ordinary);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void equip(CurioCanEquipEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !ordinary.test(player)) {
            event.setEquipResult(TriState.FALSE);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void unequip(CurioCanUnequipEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !ordinary.test(player)) {
            event.setUnequipResult(TriState.FALSE);
        }
    }
}
