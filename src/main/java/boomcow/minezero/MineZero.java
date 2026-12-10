package boomcow.minezero;

import com.mojang.serialization.DynamicOps;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.RegistryOps;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;

public final class MineZero implements ModInitializer {
    public static final String MOD_ID = "minezero";

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("minezero")
                .then(CommandManager.literal("checkpoint").executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    CheckpointData.get(player.getServer()).set(
                        player.getUuid(),
                        player.getWorld().getRegistryKey(),
                        player.getX(), player.getY(), player.getZ(),
                        player.getYaw(), player.getPitch(),
                        capturePlayer(player)
                    );
                    player.sendMessage(Text.literal("[MineZero] Konumun ve oyuncu durumun kaydedildi."), false);
                    return 1;
                }))
                .then(CommandManager.literal("restore").executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    CheckpointData.Checkpoint checkpoint =
                        CheckpointData.get(player.getServer()).get(player.getUuid());

                    if (checkpoint == null) {
                        player.sendMessage(Text.literal("[MineZero] Kayitli checkpoint yok. /minezero checkpoint kullan."), false);
                        return 0;
                    }

                    restore(player, checkpoint);
                    return 1;
                }))
            )
        );

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            CheckpointData.Checkpoint checkpoint =
                CheckpointData.get(newPlayer.getServer()).get(newPlayer.getUuid());
            if (checkpoint != null) {
                restore(newPlayer, checkpoint);
            }
        });
    }

    private static NbtCompound capturePlayer(ServerPlayerEntity player) {
        NbtCompound snapshot = new NbtCompound();
        DynamicOps<NbtElement> ops = RegistryOps.of(NbtOps.INSTANCE, player.getRegistryManager());

        NbtList items = new NbtList();
        for (int slot = 0; slot < player.getInventory().size(); slot++) {
            final int slotIndex = slot;
            ItemStack stack = player.getInventory().getStack(slotIndex);
            if (!stack.isEmpty()) {
                ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(encoded -> {
                    NbtCompound entry = new NbtCompound();
                    entry.putInt("slot", slotIndex);
                    entry.put("stack", encoded);
                    items.add(entry);
                });
            }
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
        DynamicOps<NbtElement> ops = RegistryOps.of(NbtOps.INSTANCE, player.getRegistryManager());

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

    private static void restore(ServerPlayerEntity player, CheckpointData.Checkpoint checkpoint) {
        ServerWorld targetWorld = player.getServer().getWorld(checkpoint.dimension());
        if (targetWorld == null) {
            player.sendMessage(Text.literal("[MineZero] Kayitli boyut bulunamadi."), false);
            return;
        }

        player.teleport(
            targetWorld,
            checkpoint.x(), checkpoint.y(), checkpoint.z(),
            checkpoint.yaw(), checkpoint.pitch()
        );
        if (checkpoint.snapshot() != null) {
            applyPlayerSnapshot(player, checkpoint.snapshot());
        }
        player.sendMessage(Text.literal("[MineZero] Kayitli checkpoint durumuna donuldu."), false);
    }
}
