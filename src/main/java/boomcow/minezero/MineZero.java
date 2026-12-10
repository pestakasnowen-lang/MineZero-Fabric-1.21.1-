package boomcow.minezero;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryOps;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class MineZero implements ModInitializer {
    public static final String MOD_ID = "minezero";

    @Override
    public void onInitialize() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (player instanceof ServerPlayerEntity sp && world instanceof ServerWorld sw) {
                CheckpointData.get(sp.getServer()).recordBlockChange(sp.getUuid(),
                    sw.getRegistryKey(), pos.toImmutable(), state, blockEntity, sw.getRegistryManager());
            }
            return true;
        });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (player instanceof ServerPlayerEntity sp && world instanceof ServerWorld sw
                && sp.getStackInHand(hand).getItem() instanceof BlockItem) {
                BlockPos clicked = hit.getBlockPos();
                recordBlock(sp, sw, clicked);
                recordBlock(sp, sw, clicked.offset(hit.getSide()));
            }
            return ActionResult.PASS;
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("minezero")
                .then(CommandManager.literal("checkpoint").executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    CheckpointData.get(player.getServer()).set(player.getUuid(),
                        player.getWorld().getRegistryKey(), player.getX(), player.getY(), player.getZ(),
                        player.getYaw(), player.getPitch(), capturePlayer(player));
                    player.sendMessage(Text.literal(
                        "[MineZero] Konum, oyuncu durumu ve blok kontrol noktasi kaydedildi."), false);
                    return 1;
                }))
                .then(CommandManager.literal("restore").executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    CheckpointData.Checkpoint cp =
                        CheckpointData.get(player.getServer()).get(player.getUuid());
                    if (cp == null) {
                        player.sendMessage(Text.literal(
                            "[MineZero] Kayitli checkpoint yok. /minezero checkpoint kullan."), false);
                        return 0;
                    }
                    restore(player, cp);
                    return 1;
                }))
            )
        );

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            CheckpointData.Checkpoint cp =
                CheckpointData.get(newPlayer.getServer()).get(newPlayer.getUuid());
            if (cp != null) restore(newPlayer, cp);
        });
    }

    private static void recordBlock(ServerPlayerEntity player, ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        BlockEntity entity = world.getBlockEntity(pos);
        CheckpointData.get(player.getServer()).recordBlockChange(player.getUuid(),
            world.getRegistryKey(), pos.toImmutable(), state, entity, world.getRegistryManager());
    }

    private static NbtCompound capturePlayer(ServerPlayerEntity player) {
        NbtCompound snapshot = new NbtCompound();
        var ops = RegistryOps.of(net.minecraft.nbt.NbtOps.INSTANCE, player.getRegistryManager());
        NbtList items = new NbtList();
        for (int slot = 0; slot < player.getInventory().size(); slot++) {
            ItemStack stack = player.getInventory().getStack(slot);
            final int slotIndex = slot;
            if (!stack.isEmpty()) ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(encoded -> {
                NbtCompound entry = new NbtCompound();
                entry.putInt("slot", slotIndex);
                entry.put("stack", encoded);
                items.add(entry);
            });
        }
        snapshot.put("inventory", items);
        snapshot.putFloat("health", player.getHealth());
        snapshot.putInt("food", player.getHungerManager().getFoodLevel());
        snapshot.putFloat("saturation", player.getHungerManager().getSaturationLevel());
        snapshot.putInt("experienceLevel", player.experienceLevel);
        snapshot.putInt("totalExperience", player.totalExperience);
        snapshot.putFloat("experienceProgress", player.experienceProgress);
        NbtList effects = new NbtList();
        for (StatusEffectInstance effect : player.getStatusEffects()) {
            StatusEffectInstance.CODEC.encodeStart(ops, effect).result().ifPresent(effects::add);
        }
        snapshot.put("effects", effects);
        return snapshot;
    }

    private static void applyPlayerSnapshot(ServerPlayerEntity player, NbtCompound snapshot) {
        var ops = RegistryOps.of(net.minecraft.nbt.NbtOps.INSTANCE, player.getRegistryManager());
        player.getInventory().clear();
        NbtList items = snapshot.getList("inventory", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < items.size(); i++) {
            NbtCompound entry = items.getCompound(i);
            int slot = entry.getInt("slot");
            if (slot >= 0 && slot < player.getInventory().size()) {
                ItemStack.CODEC.parse(ops, entry.get("stack"))
                    .result().ifPresent(stack -> player.getInventory().setStack(slot, stack));
            }
        }
        player.getInventory().markDirty();
        player.setHealth(Math.min(snapshot.getFloat("health"), player.getMaxHealth()));
        player.getHungerManager().setFoodLevel(snapshot.getInt("food"));
        player.getHungerManager().setSaturationLevel(snapshot.getFloat("saturation"));
        player.experienceLevel = snapshot.getInt("experienceLevel");
        player.totalExperience = snapshot.getInt("totalExperience");
        player.experienceProgress = snapshot.getFloat("experienceProgress");
        player.clearStatusEffects();
        NbtList effects = snapshot.getList("effects", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < effects.size(); i++) {
            StatusEffectInstance.CODEC.parse(ops, effects.get(i))
                .result().ifPresent(player::addStatusEffect);
        }
    }

    private static void restoreBlocks(ServerPlayerEntity player) {
        CheckpointData data = CheckpointData.get(player.getServer());
        NbtList changes = data.getBlockChanges(player.getUuid());
        int restored = 0;
        for (int i = changes.size() - 1; i >= 0; i--) {
            NbtCompound entry = changes.getCompound(i);
            try {
                RegistryKey<World> dimension = RegistryKey.of(
                    RegistryKeys.WORLD, Identifier.of(entry.getString("dimension")));
                ServerWorld world = player.getServer().getWorld(dimension);
                if (world == null) continue;
                BlockPos pos = new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z"));
                if (!world.isChunkLoaded(pos)) continue;
                BlockState state = NbtHelper.toBlockState(
                    world.getRegistryManager().get(RegistryKeys.BLOCK), entry.getCompound("state"));
                world.setBlockState(pos, state, Block.NOTIFY_ALL);
                if (entry.contains("blockEntity", NbtElement.COMPOUND_TYPE)) {
                    BlockEntity entity = world.getBlockEntity(pos);
                    if (entity != null) {
                        entity.read(entry.getCompound("blockEntity"), world.getRegistryManager());
                        entity.markDirty();
                    }
                }
                restored++;
            } catch (RuntimeException ignored) {
                // Skip unavailable modded blocks or malformed history safely.
            }
        }
        data.clearBlockChanges(player.getUuid());
        player.sendMessage(Text.literal("[MineZero] " + restored + " blok degisikligi geri alindi."), false);
    }

    private static void restore(ServerPlayerEntity player, CheckpointData.Checkpoint cp) {
        ServerWorld targetWorld = player.getServer().getWorld(cp.dimension());
        if (targetWorld == null) {
            player.sendMessage(Text.literal("[MineZero] Kayitli boyut bulunamadi."), false);
            return;
        }
        restoreBlocks(player);
        player.teleport(targetWorld, cp.x(), cp.y(), cp.z(), cp.yaw(), cp.pitch());
        if (cp.snapshot() != null) applyPlayerSnapshot(player, cp.snapshot());
        player.sendMessage(Text.literal("[MineZero] Kayitli checkpoint durumuna donuldu."), false);
    }
}
