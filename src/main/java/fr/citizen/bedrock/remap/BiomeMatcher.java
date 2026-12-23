package fr.citizen.bedrock.remap;

import fr.citizen.bedrock.CitizenBedrock;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Biomes des mods sur console : la console ne connaît que les biomes vanilla (sinon tout devient « océan » :
 * herbe, feuilles, eau et brouillard faux). Chaque biome moddé est montré comme le biome vanilla qui lui
 * ressemble le plus (même famille, climat, couleur de l'eau).
 */
public final class BiomeMatcher {
    private static Map<ResourceLocation, ResourceLocation> cache;

    private BiomeMatcher() {
    }

    public static synchronized ResourceLocation closest(ResourceLocation modded) {
        if (cache == null) cache = compute();
        return cache.getOrDefault(modded, modded);
    }

    private static Map<ResourceLocation, ResourceLocation> compute() {
        Map<ResourceLocation, ResourceLocation> out = new HashMap<>();
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return out;
        Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        Map<ResourceLocation, Holder<Biome>> vanilla = new HashMap<>();
        for (var entry : biomes.entrySet()) {
            ResourceLocation id = entry.getKey().location();
            if (id.getNamespace().equals("minecraft") && !id.getPath().equals("the_void")) {
                vanilla.put(id, biomes.getHolderOrThrow(entry.getKey()));
            }
        }
        for (var entry : biomes.entrySet()) {
            ResourceLocation id = entry.getKey().location();
            if (id.getNamespace().equals("minecraft")) continue;
            Holder<Biome> holder = biomes.getHolderOrThrow(entry.getKey());
            Set<String> tags = tags(holder);
            String group = group(tags, id);
            ResourceLocation best = null;
            double bestScore = -1e9;
            for (var v : vanilla.entrySet()) {
                Set<String> vt = tags(v.getValue());
                if (!group.equals(group(vt, v.getKey()))) continue;
                double s = score(holder.value(), tags, v.getValue().value(), vt);
                if (s > bestScore) {
                    bestScore = s;
                    best = v.getKey();
                }
            }
            if (best == null) best = ResourceLocation.withDefaultNamespace(switch (group) {
                case "nether" -> "nether_wastes";
                case "end" -> "the_end";
                default -> "plains";
            });
            out.put(id, best);
        }
        CitizenBedrock.LOGGER.info("[Citizen Bedrock] {} biomes des mods associés à un biome console.", out.size());
        return out;
    }

    private static Set<String> tags(Holder<Biome> holder) {
        Set<String> out = new HashSet<>();
        holder.tags().map(TagKey::location).forEach(t -> {
            if ((t.getNamespace().equals("minecraft") || t.getNamespace().equals("c")) && t.getPath().startsWith("is_")) {
                out.add(t.getPath());
            }
        });
        return out;
    }

    private static String group(Set<String> tags, ResourceLocation id) {
        String p = id.getPath();
        if (tags.contains("is_nether") || p.contains("nether") || p.contains("crimson") || p.contains("warped") || p.contains("basalt")
                || p.contains("soul_sand")) return "nether";
        if (tags.contains("is_end") || p.startsWith("end_") || p.equals("the_end") || p.contains("small_end") || p.contains("end_")) return "end";
        if (tags.contains("is_cave") || tags.contains("is_underground") || p.contains("cave") || p.equals("deep_dark")) return "cave";
        return "overworld";
    }

    private static double score(Biome a, Set<String> at, Biome b, Set<String> bt) {
        Set<String> union = new HashSet<>(at);
        union.addAll(bt);
        Set<String> inter = new HashSet<>(at);
        inter.retainAll(bt);
        double jaccard = union.isEmpty() ? 0 : (double) inter.size() / union.size();
        double dt = Math.abs(a.getBaseTemperature() - b.getBaseTemperature());
        double dd = Math.abs(a.getModifiedClimateSettings().downfall() - b.getModifiedClimateSettings().downfall());
        double water = colorDistance(a.getSpecialEffects().getWaterColor(), b.getSpecialEffects().getWaterColor());
        double precip = a.hasPrecipitation() == b.hasPrecipitation() ? 0 : 0.3;
        double grass = 0;
        var ga = a.getSpecialEffects().getGrassColorOverride();
        var gb = b.getSpecialEffects().getGrassColorOverride();
        if (ga.isPresent() && gb.isPresent()) grass = colorDistance(ga.get(), gb.get());
        else if (ga.isPresent() != gb.isPresent()) grass = 0.25;
        return 4 * jaccard - dt - dd - 0.6 * water - precip - 0.4 * grass;
    }

    private static double colorDistance(int c1, int c2) {
        int r = ((c1 >> 16) & 255) - ((c2 >> 16) & 255);
        int g = ((c1 >> 8) & 255) - ((c2 >> 8) & 255);
        int b = (c1 & 255) - (c2 & 255);
        return Math.sqrt(r * r + g * g + b * b) / 441.7;
    }

    static boolean isBiomeRegistry(ResourceKey<?> registry) {
        return registry.location().toString().equals("minecraft:worldgen/biome");
    }
}
