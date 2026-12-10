package boomcow.minezero;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * One-time, incremental Litematica importer for the bundled Re:Zero build.
 * Work is spread across server ticks to avoid a single huge placement spike.
 */
public final class ReZeroMapLoader {
    private static final String MARKER = "minezero:rezero_litematic_v1";
    private static final int BLOCKS_PER_TICK = 12000;
    private static final ArrayDeque<Placement> QUEUE = new ArrayDeque<>();
    private static boolean attempted;
    private static boolean loaded;

    private record Placement(BlockPos pos, BlockState state) {}

    private ReZeroMapLoader() {}

    public static void tick(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        CheckpointData data = CheckpointData.get(server);
        if (!data.hasGeneratedStructure(MARKER) && !attempted) {
            attempted = true;
            try {
                readMap(server, world);
                loaded = true;
                world.setSpawnPos(new BlockPos(0, 75, 0), 0.0f);
                world.getPlayers().forEach(p -> p.sendMessage(
                    net.minecraft.text.Text.literal("[MineZero] Re:Zero haritasi yukleniyor..."), false));
            } catch (Exception ex) {
                QUEUE.clear();
                world.getPlayers().forEach(p -> p.sendMessage(
                    net.minecraft.text.Text.literal("[MineZero] Re:Zero haritasi okunamadi: " + ex.getMessage()), false));
                return;
            }
        }
        if (!loaded || QUEUE.isEmpty()) return;

        int count = 0;
        while (count < BLOCKS_PER_TICK && !QUEUE.isEmpty()) {
            Placement p = QUEUE.removeFirst();
            BlockPos pos = p.pos();
            if (world.isOutOfHeightLimit(pos)) continue;
            world.setBlockState(pos, p.state(), Block.NOTIFY_LISTENERS);
            count++;
        }
        if (QUEUE.isEmpty()) {
            data.markStructureGenerated(MARKER);
            world.getPlayers().forEach(p -> p.sendMessage(
                net.minecraft.text.Text.literal("[MineZero] Re:Zero haritasi yerlestirildi! Spawn: 0,75,0"), false));
            loaded = false;
        }
    }

    private static void readMap(MinecraftServer server, ServerWorld world) throws Exception {
        Identifier id = Identifier.of("minezero", "rezero/re-zero-world.litematic");
        NbtCompound root;
        try (InputStream in = server.getResourceManager().open(id)) {
            root = NbtIo.readCompressed(in, NbtSizeTracker.of(64L * 1024L * 1024L));
        }

        NbtCompound regions = root.getCompound("Regions");
        for (String regionName : regions.getKeys()) {
            NbtCompound region = regions.getCompound(regionName);
            NbtCompound posTag = region.getCompound("Position");
            NbtCompound sizeTag = region.getCompound("Size");
            int ox = posTag.getInt("x"), oy = posTag.getInt("y"), oz = posTag.getInt("z");
            int sx = Math.abs(sizeTag.getInt("x"));
            int sy = Math.abs(sizeTag.getInt("y"));
            int sz = Math.abs(sizeTag.getInt("z"));
            if (sx == 0 || sy == 0 || sz == 0 || (long)sx * sy * sz > 20_000_000L)
                throw new IllegalStateException("Gecersiz bolge boyutu: " + regionName);

            NbtList paletteTag = region.getList("BlockStatePalette", NbtElement.COMPOUND_TYPE);
            if (paletteTag.isEmpty()) continue;
            List<BlockState> palette = new ArrayList<>(paletteTag.size());
            var blockRegistry = world.getRegistryManager().getWrapperOrThrow(RegistryKeys.BLOCK);
            for (int i = 0; i < paletteTag.size(); i++) {
                NbtCompound stateTag = paletteTag.getCompound(i);
                BlockState state = NbtHelper.toBlockState(blockRegistry, stateTag);
                palette.add(state);
            }

            long[] packed = region.getLongArray("BlockStates");
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
            long mask = (1L << bits) - 1L;
            long total = (long)sx * sy * sz;
            for (long index = 0; index < total; index++) {
                long bitIndex = index * bits;
                int longIndex = (int)(bitIndex >>> 6);
                int startBit = (int)(bitIndex & 63);
                if (longIndex >= packed.length) break;
                long value = packed[longIndex] >>> startBit;
                if (startBit + bits > 64 && longIndex + 1 < packed.length)
                    value |= packed[longIndex + 1] << (64 - startBit);
                int paletteIndex = (int)(value & mask);
                if (paletteIndex < 0 || paletteIndex >= palette.size()) continue;
                BlockState state = palette.get(paletteIndex);
                if (state.isAir()) continue;

                int x = (int)(index % sx);
                int z = (int)((index / sx) % sz);
                int y = (int)(index / ((long)sx * sz));
                // Litematica stores region coordinates in X/Z/Y packed order.
                if (sizeTag.getInt("x") < 0) x = sx - 1 - x;
                if (sizeTag.getInt("y") < 0) y = sy - 1 - y;
                if (sizeTag.getInt("z") < 0) z = sz - 1 - z;
                QUEUE.addLast(new Placement(new BlockPos(ox + x, oy + y, oz + z), state));
            }
        }
        if (QUEUE.isEmpty()) throw new IllegalStateException("Haritada yerlestirilecek blok bulunamadi");
    }
}
