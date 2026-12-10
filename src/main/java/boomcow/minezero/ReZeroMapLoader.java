package boomcow.minezero;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Incremental importer for the bundled Re:Zero Litematic map. */
public final class ReZeroMapLoader {
    private static final String MARKER = "minezero:rezero_litematic_v2";
    private static final int BLOCKS_PER_TICK = 12000;
    private static final ArrayDeque<Placement> QUEUE = new ArrayDeque<>();
    private static MinecraftServer activeServer;
    private static boolean attempted;
    private static boolean loaded;

    private record Placement(BlockPos pos, BlockState state) {}

    private ReZeroMapLoader() {}

    public static void tick(MinecraftServer server) {
        if (activeServer != server) {
            activeServer = server;
            attempted = false;
            loaded = false;
            QUEUE.clear();
        }

        ServerWorld world = server.getOverworld();
        // Do not attempt resource loading before a player is present: early startup
        // failures otherwise become invisible and permanently set the attempted flag.
        if (world.getPlayers().isEmpty()) return;

        CheckpointData data = CheckpointData.get(server);
        if (!data.hasGeneratedStructure(MARKER) && !attempted) {
            world.getPlayers().forEach(p -> p.sendMessage(
                net.minecraft.text.Text.literal("[MineZero] Re:Zero harita yukleyicisi baslatildi."), false));
            try {
                readMap(world);
                attempted = true;
                loaded = true;
                world.setSpawnPos(new BlockPos(0, 75, 0), 0.0f);
                world.getPlayers().forEach(p -> p.sendMessage(
                    net.minecraft.text.Text.literal("[MineZero] Re:Zero haritasi yukleniyor..."), false));
            } catch (Exception ex) {
                attempted = true;
                QUEUE.clear();
                System.err.println("[MineZero] Re:Zero map load failed: " + ex);
                world.getPlayers().forEach(p -> p.sendMessage(
                    net.minecraft.text.Text.literal("[MineZero] Re:Zero haritasi okunamadi: " + ex.getMessage()), false));
                return;
            }
        }

        if (!loaded || QUEUE.isEmpty()) return;

        int count = 0;
        while (count < BLOCKS_PER_TICK && !QUEUE.isEmpty()) {
            Placement p = QUEUE.removeFirst();
            if (world.isOutOfHeightLimit(p.pos())) continue;
            world.setBlockState(p.pos(), p.state(), Block.NOTIFY_LISTENERS);
            count++;
        }

        if (QUEUE.isEmpty()) {
            data.markStructureGenerated(MARKER);
            world.getPlayers().forEach(p -> p.sendMessage(
                net.minecraft.text.Text.literal("[MineZero] Re:Zero haritasi yerlestirildi! Spawn: 0,75,0"), false));
            loaded = false;
        }
    }

    private static void readMap(ServerWorld world) throws Exception {
        NbtCompound root;
        // The file is bundled at src/main/resources/rezero/...; read it from the mod JAR classpath.
        try (InputStream in = ReZeroMapLoader.class.getResourceAsStream("/rezero/re-zero-world.litematic")) {
            if (in == null) throw new IllegalStateException("JAR icinde /rezero/re-zero-world.litematic bulunamadi");
            root = NbtIo.readCompressed(in, NbtSizeTracker.of(64L * 1024L * 1024L));
        }

        NbtCompound regions = root.getCompound("Regions");
        for (String regionName : regions.getKeys()) {
            NbtCompound region = regions.getCompound(regionName);
            NbtCompound posTag = region.getCompound("Position");
            NbtCompound sizeTag = region.getCompound("Size");
            int ox = posTag.getInt("x"), oy = posTag.getInt("y"), oz = posTag.getInt("z");
            int signedX = sizeTag.getInt("x");
            int signedY = sizeTag.getInt("y");
            int signedZ = sizeTag.getInt("z");
            int sx = Math.abs(signedX), sy = Math.abs(signedY), sz = Math.abs(signedZ);
            long total = (long) sx * sy * sz;
            if (sx == 0 || sy == 0 || sz == 0 || total > 20_000_000L)
                throw new IllegalStateException("Gecersiz bolge boyutu: " + regionName);

            NbtList paletteTag = region.getList("BlockStatePalette", NbtElement.COMPOUND_TYPE);
            if (paletteTag.isEmpty()) continue;
            List<BlockState> palette = new ArrayList<>(paletteTag.size());
            var blockRegistry = world.getRegistryManager().getWrapperOrThrow(RegistryKeys.BLOCK);
            for (int i = 0; i < paletteTag.size(); i++)
                palette.add(NbtHelper.toBlockState(blockRegistry, paletteTag.getCompound(i)));

            long[] packed = region.getLongArray("BlockStates");
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
            int entriesPerLong = 64 / bits;
            long mask = (1L << bits) - 1L;

            for (long index = 0; index < total; index++) {
                int longIndex = (int) (index / entriesPerLong);
                int bitOffset = (int) (index % entriesPerLong) * bits;
                if (longIndex >= packed.length) throw new IllegalStateException("BlockStates verisi eksik: " + regionName);
                int paletteIndex = (int) ((packed[longIndex] >>> bitOffset) & mask);
                if (paletteIndex >= palette.size())
                    throw new IllegalStateException("Palette indeksi gecersiz: " + paletteIndex);

                BlockState state = palette.get(paletteIndex);
                if (state.isAir()) continue;

                int x = (int) (index % sx);
                int z = (int) ((index / sx) % sz);
                int y = (int) (index / ((long) sx * sz));
                if (signedX < 0) x = sx - 1 - x;
                if (signedY < 0) y = sy - 1 - y;
                if (signedZ < 0) z = sz - 1 - z;
                QUEUE.addLast(new Placement(new BlockPos(ox + x, oy + y, oz + z), state));
            }
        }
        if (QUEUE.isEmpty()) throw new IllegalStateException("Haritada yerlestirilecek blok bulunamadi");
    }
}
