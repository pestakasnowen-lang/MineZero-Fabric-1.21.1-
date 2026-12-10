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
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class CheckpointData extends PersistentState {
    private static final String STORAGE_ID = "minezero_checkpoints";
    private static final int MAX_BLOCK_CHANGES = 5000;
    private static final int MAX_TIMELINE = 90;

    public static final PersistentState.Type<CheckpointData> TYPE =
        new PersistentState.Type<>(CheckpointData::new, CheckpointData::fromNbt,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<UUID, Map<String, Checkpoint>> checkpoints = new HashMap<>();
    private final Map<UUID, Map<String, NbtList>> blockChanges = new HashMap<>();
    private final Map<UUID, String> activeNames = new HashMap<>();
    private final Map<UUID, NbtList> timeline = new HashMap<>();
    private final Set<String> generatedStructures = new HashSet<>();

    public boolean hasGeneratedStructure(String key) { return generatedStructures.contains(key); }
    public void markStructureGenerated(String key) { if (generatedStructures.add(key)) markDirty(); }

    public static CheckpointData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, STORAGE_ID);
    }

    public void set(UUID id, String name, RegistryKey<World> dimension, double x, double y, double z,
                    float yaw, float pitch, NbtCompound snapshot) {
        String safeName = normalize(name);
        checkpoints.computeIfAbsent(id, ignored -> new HashMap<>()).put(safeName,
            new Checkpoint(dimension, x, y, z, yaw, pitch, snapshot == null ? null : snapshot.copy()));
        blockChanges.computeIfAbsent(id, ignored -> new HashMap<>()).put(safeName, new NbtList());
        activeNames.put(id, safeName);
        markDirty();
    }

    public Checkpoint get(UUID id) { return get(id, activeNames.getOrDefault(id, "default")); }

    public Checkpoint get(UUID id, String name) {
        Map<String, Checkpoint> map = checkpoints.get(id);
        return map == null ? null : map.get(normalize(name));
    }

    public String activeName(UUID id) { return activeNames.getOrDefault(id, "default"); }

    public Map<String, Checkpoint> getAll(UUID id) {
        return checkpoints.containsKey(id) ? Map.copyOf(checkpoints.get(id)) : Map.of();
    }

    public boolean delete(UUID id, String name) {
        String key = normalize(name);
        Map<String, Checkpoint> map = checkpoints.get(id);
        if (map == null || map.remove(key) == null) return false;
        Map<String, NbtList> changes = blockChanges.get(id);
        if (changes != null) changes.remove(key);
        if (key.equals(activeNames.get(id))) {
            activeNames.put(id, map.isEmpty() ? "default" : map.keySet().iterator().next());
        }
        markDirty();
        return true;
    }

    public void recordBlockChange(UUID id, RegistryKey<World> dimension, BlockPos pos,
                                  BlockState state, BlockEntity blockEntity,
                                  RegistryWrapper.WrapperLookup registries) {
        String active = activeName(id);
        Checkpoint cp = get(id, active);
        if (cp == null || !cp.dimension().equals(dimension)) return;
        NbtList changes = blockChanges.computeIfAbsent(id, ignored -> new HashMap<>())
            .computeIfAbsent(active, ignored -> new NbtList());
        for (int i = 0; i < changes.size(); i++) {
            NbtCompound old = changes.getCompound(i);
            if (old.getInt("x") == pos.getX() && old.getInt("y") == pos.getY()
                && old.getInt("z") == pos.getZ()
                && old.getString("dimension").equals(dimension.getValue().toString())) return;
        }
        if (changes.size() >= MAX_BLOCK_CHANGES) return;
        NbtCompound entry = new NbtCompound();
        entry.putString("dimension", dimension.getValue().toString());
        entry.putInt("x", pos.getX()); entry.putInt("y", pos.getY()); entry.putInt("z", pos.getZ());
        entry.put("state", NbtHelper.fromBlockState(state));
        if (blockEntity != null) entry.put("blockEntity", blockEntity.createNbtWithIdentifyingData(registries));
        changes.add(entry);
        markDirty();
    }

    public NbtList getBlockChanges(UUID id, String name) {
        Map<String, NbtList> map = blockChanges.get(id);
        NbtList list = map == null ? null : map.get(normalize(name));
        return list == null ? new NbtList() : list.copy();
    }

    public void clearBlockChanges(UUID id, String name) {
        blockChanges.computeIfAbsent(id, ignored -> new HashMap<>()).put(normalize(name), new NbtList());
        markDirty();
    }

    public void addTimeline(UUID id, long gameTime, RegistryKey<World> dimension,
                            double x, double y, double z, float yaw, float pitch, NbtCompound snapshot) {
        NbtList list = timeline.computeIfAbsent(id, ignored -> new NbtList());
        NbtCompound frame = new NbtCompound();
        frame.putLong("time", gameTime);
        frame.putString("dimension", dimension.getValue().toString());
        frame.putDouble("x", x); frame.putDouble("y", y); frame.putDouble("z", z);
        frame.putFloat("yaw", yaw); frame.putFloat("pitch", pitch);
        frame.put("snapshot", snapshot.copy());
        list.add(frame);
        while (list.size() > MAX_TIMELINE) list.remove(0);
        markDirty();
    }

    public NbtCompound findTimeline(UUID id, long targetTime, RegistryKey<World> currentDimension) {
        NbtList list = timeline.get(id);
        if (list == null || list.isEmpty()) return null;
        NbtCompound best = null;
        long bestTime = Long.MIN_VALUE;
        for (int i = 0; i < list.size(); i++) {
            NbtCompound frame = list.getCompound(i);
            if (!frame.getString("dimension").equals(currentDimension.getValue().toString())) continue;
            long time = frame.getLong("time");
            if (time <= targetTime && time > bestTime) { best = frame; bestTime = time; }
        }
        return best == null ? null : best.copy();
    }

    private static String normalize(String name) {
        if (name == null || name.isBlank()) return "default";
        String safe = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
        if (safe.isBlank()) return "default";
        return safe.substring(0, Math.min(24, safe.length()));
    }

    private static CheckpointData fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        CheckpointData data = new CheckpointData();
        NbtList generated = nbt.getList("generatedStructures", NbtElement.STRING_TYPE);
        for (int i = 0; i < generated.size(); i++) data.generatedStructures.add(generated.getString(i));
        NbtCompound players = nbt.getCompound("players");
        for (String key : players.getKeys()) {
            try {
                UUID id = UUID.fromString(key);
                NbtCompound saved = players.getCompound(key);
                Map<String, Checkpoint> cps = new HashMap<>();
                Map<String, NbtList> blockMap = new HashMap<>();
                if (saved.contains("named", NbtElement.COMPOUND_TYPE)) {
                    NbtCompound named = saved.getCompound("named");
                    for (String name : named.getKeys()) {
                        NbtCompound cp = named.getCompound(name);
                        RegistryKey<World> dimension = RegistryKey.of(RegistryKeys.WORLD,
                            Identifier.of(cp.getString("dimension")));
                        cps.put(name, new Checkpoint(dimension, cp.getDouble("x"), cp.getDouble("y"),
                            cp.getDouble("z"), cp.getFloat("yaw"), cp.getFloat("pitch"),
                            cp.contains("snapshot") ? cp.getCompound("snapshot").copy() : null));
                        if (cp.contains("blockChanges", NbtElement.LIST_TYPE))
                            blockMap.put(name, cp.getList("blockChanges", NbtElement.COMPOUND_TYPE).copy());
                    }
                } else if (saved.contains("dimension")) {
                    RegistryKey<World> dimension = RegistryKey.of(RegistryKeys.WORLD,
                        Identifier.of(saved.getString("dimension")));
                    cps.put("default", new Checkpoint(dimension, saved.getDouble("x"), saved.getDouble("y"),
                        saved.getDouble("z"), saved.getFloat("yaw"), saved.getFloat("pitch"),
                        saved.contains("snapshot") ? saved.getCompound("snapshot").copy() : null));
                    if (saved.contains("blockChanges", NbtElement.LIST_TYPE))
                        blockMap.put("default", saved.getList("blockChanges", NbtElement.COMPOUND_TYPE).copy());
                }
                data.checkpoints.put(id, cps);
                data.blockChanges.put(id, blockMap);
                data.activeNames.put(id, saved.getString("active").isBlank() ? "default" : saved.getString("active"));
                if (saved.contains("timeline", NbtElement.LIST_TYPE))
                    data.timeline.put(id, saved.getList("timeline", NbtElement.COMPOUND_TYPE).copy());
            } catch (IllegalArgumentException ignored) { }
        }
        return data;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        NbtCompound players = new NbtCompound();
        for (Map.Entry<UUID, Map<String, Checkpoint>> player : checkpoints.entrySet()) {
            UUID id = player.getKey();
            NbtCompound saved = new NbtCompound();
            saved.putString("active", activeName(id));
            NbtCompound named = new NbtCompound();
            for (Map.Entry<String, Checkpoint> entry : player.getValue().entrySet()) {
                Checkpoint cp = entry.getValue();
                NbtCompound value = new NbtCompound();
                value.putString("dimension", cp.dimension().getValue().toString());
                value.putDouble("x", cp.x()); value.putDouble("y", cp.y()); value.putDouble("z", cp.z());
                value.putFloat("yaw", cp.yaw()); value.putFloat("pitch", cp.pitch());
                if (cp.snapshot() != null) value.put("snapshot", cp.snapshot().copy());
                Map<String, NbtList> playerChanges = blockChanges.get(id);
                NbtList changes = playerChanges == null ? null : playerChanges.get(entry.getKey());
                if (changes != null) value.put("blockChanges", changes.copy());
                named.put(entry.getKey(), value);
            }
            saved.put("named", named);
            NbtList frames = timeline.get(id);
            if (frames != null) saved.put("timeline", frames.copy());
            players.put(id.toString(), saved);
        }
        nbt.put("players", players);
        NbtList generated = new NbtList();
        for (String key : generatedStructures) generated.add(net.minecraft.nbt.NbtString.of(key));
        nbt.put("generatedStructures", generated);
        return nbt;
    }

    public record Checkpoint(RegistryKey<World> dimension, double x, double y, double z,
                             float yaw, float pitch, NbtCompound snapshot) {}
}
