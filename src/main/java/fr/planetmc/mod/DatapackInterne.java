package fr.planetmc.mod;

import com.google.common.collect.ImmutableMap;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.JsonOps;
import fr.planetmc.mod.mixin.BibliothequeFonctionsAccess;
import fr.planetmc.mod.mixin.GestionnaireFonctionsAccess;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerFunctionLibrary;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Remplace le datapack PlanetMC : le panneau écrit les fonctions dans config/planetmc/datapack (même arborescence
 * qu'un datapack), et le mod les charge lui-même, à chaud, dès que le fichier version.txt change.
 * Plus besoin de /reload, qui recharge toutes les recettes et fait planter les gros modpacks.
 * Les déclencheurs « advancement » (clic sur une box) et les tables de butin des box sont gérés ici en Java.
 */
public final class DatapackInterne {
    private static final Map<ResourceLocation, CommandFunction<CommandSourceStack>> MIENNES = new HashMap<>();
    private static final Map<String, LootTable> BUTINS = new HashMap<>();
    private static final List<ResourceLocation> LOAD = new ArrayList<>();
    private static String version = null;
    private static int compteur = 0;

    static Path dossier(MinecraftServer s) { return s.getServerDirectory().resolve("config").resolve("planetmc").resolve("datapack"); }

    private static String lireVersion(MinecraftServer s) {
        try { return Files.readString(dossier(s).resolve("version.txt"), StandardCharsets.UTF_8).trim(); }
        catch (Exception e) { return null; }
    }

    static void demarrage(ServerStartedEvent e) { chargerSansRisque(e.getServer()); }

    /** Un problème ici ne doit jamais faire planter le serveur : on l'écrit dans le journal et on continue. */
    private static void chargerSansRisque(MinecraftServer s) {
        try { charger(s); } catch (Throwable t) { version = lireVersion(s); PlanetMC.LOGGER.error("[PlanetMC] Chargement des fonctions du panneau impossible", t); }
    }

    static void tick(ServerTickEvent.Post e) {
        if (++compteur % 40 != 0) return;   // toutes les 2 secondes
        MinecraftServer s = e.getServer();
        if (!Objects.equals(lireVersion(s), version)) chargerSansRisque(s);
    }

    /** Après un /reload (fait à la main), Minecraft recrée sa liste de fonctions : on y remet les nôtres. */
    static void apresReload(OnDatapackSyncEvent e) {
        if (e.getPlayer() != null || MIENNES.isEmpty()) return;
        MinecraftServer s = e.getPlayerList().getServer();
        try { injecter(s, Map.of()); executerLoad(s); }
        catch (Throwable t) { PlanetMC.LOGGER.error("[PlanetMC] Fonctions du panneau non remises après /reload", t); }
    }

    /** (Re)lit les fichiers du panneau, les compile et les rend disponibles comme des fonctions de datapack. */
    static synchronized int charger(MinecraftServer s) {
        String v = lireVersion(s);
        Map<ResourceLocation, CommandFunction<CommandSourceStack>> anciennes = new HashMap<>(MIENNES);
        MIENNES.clear();
        BUTINS.clear();
        LOAD.clear();
        version = v;
        Path racine = dossier(s).resolve("data");
        if (v == null || !Files.isDirectory(racine)) { if (!anciennes.isEmpty()) injecter(s, anciennes); return 0; }
        CommandSourceStack source = s.createCommandSourceStack().withPermission(s.getFunctionCompilationLevel()).withSuppressedOutput();
        CommandDispatcher<CommandSourceStack> dispatcher = s.getCommands().getDispatcher();
        int erreurs = 0;
        try (Stream<Path> ns = Files.list(racine)) {
            for (Path dNs : ns.filter(Files::isDirectory).toList()) {
                String espace = dNs.getFileName().toString();
                Path dFn = dNs.resolve("function");
                if (Files.isDirectory(dFn)) try (Stream<Path> fs = Files.walk(dFn)) {
                    for (Path f : fs.filter(p -> p.toString().endsWith(".mcfunction")).toList()) {
                        String chemin = dFn.relativize(f).toString().replace('\\', '/');
                        ResourceLocation id = ResourceLocation.tryBuild(espace, chemin.substring(0, chemin.length() - ".mcfunction".length()));
                        if (id == null) continue;
                        try {
                            MIENNES.put(id, CommandFunction.fromLines(id, dispatcher, source, Files.readAllLines(f, StandardCharsets.UTF_8)));
                        } catch (Exception ex) {
                            erreurs++;
                            PlanetMC.LOGGER.warn("[PlanetMC] Fonction {} ignorée : {}", id, ex.getMessage());
                        }
                    }
                }
                Path dLoot = dNs.resolve("loot_table");
                if (Files.isDirectory(dLoot)) try (Stream<Path> fs = Files.list(dLoot)) {
                    RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, s.registryAccess());
                    for (Path f : fs.filter(p -> p.toString().endsWith(".json")).toList()) {
                        String nom = f.getFileName().toString().replace(".json", "");
                        try {
                            JsonElement json = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
                            LootTable.DIRECT_CODEC.parse(ops, json).resultOrPartial(err -> PlanetMC.LOGGER.warn("[PlanetMC] Butin {} : {}", nom, err))
                                .ifPresent(t -> BUTINS.put(espace + ":" + nom, t));
                        } catch (Exception ex) { PlanetMC.LOGGER.warn("[PlanetMC] Butin {} illisible : {}", nom, ex.getMessage()); }
                    }
                }
            }
            Path tag = racine.resolve("minecraft").resolve("tags").resolve("function").resolve("load.json");
            if (Files.exists(tag)) for (JsonElement e : JsonParser.parseString(Files.readString(tag, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("values")) {
                ResourceLocation id = ResourceLocation.tryParse(e.getAsString());
                if (id != null) LOAD.add(id);
            }
        } catch (Exception ex) {
            PlanetMC.LOGGER.warn("[PlanetMC] Lecture de {} impossible : {}", racine, ex.toString());
        }
        injecter(s, anciennes);
        PlanetMC.LOGGER.info("[PlanetMC] Fonctions du panneau chargées à chaud : {} fonctions, {} tables de butin, {} erreurs (version {})", MIENNES.size(), BUTINS.size(), erreurs, v);
        executerLoad(s);
        return MIENNES.size();
    }

    /** Ajoute nos fonctions à celles de Minecraft (et retire celles que l'on avait mises et qui n'existent plus). */
    private static void injecter(MinecraftServer s, Map<ResourceLocation, CommandFunction<CommandSourceStack>> anciennes) {
        ServerFunctionLibrary lib = ((GestionnaireFonctionsAccess) s.getFunctions()).planetmc$bibliotheque();
        BibliothequeFonctionsAccess acces = (BibliothequeFonctionsAccess) lib;
        Map<ResourceLocation, CommandFunction<CommandSourceStack>> tout = new HashMap<>(acces.planetmc$fonctions());
        anciennes.forEach((id, f) -> { if (tout.get(id) == f) tout.remove(id); });
        tout.putAll(MIENNES);
        acces.planetmc$setFonctions(ImmutableMap.copyOf(tout));
    }

    private static void executerLoad(MinecraftServer s) {
        for (ResourceLocation id : LOAD)
            s.getFunctions().get(id).ifPresent(f -> s.getFunctions().execute(f, s.getFunctions().getGameLoopSender()));
    }

    static boolean actif() { return version != null && !MIENNES.isEmpty(); }

    // ---- /pmc tirer <box> (exécuté par l'objet de la roulette) et /pmc recharger
    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("pmc").requires(src -> src.hasPermission(2))
            .then(Commands.literal("tirer").then(Commands.argument("box", StringArgumentType.word()).executes(ctx -> {
                Entity e = ctx.getSource().getEntity();
                String box = StringArgumentType.getString(ctx, "box");
                if (!(e instanceof Display.ItemDisplay)) return 0;
                ItemStack lot = tirer(ctx.getSource().getLevel(), e, box);
                if (lot.isEmpty()) return 0;
                e.getSlot(0).set(lot);
                return 1;
            })))
            .then(Commands.literal("recharger").executes(ctx -> {
                int n;
                try { n = charger(ctx.getSource().getServer()); }
                catch (Throwable t) { PlanetMC.LOGGER.error("[PlanetMC] Rechargement impossible", t); ctx.getSource().sendFailure(Component.literal("PlanetMC : rechargement impossible (voir le journal).")); return 0; }
                final int total = n;
                ctx.getSource().sendSuccess(() -> Component.literal("PlanetMC : " + total + " fonctions rechargées (sans /reload)."), true);
                return n;
            })));
    }

    /** Un lot au hasard dans la table de butin de la box (mêmes règles qu'une table de butin de datapack). */
    static ItemStack tirer(ServerLevel level, Entity e, String box) {
        LootTable t = BUTINS.get("planetmc:box_" + box);
        if (t == null) return ItemStack.EMPTY;
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, e.position()).withParameter(LootContextParams.THIS_ENTITY, e).create(LootContextParamSets.CHEST);
        for (ItemStack s : t.getRandomItems(params)) if (!s.isEmpty()) return s;
        return ItemStack.EMPTY;
    }

    // ---- coffres des box (entité « interaction ») : clic droit = tirage, clic gauche = lots possibles
    private static String typeBox(Entity e) {
        if (!(e instanceof Interaction)) return null;
        for (String tag : e.getTags()) if (tag.startsWith("pmc_box_") && tag.length() > 8) return tag.substring(8);
        return null;
    }

    /** Le datapack d'origine est encore chargé (serveur pas redémarré) : ses « advancements » s'en occupent déjà. */
    private static boolean gereParDatapack(MinecraftServer s, String fonction) {
        return s.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("planetmc", fonction)) != null;
    }

    private static boolean lancer(ServerPlayer p, String fonction) {
        MinecraftServer s = p.server;
        if (gereParDatapack(s, fonction.replace("ouvrir_", "clic_box_").replace("apercu_", "attaque_box_"))) return false;
        if (s.getFunctions().get(ResourceLocation.fromNamespaceAndPath("planetmc", fonction)).isEmpty()) return false;
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),
            "execute as " + p.getGameProfile().getName() + " at @s run function planetmc:" + fonction);
        return true;
    }

    static void clicDroit(PlayerInteractEvent.EntityInteract e) {
        try { clicDroit0(e); } catch (Throwable t) { PlanetMC.LOGGER.warn("[PlanetMC] Clic sur une box : {}", t.toString()); }
    }

    static void clicGauche(AttackEntityEvent e) {
        try { clicGauche0(e); } catch (Throwable t) { PlanetMC.LOGGER.warn("[PlanetMC] Clic sur une box : {}", t.toString()); }
    }

    private static void clicDroit0(PlayerInteractEvent.EntityInteract e) {
        if (e.getLevel().isClientSide() || e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p)) return;
        String t = typeBox(e.getTarget());
        if (t == null || !t.matches("[a-z0-9_]{1,24}")) return;
        if (lancer(p, "ouvrir_" + t)) { e.setCancellationResult(InteractionResult.SUCCESS); e.setCanceled(true); }
    }

    private static void clicGauche0(AttackEntityEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getEntity() instanceof ServerPlayer p)) return;
        String t = typeBox(e.getTarget());
        if (t == null || !t.matches("[a-z0-9_]{1,24}")) return;
        if (lancer(p, "apercu_" + t)) e.setCanceled(true);
    }

    private DatapackInterne() {}
}
