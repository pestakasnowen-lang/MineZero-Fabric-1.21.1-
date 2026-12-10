package boomcow.minezero;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundEvents;

public final class MineZeroClient implements ClientModInitializer {
    private static int flashTicks = 0;

    @Override
    public void onInitializeClient() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (message.getString().startsWith("[MineZero] Olum engellendi!")) {
                flashTicks = 14;
                MinecraftClient client = MinecraftClient.getInstance();
                if (client.player != null) {
                    // Original two-tone, ominous rewind cue built from Minecraft sounds.
                    // It evokes a supernatural return without copying the anime recording.
                    client.player.playSound(SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.0F, 0.55F);
                    client.player.playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.75F, 1.35F);
                }
            }
        });

        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> {
            if (flashTicks <= 0) return;
            MinecraftClient client = MinecraftClient.getInstance();
            int alpha = Math.min(145, flashTicks * 11);
            drawContext.fill(0, 0, client.getWindow().getScaledWidth(),
                client.getWindow().getScaledHeight(), (alpha << 24) | 0xFF0000);
        });

        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (flashTicks > 0) flashTicks--;
        });
    }
}
