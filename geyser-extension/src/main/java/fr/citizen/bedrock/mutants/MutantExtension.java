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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class MutantExtension implements Extension {
    private static final Map<String, String> DEFAULT_ENTITIES = Map.of(
        "mutantmonsters:mutant_zombie", "citizen:mutant_zombie",
        "mutantmonsters:mutant_skeleton", "citizen:mutant_skeleton",
        "mutantmonsters:mutant_creeper", "citizen:mutant_creeper",
        "mutantmonsters:mutant_enderman", "citizen:mutant_enderman",
        "mutantmonsters:mutant_snow_golem", "citizen:mutant_snow_golem",
        "mutantmonsters:spider_pig", "citizen:spider_pig"
    );

    private final Map<String, String> entityMappings = new LinkedHashMap<>();
    private final Map<String, CustomEntityDefinition> definitions = new ConcurrentHashMap<>();
    private final Set<String> detectedMods = ConcurrentHashMap.newKeySet();
    private final Set<String> detectedEntities = ConcurrentHashMap.newKeySet();
    private boolean compatibilityLoaded;

    private void ensureCompatibilityLoaded() {
        if (compatibilityLoaded) return;
        entityMappings.putAll(DEFAULT_ENTITIES);
        loadCompatibilityRules();
        compatibilityLoaded = true;
    }

    private void loadCompatibilityRules() {
        Path config = dataFolder().resolve("compatibility.properties");
        try {
            Files.createDirectories(dataFolder());
            if (!Files.exists(config)) {
                String sample = "# One Java entity ID = one Bedrock custom entity ID\n"
                    + "# The Bedrock ID must exist in a resource pack installed by Geyser.\n"
                    + "mutantmonsters:mutant_zombie=citizen:mutant_zombie\n";
                Files.writeString(config, sample);
            }
            Properties properties = new Properties();
            try (var reader = Files.newBufferedReader(config)) {
                properties.load(reader);
            }
            for (String javaId : properties.stringPropertyNames()) {
                String bedrockId = properties.getProperty(javaId, "").trim();
                if (!javaId.isBlank() && bedrockId.contains(":")) {
                    entityMappings.put(javaId.trim(), bedrockId);
                }
            }
            logger().info("Loaded " + entityMappings.size() + " Java-to-Bedrock entity compatibility rules.");
        } catch (IOException e) {
            logger().error("Unable to load compatibility.properties; built-in rules remain active.", e);
        }
    }

    @Subscribe
    public void defineEntities(GeyserDefineEntitiesEvent event) {
        ensureCompatibilityLoaded();
        entityMappings.values().stream().distinct().forEach(id -> {
            CustomEntityDefinition definition = CustomEntityDefinition.of(Identifier.of(id));
            definitions.put(id, definition);
            event.register(definition);
        });
        logger().info("Registered " + definitions.size() + " custom Bedrock entity definitions.");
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
            logger().warning("citizen-mutants.mcpack missing; custom models will not render.");
        }
    }

    @Subscribe
    public void mapSpawn(ServerSpawnEntityEvent event) {
        String javaId = event.entityType().identifier().toString();
        String bedrockId = entityMappings.get(javaId);
        if (bedrockId != null) {
            CustomEntityDefinition definition = definitions.get(bedrockId);
            if (definition != null) {
                event.definition(definition);
            }
            return;
        }
        detectUnmappedEntity(javaId);
    }

    private void detectUnmappedEntity(String javaId) {
        if (javaId == null || !javaId.contains(":")) return;
        String namespace = javaId.substring(0, javaId.indexOf(':'));
        if ("minecraft".equals(namespace)) return;

        boolean newMod = detectedMods.add(namespace);
        boolean newEntity = detectedEntities.add(javaId);
        if (newMod || newEntity) {
            writeDetectionReport();
        }
        if (newMod) {
            logger().warning("Detected mod namespace '" + namespace
                + "'. No Bedrock model mapping exists yet; entity IDs are being recorded.");
        }
    }

    private synchronized void writeDetectionReport() {
        Path report = dataFolder().resolve("detected-mod-entities.txt");
        StringBuilder output = new StringBuilder();
        output.append("CitizenBedrock - detected modded entities\n")
            .append("=========================================\n")
            .append("These entities were seen by Geyser but have no compatibility rule.\n")
            .append("Add Java-ID=Bedrock-custom-ID entries to compatibility.properties,\n")
            .append("and provide matching Bedrock geometry, texture and client entity files.\n\n");
        detectedEntities.stream().sorted().forEach(id -> output.append(id).append('\n'));
        try {
            Files.createDirectories(dataFolder());
            Files.writeString(report, output.toString());
        } catch (IOException e) {
            logger().error("Unable to write detected-mod-entities.txt", e);
        }
    }
}
