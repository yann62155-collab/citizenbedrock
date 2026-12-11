package fr.citizen.bedrock.mutants;

import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntitiesEvent;
import org.geysermc.geyser.api.event.java.ServerSpawnEntityEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineResourcePacksEvent;
import org.geysermc.geyser.api.pack.PackCodec;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.api.extension.Extension;
import org.geysermc.geyser.api.util.Identifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class MutantExtension implements Extension {
    private static final Map<String, String> ENTITIES = Map.of(
        "mutantmonsters:mutant_zombie", "citizen:mutant_zombie",
        "mutantmonsters:mutant_skeleton", "citizen:mutant_skeleton",
        "mutantmonsters:mutant_creeper", "citizen:mutant_creeper",
        "mutantmonsters:mutant_enderman", "citizen:mutant_enderman",
        "mutantmonsters:mutant_snow_golem", "citizen:mutant_snow_golem",
        "mutantmonsters:spider_pig", "citizen:spider_pig"
    );

    @Subscribe
    public void defineEntities(GeyserDefineEntitiesEvent event) {
        ENTITIES.values().forEach(id -> event.register(CustomEntityDefinition.of(Identifier.of(id))));
        logger().info("Registered " + ENTITIES.size() + " Mutant Monsters Bedrock entity definitions.");
    }

    @Subscribe
    public void registerPack(GeyserDefineResourcePacksEvent event) {
        Path pack = dataFolder().resolve("citizen-mutants.mcpack");
        if (Files.isRegularFile(pack)) {
            try {
                event.register(ResourcePack.create(PackCodec.path(pack)));
                logger().info("Registered Citizen Mutant Monsters resource pack.");
            } catch (Exception e) {
                logger().error("Unable to register Citizen Mutant Monsters pack", e);
            }
        } else {
            logger().warning("citizen-mutants.mcpack missing in extension data folder; custom models will not render.");
        }
    }

    @Subscribe
    public void mapSpawn(ServerSpawnEntityEvent event) {
        String javaId = event.entityType().identifier().toString();
        String bedrockId = ENTITIES.get(javaId);
        if (bedrockId != null) {
            event.definition(CustomEntityDefinition.of(Identifier.of(bedrockId)));
        }
    }
}
