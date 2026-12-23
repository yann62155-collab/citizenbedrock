package fr.citizen.bedrock.forms;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Citizen Alchemy sur console : l'écran du grimoire (fabrication, laboratoire, recherche, commandes)
 * refait en menus Bedrock à partir des mêmes données que le serveur envoie aux joueurs PC.
 */
public final class AlchemyBridge {
    private static final Map<UUID, JsonObject> LAST = new ConcurrentHashMap<>();
    private static final Map<UUID, String> TAB = new ConcurrentHashMap<>();
    private static final String TITLE = "Alchimie";

    private AlchemyBridge() {
    }

    public static void forget(UUID player) {
        LAST.remove(player);
        TAB.remove(player);
    }

    /** Vue reçue pour un joueur console : on affiche le menu qui correspond. */
    public static void onView(ServerPlayer player, String json) {
        JsonObject v;
        try {
            v = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        LAST.put(player.getUUID(), v);
        String tab = v.has("ouvrir") ? str(v, "ouvrir") : TAB.getOrDefault(player.getUUID(), "accueil");
        TAB.put(player.getUUID(), tab);
        player.server.execute(() -> show(player, tab));
    }

    private static void show(ServerPlayer p, String tab) {
        JsonObject v = LAST.get(p.getUUID());
        if (v == null) return;
        boolean pot = bool(v, "potionniste");
        switch (pot ? tab : "contrats") {
            case "fabrication" -> fabrication(p, v);
            case "laboratoire" -> laboratoire(p, v);
            case "recherche" -> recherche(p, v);
            case "contrats" -> commandes(p, v);
            default -> accueil(p, v);
        }
    }

    private static String header(JsonObject v) {
        StringBuilder sb = new StringBuilder();
        if (v.has("message")) sb.append(bool(v, "ok") ? "§a" : "§c").append(str(v, "message")).append("§r\n\n");
        if (bool(v, "potionniste")) {
            sb.append("§6").append(str(v, "rangNom")).append("§r — ").append(num(v, "xp")).append(" XP");
            if (v.has("xpSuivant")) sb.append(" §7(").append(str(v, "suivantNom")).append(" à ").append(num(v, "xpSuivant")).append(")");
            sb.append("§r\n");
        }
        long solde = (long) num(v, "solde");
        if (solde >= 0) sb.append("Solde : §e").append(solde).append(" écus§r\n");
        return sb.toString();
    }

    private static void go(ServerPlayer p, String tab) {
        TAB.put(p.getUUID(), tab);
        show(p, tab);
    }

    // ------------------------------------------------------------------ accueil

    private static void accueil(ServerPlayer p, JsonObject v) {
        List<Runnable> actions = new ArrayList<>();
        BedrockForms.Simple f = BedrockForms.simple(TITLE, header(v));
        f.button("Fabriquer une potion");
        actions.add(() -> go(p, "fabrication"));
        int prets = 0;
        for (JsonElement e : arr(v, "labo")) {
            JsonObject s = e.getAsJsonObject();
            if (s.has("recette") && bool(s, "mien") && num(s, "reste") <= 0) prets++;
        }
        f.button("Laboratoire" + (prets > 0 ? "\n§2" + prets + " préparation(s) prête(s)" : ""));
        actions.add(() -> go(p, "laboratoire"));
        f.button("Recherche");
        actions.add(() -> go(p, "recherche"));
        f.button("Grimoire des ingrédients");
        actions.add(() -> ingredients(p, v));
        f.button("Commandes");
        actions.add(() -> go(p, "contrats"));
        f.button("Statistiques");
        actions.add(() -> stats(p, v));
        f.onClick(i -> actions.get(i).run()).send(p);
    }

    // ------------------------------------------------------------------ fabrication

    private static void fabrication(ServerPlayer p, JsonObject v) {
        List<JsonObject> list = new ArrayList<>();
        BedrockForms.Simple f = BedrockForms.simple(TITLE + " — Fabrication", header(v) + "Choisis une recette connue.");
        for (JsonElement e : arr(v, "recettes")) {
            JsonObject r = e.getAsJsonObject();
            if (!bool(r, "connue")) continue;
            String bloque = str(r, "bloque");
            f.button(str(r, "nom") + "\n" + (bloque.isEmpty() ? "§2Prête à fabriquer" : "§c" + bloque));
            list.add(r);
        }
        f.button("« Retour");
        f.onClick(i -> {
            if (i >= list.size()) go(p, "accueil");
            else recette(p, v, list.get(i));
        }).send(p);
    }

    private static void recette(ServerPlayer p, JsonObject v, JsonObject r) {
        StringBuilder info = new StringBuilder("§l").append(str(r, "nom")).append("§r\n").append(str(r, "description")).append("\n\n");
        info.append("Ingrédients :\n");
        for (JsonElement e : arr(r, "ingredients")) {
            JsonObject i = e.getAsJsonObject();
            int n = (int) num(i, "n"), a = (int) num(i, "a");
            info.append(a >= n ? "§a" : "§c").append(" • ").append(nomItem(v, str(i, "item"))).append(" : ").append(a).append("/").append(n).append("§r\n");
        }
        info.append("\nÉquipement : ").append(str(r, "station")).append("\nDurée : ").append((int) num(r, "secondes")).append(" s");
        JsonArray effets = arr(r, "effets");
        if (!effets.isEmpty()) {
            info.append("\nEffets : ");
            for (int i = 0; i < effets.size(); i++) info.append(i > 0 ? ", " : "").append(effets.get(i).getAsString());
        }
        JsonArray ch = arr(r, "chances");
        if (ch.size() == 4) info.append("\nQualité : ").append(ch.get(0).getAsInt()).append("% médiocre, ").append(ch.get(1).getAsInt())
                .append("% normale, ").append(ch.get(2).getAsInt()).append("% supérieure, ").append(ch.get(3).getAsInt()).append("% légendaire");
        String bloque = str(r, "bloque");
        if (!bloque.isEmpty()) {
            BedrockForms.simple(TITLE, info + "\n\n§c" + bloque).button("« Retour").onClick(i -> go(p, "fabrication")).send(p);
            return;
        }
        List<String> variantes = new ArrayList<>(List.of(""));
        List<String> noms = new ArrayList<>(List.of("Simple"));
        for (JsonElement e : arr(r, "variantes")) {
            variantes.add(e.getAsString());
            noms.add("forte".equals(e.getAsString()) ? "Concentrée" : "longue".equals(e.getAsString()) ? "Prolongée" : e.getAsString());
        }
        int lotMax = Math.max(1, (int) num(v, "lotMax"));
        List<String> lots = new ArrayList<>();
        for (int i = 1; i <= lotMax; i++) lots.add(String.valueOf(i));
        BedrockForms.custom(TITLE + " — " + str(r, "nom"))
                .dropdown(info + "\n\nVariante", noms, 0)
                .dropdown("Nombre de fioles", lots, 0)
                .toggle("Utiliser mes meilleurs ingrédients", false)
                .onSubmit(vals -> {
                    JsonObject a = new JsonObject();
                    a.addProperty("id", str(r, "id"));
                    a.addProperty("variante", variantes.get(Math.max(0, Math.min(variantes.size() - 1, idx(vals, 0)))));
                    a.addProperty("lot", idx(vals, 1) + 1);
                    a.addProperty("meilleurs", vals.size() > 2 && "true".equals(vals.get(2)));
                    TAB.put(p.getUUID(), "laboratoire");
                    send(p, "fabriquer", a);
                })
                .onClose(() -> go(p, "fabrication"))
                .send(p);
    }

    // ------------------------------------------------------------------ laboratoire

    private static void laboratoire(ServerPlayer p, JsonObject v) {
        List<JsonObject> list = new ArrayList<>();
        BedrockForms.Simple f = BedrockForms.simple(TITLE + " — Laboratoire", header(v) + "Ton équipement à proximité.");
        for (JsonElement e : arr(v, "labo")) {
            JsonObject s = e.getAsJsonObject();
            String etat;
            if (!s.has("recette")) etat = "§7Libre";
            else if (num(s, "reste") <= 0) etat = bool(s, "mien") ? "§2" + str(s, "recette") + " — prête, touche pour récupérer" : "§6" + str(s, "recette") + " — prête (" + str(s, "par") + ")";
            else etat = "§e" + str(s, "recette") + " — " + (int) Math.ceil(num(s, "reste") / 20.0) + " s";
            f.button(str(s, "nom") + " niv. " + (int) num(s, "niveau") + "\n" + etat);
            list.add(s);
        }
        if (list.isEmpty()) f.button("§7Aucun équipement à côté de toi");
        f.button("« Retour");
        f.onClick(i -> {
            if (i < list.size()) {
                JsonObject s = list.get(i);
                if (s.has("recette") && bool(s, "mien") && num(s, "reste") <= 0) {
                    JsonObject a = new JsonObject();
                    a.addProperty("x", (int) num(s, "x"));
                    a.addProperty("y", (int) num(s, "y"));
                    a.addProperty("z", (int) num(s, "z"));
                    send(p, "recuperer", a);
                    return;
                }
                if (s.has("recette")) {
                    send(p, "voir", new JsonObject()); // rafraîchit le temps restant
                    return;
                }
            }
            go(p, "accueil");
        }).send(p);
    }

    // ------------------------------------------------------------------ recherche

    private static void recherche(ServerPlayer p, JsonObject v) {
        JsonObject re = v.has("recherche") ? v.getAsJsonObject("recherche") : new JsonObject();
        StringBuilder sb = new StringBuilder(header(v));
        sb.append(bool(re, "table") ? "§aTable de recherche à proximité§r\n" : "§cAucune table de recherche à côté§r\n");
        if (num(re, "attente") > 0) sb.append("Prochaine expérience dans ").append((int) num(re, "attente")).append(" s\n");
        sb.append("Notes de recherche : ").append((int) num(re, "notes")).append(" (").append((int) num(re, "notesVariante")).append(" par variante)\n");
        sb.append("Essais déjà faits : ").append((int) num(re, "essais"));
        BedrockForms.simple(TITLE + " — Recherche", sb.toString())
                .button("Expérimenter\n§8mélanger des ingrédients")
                .button("Étudier une variante\n§8concentrée ou prolongée")
                .button("« Retour")
                .onClick(i -> {
                    if (i == 0) experimenter(p, v, re);
                    else if (i == 1) variantes(p, v);
                    else go(p, "accueil");
                }).send(p);
    }

    private static void experimenter(ServerPlayer p, JsonObject v, JsonObject re) {
        List<String> ids = new ArrayList<>(List.of(""));
        List<String> noms = new ArrayList<>(List.of("(aucun)"));
        for (JsonElement e : arr(re, "disponibles")) {
            ids.add(e.getAsString());
            noms.add(nomItem(v, e.getAsString()));
        }
        BedrockForms.Custom f = BedrockForms.custom(TITLE + " — Expérience");
        for (int i = 1; i <= 4; i++) f.dropdown((i == 1 ? "Choisis les ingrédients à mélanger (pris dans ton inventaire).\n\n" : "") + "Ingrédient " + i, noms, 0);
        f.onSubmit(vals -> {
            JsonArray items = new JsonArray();
            for (int i = 0; i < 4; i++) {
                int k = idx(vals, i);
                if (k > 0 && k < ids.size() && !contains(items, ids.get(k))) items.add(ids.get(k));
            }
            JsonObject a = new JsonObject();
            a.add("items", items);
            send(p, "experimenter", a);
        }).onClose(() -> go(p, "recherche")).send(p);
    }

    private static void variantes(ServerPlayer p, JsonObject v) {
        List<String[]> choix = new ArrayList<>();
        BedrockForms.Simple f = BedrockForms.simple(TITLE + " — Variantes", "Une variante coûte des notes de recherche.");
        for (JsonElement e : arr(v, "recettes")) {
            JsonObject r = e.getAsJsonObject();
            if (!bool(r, "connue") || !bool(r, "variantesPossibles")) continue;
            List<String> deja = new ArrayList<>();
            arr(r, "variantes").forEach(x -> deja.add(x.getAsString()));
            for (String var : List.of("forte", "longue")) {
                if (deja.contains(var)) continue;
                f.button(str(r, "nom") + "\n" + ("forte".equals(var) ? "version concentrée" : "version prolongée"));
                choix.add(new String[]{str(r, "id"), var});
            }
        }
        f.button("« Retour");
        f.onClick(i -> {
            if (i >= choix.size()) {
                go(p, "recherche");
                return;
            }
            JsonObject a = new JsonObject();
            a.addProperty("id", choix.get(i)[0]);
            a.addProperty("variante", choix.get(i)[1]);
            send(p, "etudier", a);
        }).send(p);
    }

    // ------------------------------------------------------------------ grimoire et stats

    private static void ingredients(ServerPlayer p, JsonObject v) {
        List<JsonObject> list = new ArrayList<>();
        BedrockForms.Simple f = BedrockForms.simple(TITLE + " — Grimoire", "Les ingrédients de l'alchimie.");
        for (JsonElement e : arr(v, "ingredients")) {
            JsonObject i = e.getAsJsonObject();
            f.button(str(i, "nom") + "\n§8tu en as " + (int) num(i, "a"));
            list.add(i);
        }
        f.button("« Retour");
        f.onClick(k -> {
            if (k >= list.size()) {
                go(p, "accueil");
                return;
            }
            JsonObject i = list.get(k);
            StringBuilder sb = new StringBuilder("§l").append(str(i, "nom")).append("§r\n").append(str(i, "description")).append("\n\n");
            if (!str(i, "lieux").isEmpty()) sb.append("Où le trouver : ").append(str(i, "lieux")).append("\n");
            if (!str(i, "utilisation").isEmpty()) sb.append("Utilisation : ").append(str(i, "utilisation")).append("\n");
            if (!str(i, "bienfait").isEmpty()) sb.append("Bienfait : ").append(str(i, "bienfait")).append("\n");
            sb.append("Valeur : ").append((int) num(i, "valeur")).append(" écus\n");
            JsonArray r = arr(i, "recettes");
            if (!r.isEmpty()) {
                sb.append("Recettes connues : ");
                for (int x = 0; x < r.size(); x++) sb.append(x > 0 ? ", " : "").append(r.get(x).getAsString());
                sb.append("\n");
            }
            if (num(i, "inconnues") > 0) sb.append("§7+ ").append((int) num(i, "inconnues")).append(" recette(s) encore inconnue(s)");
            BedrockForms.simple(TITLE + " — " + str(i, "nom"), sb.toString()).button("« Retour").onClick(x -> ingredients(p, v)).send(p);
        }).send(p);
    }

    private static void stats(ServerPlayer p, JsonObject v) {
        StringBuilder sb = new StringBuilder(header(v));
        if (v.has("stats")) {
            for (Map.Entry<String, JsonElement> e : v.getAsJsonObject("stats").entrySet()) {
                sb.append(e.getKey()).append(" : §e").append(e.getValue().getAsString()).append("§r\n");
            }
        }
        BedrockForms.simple(TITLE + " — Statistiques", sb.toString()).button("« Retour").onClick(i -> go(p, "accueil")).send(p);
    }

    // ------------------------------------------------------------------ commandes

    private static void commandes(ServerPlayer p, JsonObject v) {
        boolean pot = bool(v, "potionniste");
        List<Runnable> actions = new ArrayList<>();
        StringBuilder sb = new StringBuilder(header(v));
        JsonObject boite = v.has("boite") ? v.getAsJsonObject("boite") : new JsonObject();
        BedrockForms.Simple f = BedrockForms.simple(TITLE + " — Commandes", sb.toString());
        if (bool(v, "contrats")) {
            f.button("Passer une commande\n§8demander des potions aux potionnistes");
            actions.add(() -> nouvelleCommande(p, v));
        }
        if (num(boite, "ecus") > 0 || num(boite, "fioles") > 0) {
            f.button("Retirer ma boîte\n§2" + (int) num(boite, "ecus") + " écus, " + (int) num(boite, "fioles") + " fiole(s)");
            actions.add(() -> send(p, "boite", new JsonObject()));
        }
        for (JsonElement e : arr(v, "commandes")) {
            JsonObject c = e.getAsJsonObject();
            String action = str(c, "action");
            String verbe = switch (action) {
                case "annuler" -> "§ctoucher pour annuler";
                case "accepter" -> "§2toucher pour accepter";
                case "livrer" -> "§2toucher pour livrer";
                default -> "§7" + str(c, "statut");
            };
            f.button("n°" + (int) num(c, "id") + " " + str(c, "potion") + " ×" + (int) num(c, "livre") + "/" + (int) num(c, "quantite")
                    + " (" + str(c, "qualite") + ")\n" + (long) num(c, "recompense") + " écus — " + str(c, "de") + " — " + verbe);
            actions.add(() -> commande(p, v, c));
        }
        f.button("« Retour");
        actions.add(() -> {
            if (pot) go(p, "accueil");
        });
        f.onClick(i -> actions.get(i).run()).send(p);
    }

    private static void commande(ServerPlayer p, JsonObject v, JsonObject c) {
        String action = str(c, "action");
        StringBuilder sb = new StringBuilder();
        sb.append("Commande n°").append((int) num(c, "id")).append(" de ").append(str(c, "de")).append("\n");
        sb.append(str(c, "potion")).append(" : ").append((int) num(c, "livre")).append("/").append((int) num(c, "quantite"))
                .append(", qualité ").append(str(c, "qualite")).append(" minimum\n");
        sb.append("Récompense : ").append((long) num(c, "recompense")).append(" écus\n");
        sb.append("Statut : ").append(str(c, "statut"));
        if (!str(c, "par").isEmpty()) sb.append(" (").append(str(c, "par")).append(")");
        long reste = (long) num(c, "reste");
        if (reste > 0) sb.append("\nTemps restant : ").append(reste / 3600).append(" h ").append(reste % 3600 / 60).append(" min");
        if (action.isEmpty()) {
            BedrockForms.simple(TITLE, sb.toString()).button("« Retour").onClick(i -> go(p, "contrats")).send(p);
            return;
        }
        String label = switch (action) {
            case "annuler" -> "Annuler la commande";
            case "accepter" -> "Accepter la commande";
            default -> "Livrer les fioles";
        };
        BedrockForms.modal(TITLE, sb.toString(), label, "Retour").onAnswer(yes -> {
            if (!yes) {
                go(p, "contrats");
                return;
            }
            JsonObject a = new JsonObject();
            a.addProperty("id", (int) num(c, "id"));
            send(p, "contrat_" + action, a);
        }).send(p);
    }

    private static void nouvelleCommande(ServerPlayer p, JsonObject v) {
        List<String> ids = new ArrayList<>();
        List<String> noms = new ArrayList<>();
        for (JsonElement e : arr(v, "recettes")) {
            JsonObject r = e.getAsJsonObject();
            if (!bool(r, "potion") || (bool(r, "secrete") && !bool(r, "connue"))) continue;
            ids.add(str(r, "id"));
            noms.add(str(r, "nom"));
        }
        if (ids.isEmpty()) {
            BedrockForms.simple(TITLE, "Aucune potion ne peut être commandée.").button("« Retour").onClick(i -> go(p, "contrats")).send(p);
            return;
        }
        List<String> quantites = new ArrayList<>();
        for (int i = 1; i <= Math.max(1, (int) num(v, "quantiteMax")); i++) quantites.add(String.valueOf(i));
        List<String> jours = new ArrayList<>();
        for (int i = 1; i <= Math.max(1, (int) num(v, "joursMax")); i++) jours.add(i + " jour" + (i > 1 ? "s" : ""));
        BedrockForms.custom(TITLE + " — Nouvelle commande")
                .dropdown("Les écus de la récompense sont mis de côté jusqu'à la livraison.\n\nPotion", noms, 0)
                .dropdown("Quantité", quantites, 0)
                .dropdown("Qualité minimum", List.of("Médiocre", "Normale", "Supérieure", "Légendaire"), 1)
                .input("Récompense (écus)", "ex. 50", "")
                .dropdown("Délai", jours, Math.min(2, jours.size() - 1))
                .onSubmit(vals -> {
                    long recompense;
                    try {
                        recompense = Long.parseLong(vals.size() > 3 && vals.get(3) != null ? vals.get(3).trim() : "");
                    } catch (NumberFormatException e) {
                        recompense = -1;
                    }
                    JsonObject a = new JsonObject();
                    a.addProperty("recette", ids.get(Math.max(0, Math.min(ids.size() - 1, idx(vals, 0)))));
                    a.addProperty("quantite", idx(vals, 1) + 1);
                    a.addProperty("qualite", idx(vals, 2));
                    a.addProperty("recompense", recompense);
                    a.addProperty("jours", idx(vals, 4) + 1);
                    send(p, "contrat_creer", a);
                })
                .onClose(() -> go(p, "contrats"))
                .send(p);
    }

    // ------------------------------------------------------------------ outils

    /** Action envoyée comme le ferait l'écran du PC. */
    private static void send(ServerPlayer p, String action, JsonObject args) {
        try {
            Method m = Class.forName("fr.citizen.alchemy.server.Service").getMethod("recevoir", ServerPlayer.class, String.class, String.class);
            m.invoke(null, p, action, args.toString());
        } catch (ReflectiveOperationException | LinkageError e) {
            fr.citizen.bedrock.CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Citizen Alchemy : action {} impossible ({})", action, e.toString());
        }
    }

    private static String nomItem(JsonObject v, String id) {
        if (id == null || id.isEmpty()) return "???";
        for (JsonElement e : arr(v, "ingredients")) {
            JsonObject i = e.getAsJsonObject();
            if (id.equals(str(i, "item"))) return str(i, "nom");
        }
        try {
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id));
            return item.getDescription().getString();
        } catch (RuntimeException e) {
            return id;
        }
    }

    private static boolean contains(JsonArray a, String s) {
        for (JsonElement e : a) if (e.getAsString().equals(s)) return true;
        return false;
    }

    private static int idx(List<String> vals, int i) {
        try {
            return i < vals.size() && vals.get(i) != null ? Integer.parseInt(vals.get(i).trim()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static JsonArray arr(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static double num(JsonObject o, String k) {
        try {
            return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsDouble() : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static boolean bool(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() && o.get(k).getAsBoolean();
    }
}
