package fr.citizen.bedrock.mixin;

import fr.citizen.bedrock.BedrockSession;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.CompressionEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Augmente la limite de compression uniquement sur les canaux Bedrock. */
@Mixin(CompressionEncoder.class)
public abstract class CompressionEncoderMixin {
    private static final int CITIZENBEDROCK_BEDROCK_PACKET_LIMIT = 16 * 1024 * 1024;

    @ModifyConstant(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Lio/netty/buffer/ByteBuf;)V",
            constant = @Constant(intValue = 8388608))
    private int citizenbedrock$bedrockEncodeLimit(int vanillaLimit, ChannelHandlerContext ctx, ByteBuf in, ByteBuf out) {
        return ctx.channel().attr(BedrockSession.KEY).get() != null
                ? CITIZENBEDROCK_BEDROCK_PACKET_LIMIT
                : vanillaLimit;
    }
}
