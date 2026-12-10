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

    private static void manor(ServerWorld w, BlockPos p, long seed) {
        floor(w, p, 15, 11, Blocks.POLISHED_ANDESITE);
        walls(w, p, 15, 11, 7, Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS);
        roof(w, p, 15, 11, 7, Blocks.DARK_OAK_STAIRS);
        for (int x : new int[]{3, 7, 11}) {
            set(w, p.add(x, 2, 0), Blocks.GLASS_PANE);
            set(w, p.add(x, 2, 10), Blocks.GLASS_PANE);
        }
        set(w, p.add(7, 1, 0), Blocks.DARK_OAK_DOOR);
        chest(w, p.add(7, 1, 5), seed, 0);
        lantern(w, p.add(2, 5, 2)); lantern(w, p.add(12, 5, 2));
        lantern(w, p.add(2, 5, 8)); lantern(w, p.add(12, 5, 8));
    }

    private static void cityGate(ServerWorld w, BlockPos p, long seed) {
        floor(w, p, 19, 15, Blocks.STONE_BRICKS);
        for (int x = 0; x < 19; x++) {
            for (int y = 0; y < 9; y++) {
                if (x < 4 || x > 14 || y < 5) set(w, p.add(x, y, 0), Blocks.STONE_BRICKS);
                if (x < 4 || x > 14 || y < 5) set(w, p.add(x, y, 14), Blocks.STONE_BRICKS);
            }
        }
        for (int x : new int[]{2, 16}) {
            for (int y = 0; y < 12; y++) {
                set(w, p.add(x, y, 2), Blocks.STONE_BRICKS);
                set(w, p.add(x, y, 12), Blocks.STONE_BRICKS);
            }
            for (int y = 0; y < 12; y++) set(w, p.add(x, y, 7), Blocks.STONE_BRICKS);
            set(w, p.add(x, 12, 2), Blocks.DEEPSLATE_BRICK_STAIRS);
            set(w, p.add(x, 12, 12), Blocks.DEEPSLATE_BRICK_STAIRS);
        }
        chest(w, p.add(9, 1, 7), seed, 1);
        lantern(w, p.add(2, 9, 7)); lantern(w, p.add(16, 9, 7));
    }

    private static void sanctuary(ServerWorld w, BlockPos p, long seed) {
        floor(w, p, 13, 13, Blocks.MOSSY_STONE_BRICKS);
        for (int x = 0; x < 13; x++) for (int z = 0; z < 13; z++) {
            int dx = x - 6, dz = z - 6;
            if (dx * dx + dz * dz <= 36 && (dx * dx + dz * dz >= 25 || x == 0 || z == 0))
                set(w, p.add(x, 1, z), Blocks.MOSSY_STONE_BRICKS);
        }
        for (int x : new int[]{2, 10}) for (int z : new int[]{2, 10})
            for (int y = 1; y <= 6; y++) set(w, p.add(x, y, z), Blocks.MOSSY_STONE_BRICKS);
        set(w, p.add(6, 1, 6), Blocks.AMETHYST_BLOCK);
        set(w, p.add(6, 2, 6), Blocks.AMETHYST_CLUSTER);
        chest(w, p.add(6, 1, 9), seed, 2);
        lantern(w, p.add(6, 5, 2)); lantern(w, p.add(6, 5, 10));
    }

    private static void tower(ServerWorld w, BlockPos p, long seed) {
        floor(w, p, 9, 9, Blocks.DEEPSLATE_BRICKS);
        for (int y = 1; y <= 22; y++) {
            for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) {
                if (x == 0 || x == 8 || z == 0 || z == 8)
                    set(w, p.add(x, y, z), Blocks.DEEPSLATE_BRICKS);
            }
            if (y % 5 == 0) set(w, p.add(4, y, 0), Blocks.GLASS_PANE);
        }
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++)
            if (x == 0 || x == 8 || z == 0 || z == 8)
                set(w, p.add(x, 23, z), Blocks.DEEPSLATE_BRICK_STAIRS);
        chest(w, p.add(4, 1, 4), seed, 3);
        lantern(w, p.add(4, 20, 4));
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
