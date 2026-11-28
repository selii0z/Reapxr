package fr.reapxr.games.neoforge;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.items.ItemStackHandler;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/** Fixed-size Curios 9.5.1 slots. Leaves the attachment and its live handlers in place. */
public final class CuriosModSlots implements MinecraftModSlotRegistry.Provider {
    static final String ID = "curios";
    static final String VERSION = "9.5.1+1.21.1";
    private static final String ATTACHMENT = "curios:inventory";
    private static final String EQUIPMENT = "Stacks";
    private static final String COSMETICS = "Cosmetics";
    private static final String RENDERS = "Renders";
    private static final String ACTIVE = "ActiveStates";
    private static final Set<String> SLOT_KEYS = Set.of(EQUIPMENT, COSMETICS, RENDERS, ACTIVE);

    @Override
    public CompoundTag capture(ServerPlayer player) throws IOException {
        var inventory = inventory(player);
        var state = project(inventory.writeTag());
        decode(player, inventory.getCurios(), state);
        return state;
    }

    @Override
    public CompoundTag empty(ServerPlayer player) throws IOException {
        var state = capture(player);
        for (var id : state.getAllKeys()) {
            var slot = state.getCompound(id);
            for (var kind : List.of(EQUIPMENT, COSMETICS)) {
                slot.getCompound(kind).put("Items", new ListTag());
            }
        }
        return state;
    }

    @Override
    public void validate(ServerPlayer player, CompoundTag state) throws IOException {
        decode(player, inventory(player).getCurios(), state);
    }

    @Override
    public void replace(ServerPlayer player, CompoundTag state) throws IOException {
        var changes = decode(player, inventory(player).getCurios(), state);
        for (var change : changes) {
            replaceStacks(change.live().getStacks(), change.equipment());
            replaceStacks(change.live().getCosmeticStacks(), change.cosmetics());
            for (int i = 0; i < change.renders().size(); i++) {
                change.live().getRenders().set(i, change.renders().get(i));
                change.live().getActiveStates().set(i, change.active().get(i));
            }
        }
    }

    @Override
    public CompoundTag fromPlayerFile(ServerPlayer player, CompoundTag playerTag) throws IOException {
        var attachments = compound(playerTag, AttachmentHolder.ATTACHMENTS_NBT_KEY);
        return project(attachments.get(ATTACHMENT));
    }

    private static ICuriosItemHandler inventory(ServerPlayer player) throws IOException {
        return CuriosApi.getCuriosInventory(player).orElseThrow(() -> new IOException("Missing Curios inventory"));
    }

    private static CompoundTag project(Tag data) throws IOException {
        if (!(data instanceof CompoundTag inventory)) throw new IOException("Missing Curios attachment");
        var state = new CompoundTag();
        for (Tag value : list(inventory, "Curios")) {
            var entry = (CompoundTag) value;
            var id = entry.getString("Identifier");
            if (id.isBlank() || state.contains(id)) throw new IOException("Invalid Curios slot identifier");
            var nativeSlot = compound(entry, "StacksHandler");
            var equipment = compound(nativeSlot, EQUIPMENT);
            var cosmetics = compound(nativeSlot, COSMETICS);
            if (!nativeSlot.contains("SavedBaseSize", Tag.TAG_INT)
                    || equipment.getInt("Size") != nativeSlot.getInt("SavedBaseSize")
                    || cosmetics.getInt("Size") != nativeSlot.getInt("SavedBaseSize")
                    || nativeSlot.contains("CachedModifiers") || nativeSlot.contains("PersistentModifiers")) {
                throw new IOException("Dynamic Curios slots are unsupported: " + id);
            }
            var slot = new CompoundTag();
            for (String key : SLOT_KEYS) slot.put(key, compound(nativeSlot, key).copy());
            state.put(id, slot);
        }
        return state;
    }

    private record Change(ICurioStacksHandler live, ItemStackHandler equipment, ItemStackHandler cosmetics,
                          List<Boolean> renders, List<Boolean> active) {}

    private static List<Change> decode(ServerPlayer player, Map<String, ICurioStacksHandler> live,
                                       CompoundTag state) throws IOException {
        if (!live.keySet().equals(state.getAllKeys())) throw new IOException("Curios slot layout changed");
        var changes = new ArrayList<Change>();
        for (var entry : live.entrySet()) {
            var slots = entry.getValue();
            var saved = compound(state, entry.getKey());
            if (!saved.getAllKeys().equals(SLOT_KEYS) || !slots.getModifiers().isEmpty()
                    || !slots.getCachedModifiers().isEmpty() || !slots.getPermanentModifiers().isEmpty()) {
                throw new IOException("Curios slot layout is unsupported: " + entry.getKey());
            }
            var equipment = decodeStacks(player, compound(saved, EQUIPMENT), slots.getStacks().getSlots());
            var cosmetics = decodeStacks(player, compound(saved, COSMETICS), slots.getCosmeticStacks().getSlots());
            var renders = decodeFlags(compound(saved, RENDERS), RENDERS, "Render", slots.getRenders().size());
            var active = decodeFlags(compound(saved, ACTIVE), ACTIVE, "ActiveState", slots.getActiveStates().size());
            changes.add(new Change(slots, equipment, cosmetics, renders, active));
        }
        return changes;
    }

    private static ItemStackHandler decodeStacks(ServerPlayer player, CompoundTag tag, int size) throws IOException {
        if (!tag.contains("Size", Tag.TAG_INT) || tag.getInt("Size") != size) {
            throw new IOException("Curios stack count changed");
        }
        var handler = new ItemStackHandler(size);
        handler.deserializeNBT(player.registryAccess(), tag);
        if (!handler.serializeNBT(player.registryAccess()).equals(tag)) {
            throw new IOException("Curios stacks did not round-trip");
        }
        return handler;
    }

    private static List<Boolean> decodeFlags(CompoundTag tag, String name, String flag, int size) throws IOException {
        var entries = list(tag, name);
        if (!tag.getAllKeys().equals(Set.of("Size", name)) || !tag.contains("Size", Tag.TAG_INT)
                || tag.getInt("Size") != size || entries.size() != size) {
            throw new IOException("Curios flag count changed");
        }
        var values = new ArrayList<Boolean>(size);
        for (int i = 0; i < size; i++) {
            var entry = entries.getCompound(i);
            if (!entry.getAllKeys().equals(Set.of("Slot", flag))
                    || !entry.contains("Slot", Tag.TAG_INT) || entry.getInt("Slot") != i
                    || !entry.contains(flag, Tag.TAG_BYTE) || entry.getByte(flag) < 0 || entry.getByte(flag) > 1) {
                throw new IOException("Invalid Curios flag");
            }
            values.add(entry.getBoolean(flag));
        }
        return values;
    }

    private static CompoundTag compound(CompoundTag tag, String field) throws IOException {
        if (tag.get(field) instanceof CompoundTag value) return value;
        throw new IOException("Missing Curios field " + field);
    }

    private static ListTag list(CompoundTag tag, String field) throws IOException {
        if (tag.get(field) instanceof ListTag value
                && (value.isEmpty() || value.getElementType() == Tag.TAG_COMPOUND)) return value;
        throw new IOException("Invalid Curios list " + field);
    }

    private static void replaceStacks(IDynamicStackHandler live, ItemStackHandler saved) {
        for (int i = 0; i < live.getSlots(); i++) {
            var expected = saved.getStackInSlot(i);
            if (!ItemStack.matches(live.getStackInSlot(i), expected)) {
                live.setStackInSlot(i, expected.copy());
            }
        }
    }
}
