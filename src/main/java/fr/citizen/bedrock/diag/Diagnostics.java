package fr.citizen.bedrock.diag;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ce que les consoles ont rencontré depuis le démarrage du serveur (pour /citizenbedrock rapport).
 * Tout est en mémoire, compté par identifiant : aucun impact mesurable sur le jeu.
 */
public final class Diagnostics {
    /** Canaux de mods dont les données n'ont pas pu être transmises à une console. */
    public static final Map<String, AtomicInteger> DROPPED_CHANNELS = new ConcurrentHashMap<>();
    /** Entité moddée -> ce que voit la console (créature vanilla ou « cachée »). */
    public static final Map<String, String> ENTITIES = new ConcurrentHashMap<>();
    public static final Map<String, AtomicInteger> ENTITY_COUNTS = new ConcurrentHashMap<>();
    /** Menu moddé -> comment il a été affiché (coffre, menu Bedrock, non adapté). */
    public static final Map<String, String> MENUS = new ConcurrentHashMap<>();
    /** Gros paquets (octets) envoyés aux consoles. */
    public static final Map<String, Integer> BIG_PACKETS = new ConcurrentHashMap<>();
    /** Erreurs survenues pendant la conversion des paquets. */
    public static final Map<String, AtomicInteger> ERRORS = new ConcurrentHashMap<>();

    private Diagnostics() {
    }

    public static void droppedChannel(String id) {
        if (DROPPED_CHANNELS.size() < 2000 || DROPPED_CHANNELS.containsKey(id)) {
            DROPPED_CHANNELS.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
        }
    }

    public static void entity(String id, String shownAs) {
        if (ENTITIES.size() < 5000 || ENTITIES.containsKey(id)) {
            ENTITIES.put(id, shownAs);
            ENTITY_COUNTS.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
        }
    }

    public static void menu(String id, String shownAs) {
        if (MENUS.size() < 2000 || MENUS.containsKey(id)) MENUS.put(id, shownAs);
    }

    public static void bigPacket(String name, int bytes) {
        BIG_PACKETS.merge(name, bytes, Math::max);
    }

    public static void error(String what) {
        String key = what.length() > 300 ? what.substring(0, 300) : what;
        if (ERRORS.size() < 500 || ERRORS.containsKey(key)) {
            ERRORS.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
        }
    }
}
