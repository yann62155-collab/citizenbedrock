package fr.citizen.bedrock.remap;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.citizen.bedrock.CitizenBedrock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Inventaire non intrusif des types de machines / block entities moddées.
 * Ne prétend pas rendre leurs interfaces compatibles : les adaptateurs doivent
 * valider les interactions réelles avant toute action sur l'inventaire.
 */
public final class ModMachineScanner {
    private static final Set<String> MACHINE_HINTS = Set.of(
            "machine", "press", "mixer", "mill", "crusher", "furnace", "smelter",
            "basin", "depot", "saw", "drill", "mechanical", "boiler", "tank",
            "generator", "assembler", "workbench", "crafter", "brew", "centrifuge");

    private ModMachineScanner() {}

    public static void scan() {
        JsonArray machines = new JsonArray();
        JsonArray otherBlockEntities = new JsonArray();
        for (var type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
            if (id == null || "minecraft".equals(id.getNamespace())) continue;
            JsonObject entry = new JsonObject();
            entry.addProperty("id", id.toString());
            entry.addProperty("mod", id.getNamespace());
            entry.addProperty("adapter", "not_implemented");
            String name = id.getPath();
            boolean likelyMachine = MACHINE_HINTS.stream().anyMatch(name::contains);
            (likelyMachine ? machines : otherBlockEntities).add(entry);
        }
        JsonObject report = new JsonObject();
        report.addProperty("schemaVersion", 1);
        report.addProperty("note", "Detection only: no machine actions or Bedrock UI are implemented by this scanner.");
        report.add("candidateMachines", machines);
        report.add("otherModdedBlockEntities", otherBlockEntities);
        try {
            Path dir = FMLPaths.CONFIGDIR.get().resolve("citizenbedrock");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("detected-machines.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] Inventaire machines : {} candidates, {} autres block entities moddées.",
                    machines.size(), otherBlockEntities.size());
        } catch (Exception ex) {
            CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Impossible d'écrire detected-machines.json", ex);
        }
    }
}
