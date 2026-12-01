package fr.citizen.bedrock.forms;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;

import java.util.List;
import java.util.UUID;

/**
 * Adaptation native et honnête des événements CitizenCinematics pour Bedrock.
 *
 * Les clients Bedrock reçoivent uniquement des paquets Java standard que Geyser sait
 * traduire (titres/sous-titres). Le flux vidéo .cine (JPEG/Ogg) n'est plus exposé via
 * un site web. La lecture vidéo et la caméra cinématique complète restent réservées
 * aux clients Java tant qu'un protocole Bedrock natif compatible n'est pas disponible.
 */
public final class CinematicsBridge {
    private static final String OFFER = "fr.citizen.cinematics.network.OfferVideoPayload";
    private static final String STOP = "fr.citizen.cinematics.network.StopCinematicPayload";

    private CinematicsBridge() {
    }

    /** Traduit l'événement en affichage natif Bedrock, ou renvoie null si non concerné. */
    public static List<Packet<?>> translate(CustomPacketPayload payload, UUID playerId) {
        String type = payload.getClass().getName();
        if (type.equals(STOP)) {
            fr.citizen.bedrock.bridge.BedrockCameraBridge.reset(playerId);
            return List.of(new ClientboundClearTitlesPacket(true));
        }
        if (type.equals(OFFER)) {
            try {
                boolean play = (boolean) payload.getClass().getMethod("play").invoke(payload);
                if (!play) return List.of();
                String name = String.valueOf(payload.getClass().getMethod("name").invoke(payload));
                String title = name.replaceAll("\\.[A-Za-z0-9]{2,4}$", "").replace('_', ' ');
                return List.of(
                        new ClientboundSetTitlesAnimationPacket(20, 20 * 60 * 30, 20),
                        new ClientboundSetTitleTextPacket(Component.literal("§6§l" + title)),
                        new ClientboundSetSubtitleTextPacket(Component.literal(
                                "§eVersion Bedrock : annonce native — vidéo/caméra complète non disponible"))
                );
            } catch (ReflectiveOperationException | RuntimeException e) {
                return List.of();
            }
        }
        return null;
    }
}
