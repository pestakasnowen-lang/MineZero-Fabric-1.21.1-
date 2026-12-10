package boomcow.minezero;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.block.Blocks;

import java.util.List;

/**
 * Seed-based Re:Zero-inspired landmarks. Each world gets its own stable
 * locations; the persistent marker prevents regeneration after reopening.
 */
public final class ReZeroWorldGen {
    private static int ticks;
    private static final int[] TYPES = {0, 1, 2, 3};
    private ReZeroWorldGen() {}

    public static void tick(MinecraftServer server) {
        if (++ticks % 100 != 0) return;
        ServerWorld world = server.getOverworld();
        CheckpointData data = CheckpointData.get(server);
        long seed = world.getSeed();
        for (int type : TYPES) {
            String key = seed + ":rezero:" + type;
            if (data.hasGeneratedStructure(key)) continue;
            BlockPos site = siteFor(seed, type);
            boolean nearby = world.getPlayers().stream().anyMatch(p ->
                p.squaredDistanceTo(site.getX(), site.getY(), site.getZ()) < 256.0 * 256.0);
            if (!nearby) continue;
            int y = world.getTopY(Heightmap.Type.WORLD_SURFACE, site.getX(), site.getZ());
            BlockPos ground = new BlockPos(site.getX(), y - 1, site.getZ());
            if (!world.getBlockState(ground).isSolidBlock(world, ground)
                || world.getBlockState(ground).isOf(Blocks.WATER)
                || world.getBlockState(ground).isOf(Blocks.LAVA)) {
                // Don't permanently mark unsuitable terrain; try again when a player approaches later.
                continue;
            }
            BlockPos base = new BlockPos(site.getX(), y, site.getZ());
            build(world, base, type, seed);
            data.markStructureGenerated(key);
        }
    }

