package fr.citizen.bedrock.forms;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Approximation Bedrock du déchirement du ciel de CitizenGuilds.
 * Le shader/lignes dessinés en espace caméra par le client Java ne peuvent pas être exécutés
 * par un resource pack Bedrock : on matérialise donc une longue cicatrice lumineuse avec
 * les particules vanilla que Geyser sait transmettre.
 */
public final class RiftSkyBedrockBridge {
    private static volatile boolean active;

    private RiftSkyBedrockBridge() {
    }

    public static void setActive(boolean value) {
        active = value;
    }

    public static void tick(ServerPlayer player) {
        if (!active || player.level().dimension() != Level.OVERWORLD || player.tickCount % 40 != 0) return;

        double yaw = Math.toRadians(player.getYRot());
        double rightX = Math.cos(yaw);
        double rightZ = Math.sin(yaw);
        double y = Math.min(player.getY() + 48.0D, player.serverLevel().getMaxBuildHeight() - 6.0D);
        if (y < player.getY() + 8.0D) y = player.getY() + 8.0D;
        double phase = player.tickCount * 0.045D;

        // Cinq segments de faille, légèrement ondulés, sur environ 190 blocs.
        for (int i = -2; i <= 2; i++) {
            double offset = i * 38.0D;
            double x = player.getX() + rightX * offset;
            double z = player.getZ() + rightZ * offset;
            double wave = Math.sin(phase + i * 1.7D) * 2.4D;
            player.connection.send(new ClientboundLevelParticlesPacket(
                    ParticleTypes.PORTAL, true, true,
                    x, y + wave, z,
                    5.0F, 0.28F, 0.7F, 0.015F, 10));
        }

        // Filaments froids sur les bords de la déchirure.
        for (int i : new int[]{-2, 0, 2}) {
            double offset = i * 38.0D;
            double x = player.getX() + rightX * offset;
            double z = player.getZ() + rightZ * offset;
            double wave = Math.sin(phase * 1.4D + i) * 1.8D;
            player.connection.send(new ClientboundLevelParticlesPacket(
                    ParticleTypes.END_ROD, true, true,
                    x, y + wave + 1.5D, z,
                    1.4F, 0.25F, 0.4F, 0.0F, 3));
        }
    }
}
