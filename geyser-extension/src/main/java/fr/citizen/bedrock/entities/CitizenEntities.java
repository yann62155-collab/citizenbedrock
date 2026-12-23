package fr.citizen.bedrock.entities;

import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.event.java.ServerSpawnEntityEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntitiesEvent;
import org.geysermc.geyser.api.extension.Extension;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Créatures des mods du serveur Citizen avec leur vrai modèle : la liste vient du serveur (entities.txt),
 * et l'identifiant de chaque créature envoyée indique laquelle afficher.
 */
public final class CitizenEntities implements Extension {
    private static final long MARK = 0xC1712E00L;
    private final List<CustomEntityDefinition> definitions = new ArrayList<>();

    @Subscribe
    public void onDefineEntities(GeyserDefineEntitiesEvent event) {
        Path list = dataFolder().resolve("entities.txt");
        List<String> ids;
        try {
            ids = Files.exists(list) ? Files.readAllLines(list, StandardCharsets.UTF_8) : List.of();
        } catch (IOException e) {
            logger().error("Liste des créatures illisible", e);
            return;
        }
        for (String id : ids) {
            id = id.trim();
            if (id.isEmpty()) {
                definitions.add(null);
                continue;
            }
            try {
                CustomEntityDefinition definition = CustomEntityDefinition.of(id);
                event.register(definition);
                definitions.add(definition);
            } catch (RuntimeException e) {
                definitions.add(null);
                logger().warning("Créature " + id + " non déclarée : " + e.getMessage());
            }
        }
        logger().info(definitions.size() + " créatures des mods déclarées pour la console.");
    }

    @Subscribe
    public void onSpawn(ServerSpawnEntityEvent event) {
        UUID uuid = event.uuid();
        if (uuid == null) return;
        long high = uuid.getMostSignificantBits();
        if ((high >>> 32) != MARK) return;
        int index = (int) (high & 0xFFFFFFFFL);
        if (index < 0 || index >= definitions.size()) return;
        CustomEntityDefinition definition = definitions.get(index);
        if (definition != null) event.definition(definition);
    }
}
