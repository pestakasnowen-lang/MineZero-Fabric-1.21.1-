package boomcow.minezero;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MineZero implements ModInitializer {
    public static final String MOD_ID = "minezero";
    // Alpha only: in-memory checkpoint. Restart persistence is not implemented yet.
    private static final Map<UUID, Checkpoint> CHECKPOINTS = new ConcurrentHashMap<>();

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("minezero")
                .then(CommandManager.literal("checkpoint").executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    CHECKPOINTS.put(player.getUuid(), new Checkpoint(
                        player.getWorld().getRegistryKey(), player.getX(), player.getY(), player.getZ(),
                        player.getYaw(), player.getPitch()
                    ));
                    player.sendMessage(Text.literal("[MineZero] Checkpoint kaydedildi."), false);
                    return 1;
                }))
                .then(CommandManager.literal("restore").executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    Checkpoint checkpoint = CHECKPOINTS.get(player.getUuid());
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
            Checkpoint checkpoint = CHECKPOINTS.get(newPlayer.getUuid());
            if (checkpoint != null) restore(newPlayer, checkpoint);
        });
    }

    private static void restore(ServerPlayerEntity player, Checkpoint checkpoint) {
        ServerWorld targetWorld = player.getServer().getWorld(checkpoint.dimension());
        if (targetWorld == null) {
            player.sendMessage(Text.literal("[MineZero] Kayitli boyut bulunamadi."), false);
            return;
        }
        player.teleport(targetWorld, checkpoint.x(), checkpoint.y(), checkpoint.z(),
            checkpoint.yaw(), checkpoint.pitch());
        player.sendMessage(Text.literal("[MineZero] Checkpoint konumuna donuldu."), false);
    }

    private record Checkpoint(RegistryKey<World> dimension, double x, double y, double z, float yaw, float pitch) {}
}
