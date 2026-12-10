package boomcow.minezero;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

public final class MineZero implements ModInitializer {
    public static final String MOD_ID = "minezero";
    private static final int TIMELINE_INTERVAL = 20;

    @Override
    public void onInitialize() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (player instanceof ServerPlayerEntity sp && world instanceof ServerWorld sw)
                recordBlock(sp, sw, pos, state, blockEntity);
            return true;
        });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (player instanceof ServerPlayerEntity sp && world instanceof ServerWorld sw
                && sp.getStackInHand(hand).getItem() instanceof BlockItem) {
                BlockPos clicked = hit.getBlockPos();
                recordBlock(sp, sw, clicked, sw.getBlockState(clicked), sw.getBlockEntity(clicked));
                BlockPos adjacent = clicked.offset(hit.getSide());
                recordBlock(sp, sw, adjacent, sw.getBlockState(adjacent), sw.getBlockEntity(adjacent));
            }
            return ActionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ReZeroWorldGen.tick(server);
            ReZeroMapLoader.tick(server);
            long time = server.getOverworld().getTime();
            if (time % TIMELINE_INTERVAL != 0) return;
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                CheckpointData.get(server).addTimeline(player.getUuid(), player.getWorld().getTime(),
                    player.getWorld().getRegistryKey(), player.getX(), player.getY(), player.getZ(),
                    player.getYaw(), player.getPitch(), capturePlayer(player));
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("minezero")
                .then(CommandManager.literal("checkpoint")
                    .executes(ctx -> saveCheckpoint(ctx.getSource().getPlayer(), "default"))
                    .then(CommandManager.argument("name", StringArgumentType.word())
                        .executes(ctx -> saveCheckpoint(ctx.getSource().getPlayer(),
                            StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("restore")
                    .executes(ctx -> restoreNamed(ctx.getSource().getPlayer(), null))
                    .then(CommandManager.argument("name", StringArgumentType.word())
                        .executes(ctx -> restoreNamed(ctx.getSource().getPlayer(),
                            StringArgumentType.getString(ctx, "name")))))
                .then(CommandManager.literal("list").executes(ctx -> {
                    ServerPlayerEntity p = ctx.getSource().getPlayer();
                    var all = CheckpointData.get(p.getServer()).getAll(p.getUuid());
                    p.sendMessage(Text.literal("[MineZero] Kayitlar: " +
                        (all.isEmpty() ? "yok" : String.join(", ", all.keySet()))), false);
                    return all.size();
                }))
                .then(CommandManager.literal("delete")
                    .then(CommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                        ServerPlayerEntity p = ctx.getSource().getPlayer();
                        boolean removed = CheckpointData.get(p.getServer()).delete(
                            p.getUuid(), StringArgumentType.getString(ctx, "name"));
                        p.sendMessage(Text.literal(removed ? "[MineZero] Kayit silindi." :
                            "[MineZero] Bu isimde kayit yok."), false);
                        return removed ? 1 : 0;
                    })))
                .then(CommandManager.literal("rewind")
                    .then(CommandManager.literal("10").executes(ctx -> rewind(ctx.getSource().getPlayer(), 10)))
                    .then(CommandManager.literal("30").executes(ctx -> rewind(ctx.getSource().getPlayer(), 30)))
                    .then(CommandManager.literal("60").executes(ctx -> rewind(ctx.getSource().getPlayer(), 60))))
                .then(CommandManager.literal("locate")
                    .then(CommandManager.argument("structure", StringArgumentType.word())
                        .suggests((ctx, builder) -> net.minecraft.command.CommandSource.suggestMatching(
                            java.util.List.of("manor", "capital", "sanctuary", "tower"), builder))
                        .executes(ctx -> {
                            ServerPlayerEntity p = ctx.getSource().getPlayer();
                            String name = StringArgumentType.getString(ctx, "structure");
                            int type = switch (name) {
                                case "manor" -> 0;
                                case "capital" -> 1;
                                case "sanctuary" -> 2;
                                case "tower" -> 3;
                                default -> -1;
                            };
                            if (type < 0) {
                                p.sendMessage(Text.literal("[MineZero] Gecerli yapilar: manor, capital, sanctuary, tower"), false);
                                return 0;
                            }
                            BlockPos pos = ReZeroWorldGen.siteFor(p.getServerWorld().getSeed(), type);
                            double distance = Math.sqrt(p.squaredDistanceTo(pos.getX(), p.getY(), pos.getZ()));
                            String label = switch (type) {
                                case 0 -> "Roswaal Malikanesi";
                                case 1 -> "Lugunica Baskenti";
                                case 2 -> "Sanctuary";
                                default -> "Pleiades Gozlem Kulesi";
                            };
                            p.sendMessage(Text.literal("[MineZero] " + label + " konumu: X " +
                                pos.getX() + ", Z " + pos.getZ() + " (" + Math.round(distance) + " blok). " +
                                "Yapinin olusmasi icin yakinina git."), false);
                            return 1;
                        })))
            )
        );

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, damageSource, damageAmount) -> {
            if (entity instanceof ServerPlayerEntity player) {
                automaticDeathRewind(player);
                return false;
            }
            return true;
        });
    }

    private static int saveCheckpoint(ServerPlayerEntity p, String name) {
        CheckpointData.get(p.getServer()).set(p.getUuid(), name, p.getWorld().getRegistryKey(),
            p.getX(), p.getY(), p.getZ(), p.getYaw(), p.getPitch(), capturePlayer(p));
        p.sendMessage(Text.literal("[MineZero] '" + name + "' kontrol noktasi kaydedildi."), false);
        playRewindFx(p);
        return 1;
    }

    private static int restoreNamed(ServerPlayerEntity p, String name) {
        CheckpointData data = CheckpointData.get(p.getServer());
        String selected = name == null ? data.activeName(p.getUuid()) : name;
        CheckpointData.Checkpoint cp = data.get(p.getUuid(), selected);
        if (cp == null) {
            p.sendMessage(Text.literal("[MineZero] Kayit bulunamadi. /minezero checkpoint <isim>"), false);
            return 0;
        }
        restore(p, cp, selected);
        return 1;
    }

    private static void recordBlock(ServerPlayerEntity p, ServerWorld w, BlockPos pos,
                                    BlockState state, BlockEntity entity) {
        CheckpointData.get(p.getServer()).recordBlockChange(p.getUuid(), w.getRegistryKey(),
            pos.toImmutable(), state, entity, w.getRegistryManager());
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
                entry.putInt("slot", slotIndex); entry.put("stack", encoded); items.add(entry);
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
        for (StatusEffectInstance effect : player.getStatusEffects())
            StatusEffectInstance.CODEC.encodeStart(ops, effect).result().ifPresent(effects::add);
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
            if (slot >= 0 && slot < player.getInventory().size())
                ItemStack.CODEC.parse(ops, entry.get("stack"))
                    .result().ifPresent(stack -> player.getInventory().setStack(slot, stack));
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
        for (int i = 0; i < effects.size(); i++)
            StatusEffectInstance.CODEC.parse(ops, effects.get(i)).result().ifPresent(player::addStatusEffect);
    }

    private static void restoreBlocks(ServerPlayerEntity p, String name) {
        CheckpointData data = CheckpointData.get(p.getServer());
        NbtList changes = data.getBlockChanges(p.getUuid(), name);
        int restored = 0;
        for (int i = changes.size() - 1; i >= 0; i--) {
            NbtCompound entry = changes.getCompound(i);
            try {
                RegistryKey<World> dim = RegistryKey.of(RegistryKeys.WORLD,
                    Identifier.of(entry.getString("dimension")));
                ServerWorld world = p.getServer().getWorld(dim);
                if (world == null) continue;
                BlockPos pos = new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z"));
                if (!world.isChunkLoaded(pos)) continue;
                BlockState state = NbtHelper.toBlockState(
                    world.getRegistryManager().getWrapperOrThrow(RegistryKeys.BLOCK), entry.getCompound("state"));
                world.setBlockState(pos, state, Block.NOTIFY_ALL);
                if (entry.contains("blockEntity", NbtElement.COMPOUND_TYPE)) {
                    BlockEntity be = world.getBlockEntity(pos);
                    if (be != null) { be.read(entry.getCompound("blockEntity"), world.getRegistryManager()); be.markDirty(); }
                }
                restored++;
            } catch (RuntimeException ignored) { }
        }
        data.clearBlockChanges(p.getUuid(), name);
        p.sendMessage(Text.literal("[MineZero] " + restored + " blok degisikligi geri alindi."), false);
    }

    private static void restore(ServerPlayerEntity p, CheckpointData.Checkpoint cp, String name) {
        ServerWorld target = p.getServer().getWorld(cp.dimension());
        if (target == null) { p.sendMessage(Text.literal("[MineZero] Boyut bulunamadi."), false); return; }
        restoreBlocks(p, name);
        p.teleport(target, cp.x(), cp.y(), cp.z(), cp.yaw(), cp.pitch());
        if (cp.snapshot() != null) applyPlayerSnapshot(p, cp.snapshot());
        p.sendMessage(Text.literal("[MineZero] '" + name + "' kaydina donuldu."), false);
        playRewindFx(p);
    }

    private static void automaticDeathRewind(ServerPlayerEntity player) {
        CheckpointData data = CheckpointData.get(player.getServer());
        long targetTime = player.getWorld().getTime() - 15L * 20L;
        NbtCompound frame = data.findTimeline(player.getUuid(),
            targetTime, player.getWorld().getRegistryKey());

        // Cancel vanilla death before the death screen and inventory drops.
        player.setHealth(1.0f);
        if (frame == null || !frame.contains("snapshot", NbtElement.COMPOUND_TYPE)
            || frame.getCompound("snapshot").getFloat("health") <= 0.0f) {
            player.sendMessage(Text.literal("[MineZero] 15 saniye onceye ait kayit bulunamadi; olum engellendi."), false);
            return;
        }

        player.teleport((ServerWorld) player.getWorld(), frame.getDouble("x"), frame.getDouble("y"),
            frame.getDouble("z"), frame.getFloat("yaw"), frame.getFloat("pitch"));
        applyPlayerSnapshot(player, frame.getCompound("snapshot"));
        player.sendMessage(Text.literal("[MineZero] Olum engellendi! Tam 15 saniye onceye geri dondun."), false);
        playRewindParticles(player);
    }

    private static int rewind(ServerPlayerEntity p, int seconds) {
        long target = p.getWorld().getTime() - seconds * 20L;
        NbtCompound frame = CheckpointData.get(p.getServer()).findTimeline(
            p.getUuid(), target, p.getWorld().getRegistryKey());
        if (frame == null) {
            p.sendMessage(Text.literal("[MineZero] Bu sure icin gecmis kaydi yok. Biraz bekle."), false);
            return 0;
        }
        p.teleport((ServerWorld)p.getWorld(), frame.getDouble("x"), frame.getDouble("y"),
            frame.getDouble("z"), frame.getFloat("yaw"), frame.getFloat("pitch"));
        applyPlayerSnapshot(p, frame.getCompound("snapshot"));
        p.sendMessage(Text.literal("[MineZero] Oyuncu durumun " + seconds +
            " saniye geriye alindi. Bloklar isimli checkpoint ile geri alinir."), false);
        playRewindFx(p);
        return 1;
    }

    private static void playRewindParticles(ServerPlayerEntity p) {
        ServerWorld world = (ServerWorld)p.getWorld();
        world.spawnParticles(ParticleTypes.PORTAL, p.getX(), p.getY() + 1.0, p.getZ(),
            24, 0.45, 0.7, 0.45, 0.08);
    }

    private static void playRewindFx(ServerPlayerEntity p) {
        playRewindParticles(p);
        ServerWorld world = (ServerWorld)p.getWorld();
        world.playSound(null, p.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
            SoundCategory.PLAYERS, 0.8f, 0.75f);
    }
}
