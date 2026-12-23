package fr.citizen.bedrock.remap;

import fr.citizen.bedrock.CitizenBedrock;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Registres envoyés pendant la connexion (enchantements, matériaux d'ornement...).
 * <p>
 * Un enchantement de Create cite un objet moddé (create:potato_cannon). La console ne connaît que les objets
 * vanilla : Geyser refusait alors TOUT le registre des enchantements, et chaque objet enchanté (armure, épée,
 * outils) devenait impossible à afficher — « les joueurs ne voient pas leur stuff ».
 * On garde chaque entrée (les numéros ne bougent pas) mais on retire les références moddées.
 */
public final class RegistrySanitizer {
    private static final Pattern ID = Pattern.compile("#?([a-z0-9_.-]+):[a-z0-9_./-]+");

    private RegistrySanitizer() {
    }

    public static ClientboundRegistryDataPacket sanitize(ClientboundRegistryDataPacket packet) {
        String registry = packet.registry().location().toString();
        boolean changed = false;
        List<RegistrySynchronization.PackedRegistryEntry> out = new ArrayList<>(packet.entries().size());
        boolean biomes = BiomeMatcher.isBiomeRegistry(packet.registry());
        for (RegistrySynchronization.PackedRegistryEntry entry : packet.entries()) {
            Optional<Tag> data = entry.data();
            if (biomes && !entry.id().getNamespace().equals("minecraft")) {
                // biome moddé : montré comme le biome vanilla le plus proche (même numéro, nom vanilla)
                Optional<Tag> cleaned = data.map(t -> t instanceof CompoundTag c && hasModdedRef(c) ? fix(registry, c.copy()) : t);
                out.add(new RegistrySynchronization.PackedRegistryEntry(BiomeMatcher.closest(entry.id()), cleaned));
                changed = true;
                continue;
            }
            if (data.isPresent() && data.get() instanceof CompoundTag compound && hasModdedRef(compound)) {
                CompoundTag fixed = fix(registry, compound.copy());
                out.add(new RegistrySynchronization.PackedRegistryEntry(entry.id(), Optional.of(fixed)));
                fr.citizen.bedrock.diag.Diagnostics.error("Registre " + registry + " : " + entry.id() + " nettoyé pour la console");
                changed = true;
            } else {
                out.add(entry);
            }
        }
        if (!changed) return packet;
        CitizenBedrock.LOGGER.debug("[Citizen Bedrock] Registre {} nettoyé pour les consoles.", registry);
        return new ClientboundRegistryDataPacket(packet.registry(), out);
    }

    private static CompoundTag fix(String registry, CompoundTag tag) {
        switch (registry) {
            case "minecraft:enchantment" -> {
                if (hasModdedRef(tag.get("supported_items"))) tag.putString("supported_items", "#minecraft:enchantable/durability");
                if (hasModdedRef(tag.get("primary_items"))) tag.remove("primary_items");
                if (hasModdedRef(tag.get("exclusive_set"))) tag.remove("exclusive_set");
                if (hasModdedRef(tag.get("effects"))) tag.remove("effects");
            }
            case "minecraft:trim_material" -> {
                if (hasModdedRef(tag.get("ingredient"))) tag.putString("ingredient", "minecraft:iron_ingot");
            }
            case "minecraft:jukebox_song" -> {
                if (hasModdedRef(tag.get("sound_event"))) tag.putString("sound_event", "minecraft:music_disc.cat");
            }
            default -> {
            }
        }
        // Tout ce qui reste de moddé : valeurs remplacées par un équivalent vanilla neutre
        replaceRemaining(tag);
        return tag;
    }

    private static void replaceRemaining(Tag tag) {
        if (tag instanceof CompoundTag c) {
            for (String key : new ArrayList<>(c.getAllKeys())) {
                Tag v = c.get(key);
                if (v instanceof StringTag s && isModded(s.getAsString())) {
                    c.remove(key); // champ facultatif dans la plupart des cas
                } else if (v != null) {
                    replaceRemaining(v);
                }
            }
        } else if (tag instanceof ListTag list) {
            for (int i = list.size() - 1; i >= 0; i--) {
                Tag v = list.get(i);
                if (v instanceof StringTag s && isModded(s.getAsString())) list.remove(i);
                else replaceRemaining(v);
            }
        }
    }

    static boolean hasModdedRef(Tag tag) {
        if (tag == null) return false;
        if (tag instanceof StringTag s) return isModded(s.getAsString());
        if (tag instanceof CompoundTag c) {
            for (String key : c.getAllKeys()) if (hasModdedRef(c.get(key))) return true;
            return false;
        }
        if (tag instanceof ListTag list) {
            for (Tag t : list) if (hasModdedRef(t)) return true;
        }
        return false;
    }

    private static boolean isModded(String value) {
        var m = ID.matcher(value);
        return m.matches() && !"minecraft".equals(m.group(1));
    }
}