    private static BlockPos siteFor(long seed, int type) {
        long mixed = mix(seed + 0x9E3779B97F4A7C15L * (type + 1));
        Random r = Random.create(mixed);
        int distance = 850 + r.nextInt(1000);
        int x = (type == 0 || type == 3 ? 1 : -1) * distance;
        int z = (type == 0 || type == 1 ? 1 : -1) * (850 + r.nextInt(1000));
        return new BlockPos(x, 0, z);
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static void build(ServerWorld w, BlockPos p, int type, long seed) {
        switch (type) {
            case 0 -> manor(w, p, seed);
            case 1 -> cityGate(w, p, seed);
            case 2 -> sanctuary(w, p, seed);
            default -> tower(w, p, seed);
        }
    }

    // Visual details are based on public Re:Zero location descriptions and Minecraft fan builds.
    private static void manor(ServerWorld w, BlockPos p, long seed) {
        // Large white European-style manor, black roof, five corner/central towers and garden.
        floor(w, p, 31, 23, Blocks.QUARTZ_BLOCK);
        walls(w, p.add(7, 0, 5), 17, 13, 8, Blocks.WHITE_CONCRETE, Blocks.SPRUCE_PLANKS);
        walls(w, p.add(2, 0, 8), 7, 9, 6, Blocks.QUARTZ_BLOCK, Blocks.SPRUCE_PLANKS);
        walls(w, p.add(22, 0, 8), 7, 9, 6, Blocks.QUARTZ_BLOCK, Blocks.SPRUCE_PLANKS);
        roof(w, p.add(7, 0, 5), 17, 13, 9, Blocks.POLISHED_BLACKSTONE_BRICKS);
        roof(w, p.add(2, 0, 8), 7, 9, 7, Blocks.BLACKSTONE);
        roof(w, p.add(22, 0, 8), 7, 9, 7, Blocks.BLACKSTONE);
        for (int[] t : new int[][]{{0,0},{24,0},{0,16},{24,16},{12,3}})
            manorTower(w, p.add(t[0], 0, t[1]));
        for (int x : new int[]{9, 13, 17, 21}) {
            set(w, p.add(x, 3, 5), Blocks.GLASS_PANE);
            set(w, p.add(x, 3, 17), Blocks.GLASS_PANE);
        }
        set(w, p.add(15, 1, 5), Blocks.DARK_OAK_DOOR);
        // Garden paths and trimmed hedges.
        for (int z = 0; z < 23; z++) set(w, p.add(15, 0, z), Blocks.QUARTZ_BRICKS);
        for (int x = 2; x < 29; x++) {
            set(w, p.add(x, 1, 1), Blocks.OAK_LEAVES);
            set(w, p.add(x, 1, 21), Blocks.OAK_LEAVES);
        }
        chest(w, p.add(15, 1, 11), seed, 0);
        lantern(w, p.add(8, 6, 6)); lantern(w, p.add(22, 6, 6));
        lantern(w, p.add(8, 6, 16)); lantern(w, p.add(22, 6, 16));
    }

    private static void manorTower(ServerWorld w, BlockPos p) {
        for (int y = 0; y <= 13; y++) {
            for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
                int dx = x - 3, dz = z - 3;
                if (dx * dx + dz * dz <= 10 && (y == 0 || y == 13 || dx * dx + dz * dz >= 7))
                    set(w, p.add(x, y, z), Blocks.WHITE_CONCRETE);
            }
        }
        for (int y = 3; y <= 10; y += 4) {
            set(w, p.add(3, y, 0), Blocks.GLASS_PANE);
            set(w, p.add(3, y, 6), Blocks.GLASS_PANE);
        }
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++)
            if (x == 0 || x == 6 || z == 0 || z == 6)
                set(w, p.add(x, 14, z), Blocks.POLISHED_BLACKSTONE_BRICKS);
        set(w, p.add(3, 1, 0), Blocks.SPRUCE_DOOR);
    }

    private static void cityGate(ServerWorld w, BlockPos p, long seed) {
        // Circular, walled capital with distinct outer, merchant and noble districts.
        int radius = 30;
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            int d = x*x + z*z;
            if (d <= radius*radius) set(w, p.add(x + radius, 0, z + radius), Blocks.STONE_BRICKS);
            if (d >= 27*27 && d <= 29*29)
                for (int y = 1; y <= 7; y++) set(w, p.add(x + radius, y, z + radius), Blocks.STONE_BRICKS);
            if (d >= 18*18 && d <= 19*19)
                for (int y = 1; y <= 4; y++) set(w, p.add(x + radius, y, z + radius), Blocks.COBBLESTONE);
        }
        // Central elevated royal castle.
        for (int x = 20; x <= 40; x++) for (int z = 20; z <= 40; z++)
            set(w, p.add(x, 1, z), Blocks.QUARTZ_BLOCK);
        walls(w, p.add(23, 1, 23), 15, 15, 11, Blocks.QUARTZ_BLOCK, Blocks.POLISHED_DIORITE);
        roof(w, p.add(23, 1, 23), 15, 15, 12, Blocks.DEEPSLATE_TILES);
        for (int[] t : new int[][]{{22,22},{35,22},{22,35},{35,35}})
            manorTower(w, p.add(t[0], 1, t[1]));
        // Small homes and shops in the inner ring.
        for (int[] h : new int[][]{{8,8},{42,8},{8,42},{42,42},{15,28},{39,28},{28,10},{28,43}}) {
            walls(w, p.add(h[0], 1, h[1]), 7, 7, 4, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS);
            roof(w, p.add(h[0], 1, h[1]), 7, 7, 5, Blocks.DARK_OAK_STAIRS);
        }
        // Main gate opening and watch posts.
        for (int y = 1; y <= 6; y++) for (int x = 27; x <= 33; x++)
            set(w, p.add(x, y, 0), Blocks.AIR);
        for (int x : new int[]{24, 36}) {
            for (int y = 1; y <= 10; y++) set(w, p.add(x, y, 1), Blocks.STONE_BRICKS);
            lantern(w, p.add(x, 9, 1));
        }
        chest(w, p.add(30, 2, 30), seed, 1);
    }

    private static void sanctuary(ServerWorld w, BlockPos p, long seed) {
        // Forest clearing, low fence, old stone entrance and a cluster of modest cottages.
        floor(w, p, 39, 35, Blocks.GRASS_BLOCK);
        for (int x = 1; x < 38; x++) {
            set(w, p.add(x, 1, 1), Blocks.OAK_FENCE);
            set(w, p.add(x, 1, 33), Blocks.OAK_FENCE);
        }
        for (int z = 1; z < 34; z++) {
            set(w, p.add(1, 1, z), Blocks.OAK_FENCE);
            set(w, p.add(37, 1, z), Blocks.OAK_FENCE);
        }
        // Stone entrance gate.
        for (int y = 1; y <= 5; y++) {
            set(w, p.add(17, y, 1), Blocks.MOSSY_STONE_BRICKS);
            set(w, p.add(21, y, 1), Blocks.MOSSY_STONE_BRICKS);
        }
        for (int x = 17; x <= 21; x++) set(w, p.add(x, 5, 1), Blocks.MOSSY_STONE_BRICKS);
        set(w, p.add(19, 1, 1), Blocks.OAK_FENCE_GATE);
        cottage(w, p.add(5, 0, 6));
        cottage(w, p.add(25, 0, 6));
        cottage(w, p.add(6, 0, 21));
        cottage(w, p.add(25, 0, 21));
        // Central trial shrine.
        floor(w, p.add(15, 0, 13), 9, 9, Blocks.MOSSY_STONE_BRICKS);
        for (int x : new int[]{15, 23}) for (int z : new int[]{13, 21})
            for (int y = 1; y <= 6; y++) set(w, p.add(x, y, z), Blocks.MOSSY_STONE_BRICKS);
        set(w, p.add(19, 1, 17), Blocks.AMETHYST_BLOCK);
        chest(w, p.add(19, 1, 19), seed, 2);
        lantern(w, p.add(19, 5, 15));
    }

    private static void cottage(ServerWorld w, BlockPos p) {
        floor(w, p, 9, 7, Blocks.SPRUCE_PLANKS);
        walls(w, p, 9, 7, 4, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS);
        roof(w, p, 9, 7, 5, Blocks.SPRUCE_STAIRS);
        set(w, p.add(4, 1, 0), Blocks.SPRUCE_DOOR);
        for (int x : new int[]{2, 6}) set(w, p.add(x, 2, 0), Blocks.GLASS_PANE);
        lantern(w, p.add(4, 3, 3));
    }

    private static void tower(ServerWorld w, BlockPos p, long seed) {
        // Tall round stone library tower: six named levels, balcony, huge entry and book archive.
        int radius = 10;
        for (int y = 0; y <= 42; y++) {
            for (int x = 0; x <= radius*2; x++) for (int z = 0; z <= radius*2; z++) {
                int dx = x - radius, dz = z - radius, d = dx*dx + dz*dz;
                if (d <= radius*radius && (y == 0 || y % 7 == 0 || d >= (radius-2)*(radius-2)))
                    set(w, p.add(x, y, z), Blocks.SMOOTH_SANDSTONE);
            }
            if (y == 7 || y == 14 || y == 21 || y == 28 || y == 35) {
                for (int a = 0; a < 360; a += 5) {
                    double rad = Math.toRadians(a);
                    int x = radius + (int)Math.round(Math.cos(rad) * (radius + 2));
                    int z = radius + (int)Math.round(Math.sin(rad) * (radius + 2));
                    set(w, p.add(x, y, z), Blocks.SANDSTONE_SLAB);
                }
            }
        }
        // Massive front door, six interior floors and a star-map/library chamber.
        for (int x = 8; x <= 12; x++) for (int y = 1; y <= 6; y++)
            set(w, p.add(x, y, 0), Blocks.AIR);
        for (int level = 1; level <= 5; level++) {
            int y = level * 7;
            set(w, p.add(10, y + 1, 10), Blocks.LANTERN);
            if (level == 3) {
                for (int x = 5; x <= 15; x++) {
                    set(w, p.add(x, y + 1, 5), Blocks.BOOKSHELF);
                    set(w, p.add(x, y + 1, 15), Blocks.BOOKSHELF);
                }
                set(w, p.add(10, y + 1, 8), Blocks.LECTERN);
            }
        }
        // Top platform and six pillars around the central monolith.
        floor(w, p.add(0, 43, 0), 21, 21, Blocks.SANDSTONE);
        for (int a = 0; a < 6; a++) {
            double rad = Math.toRadians(a * 60);
            int x = 10 + (int)Math.round(Math.cos(rad) * 8);
            int z = 10 + (int)Math.round(Math.sin(rad) * 8);
            for (int y = 44; y <= 49; y++) set(w, p.add(x, y, z), Blocks.CHISELED_SANDSTONE);
        }
        set(w, p.add(10, 44, 10), Blocks.LODESTONE);
        chest(w, p.add(10, 1, 10), seed, 3);
        chest(w, p.add(10, 22, 10), seed ^ 0x5DEECE66DL, 4);
        lantern(w, p.add(10, 40, 10));
    }

    private static void floor(ServerWorld w, BlockPos p, int width, int depth, Block block) {
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++)
            set(w, p.add(x, 0, z), block);
    }

    private static void walls(ServerWorld w, BlockPos p, int width, int depth, int height,
                              Block outer, Block inner) {
        for (int y = 1; y <= height; y++) for (int x = 0; x < width; x++)
            for (int z = 0; z < depth; z++)
                if (x == 0 || z == 0 || x == width - 1 || z == depth - 1)
                    set(w, p.add(x, y, z), outer);
                else if (y == 1) set(w, p.add(x, y, z), inner);
    }

    private static void roof(ServerWorld w, BlockPos p, int width, int depth, int y, Block block) {
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++)
            if (x == 0 || z == 0 || x == width - 1 || z == depth - 1)
                set(w, p.add(x, y, z), block);
    }

    private static void lantern(ServerWorld w, BlockPos p) { set(w, p, Blocks.LANTERN); }

    private static void set(ServerWorld w, BlockPos p, Block block) {
        w.setBlockState(p, block.getDefaultState(), Block.NOTIFY_ALL);
    }

    private static void chest(ServerWorld w, BlockPos p, long seed, int kind) {
        w.setBlockState(p, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, Direction.NORTH), Block.NOTIFY_ALL);
        if (!(w.getBlockEntity(p) instanceof ChestBlockEntity chest)) return;
        Random r = Random.create(mix(seed ^ (kind * 0x632BE59BD9B4E019L)));
        List<ItemStack> loot = List.of(
            new ItemStack(Items.BREAD, 4 + r.nextInt(9)),
            new ItemStack(Items.IRON_INGOT, 3 + r.nextInt(8)),
            new ItemStack(Items.GOLD_INGOT, 1 + r.nextInt(5)),
            new ItemStack(Items.EMERALD, 1 + r.nextInt(4)),
            new ItemStack(Items.DIAMOND, 1 + r.nextInt(2)),
            new ItemStack(Items.GOLDEN_APPLE, 1 + r.nextInt(2)),
            new ItemStack(Items.EXPERIENCE_BOTTLE, 4 + r.nextInt(8))
        );
        for (int i = 0; i < loot.size(); i++) {
            if (i == 4 && r.nextInt(3) != 0) continue;
            if (i == 5 && r.nextInt(2) == 0) continue;
            int slot = r.nextInt(chest.size());
            if (chest.getStack(slot).isEmpty()) chest.setStack(slot, loot.get(i));
        }
        chest.markDirty();
    }
}
