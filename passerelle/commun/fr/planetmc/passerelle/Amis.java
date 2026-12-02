package fr.planetmc.passerelle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Amis sur tout le réseau, reliés à Discord (via PlanetBot, géré par le panneau).
 * Échanges par fichiers dans _planetmc-reseau (tous les serveurs et le panneau sont sur la même machine) :
 *  presence/<port>.json   joueurs en ligne de chaque serveur (toutes les 10 s)
 *  index.json             pseudo → uuid
 *  vers-jeu/*.json        modifications à appliquer aux données d'un joueur (demande d'ami, ajout, Discord lié…)
 *  vers-discord/*.json    messages privés Discord et annonces, envoyés par le panneau
 *  codes/<code>.json      code à taper sur Discord (/lier) pour relier son compte
 *  discord.json           comptes liés (écrit par le panneau)
 */
public final class Amis {
    private static final SecureRandom RND = new SecureRandom();
    private static Map<String, JsonObject> presence = new HashMap<>();   // uuid -> { pseudo, serveur, port }
    private static int tours = 0;

    private static Path dossier(MinecraftServer s, String sous) { return Joueurs.dossier(s).resolve(sous); }

    private static JsonObject lireJson(Path f) {
        try { return JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject(); } catch (Exception e) { return null; }
    }

    private static void ecrireJson(Path f, JsonObject o) {
        try {
            Files.createDirectories(f.getParent());
            Path t = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(t, o.toString(), StandardCharsets.UTF_8);
            Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) { Passerelle.LOGGER.warn("Écriture {} : {}", f.getFileName(), e.toString()); }
    }

    private static String nouveauNom() { return System.currentTimeMillis() + "-" + Integer.toHexString(RND.nextInt()) + ".json"; }

    // ------------------------------------------------------------------ index pseudo → uuid
    static void indexer(ServerPlayer p) {
        Path f = Joueurs.dossier(p.server).resolve("index.json");
        synchronized (Amis.class) {
            JsonObject o = Files.exists(f) ? lireJson(f) : new JsonObject();
            if (o == null) o = new JsonObject();
            o.addProperty(p.getGameProfile().getName().toLowerCase(), p.getUUID().toString());
            ecrireJson(f, o);
        }
    }

    static UUID uuidDe(MinecraftServer s, String pseudo) {
        ServerPlayer p = s.getPlayerList().getPlayerByName(pseudo);
        if (p != null) return p.getUUID();
        JsonObject o = lireJson(Joueurs.dossier(s).resolve("index.json"));
        try { return o != null && o.has(pseudo.toLowerCase()) ? UUID.fromString(o.get(pseudo.toLowerCase()).getAsString()) : null; } catch (Exception e) { return null; }
    }

