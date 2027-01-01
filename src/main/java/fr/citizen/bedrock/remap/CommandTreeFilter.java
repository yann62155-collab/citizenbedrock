package fr.citizen.bedrock.remap;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.commands.synchronization.SuggestionProviders;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;

/**
 * Liste des commandes envoyée aux consoles.
 * Les mods ajoutent des types d'arguments que le traducteur (ViaVersion) ne sait pas lire : le paquet entier
 * était rejeté. On reconstruit l'arbre comme le fait Minecraft, en remplaçant chaque argument moddé par un
 * simple texte : la commande reste utilisable, c'est le serveur qui vérifie la saisie.
 */
public final class CommandTreeFilter {
    private CommandTreeFilter() {
    }

    public static ClientboundCommandsPacket build(ServerPlayer player) {
        CommandSourceStack source = player.createCommandSourceStack();
        Map<CommandNode<CommandSourceStack>, CommandNode<SharedSuggestionProvider>> map = new HashMap<>();
        RootCommandNode<SharedSuggestionProvider> root = new RootCommandNode<>();
        map.put(player.server.getCommands().getDispatcher().getRoot(), root);
        fill(player.server.getCommands().getDispatcher().getRoot(), root, source, map);
        return new ClientboundCommandsPacket(root);
    }

    public static boolean isVanilla(ArgumentType<?> type) {
        try {
            if (!ArgumentTypeInfos.isClassRecognized(type.getClass())) return false;
            ResourceLocation id = BuiltInRegistries.COMMAND_ARGUMENT_TYPE.getKey(ArgumentTypeInfos.byClass(type));
            if (id == null || !("minecraft".equals(id.getNamespace()) || "brigadier".equals(id.getNamespace()))) return false;
            // argument vanilla qui vise un registre moddé (ex. /map_marker de Moonlight) : refusé par les clients vanilla
            return !pointsToModdedRegistry(type);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean pointsToModdedRegistry(ArgumentType<?> type) {
        try {
            var template = ArgumentTypeInfos.unpack((ArgumentType) type);
            com.google.gson.JsonObject json = new com.google.gson.JsonObject();
            ((net.minecraft.commands.synchronization.ArgumentTypeInfo) template.type()).serializeToJson(template, json);
            for (var e : json.entrySet()) {
                if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isString()) {
                    ResourceLocation rl = ResourceLocation.tryParse(e.getValue().getAsString());
                    if (rl != null && e.getValue().getAsString().contains(":") && !"minecraft".equals(rl.getNamespace())) return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void fill(CommandNode<CommandSourceStack> from, CommandNode<SharedSuggestionProvider> to, CommandSourceStack source,
                             Map<CommandNode<CommandSourceStack>, CommandNode<SharedSuggestionProvider>> map) {
        for (CommandNode<CommandSourceStack> child : from.getChildren()) {
            boolean usable;
            try {
                usable = child.canUse(source);
            } catch (RuntimeException e) {
                usable = false;
            }
            if (!usable) continue;
            ArgumentBuilder<SharedSuggestionProvider, ?> builder;
            if (child instanceof ArgumentCommandNode<CommandSourceStack, ?> arg && !isVanilla(arg.getType())) {
                ArgumentType<?> replacement = child.getChildren().isEmpty() && child.getRedirect() == null
                        ? StringArgumentType.greedyString() : StringArgumentType.string();
                RequiredArgumentBuilder<SharedSuggestionProvider, ?> r = RequiredArgumentBuilder.argument(arg.getName(), (ArgumentType) replacement);
                r.suggests(SuggestionProviders.ASK_SERVER);
                builder = r;
                if (child.getCommand() != null) builder.executes(c -> 0);
            } else {
                builder = (ArgumentBuilder) child.createBuilder();
                builder.requires(s -> true);
                if (builder.getCommand() != null) builder.executes(c -> 0);
                if (builder instanceof RequiredArgumentBuilder r && r.getSuggestionsProvider() != null) {
                    r.suggests(SuggestionProviders.safelySwap(r.getSuggestionsProvider()));
                }
            }
            if (child.getRedirect() != null) builder.redirect(map.get(child.getRedirect()));
            CommandNode<SharedSuggestionProvider> built = builder.build();
            map.put(child, built);
            to.addChild(built);
            if (!child.getChildren().isEmpty()) fill(child, built, source, map);
        }
    }
}
