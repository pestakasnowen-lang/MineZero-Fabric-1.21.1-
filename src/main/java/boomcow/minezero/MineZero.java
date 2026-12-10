package boomcow.minezero;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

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
                        player.getYaw(), player.getPitch()
                    );
                    player.sendMessage(Text.literal("[MineZero] Kalici checkpoint kaydedildi."), false);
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
        player.sendMessage(Text.literal("[MineZero] Checkpoint konumuna donuldu."), false);
    }
}