    // ------------------------------------------------------------------ présence sur le réseau
    private static void ecrirePresence(MinecraftServer s) {
        JsonObject o = new JsonObject();
        o.addProperty("serveur", Serveur.nomServeur(s));
        o.addProperty("port", s.getPort());
        o.addProperty("t", System.currentTimeMillis());
        JsonArray l = new JsonArray();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            JsonObject x = new JsonObject();
            x.addProperty("uuid", p.getUUID().toString());
            x.addProperty("pseudo", p.getGameProfile().getName());
            l.add(x);
        }
        o.add("joueurs", l);
        ecrireJson(dossier(s, "presence").resolve(s.getPort() + ".json"), o);
    }

    private static void lirePresence(MinecraftServer s) {
        Map<String, JsonObject> m = new HashMap<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dossier(s, "presence"), "*.json")) {
            for (Path f : ds) {
                JsonObject o = lireJson(f);
                if (o == null || System.currentTimeMillis() - Joueurs.nb(o, "t") > 40_000) continue;
                for (JsonElement e : o.getAsJsonArray("joueurs")) {
                    JsonObject x = e.getAsJsonObject(), v = new JsonObject();
                    v.addProperty("pseudo", Joueurs.txt(x, "pseudo"));
                    v.addProperty("serveur", Joueurs.txt(o, "serveur"));
                    v.addProperty("port", Joueurs.nb(o, "port"));
                    m.put(Joueurs.txt(x, "uuid"), v);
                }
            }
        } catch (Exception ignored) { }
        presence = m;
    }

    /** Où est ce joueur ? null = hors ligne. */
    static JsonObject ou(String uuid) { return presence.get(uuid); }

    // ------------------------------------------------------------------ modifications des données d'un joueur
    /** Applique tout de suite si le joueur est ici, sinon met la modification en file (le bon serveur l'appliquera). */
    static void modifier(MinecraftServer s, UUID u, JsonObject op) {
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        if (p != null) { appliquer(s, u, Joueurs.de(p), op); Joueurs.sauver(p); return; }
        op.addProperty("uuid", u.toString());
        ecrireJson(dossier(s, "vers-jeu").resolve(nouveauNom()), op);
    }

    /** Toutes les 5 s : modifications en attente pour des joueurs d'ici, ou hors ligne partout. */
    private static void traiterFile(MinecraftServer s) {
        Path d = dossier(s, "vers-jeu");
        if (!Files.isDirectory(d)) return;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d, "*.json")) {
            for (Path f : ds) {
                JsonObject op = lireJson(f);
                if (op == null) continue;
                UUID u;
                try { u = UUID.fromString(Joueurs.txt(op, "uuid")); } catch (Exception e) { Files.deleteIfExists(f); continue; }
                boolean ici = s.getPlayerList().getPlayer(u) != null;
                if (!ici && presence.containsKey(u.toString())) continue;   // il est sur un autre serveur : c'est lui qui s'en occupe
                Path pris = d.resolve("pris-" + s.getPort() + "-" + f.getFileName());
                try { Files.move(f, pris, StandardCopyOption.ATOMIC_MOVE); } catch (Exception e) { continue; }   // un autre serveur l'a pris
                ServerPlayer p = s.getPlayerList().getPlayer(u);
                JsonObject dj = p != null ? Joueurs.de(p) : Joueurs.lire(s, u);
                appliquer(s, u, dj, op);
                if (p != null) Joueurs.sauver(p); else Joueurs.sauver(s, u, dj);
                Files.deleteIfExists(pris);
            }
        } catch (Exception e) { Passerelle.LOGGER.debug("File amis : {}", e.toString()); }
    }

    private static int indexAmi(JsonArray a, String uuid) {
        for (int k = 0; k < a.size(); k++) if (a.get(k).isJsonObject() && Joueurs.txt(a.get(k).getAsJsonObject(), "uuid").equals(uuid)) return k;
        return -1;
    }

    private static JsonObject ami(String uuid, String pseudo) {
        JsonObject o = new JsonObject();
        o.addProperty("uuid", uuid);
        o.addProperty("pseudo", pseudo);
        return o;
    }

    private static void appliquer(MinecraftServer s, UUID u, JsonObject d, JsonObject op) {
        JsonArray amis = Joueurs.liste(d, "amis"), dem = Joueurs.liste(d, "demandes");
        String qui = Joueurs.txt(op, "de"), pseudo = Joueurs.txt(op, "pseudo");
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        switch (Joueurs.txt(op, "op")) {
            case "demande" -> {
                if (indexAmi(amis, qui) >= 0 || indexAmi(dem, qui) >= 0) return;
                dem.add(ami(qui, pseudo));
                if (p != null) {
                    Serveur.notif(p, "👥 Demande d'ami", pseudo + " veut être ton ami", "minecraft:player_head");
                    p.sendSystemMessage(Component.literal("👥 " + pseudo + " veut être ton ami ! ").withStyle(ChatFormatting.AQUA)
                        .append(bouton("[Accepter]", ChatFormatting.GREEN, "/amis accepter " + pseudo)).append(" ")
                        .append(bouton("[Refuser]", ChatFormatting.RED, "/amis refuser " + pseudo)));
                } else discord(s, u, "👥 **" + pseudo + "** veut être ton ami sur PlanetMC. Réponds avec `/amis accepter joueur:" + pseudo + "` (ici ou en jeu).");
            }
            case "ajout" -> {
                int k = indexAmi(dem, qui);
                if (k >= 0) dem.remove(k);
                if (indexAmi(amis, qui) < 0) amis.add(ami(qui, pseudo));
                if (p != null) {
                    Serveur.notif(p, "👥 Nouvel ami", pseudo + " et toi êtes amis", "minecraft:cake");
                    p.sendSystemMessage(Component.literal("👥 " + pseudo + " et toi êtes maintenant amis !").withStyle(ChatFormatting.GREEN));
                }
            }
            case "retrait", "refus" -> {
                int k = indexAmi(dem, qui);
                if (k >= 0) dem.remove(k);
                if (op.get("op").getAsString().equals("retrait")) { int j = indexAmi(amis, qui); if (j >= 0) amis.remove(j); }
            }
            case "discord" -> {
                if (Joueurs.txt(op, "id").isEmpty()) d.remove("discord");
                else {
                    JsonObject x = new JsonObject();
                    x.addProperty("id", Joueurs.txt(op, "id"));
                    x.addProperty("nom", Joueurs.txt(op, "nom"));
                    d.add("discord", x);
                    if (p != null) {
                        Serveur.notif(p, "💬 Discord relié", "Compte " + Joueurs.txt(op, "nom"), "minecraft:bell");
                        p.sendSystemMessage(Component.literal("💬 Ton compte Discord « " + Joueurs.txt(op, "nom") + " » est relié ! Tes amis et tes alertes passent par PlanetBot.").withStyle(ChatFormatting.GREEN));
                    }
                }
            }
            case "notif" -> {
                if (p != null) {
                    Serveur.notif(p, Joueurs.txt(op, "titre"), Joueurs.txt(op, "texte"), "minecraft:bell");
                    p.sendSystemMessage(Component.literal(Joueurs.txt(op, "titre") + " — " + Joueurs.txt(op, "texte")).withStyle(ChatFormatting.AQUA));
                }
            }
            default -> { }
        }
    }

    /** Message privé Discord (si le compte est relié ; envoyé par le panneau). */
    static void discord(MinecraftServer s, UUID u, String texte) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "dm");
        o.addProperty("uuid", u.toString());
        o.addProperty("texte", texte);
        ecrireJson(dossier(s, "vers-discord").resolve(nouveauNom()), o);
    }

    /** Annonce dans le salon d'annonces Discord (événements). */
    static void annonceDiscord(MinecraftServer s, String titre, String texte) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "annonce");
        o.addProperty("titre", titre);
        o.addProperty("texte", texte);
        ecrireJson(dossier(s, "vers-discord").resolve(nouveauNom()), o);
    }

    private static MutableComponent bouton(String t, ChatFormatting c, String cmd) {
        return Component.literal(t).withStyle(st -> st.withColor(c).withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd)));
    }

    // ------------------------------------------------------------------ actions des joueurs
    static void ajouter(ServerPlayer p, String pseudo) {
        UUID cible = uuidDe(p.server, pseudo);
        if (cible == null) { p.sendSystemMessage(Component.literal("Joueur inconnu : " + pseudo + " (il doit s'être connecté au moins une fois depuis la mise à jour).").withStyle(ChatFormatting.RED)); return; }
        if (cible.equals(p.getUUID())) return;
        JsonObject d = Joueurs.de(p);
        String vrai = nomDe(p.server, cible, pseudo);
        if (indexAmi(Joueurs.liste(d, "amis"), cible.toString()) >= 0) { p.sendSystemMessage(Component.literal(vrai + " est déjà ton ami.").withStyle(ChatFormatting.GRAY)); return; }
        if (indexAmi(Joueurs.liste(d, "demandes"), cible.toString()) >= 0) { accepter(p, vrai); return; }   // il m'avait déjà demandé
        JsonObject op = new JsonObject();
        op.addProperty("op", "demande");
        op.addProperty("de", p.getUUID().toString());
        op.addProperty("pseudo", p.getGameProfile().getName());
        modifier(p.server, cible, op);
        p.sendSystemMessage(Component.literal("👥 Demande envoyée à " + vrai + ".").withStyle(ChatFormatting.AQUA));
    }

    static void accepter(ServerPlayer p, String pseudo) {
        JsonObject d = Joueurs.de(p);
        JsonArray dem = Joueurs.liste(d, "demandes");
        String uuid = null, vrai = pseudo;
        for (JsonElement e : dem) if (Joueurs.txt(e.getAsJsonObject(), "pseudo").equalsIgnoreCase(pseudo)) { uuid = Joueurs.txt(e.getAsJsonObject(), "uuid"); vrai = Joueurs.txt(e.getAsJsonObject(), "pseudo"); }
        if (uuid == null) { p.sendSystemMessage(Component.literal("Pas de demande de " + pseudo + ".").withStyle(ChatFormatting.RED)); return; }
        lier(p.server, p.getUUID(), p.getGameProfile().getName(), UUID.fromString(uuid), vrai);
    }

    /** Rend a et b amis (des deux côtés). */
    static void lier(MinecraftServer s, UUID a, String pa, UUID b, String pb) {
        JsonObject x = new JsonObject();
        x.addProperty("op", "ajout"); x.addProperty("de", b.toString()); x.addProperty("pseudo", pb);
        modifier(s, a, x);
        JsonObject y = new JsonObject();
        y.addProperty("op", "ajout"); y.addProperty("de", a.toString()); y.addProperty("pseudo", pa);
        modifier(s, b, y);
    }

    static void retirer(ServerPlayer p, String pseudo, String op) {
        JsonObject d = Joueurs.de(p);
        String uuid = null;
        for (String liste : new String[] { "amis", "demandes" })
            for (JsonElement e : Joueurs.liste(d, liste)) if (Joueurs.txt(e.getAsJsonObject(), "pseudo").equalsIgnoreCase(pseudo)) uuid = Joueurs.txt(e.getAsJsonObject(), "uuid");
        if (uuid == null) return;
        JsonObject x = new JsonObject();
        x.addProperty("op", op); x.addProperty("de", uuid);
        modifier(p.server, p.getUUID(), x);
        if (op.equals("retrait")) {
            JsonObject y = new JsonObject();
            y.addProperty("op", "retrait"); y.addProperty("de", p.getUUID().toString());
            modifier(p.server, UUID.fromString(uuid), y);
            p.sendSystemMessage(Component.literal(pseudo + " n'est plus dans tes amis.").withStyle(ChatFormatting.GRAY));
        }
    }

    static void rejoindre(ServerPlayer p, String pseudo) {
        for (JsonElement e : Joueurs.liste(Joueurs.de(p), "amis")) {
            JsonObject a = e.getAsJsonObject();
            if (!Joueurs.txt(a, "pseudo").equalsIgnoreCase(pseudo)) continue;
            JsonObject o = ou(Joueurs.txt(a, "uuid"));
            if (o == null) { p.sendSystemMessage(Component.literal(pseudo + " n'est pas connecté.").withStyle(ChatFormatting.GRAY)); return; }
            if (Joueurs.nb(o, "port") == p.server.getPort()) {
                ServerPlayer c = p.server.getPlayerList().getPlayerByName(pseudo);
                p.sendSystemMessage(Component.literal(pseudo + " est sur ce serveur" + (c != null ? " (" + (int) c.getX() + ", " + (int) c.getY() + ", " + (int) c.getZ() + ")" : "") + ".").withStyle(ChatFormatting.AQUA));
                return;
            }
            Serveur.aller(p, String.valueOf(Joueurs.nb(o, "port")));
            return;
        }
    }

    private static String nomDe(MinecraftServer s, UUID u, String def) {
        String n = Joueurs.txt(Joueurs.lire(s, u), "pseudo");
        return n.isEmpty() ? def : n;
    }

    /** Code à taper sur Discord : /lier code:<code>. */
    static void codeDiscord(ServerPlayer p) {
        String code = String.format("%06d", RND.nextInt(1_000_000));
        JsonObject o = new JsonObject();
        o.addProperty("uuid", p.getUUID().toString());
        o.addProperty("pseudo", p.getGameProfile().getName());
        o.addProperty("exp", System.currentTimeMillis() + 10 * 60_000L);
        ecrireJson(dossier(p.server, "codes").resolve(code + ".json"), o);
        p.sendSystemMessage(Component.literal("💬 Sur le Discord PlanetMC, tape : ").withStyle(ChatFormatting.AQUA)
            .append(Component.literal("/lier code:" + code).withStyle(st -> st.withColor(ChatFormatting.GOLD).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, "/lier code:" + code))))
            .append(Component.literal("  (valable 10 minutes, clique pour copier)").withStyle(ChatFormatting.GRAY)));
        Serveur.ecran(p, "amis", json(p, code));
    }

    // ------------------------------------------------------------------ écran et commandes
    static String json(ServerPlayer p, String code) {
        JsonObject d = Joueurs.de(p), o = new JsonObject();
        JsonArray l = new JsonArray();
        for (JsonElement e : Joueurs.liste(d, "amis")) {
            JsonObject a = e.getAsJsonObject(), x = new JsonObject(), w = ou(Joueurs.txt(a, "uuid"));
            x.addProperty("pseudo", w != null ? Joueurs.txt(w, "pseudo") : Joueurs.txt(a, "pseudo"));
            x.addProperty("enLigne", w != null);
            x.addProperty("serveur", w != null ? Joueurs.txt(w, "serveur") : "");
            x.addProperty("ici", w != null && Joueurs.nb(w, "port") == p.server.getPort());
            l.add(x);
        }
        o.add("amis", l);
        JsonArray dm = new JsonArray();
        for (JsonElement e : Joueurs.liste(d, "demandes")) dm.add(Joueurs.txt(e.getAsJsonObject(), "pseudo"));
        o.add("demandes", dm);
        o.addProperty("discord", d.has("discord") ? Joueurs.txt(d.getAsJsonObject("discord"), "nom") : "");
        o.addProperty("code", code == null ? "" : code);
        return o.toString();
    }

    private static int avec(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, BiConsumer<ServerPlayer, String> f) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        f.accept(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "joueur"));
        return 1;
    }

    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        LiteralArgumentBuilder<CommandSourceStack> a = Commands.literal("amis").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            if (Serveur.aLeMod(p)) { Serveur.ecran(p, "amis", json(p, null)); return 1; }
            JsonObject o = JsonParser.parseString(json(p, null)).getAsJsonObject();
            p.sendSystemMessage(Component.literal("👥 Tes amis (" + o.getAsJsonArray("amis").size() + ") :").withStyle(ChatFormatting.AQUA));
            for (JsonElement e : o.getAsJsonArray("amis")) {
                JsonObject x = e.getAsJsonObject();
                boolean en = x.get("enLigne").getAsBoolean();
                p.sendSystemMessage(Component.literal((en ? " 🟢 " : " ⚫ ") + Joueurs.txt(x, "pseudo")).withStyle(en ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .append(Component.literal(en ? " — " + Joueurs.txt(x, "serveur") + " " : "").withStyle(ChatFormatting.GRAY))
                    .append(en && !x.get("ici").getAsBoolean() ? bouton("[Rejoindre]", ChatFormatting.AQUA, "/amis rejoindre " + Joueurs.txt(x, "pseudo")) : Component.empty()));
            }
            for (JsonElement e : o.getAsJsonArray("demandes"))
                p.sendSystemMessage(Component.literal(" ✉ " + e.getAsString() + " veut être ton ami ").withStyle(ChatFormatting.YELLOW)
                    .append(bouton("[Accepter]", ChatFormatting.GREEN, "/amis accepter " + e.getAsString())));
            p.sendSystemMessage(Component.literal("/amis ajouter <pseudo> • /discord lier pour recevoir les alertes sur Discord").withStyle(ChatFormatting.DARK_GRAY));
            return 1;
        });
        String[][] sous = { { "ajouter", "a" }, { "accepter", "c" }, { "refuser", "r" }, { "retirer", "t" }, { "rejoindre", "j" } };
        for (String[] x : sous)
            a = a.then(Commands.literal(x[0]).then(Commands.argument("joueur", StringArgumentType.word()).executes(c -> avec(c, (p, j) -> {
                switch (x[1]) {
                    case "a" -> ajouter(p, j);
                    case "c" -> accepter(p, j);
                    case "r" -> retirer(p, j, "refus");
                    case "t" -> retirer(p, j, "retrait");
                    default -> rejoindre(p, j);
                }
            }))));
        d.register(a);
        d.register(Commands.literal("discord").then(Commands.literal("lier").executes(c -> { codeDiscord(c.getSource().getPlayerOrException()); return 1; })));
    }

    // ------------------------------------------------------------------ boucle
    static void seconde(MinecraftServer s) {
        tours++;
        if (tours % 10 == 1) { ecrirePresence(s); lirePresence(s); }
        if (tours % 5 == 0) traiterFile(s);
    }

    static void connexion(ServerPlayer p) {
        indexer(p);
        ecrirePresence(p.server);
        // prévenir les amis connectés sur ce serveur
        for (JsonElement e : Joueurs.liste(Joueurs.de(p), "amis")) {
            ServerPlayer a = p.server.getPlayerList().getPlayer(UUID.fromString(Joueurs.txt(e.getAsJsonObject(), "uuid")));
            if (a != null) Serveur.notif(a, "👥 " + p.getGameProfile().getName(), "vient de se connecter", "minecraft:player_head");
        }
        int n = Joueurs.liste(Joueurs.de(p), "demandes").size();
        if (n > 0) p.sendSystemMessage(Component.literal("👥 " + n + " demande(s) d'ami en attente : ").withStyle(ChatFormatting.AQUA)
            .append(bouton("[Voir]", ChatFormatting.GOLD, "/amis")));
    }

    private Amis() {}
}
