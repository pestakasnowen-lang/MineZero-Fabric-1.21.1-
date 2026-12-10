package boomcow.minezero;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CheckpointData extends PersistentState {
    private static final String STORAGE_ID = "minezero_checkpoints";
    private static final int MAX_BLOCK_CHANGES = 5000;

    public static final PersistentState.Type<CheckpointData> TYPE =
        new PersistentState.Type<>(CheckpointData::new, CheckpointData::fromNbt,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<UUID, Checkpoint> checkpoints = new HashMap<>();
    private final Map<UUID, NbtList> blockChanges = new HashMap<>();

    public static CheckpointData get(MinecraftServer server) {
        PersistentStateManager manager = server.getOverworld().getPersistentStateManager();
        return manager.getOrCreate(TYPE, STORAGE_ID);
    }

    public void set(UUID playerId, RegistryKey<World> dimension, double x, double y, double z,
                    float yaw, float pitch, NbtCompound snapshot) {
        checkpoints.put(playerId, new Checkpoint(dimension, x, y, z, yaw, pitch,
            snapshot == null ? null : snapshot.copy()));
        blockChanges.put(playerId, new NbtList());
        markDirty();
    }

    public Checkpoint get(UUID playerId) {
        return checkpoints.get(playerId);
    }

    public void recordBlockChange(UUID playerId, RegistryKey<World> dimension, BlockPos pos,
                                  BlockState state, BlockEntity blockEntity,
                                  RegistryWrapper.WrapperLookup registries) {
        Checkpoint checkpoint = checkpoints.get(playerId);
        if (checkpoint == null || !checkpoint.dimension().equals(dimension)) return;

        NbtList changes = blockChanges.computeIfAbsent(playerId, ignored -> new NbtList());
        for (int i = 0; i < changes.size(); i++) {
            NbtCompound old = changes.getCompound(i);
            if (old.getInt("x") == pos.getX() && old.getInt("y") == pos.getY()
                && old.getInt("z") == pos.getZ()
                && old.getString("dimension").equals(dimension.getValue().toString())) return;
        }
        if (changes.size() >= MAX_BLOCK_CHANGES) return;

        NbtCompound entry = new NbtCompound();
        entry.putString("dimension", dimension.getValue().toString());
        entry.putInt("x", pos.getX());
        entry.putInt("y", pos.getY());
        entry.putInt("z", pos.getZ());
        entry.put("state", NbtHelper.fromBlockState(state));
        if (blockEntity != null) {
            entry.put("blockEntity", blockEntity.createNbtWithIdentifyingData(registries));
        }
        changes.add(entry);
        markDirty();
    }

    public NbtList getBlockChanges(UUID playerId) {
        NbtList changes = blockChanges.get(playerId);
        return changes == null ? new NbtList() : changes.copy();
    }

    public void clearBlockChanges(UUID playerId) {
        blockChanges.put(playerId, new NbtList());
        markDirty();
    }

    private static CheckpointData fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        CheckpointData data = new CheckpointData();
        NbtCompound players = nbt.getCompound("players");
        for (String key : players.getKeys()) {
            try {
                UUID id = UUID.fromString(key);
                NbtCompound saved = players.getCompound(key);
                RegistryKey<World> dimension = RegistryKey.of(
                    RegistryKeys.WORLD, Identifier.of(saved.getString("dimension")));
                data.checkpoints.put(id, new Checkpoint(dimension,
                    saved.getDouble("x"), saved.getDouble("y"), saved.getDouble("z"),
                    saved.getFloat("yaw"), saved.getFloat("pitch"),
                    saved.contains("snapshot") ? saved.getCompound("snapshot").copy() : null));
                if (saved.contains("blockChanges", NbtElement.LIST_TYPE)) {
                    data.blockChanges.put(id,
                        saved.getList("blockChanges", NbtElement.COMPOUND_TYPE).copy());
                }
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed saved player entries.
            }
        }
        return data;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        NbtCompound players = new NbtCompound();
        for (Map.Entry<UUID, Checkpoint> entry : checkpoints.entrySet()) {
            UUID id = entry.getKey();
            Checkpoint cp = entry.getValue();
            NbtCompound saved = new NbtCompound();
            saved.putString("dimension", cp.dimension().getValue().toString());
            saved.putDouble("x", cp.x());
            saved.putDouble("y", cp.y());
            saved.putDouble("z", cp.z());
            saved.putFloat("yaw", cp.yaw());
            saved.putFloat("pitch", cp.pitch());
            if (cp.snapshot() != null) saved.put("snapshot", cp.snapshot().copy());
            NbtList changes = blockChanges.get(id);
            if (changes != null) saved.put("blockChanges", changes.copy());
            players.put(id.toString(), saved);
        }
        nbt.put("players", players);
        return nbt;
    }

    public record Checkpoint(RegistryKey<World> dimension, double x, double y, double z,
                             float yaw, float pitch, NbtCompound snapshot) {}
}
