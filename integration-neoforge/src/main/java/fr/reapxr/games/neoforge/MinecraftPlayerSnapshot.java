package fr.reapxr.games.neoforge;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Objects;

/** Candidate NBT codec for vanilla inventory, selected slot, UUID and origin.
 * Extension is mandatory: vitals, effects, XP, game mode, Curios, other mod state, and
 * durable player-file verification are NOT implemented by the vanilla inventory codec.
 * Do not substitute a no-op extension. No native build or game test yet. */
public final class MinecraftPlayerSnapshot implements MinecraftWorldPort.PlayerState {
    private static final int VERSION=1;
    private static final int MAX_BYTES=32*1024*1024;
    public interface Extension {
        CompoundTag capture(ServerPlayer p)throws IOException;
        /** Validate without mutation; must reject unsupported or missing data. */
        void validate(ServerPlayer p,CompoundTag state)throws IOException;
        /** Replace mod slots, vitals, effects, experience and game mode; never touch Pokemon data. */
        void restore(ServerPlayer p,CompoundTag state)throws IOException;
        /** Verify restored state, persist player, and verify persisted player data by rereading it.
         * Must throw when persistence or verification fails, even if a save API swallows errors. */
        void verifyAndPersist(ServerPlayer p,CompoundTag expectedFullSnapshot)throws IOException;
    }
    private final Extension extension;
    public MinecraftPlayerSnapshot(Extension extension){this.extension=Objects.requireNonNull(extension);}
    @Override public byte[] capture(ServerPlayer p)throws IOException{
        if(!p.isAlive())throw new IOException("Cannot capture a dead player");
        MinecraftInventoryGuard.requireCleanMenu(p);
        CompoundTag n=new CompoundTag();n.putInt("version",VERSION);n.putUUID("player",p.getUUID());
        n.putString("dimension",p.serverLevel().dimension().location().toString());
        n.putDouble("x",p.getX());n.putDouble("y",p.getY());n.putDouble("z",p.getZ());n.putFloat("yaw",p.getYRot());n.putFloat("pitch",p.getXRot());
        n.putInt("selected",p.getInventory().selected);n.put("inventory",checkedInventory(p,p.getInventory().save(new ListTag())));
        CompoundTag extra=Objects.requireNonNull(extension.capture(p));extension.validate(p,extra.copy());n.put("extension",extra.copy());
        ByteArrayOutputStream out=new ByteArrayOutputStream();NbtIo.writeCompressed(n,out);byte[] bytes=out.toByteArray();
        if(bytes.length>MAX_BYTES)throw new IOException("Snapshot too large");return bytes;
    }
    private static ListTag checkedInventory(ServerPlayer player, Tag value) throws IOException {
        if (!(value instanceof ListTag list) || (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND)) {
            throw new IOException("Invalid inventory list");
        }
        Inventory detached = new Inventory(player);
        detached.load(list.copy());
        if (!detached.save(new ListTag()).equals(list)) throw new IOException("Inventory did not round-trip");
        return list;
    }

    @Override public void restoreAndVerify(ServerPlayer p,byte[] snapshot)throws IOException{
        if(snapshot.length==0||snapshot.length>MAX_BYTES)throw new IOException("Snapshot size");
        CompoundTag n=NbtIo.readCompressed(new ByteArrayInputStream(snapshot),NbtAccounter.create(MAX_BYTES));
        if(n.getInt("version")!=VERSION||!n.hasUUID("player")||!p.getUUID().equals(n.getUUID("player"))||!n.contains("dimension",Tag.TAG_STRING)||!n.contains("inventory",Tag.TAG_LIST)||!n.contains("extension",Tag.TAG_COMPOUND)||!n.contains("selected",Tag.TAG_INT))throw new IOException("Invalid player snapshot");
        for(String key:new String[]{"x","y","z","yaw","pitch"})if(!n.contains(key,Tag.TAG_ANY_NUMERIC))throw new IOException("Missing origin: "+key);
        ResourceKey<Level> key=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(n.getString("dimension")));
        var server=p.getServer();if(server==null)throw new IOException("No server");var origin=server.getLevel(key);if(origin==null)throw new IOException("Original dimension unavailable");
        var dest=new MinecraftWorldPort.Destination(origin,n.getDouble("x"),n.getDouble("y"),n.getDouble("z"),n.getFloat("yaw"),n.getFloat("pitch"));
        int selected=n.getInt("selected");if(selected<0||selected>8)throw new IOException("Invalid selected slot");
        ListTag items=checkedInventory(p,n.get("inventory"));
        CompoundTag extra=n.getCompound("extension");extension.validate(p,extra.copy());
        MinecraftInventoryGuard.requireCleanMenu(p);MinecraftWorldPort.teleport(p,dest);
        p.getInventory().load(items.copy());p.getInventory().selected=selected;p.getInventory().setChanged();
        extension.restore(p,extra.copy());
        if(!p.getInventory().save(new ListTag()).equals(items)||p.getInventory().selected!=selected)throw new IOException("Live inventory restoration mismatch");
        extension.verifyAndPersist(p,n.copy());
    }
}
