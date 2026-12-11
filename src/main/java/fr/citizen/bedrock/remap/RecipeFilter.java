package fr.citizen.bedrock.remap;

import fr.citizen.bedrock.CitizenBedrock;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Livre de recettes des consoles.
 * <p>
 * Avec Create et les autres gros mods, la liste complète des recettes dépassait 8 Mo : le paquet était refusé,
 * ce qui cassait la connexion console juste avant l'envoi de l'inventaire (« les joueurs ne voient pas leur stuff »).
 * Les consoles ne reçoivent donc que les recettes vanilla, nettoyées des objets moddés contenus dans les tags
 * (planches, laines...). Le serveur garde toutes ses recettes : fabriquer un objet moddé reste possible,
 * le résultat est calculé par le serveur dans l'établi.
 */
public final class RecipeFilter {
    /** Au-delà, on préfère ne rien envoyer plutôt que de risquer de couper la connexion. */
    private static final int MAX_RECIPES = 4000;
    private static volatile int lastKept = -1;
    private static volatile int lastTotal = -1;

    private RecipeFilter() {
    }

    public static ClientboundUpdateRecipesPacket filter(ClientboundUpdateRecipesPacket packet, RegistryAccess registries) {
        List<RecipeHolder<?>> kept = new ArrayList<>();
        for (RecipeHolder<?> holder : packet.getRecipes()) {
            RecipeHolder<?> clean = clean(holder, registries);
            if (clean != null) kept.add(clean);
            if (kept.size() >= MAX_RECIPES) break;
        }
        if (lastKept != kept.size() || lastTotal != packet.getRecipes().size()) {
            lastKept = kept.size();
            lastTotal = packet.getRecipes().size();
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] Recettes envoyées aux consoles : {} sur {} (vanilla uniquement).",
                    kept.size(), packet.getRecipes().size());
        }
        return new ClientboundUpdateRecipesPacket(kept);
    }

    public static int lastKept() {
        return lastKept;
    }

    public static int lastTotal() {
        return lastTotal;
    }

    @Nullable
    private static RecipeHolder<?> clean(RecipeHolder<?> holder, RegistryAccess registries) {
        Recipe<?> recipe = holder.value();
        if (!RemapTables.isVanilla(BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer()))) return null;
        ItemStack result;
        try {
            result = recipe.getResultItem(registries);
        } catch (RuntimeException e) {
            return null;
        }
        if (!result.isEmpty() && !ItemRemapper.isVanilla(result.getItem())) return null;
        if (recipe.isSpecial()) return holder; // recettes « spéciales » vanilla (feux d'artifice, teintures...) : pas d'ingrédients transmis

        boolean changed = false;
        NonNullList<Ingredient> cleaned = NonNullList.create();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                cleaned.add(Ingredient.EMPTY);
                continue;
            }
            ItemStack[] options;
            try {
                options = ingredient.getItems();
            } catch (RuntimeException e) {
                return null;
            }
            ItemStack[] vanilla = Arrays.stream(options).filter(s -> ItemRemapper.isVanilla(s.getItem())).toArray(ItemStack[]::new);
            if (vanilla.length == 0) return null; // ingrédient uniquement moddé : recette inutile sur console
            if (vanilla.length != options.length || !ingredient.isSimple()) {
                changed = true;
                cleaned.add(Ingredient.of(vanilla));
            } else {
                cleaned.add(ingredient);
            }
        }
        if (!changed) return holder;

        // Reconstruction avec des ingrédients purement vanilla (possible pour l'établi uniquement)
        if (recipe instanceof ShapedRecipe shaped) {
            ShapedRecipePattern pattern = new ShapedRecipePattern(shaped.getWidth(), shaped.getHeight(), cleaned, Optional.empty());
            return new RecipeHolder<>(holder.id(), new ShapedRecipe(shaped.getGroup(), shaped.category(), pattern, result, shaped.showNotification()));
        }
        if (recipe instanceof ShapelessRecipe shapeless) {
            return new RecipeHolder<>(holder.id(), new ShapelessRecipe(shapeless.getGroup(), shapeless.category(), result, cleaned));
        }
        return null;
    }
}
