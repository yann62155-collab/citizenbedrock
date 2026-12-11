package fr.citizen.bedrock.mixin;

import fr.citizen.bedrock.BedrockContext;
import fr.citizen.bedrock.BedrockSession;
import fr.citizen.bedrock.CitizenBedrock;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Active les conversions pour les consoles et mesure les paquets réellement encodés.
 * Le diagnostic est volontairement passif : aucun paquet n\x27est supprimé ou modifié.
 */
@Mixin(PacketEncoder.class)
public abstract class PacketEncoderMixin {
    @Unique
    private static final int CITIZENBEDROCK_LARGE_PACKET_THRESHOLD = 1024 * 1024;

    // Rehausse le plafond uniquement pour les connexions Bedrock relayées par Geyser.
    @Unique
    private static final int CITIZENBEDROCK_BEDROCK_PACKET_LIMIT = 16 * 1024 * 1024;

    @Unique
    private static final ThreadLocal<Integer> CITIZENBEDROCK_PACKET_START = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<BedrockSession> CITIZENBEDROCK_PACKET_SESSION = new ThreadLocal<>();

    @Unique
    private static final Set<String> CITIZENBEDROCK_REPORTED_PACKETS = ConcurrentHashMap.newKeySet();

    @ModifyConstant(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V", constant = @Constant(intValue = 8388608))
    private int citizenbedrock$bedrockPacketLimit(int vanillaLimit) {
        return CITIZENBEDROCK_PACKET_SESSION.get() != null
                ? CITIZENBEDROCK_BEDROCK_PACKET_LIMIT
                : vanillaLimit;
    }

    @Inject(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V",
            at = @At("HEAD"))
    private void citizenbedrock$begin(ChannelHandlerContext ctx, Packet<?> packet, ByteBuf out, CallbackInfo ci) {
        BedrockSession session = BedrockContext.ANY
                ? ctx.channel().attr(BedrockSession.KEY).get()
                : null;
        CITIZENBEDROCK_PACKET_SESSION.set(session);
        CITIZENBEDROCK_PACKET_START.set(out.writerIndex());

        if (session != null) {
            BedrockContext.set(session);
        }
    }

    @Inject(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V",
            at = @At("RETURN"))
    private void citizenbedrock$end(ChannelHandlerContext ctx, Packet<?> packet, ByteBuf out, CallbackInfo ci) {
        try {
            BedrockSession session = CITIZENBEDROCK_PACKET_SESSION.get();
            Integer start = CITIZENBEDROCK_PACKET_START.get();
            if (session != null && start != null) {
                int encodedBytes = out.writerIndex() - start;
                if (encodedBytes >= CITIZENBEDROCK_LARGE_PACKET_THRESHOLD) {
                    String packetName = packet.getClass().getName();
                    if (CITIZENBEDROCK_REPORTED_PACKETS.add(packetName)) {
                        CitizenBedrock.LOGGER.warn(
                                "[CitizenBedrock] Gros paquet envoyé à une session Bedrock : {} ({} octets). "
                                        + "Diagnostic uniquement, paquet conservé.",
                                packetName, encodedBytes);
                    }
                }
            }
        } finally {
            CITIZENBEDROCK_PACKET_START.remove();
            CITIZENBEDROCK_PACKET_SESSION.remove();
            BedrockContext.set(null);
        }
    }
}
