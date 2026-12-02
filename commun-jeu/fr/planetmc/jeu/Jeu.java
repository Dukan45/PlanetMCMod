package fr.planetmc.jeu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Le jeu PlanetMC, sans datapack : box et clés, roulette, auras, commandes (/box, /vote, /discord…), livre-menu, équipes
 * des grades et construction du spawn. Le panneau écrit seulement des données dans config/planetmc/jeu.json ; ce fichier
 * est relu dès qu'il change (pas de /reload). Code commun au mod NeoForge et aux passerelles Forge 1.20.1 et Fabric.
 */
public final class Jeu {
    public static final Logger LOG = LoggerFactory.getLogger("PlanetMC");
    static JsonObject D = new JsonObject();
    private static long lu = -1;
    private static int ticks = 0;
    static final List<String> CMDS = List.of("menu", "cosmetiques", "box", "cles", "vote", "discord", "boutique", "site", "regles", "staff", "lobby", "classement", "aide");
    /** /trigger de chaque commande (celui des cosmétiques s'appelle « cosmetique ») */
    static final List<String> TRIGGERS = List.of("menu", "box", "cles", "vote", "discord", "boutique", "site", "regles", "staff", "lobby", "classement", "aide");
    static final Map<Integer, JsonObject> AURAS = new HashMap<>();
    static final Map<String, ParticleOptions> PARTICULES = new HashMap<>();

    static Moteur M() { return Moteur.Ici.M; }
    public static boolean actif() { return D.size() > 0; }

    // ------------------------------------------------------------ menus coffre en Java (autrefois le script KubeJS du panneau)
    private static final Path SCRIPT_KJS = Path.of("kubejs", "server_scripts", "planetmc_panneau.js");
    /** Le script KubeJS du panneau était là au démarrage : c'est lui qui gère les menus jusqu'au prochain redémarrage. */
    private static Boolean scriptKjs = null;
    /** Les commandes des menus Java ont été enregistrées au démarrage. */
    private static boolean commandesMenus = false;
    static boolean scriptKjs() { if (scriptKjs == null) scriptKjs = Files.exists(SCRIPT_KJS); return scriptKjs; }
    /** Menus, kits, modération et économie gérés ici (et plus par KubeJS). */
    public static boolean menusJava() { return actif() && !scriptKjs() && D.has("menus") && D.get("menus").isJsonObject(); }
    /** Menus en coffre plutôt qu'en livre ou dans le chat (serveurs qui avaient KubeJS, ou sans livre-menu). */
    static boolean coffres() { return menusJava() && (kubejs() || txt(D, "livre").isEmpty()); }
    /** Données des menus (kits, grades, box…) pour le mod PlanetMC ; vide si les menus ne sont pas en Java. */
    public static JsonObject menus() { return menusJava() ? obj(D, "menus") : new JsonObject(); }
    public static long kitReste(ServerPlayer p, JsonObject kit) { return Menus.kitReste(p, kit); }

    // ------------------------------------------------------------ tâches différées (en ticks)
    private static final List<Object[]> PLUS_TARD = new ArrayList<>();
    static void plusTard(int t, Runnable r) { PLUS_TARD.add(new Object[] { ticks + Math.max(1, t), r }); }
    private static void taches() {
        if (PLUS_TARD.isEmpty()) return;
        List<Object[]> l = new ArrayList<>();
        PLUS_TARD.removeIf(x -> { if ((int) x[0] <= ticks) { l.add(x); return true; } return false; });
        for (Object[] x : l) try { ((Runnable) x[1]).run(); } catch (Exception e) { LOG.warn("[PlanetMC] Tâche différée : {}", e.toString()); }
    }

