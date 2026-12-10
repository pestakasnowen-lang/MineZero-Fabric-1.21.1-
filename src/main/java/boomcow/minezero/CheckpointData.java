package boomcow.minezero;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * World-persistent checkpoint storage. Stored in the Overworld's saved data,
 * so checkpoints survive disconnects and server restarts.
 */
public final class CheckpointData extends PersistentState {
    private static final String STORAGE_ID = "minezero_checkpoints";

    public static final PersistentState.Type<CheckpointData> TYPE =
        new PersistentState.Type<>(
            CheckpointData::new,
            CheckpointData::fromNbt,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE
        );

    private final Map<UUID, Checkpoint> checkpoints = new HashMap<>();

    public static CheckpointData get(MinecraftServer server) {
        PersistentStateManager manager = server.getOverworld().getPersistentStateManager();
        return manager.getOrCreate(TYPE, STORAGE_ID);
    }

    public void set(UUID playerId, RegistryKey<World> dimension,
                    double x, double y, double z, float yaw, float pitch, NbtCompound snapshot) {
        checkpoints.put(playerId, new Checkpoint(dimension, x, y, z, yaw, pitch, snapshot == null ? null : snapshot.copy()));
        markDirty();
    }

    public Checkpoint get(UUID playerId) {
        return checkpoints.get(playerId);
    }

    private static CheckpointData fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        CheckpointData data = new CheckpointData();
        NbtCompound players = nbt.getCompound("players");

        for (String key : players.getKeys()) {
            try {
                UUID playerId = UUID.fromString(key);
                NbtCompound saved = players.getCompound(key);
                String dimensionId = saved.getString("dimension");
                Identifier identifier = Identifier.of(dimensionId);
                RegistryKey<World> dimension = RegistryKey.of(RegistryKeys.WORLD, identifier);

                data.checkpoints.put(playerId, new Checkpoint(
                    dimension,
                    saved.getDouble("x"),
                    saved.getDouble("y"),
                    saved.getDouble("z"),
                    saved.getFloat("yaw"),
                    saved.getFloat("pitch"),
                    saved.contains("snapshot") ? saved.getCompound("snapshot").copy() : null
                ));
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed entries rather than preventing the world from loading.
            }
        }
        return data;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        NbtCompound players = new NbtCompound();

        for (Map.Entry<UUID, Checkpoint> entry : checkpoints.entrySet()) {
            Checkpoint checkpoint = entry.getValue();
            NbtCompound saved = new NbtCompound();
            saved.putString("dimension", checkpoint.dimension().getValue().toString());
            saved.putDouble("x", checkpoint.x());
            saved.putDouble("y", checkpoint.y());
            saved.putDouble("z", checkpoint.z());
            saved.putFloat("yaw", checkpoint.yaw());
            saved.putFloat("pitch", checkpoint.pitch());
            if (checkpoint.snapshot() != null) {
                saved.put("snapshot", checkpoint.snapshot().copy());
            }
            players.put(entry.getKey().toString(), saved);
        }

        nbt.put("players", players);
        return nbt;
    }

    public record Checkpoint(RegistryKey<World> dimension,
                             double x, double y, double z,
                             float yaw, float pitch, NbtCompound snapshot) {}
}
