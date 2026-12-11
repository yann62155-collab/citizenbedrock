package fr.citizen.bedrock.mixin;

import fr.citizen.bedrock.BedrockSession;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import net.minecraft.network.CompressionDecoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Augmente la limite de décompression uniquement sur les canaux Bedrock. */
@Mixin(CompressionDecoder.class)
public abstract class CompressionDecoderMixin {
    private static final int CITIZENBEDROCK_BEDROCK_PACKET_LIMIT = 16 * 1024 * 1024;

    @ModifyConstant(method = "decode(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Ljava/util/List;)V",
            constant = @Constant(intValue = 8388608))
    private int citizenbedrock$bedrockDecodeLimit(int vanillaLimit, ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        return ctx.channel().attr(BedrockSession.KEY).get() != null
                ? CITIZENBEDROCK_BEDROCK_PACKET_LIMIT
                : vanillaLimit;
    }
}