    // ------------------------------------------------------------ données
    static JsonObject obj(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : new JsonObject(); }
    static JsonArray arr(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray(); }
    static String txt(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }
    static boolean oui(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsBoolean(); }
    static double nb(JsonObject o, String k, double def) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsDouble() : def; }

    static Path fichier(MinecraftServer s) { return M().dossierServeur(s).resolve("config").resolve("planetmc").resolve("jeu.json"); }

    static void lire(MinecraftServer s, boolean force) {
        Path f = fichier(s);
        try {
            if (!Files.exists(f)) { if (actif()) { D = new JsonObject(); lu = -1; LOG.info("[PlanetMC] jeu.json retiré : jeu PlanetMC en pause"); } return; }
            long t = Files.getLastModifiedTime(f).toMillis();
            if (t == lu && !force) return;
            JsonObject n = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            boolean premier = !actif();
            D = n;
            lu = t;
            preparer(s, premier);
            LOG.info("[PlanetMC] Données du jeu chargées (sans datapack ni /reload) : {} box, {} auras", arr(D, "boxes").size(), arr(D, "auras").size());
        } catch (Exception e) {
            LOG.warn("[PlanetMC] Lecture de {} impossible : {}", f, e.toString());
        }
    }

    public static JsonObject box(String id) {
        for (JsonElement e : arr(D, "boxes")) if (txt(e.getAsJsonObject(), "id").equals(id)) return e.getAsJsonObject();
        return null;
    }

    static ParticleOptions particule(MinecraftServer s, String spec) {
        if (spec == null || spec.isEmpty()) return null;
        return PARTICULES.computeIfAbsent(spec, k -> {
            try { return M().particule(s, k); } catch (Exception e) { LOG.warn("[PlanetMC] Particule « {} » inconnue : {}", k, e.getMessage()); return null; }
        });
    }

    /** Objectifs, équipes des grades et nettoyage, à chaque chargement des données. */
    private static void preparer(MinecraftServer s, boolean premier) {
        AURAS.clear();
        PARTICULES.clear();
        for (JsonElement e : arr(D, "auras")) AURAS.put((int) nb(e.getAsJsonObject(), "score", -1), e.getAsJsonObject());
        Moteur m = M();
        m.objectif(s, "ouvrir", "trigger");
        m.objectif(s, "cosmetique", "trigger");
        for (String t : TRIGGERS) m.objectif(s, t, "trigger");
        m.objectif(s, "pmc_aura", "dummy");
        if (!txt(D, "livre").isEmpty()) {
            m.objectif(s, "pmc_livre_u", "minecraft.used:minecraft.written_book");
            m.objectif(s, "pmc_quit", "minecraft.custom:minecraft.leave_game");
            m.objectif(s, "pmc_mort", "deathCount");
            m.objectif(s, "pmc_cle_tot", "dummy");
            for (JsonElement e : arr(D, "boxes")) m.objectif(s, "pmc_cle_" + txt(e.getAsJsonObject(), "id"), "dummy");
            if (oui(D, "livreFormats")) for (int n = 0; n < arr(D, "auras").size(); n++) m.objectif(s, "pmc_av_" + n, "dummy");
        }
        Scoreboard sb = s.getScoreboard();
        for (JsonElement e : arr(D, "teams")) {
            JsonObject t = e.getAsJsonObject();
            String nom = "pmc_" + txt(t, "id");
            PlayerTeam eq = sb.getPlayerTeam(nom);
            if (eq == null) eq = sb.addPlayerTeam(nom);
            try { eq.setPlayerPrefix(m.texte(s, txt(t, "prefixe"))); } catch (Exception ex) { LOG.warn("[PlanetMC] Préfixe du grade {} : {}", nom, ex.getMessage()); }
        }
        Livre.oublier();
        if (premier) Boxes.demarrage(s);
    }

    // ------------------------------------------------------------ boucle
    public static void tick(MinecraftServer s) {
        ticks++;
        if (ticks % 40 == 1) lire(s, false);
        if (!actif()) return;
        taches();
        if (menusJava() && ticks % 20 == 0) {
            try {
                if (!commandesMenus && ticks % 1200 == 20) LOG.warn("[PlanetMC] Menus Java prêts : leurs commandes seront actives au prochain redémarrage du serveur.");
                if (ticks == 20 || ticks % 6000 == 0) Moderation.stockage(s);
                Moderation.boucle(s);
                if (Economie.actif()) { Economie.boucle(s); if (ticks % 100 == 0) Economie.scores(s); }
                Stock.sauver(s);
            } catch (Exception e) { if (ticks % 200 == 0) LOG.warn("[PlanetMC] Erreur dans la boucle des menus : {}", e.toString()); }
        }
        try {
            Boxes.tick(s, ticks);
            if (ticks % 4 == 0) auras(s);
            if (ticks % 10 == 0) {
                for (ServerPlayer p : new ArrayList<>(s.getPlayerList().getPlayers())) declencheurs(p);
                if (!txt(D, "livre").isEmpty()) for (ServerPlayer p : new ArrayList<>(s.getPlayerList().getPlayers())) Livre.boucle(p);
            }
        } catch (Exception e) {
            if (ticks % 200 == 0) LOG.warn("[PlanetMC] Erreur dans la boucle du jeu : {}", e.toString());
        }
    }

    /** /trigger ouvrir, cosmetique et ceux des commandes (joueurs sans KubeJS ni mod, livre-menu, liens du chat). */
    private static void declencheurs(ServerPlayer p) {
        Moteur m = M();
        for (String t : TRIGGERS) {
            m.activer(p, t);
            if (m.score(p, t) >= 1) { m.score(p, t, 0); commande(p, t); }
        }
        m.activer(p, "ouvrir");
        int v = m.score(p, "ouvrir");
        if (v >= 1) {
            m.score(p, "ouvrir", 0);
            for (JsonElement e : arr(D, "boxes")) if ((int) nb(e.getAsJsonObject(), "valeur", -1) == v) Boxes.ouvrir(p, txt(e.getAsJsonObject(), "id"));
        }
        m.activer(p, "cosmetique");
        int c = m.score(p, "cosmetique");
        if (c >= 1) { m.score(p, "cosmetique", 0); cosmetique(p, c); }
    }

    // ------------------------------------------------------------ commandes
    /** jeu.json lu directement (au démarrage, avant le premier tick) : contient-il les données des menus ? */
    private static boolean menusAuDemarrage() {
        try {
            Path f = Path.of("config", "planetmc", "jeu.json");
            if (!Files.exists(f)) return false;
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            return o.has("menus") && o.get("menus").isJsonObject();
        } catch (Exception e) { return false; }
    }

    public static void commandes(CommandDispatcher<CommandSourceStack> d) {
        scriptKjs = Files.exists(SCRIPT_KJS);
        if (!scriptKjs && menusAuDemarrage()) {
            commandesMenus = true;
            Moderation.commandes(d);
            Economie.commandes(d);
            d.register(Commands.literal("boxes").executes(ctx -> { ServerPlayer p = ctx.getSource().getPlayer(); if (p == null || !menusJava()) return 0; Menus.boxesMenu(p); return 1; }));
            d.register(Commands.literal("kits")
                .executes(ctx -> { ServerPlayer p = ctx.getSource().getPlayer(); if (p == null || !menusJava()) return 0; Menus.kitsMenu(p); return 1; })
                .then(Commands.literal("liste").executes(ctx -> { ServerPlayer p = ctx.getSource().getPlayer(); if (p == null || !menusJava()) return 0; Menus.kitsChat(p); return 1; }))
                .then(Commands.literal("prendre").then(Commands.argument("kit", StringArgumentType.word()).executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayer(); if (p == null || !menusJava()) return 0;
                    JsonObject k = Menus.kit(StringArgumentType.getString(ctx, "kit"));
                    if (k == null) { dire(p, t("Ce kit n'existe pas.", "red")); return 0; }
                    Menus.kitPrendre(p, k); return 1;
                }))));
            LOG.info("[PlanetMC] Menus, kits, modération et économie : gérés par PlanetMC en Java (plus de script KubeJS).");
        }
        for (String c : CMDS) d.register(Commands.literal(c).executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayer();
            if (p == null) return 0;
            if (!actif()) {   // pas encore de jeu.json : l'ancien datapack s'en occupe
                String f = c.equals("cosmetiques") ? "cosmetique_menu" : "cmd_" + c;
                p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(2).withSuppressedOutput(), "function planetmc:" + f);
                return 1;
            }
            commande(p, c.equals("cosmetiques") ? "cosmetique" : c);
            return 1;
        }));
        // actions internes (écrans du mod, menus KubeJS, outils du fondateur) : /pmcjeu ouvrir_vote, apercu_vote, cmd_box, placer_vote…
        d.register(Commands.literal("pmcjeu").requires(src -> src.hasPermission(2))
            .then(Commands.argument("action", StringArgumentType.word()).executes(ctx -> {
                String a = StringArgumentType.getString(ctx, "action");
                if (a.equals("recharger")) {
                    lire(ctx.getSource().getServer(), true);
                    ctx.getSource().sendSuccess(() -> Component.literal("PlanetMC : données du jeu relues (" + (actif() ? "actif" : "pas de jeu.json") + ")."), true);
                    return 1;
                }
                ServerPlayer p = ctx.getSource().getPlayer();
                if (p == null || !actif()) return 0;
                return action(p, a) ? 1 : 0;
            })));
    }

    static boolean action(ServerPlayer p, String a) {
        if (!a.matches("[a-z0-9_]{1,40}")) return false;
        if (a.startsWith("ouvrir_")) { Boxes.ouvrir(p, a.substring(7)); return true; }
        if (a.startsWith("apercu_")) { Boxes.apercu(p, a.substring(7)); return true; }
        if (a.startsWith("cmd_")) { commande(p, a.substring(4)); return true; }
        if (a.equals("cosmetique_menu")) { cosmetique(p, 1); return true; }
        if (!p.hasPermissions(2)) return false;
        if (a.startsWith("placer_")) { Boxes.placer(p, a.substring(7)); return true; }
        if (a.equals("retirer_box")) { Boxes.retirer(p); return true; }
        if (a.equals("definir_box")) { Boxes.definirTp(p); return true; }
        if (a.equals("construire_spawn")) { Spawn.construire(p); return true; }
        return false;
    }

    // ------------------------------------------------------------ textes
    static ChatFormatting couleur(String c) {
        ChatFormatting f = ChatFormatting.getByName(c);
        return f != null && f.isColor() ? f : ChatFormatting.WHITE;
    }
    static MutableComponent t(String s, String c) { return Component.literal(s).withStyle(couleur(c)); }
    static MutableComponent titre(String s) { return Component.literal(s).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD); }
    static MutableComponent lien(String s, String url, String c) {
        return Component.literal(s).withStyle(st -> st.withColor(couleur(c)).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(url))));
    }
    static MutableComponent clic(String s, String cmd, String c) {
        return Component.literal(s).withStyle(st -> st.withColor(couleur(c)).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Clique pour ouvrir"))));
    }
    static MutableComponent copie(String s) {
        return Component.literal(s).withStyle(st -> st.withColor(ChatFormatting.AQUA).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, s))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Clique pour copier"))));
    }
    static void dire(ServerPlayer p, Component c) { p.sendSystemMessage(c); }
    static void tous(MinecraftServer s, Component c) { s.getPlayerList().broadcastSystemMessage(c, false); }
    static String liens(String k) { return txt(obj(D, "liens"), k); }
    static boolean kubejs() { return oui(D, "kubejs"); }

    /** Lance une commande d'un autre mod (KubeJS, FTB, Cobblemon…) au nom du joueur, avec les droits nécessaires. */
    static void lancer(ServerPlayer p, String cmd) {
        p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack().withSuppressedOutput(),
            "execute as " + p.getGameProfile().getName() + " at @s run " + cmd);
    }
    static void serveur(MinecraftServer s, String cmd) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), cmd);
    }

    static void commande(ServerPlayer p, String c) {
        switch (c) {
            case "discord" -> { dire(p, titre("💬 Le Discord de PlanetMC")); dire(p, t("» ", "gray").append(lien(liens("discord"), liens("discord"), "blue"))); }
            case "site" -> { dire(p, titre("🌐 Le site de PlanetMC")); dire(p, t("» ", "gray").append(lien(liens("site"), liens("site"), "blue"))); }
            case "vote" -> {
                dire(p, titre("🗳 Vote pour PlanetMC"));
                dire(p, t("Chaque vote te rapporte une clé de vote !", "gray"));
                dire(p, t("» ", "gray").append(lien("Voter maintenant", liens("vote"), "gold")));
            }
            case "boutique" -> {
                dire(p, titre("🛒 La boutique PlanetMC"));
                dire(p, t("Grades et cosmétiques pour soutenir le serveur.", "gray"));
                dire(p, t("» ", "gray").append(lien("Ouvrir la boutique", liens("boutique"), "gold")));
            }
            case "regles" -> {
                dire(p, titre("📜 Règlement (résumé)"));
                int n = 0;
                for (JsonElement e : arr(D, "regles")) dire(p, t(" " + (++n) + ". ", "gold").append(t(e.getAsString(), "white")));
                dire(p, t("» ", "gray").append(lien("Lire le règlement complet", liens("reglement"), "aqua")));
            }
            case "staff" -> {
                List<String> noms = new ArrayList<>();
                for (ServerPlayer o : p.server.getPlayerList().getPlayers()) if (o.getTags().contains("pmc_staff")) noms.add(o.getGameProfile().getName());
                if (noms.isEmpty()) dire(p, t("👥 Aucun membre du staff en ligne. ", "gray").append(lien("Demande sur le Discord", liens("discord"), "blue")));
                else dire(p, t("👥 Staff en ligne : ", "aqua").append(t(String.join(", ", noms), "yellow")));
            }
            case "cles" -> {
                dire(p, titre("🔑 Tes clés"));
                for (JsonElement e : arr(D, "boxes")) {
                    JsonObject b = e.getAsJsonObject();
                    dire(p, t(" • " + txt(b, "cle") + " : ", txt(b, "couleur")).append(t(String.valueOf(Boxes.cles(p, txt(b, "id"))), "white")));
                }
                dire(p, t("Utilise-les sur les box : ", "gray").append(clic("[Aller aux box]", "/box", "gold")));
            }
            case "classement" -> classement(p);
            case "box" -> Boxes.allerTp(p);
            case "aide" -> {
                dire(p, titre("── Commandes PlanetMC ──"));
                for (JsonElement e : arr(D, "cmds")) {
                    JsonArray x = e.getAsJsonArray();
                    dire(p, clic("/" + x.get(0).getAsString(), "/" + x.get(0).getAsString(), "gold").append(t(" : " + x.get(1).getAsString(), "gray")));
                }
            }
            case "menu" -> {
                if (coffres()) Menus.menu(p);
                else if (kubejs() && !menusJava()) lancer(p, "pmcgui menu");
                else if (!txt(D, "livre").isEmpty()) Livre.menu(p);
                else {
                    dire(p, titre("── Menu PlanetMC ──"));
                    for (JsonElement e : arr(D, "cmds")) {
                        JsonArray x = e.getAsJsonArray();
                        String c2 = x.get(0).getAsString();
                        if (!c2.equals("menu") && !c2.equals("aide")) dire(p, t(" ▸ ", "dark_gray").append(clic(x.get(1).getAsString(), "/" + c2, "yellow")));
                    }
                }
            }
            case "cosmetique" -> cosmetique(p, 1);
            case "lobby" -> lobby(p);
            default -> { }
        }
    }

    /** Lignes écrites par le panneau dans le stockage planetmc:classement (liste de textes JSON). */
    private static void classement(ServerPlayer p) {
        CompoundTag st = p.server.getCommandStorage().get(ResourceLocation.tryParse("planetmc:classement"));
        if (st == null || !st.contains("l")) { dire(p, t("Le classement est en cours de calcul, réessaie dans une minute.", "gray")); return; }
        ListTag l = st.getList("l", Tag.TAG_STRING);
        MutableComponent tout = Component.empty();
        for (int k = 0; k < l.size(); k++) {
            if (k > 0) tout.append("\n");
            try { tout.append(M().texte(p.server, l.getString(k))); } catch (Exception e) { tout.append(l.getString(k)); }
        }
        dire(p, tout);
    }

    private static void lobby(ServerPlayer p) {
        JsonObject lb = obj(D, "lobby");
        if (txt(lb, "hote").isEmpty()) { dire(p, t("Le lobby PlanetMC n'est pas encore ouvert.", "gray")); return; }
        if (kubejs() && !oui(D, "kjsAncien") && !menusJava()) { lancer(p, "pmcgui lobby"); return; }
        int port = (int) nb(lb, "port", 25565);
        if (M().transferer(p, txt(lb, "hote"), port)) { dire(p, t("➜ Retour au lobby…", "aqua")); return; }
        String adr = txt(lb, "hote") + ":" + port;
        dire(p, t("Ce serveur ne peut pas t'envoyer au lobby. Adresse du lobby : ", "yellow").append(copie(adr)));
    }

    // ------------------------------------------------------------ cosmétiques (auras)
    /** 1 = menu, 2 = retirer l'aura, 10+n = équiper l'aura n. */
    static void cosmetique(ServerPlayer p, int v) {
        if (v == 1) {
            if (coffres()) { Menus.cosmetiques(p, 0); return; }
            if (kubejs() && !menusJava()) { lancer(p, "pmcgui cosmetiques"); return; }
            dire(p, Component.literal("── ✨ Mes cosmétiques ──").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
            boolean une = false;
            for (JsonElement e : arr(D, "auras")) {
                JsonObject a = e.getAsJsonObject();
                if (!txt(a, "slot").isEmpty() || !p.getTags().contains("pmc_a_" + txt(a, "id"))) continue;
                if (!une) dire(p, t("Clique sur une aura pour l'équiper :", "gray"));
                une = true;
                dire(p, t(" • ", "dark_gray").append(clic(txt(a, "nom"), "/trigger cosmetique set " + (int) nb(a, "score", 0), "white")));
            }
            if (!une) dire(p, t("Tu n'as encore aucune aura. Gagne-en dans la Box Cosmétique ou la Box Planète !", "gray"));
            dire(p, clic("[Retirer mon aura]", "/trigger cosmetique set 2", "red"));
            return;
        }
        if (v == 2) { M().score(p, "pmc_aura", 0); dire(p, t("Aura retirée.", "gray")); return; }
        JsonObject a = AURAS.get(v);
        if (a == null || !txt(a, "slot").isEmpty()) return;
        if (p.getTags().contains("pmc_a_" + txt(a, "id"))) { M().score(p, "pmc_aura", v); dire(p, t("✨ Aura " + txt(a, "nom") + " équipée !", "aqua")); }
        else dire(p, t("Tu n'as pas encore cette aura : gagne-la dans une box cosmétique !", "red"));
    }

    /** Particules des auras équipées (visibles par tous). Ailes et halo : dessinés en 3D par le mod pour ceux qui l'ont. */
    private static void auras(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.gameMode.getGameModeForPlayer() == GameType.SPECTATOR || !M().aScore(p, "pmc_aura")) continue;
            JsonObject a = AURAS.get(M().score(p, "pmc_aura"));
            if (a == null || !txt(a, "slot").isEmpty()) continue;
            if (oui(a, "mod3d") && p.getTags().contains("pmc_mod")) continue;
            ParticleOptions part = particule(s, txt(a, "p"));
            if (part == null) continue;
            Vec3 o = p.position();
            JsonArray pts = arr(a, "points");
            if (pts.size() == 0) {
                JsonArray x = arr(a, "o"), dd = arr(a, "d");
                p.serverLevel().sendParticles(part, o.x + x.get(0).getAsDouble(), o.y + x.get(1).getAsDouble(), o.z + x.get(2).getAsDouble(),
                    (int) nb(a, "n", 1), dd.get(0).getAsDouble(), dd.get(1).getAsDouble(), dd.get(2).getAsDouble(), nb(a, "v", 0));
                continue;
            }
            boolean local = oui(a, "local");
            double yaw = Math.toRadians(p.getYRot());
            double gx = Math.cos(yaw), gz = Math.sin(yaw), ax = -Math.sin(yaw), az = Math.cos(yaw);   // gauche et avant du joueur
            for (JsonElement e : pts) {
                JsonArray q = e.getAsJsonArray();
                double x = q.get(0).getAsDouble(), y = q.get(1).getAsDouble(), z = q.get(2).getAsDouble();
                double px = local ? o.x + gx * x + ax * z : o.x + x, pz = local ? o.z + gz * x + az * z : o.z + z;
                p.serverLevel().sendParticles(part, px, o.y + y, pz, 1, 0, 0, 0, 0);
            }
        }
    }

    // ------------------------------------------------------------ clics sur les coffres des box (entité « interaction »)
    /** Clic droit (tirage) ou gauche (lots possibles) ; true si c'était une box PlanetMC. */
    public static boolean clic(ServerPlayer p, Entity cible, boolean droit) {
        if (!actif() || !(cible instanceof net.minecraft.world.entity.Interaction)) return false;
        for (String tag : cible.getTags()) {
            if (!tag.startsWith("pmc_box_") || box(tag.substring(8)) == null) continue;
            if (droit) Boxes.ouvrir(p, tag.substring(8)); else Boxes.apercu(p, tag.substring(8));
            return true;
        }
        return false;
    }

    public static void deconnexion(ServerPlayer p) { Livre.deconnexion(p.getUUID()); Menus.deconnexion(p); }

    /** Connexion : crédits, messages et colis de l'hôtel des ventes reçus pendant l'absence. */
    public static void connexion(ServerPlayer p) {
        try { if (menusJava() && Economie.actif()) Economie.connexion(p); } catch (Exception e) { LOG.warn("[PlanetMC] Connexion de {} : {}", p.getGameProfile().getName(), e.toString()); }
    }

    /** Chat : true si le message doit être bloqué (joueur rendu muet par la modération). */
    public static boolean chatBloque(ServerPlayer p) {
        try { return menusJava() && Moderation.muet(p); } catch (Exception e) { return false; }
    }

    /** Ouverture d'une box depuis un écran du mod (même chemin qu'un clic sur le coffre). */
    public static void ouvrirBox(ServerPlayer p, String t) { if (box(t) != null) Boxes.ouvrir(p, t); }

    static final Map<UUID, Long> ANTI_DOUBLE = new HashMap<>();

    private Jeu() {}
}
