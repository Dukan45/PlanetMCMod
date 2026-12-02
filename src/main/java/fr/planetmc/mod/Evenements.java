package fr.planetmc.mod;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Événements PlanetMC. Dans l'arène (dimension planetmc:arene, aucune perte d'objets) : boss, pluie de cadeaux,
 * survie aux vagues, piñata géante, chasse aux étoiles, spleef. Sur tout le serveur : quiz express dans le chat,
 * heure de chance (XP ×2). Planning dans config/planetmc-evenements.json ; lancement manuel : écran fondateur,
 * panneau (onglet Événements) ou /evenement lancer <type> [minutes].
 */
public final class Evenements {
    static final ResourceKey<Level> ARENE = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("planetmc", "arene"));
    private static final int Y = 64, R = 22, SPLEEF_Y = Y + 14, SPLEEF_R = 13, VAGUES = 5, QUESTIONS = 6;
    private static final Vec3 CENTRE = new Vec3(0.5, Y + 1, 0.5);
    private static final Random RND = new Random();

    /** Types d'événement : nom, description, icône (notification), dans l'arène ou non. */
    record Type(String id, String nom, String desc, String icone, boolean arene) {}
    static final Map<String, Type> TYPES = new LinkedHashMap<>();
    static {
        for (Type t : List.of(
            new Type("boss", "☄ Boss : le Dévoreur d'Étoiles", "Un boss géant à abattre ensemble, en 3 phases", "minecraft:wither_skeleton_skull", true),
            new Type("drop", "🎁 Pluie de cadeaux", "Des cadeaux tombent du ciel pendant 2 minutes", "minecraft:chest", true),
            new Type("vagues", "🧟 Survie : 5 vagues", "Résistez à 5 vagues de monstres de plus en plus fortes", "minecraft:zombie_head", true),
            new Type("pinata", "🪅 Piñata géante", "Tapez la piñata : chaque coup fait tomber un cadeau", "minecraft:pink_wool", true),
            new Type("chasse", "⭐ Chasse aux étoiles", "Ramassez le plus d'étoiles en 2 minutes", "minecraft:nether_star", true),
            new Type("spleef", "❄ Spleef", "Cassez la neige sous les autres : le dernier debout gagne", "minecraft:snow_block", true),
            new Type("quiz", "❓ Quiz express", "6 questions dans le chat : le plus rapide gagne le point", "minecraft:writable_book", false),
            new Type("chance", "🍀 Heure de chance", "20 minutes d'XP doublée, de Chance et de Célérité pour tous", "minecraft:rabbit_foot", false)))
            TYPES.put(t.id(), t);
    }

    // ---- état de l'événement en cours
    private static String type = null;
    private static long debut = 0, finMs = 0, dureeMs = 1;
    private static boolean enCours = false, fini = false;
    private static UUID boss = null;
    private static ServerBossEvent barre = null;
    private static final Map<UUID, Float> DEGATS = new HashMap<>();
    private static final Map<UUID, Integer> POINTS = new HashMap<>();
    private static final Set<UUID> PARTICIPANTS = new HashSet<>();
    private static final Set<Integer> ANNONCES = new HashSet<>();
    private static int secondes = 0, ticks = 0;
    private static String dernierPlanning = "";
    // vagues
    private static int vague = 0;
    private static long prochaineVague = 0, finVague = 0;
    // chasse aux étoiles
    private static final List<ItemEntity> ETOILES = new ArrayList<>();
    // spleef
    private static final Set<UUID> VIVANTS = new HashSet<>();
    private static int depart = 0;
    // quiz
    private static String[] question = null;
    private static int posees = 0;
    private static long finQuestion = 0, prochaineQuestion = 0;
    private static final List<String[]> RESTANTES = new ArrayList<>();

    static Type t(String id) { return TYPES.get(id); }
    static String nom(String id) { Type x = t(id); return x == null ? id : x.nom(); }
    static boolean arene(String id) { Type x = t(id); return x != null && x.arene(); }
    private static String nomJ(ServerPlayer p) { return p.getGameProfile().getName(); }

    // ------------------------------------------------------------------ planning
    private static JsonObject config(MinecraftServer s) {
        Path f = s.getServerDirectory().resolve("config").resolve("planetmc-evenements.json");
        try {
            if (Files.exists(f)) return JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject o = new JsonObject();
            JsonArray p = new JsonArray();
            p.add(entree("SATURDAY", "21:00", "boss"));
            p.add(entree("WEDNESDAY", "21:00", "drop"));
            o.add("planning", p);
            o.addProperty("aide", "jour : MONDAY…SUNDAY, heure : HH:MM (heure du serveur), type : " + String.join(", ", TYPES.keySet()) + ". L'annonce commence 10 min avant.");
            Files.createDirectories(f.getParent());
            Files.writeString(f, new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
            return o;
        } catch (Exception e) { return new JsonObject(); }
    }

    private static JsonObject entree(String j, String h, String t) {
        JsonObject o = new JsonObject();
        o.addProperty("jour", j); o.addProperty("heure", h); o.addProperty("type", t);
        return o;
    }

    /** Chaque minute : un événement du planning commence dans 10 minutes ? */
    private static void planning(MinecraftServer s) {
        if (type != null) return;
        LocalDateTime dans10 = LocalDateTime.now().plusMinutes(10);
        JsonObject c = config(s);
        if (!c.has("planning")) return;
        for (JsonElement e : c.getAsJsonArray("planning")) {
            JsonObject o = e.getAsJsonObject();
            try {
                LocalTime h = LocalTime.parse(o.get("heure").getAsString());
                String cle = dans10.toLocalDate() + " " + h;
                if (dans10.getDayOfWeek().name().equalsIgnoreCase(o.get("jour").getAsString()) && dans10.getHour() == h.getHour()
                    && dans10.getMinute() == h.getMinute() && !cle.equals(dernierPlanning)) {
                    dernierPlanning = cle;
                    preparer(s, o.get("type").getAsString(), 10);
                }
            } catch (Exception ignored) { }
        }
    }

    /** Programme un événement dans n minutes (l'arène s'ouvre tout de suite). */
    static boolean preparer(MinecraftServer s, String t, int minutes) {
        if (type != null || !TYPES.containsKey(t)) return false;
        if (arene(t)) {
            if (s.getLevel(ARENE) == null) {
                PlanetMC.LOGGER.warn("Arène indisponible : redémarre le serveur une fois après l'installation du mod.");
                return false;
            }
            construireArene(s);
        }
        type = t; debut = System.currentTimeMillis() + minutes * 60000L; enCours = false; fini = false;
        boss = null; DEGATS.clear(); POINTS.clear(); PARTICIPANTS.clear(); ANNONCES.clear();
        PlanetMC.LOGGER.info("[Événement] {} programmé dans {} min", t, minutes);
        annoncer(s, minutes);
        return true;
    }

    static void arreter(MinecraftServer s, boolean rendre) {
        ServerLevel a = s.getLevel(ARENE);
        if (a != null) for (Entity e : a.getAllEntities()) if (e.getTags().contains("pmc_evt")) e.discard();
        if (barre != null) { barre.removeAllPlayers(); barre = null; }
        if ("spleef".equals(type)) finSpleef(s);
        if (rendre && a != null) for (ServerPlayer p : new ArrayList<>(a.players())) retour(p);
        type = null; enCours = false; fini = false; boss = null;
        ETOILES.clear(); VIVANTS.clear(); question = null; RESTANTES.clear();
    }

    // ------------------------------------------------------------------ annonces
    private static void annoncer(MinecraftServer s, int minutes) {
        String quand = minutes <= 0 ? "maintenant" : "dans " + minutes + " minute" + (minutes > 1 ? "s" : "");
        MutableComponent m = Component.literal("📣 Événement " + quand + " : ").withStyle(ChatFormatting.LIGHT_PURPLE)
            .append(Component.literal(nom(type)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        String suite;
        if (arene(type)) {
            m.append(Component.literal("  [Rejoindre l'arène]").withStyle(st -> st.withColor(ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/evenement"))));
            suite = "/evenement pour rejoindre";
        } else suite = "quiz".equals(type) ? "Réponds aux questions dans le chat" : "Tout le serveur en profite";
        s.getPlayerList().broadcastSystemMessage(m, false);
        s.getPlayerList().broadcastSystemMessage(Component.literal("   " + t(type).desc()).withStyle(ChatFormatting.GRAY), false);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            Serveur.notif(p, "📣 " + nom(type), "Commence " + quand + " — " + suite, t(type).icone());
            if (minutes <= 1) {
                p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(nom(type)).withStyle(ChatFormatting.GOLD)));
                p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(suite).withStyle(ChatFormatting.GRAY)));
            }
        }
        // ligne lue par le panneau (annonce Discord)
        if (minutes >= 10 || minutes == 1) Amis.annonceDiscord(s, nom(type), "Commence " + quand + " sur **" + Serveur.nomServeur(s) + "** ! "
            + (arene(type) ? "Connecte-toi et tape `/evenement` pour rejoindre l'arène." : t(type).desc() + "."));
    }

    /** Joueurs concernés : ceux de l'arène, ou tout le serveur (quiz, heure de chance). */
    private static List<ServerPlayer> concernes(MinecraftServer s, ServerLevel a) {
        if (!arene(type)) return s.getPlayerList().getPlayers();
        return a == null ? List.of() : a.players();
    }

    // ------------------------------------------------------------------ boucle (chaque seconde)
    static void seconde(MinecraftServer s) {
        secondes++;
        if (secondes % 60 == 0) planning(s);
        ServerLevel a = s.getLevel(ARENE);
        // sécurité : chute dans le vide
        if (a != null) for (ServerPlayer p : a.players()) if (p.getY() < Y - 12) { p.teleportTo(a, CENTRE.x, CENTRE.y, CENTRE.z, p.getYRot(), 0); p.fallDistance = 0; }
        if (type == null) {
            if (a != null && secondes % 10 == 0) for (ServerPlayer p : new ArrayList<>(a.players())) if (!p.isCreative() && !p.isSpectator()) retour(p);
            return;
        }
        if (arene(type) && a == null) { arreter(s, false); return; }
        long now = System.currentTimeMillis();
        if (!enCours && !fini) {
            int reste = (int) ((debut - now + 999) / 1000);
            for (int m : new int[] { 5, 1 }) if (reste == m * 60 && ANNONCES.add(m)) annoncer(s, m);
            if (reste == 10 && ANNONCES.add(0)) for (ServerPlayer p : concernes(s, a))
                p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("10").withStyle(ChatFormatting.RED)));
            if (reste <= 0) demarrer(s, a);
            return;
        }
        if (fini) {
            if (now > finMs) arreter(s, arene(type));
            return;
        }
        if (arene(type)) for (ServerPlayer p : a.players()) PARTICIPANTS.add(p.getUUID());
        if (barre != null && !"boss".equals(type)) {
            barre.setProgress(Math.max(0f, Math.min(1f, (finMs - now) / (float) dureeMs)));
            barre.removeAllPlayers();
            for (ServerPlayer p : concernes(s, a)) barre.addPlayer(p);
        }
        switch (type) {
            case "boss" -> bossSeconde(s, a, now);
            case "drop" -> dropSeconde(s, a, now);
            case "vagues" -> vaguesSeconde(s, a, now);
            case "pinata" -> pinataSeconde(s, a, now);
            case "chasse" -> chasseSeconde(s, a, now);
            case "spleef" -> spleefSeconde(s, a, now);
            case "quiz" -> quizSeconde(s, now);
            case "chance" -> chanceSeconde(s, now);
            default -> { }
        }
    }

    /** Chaque tick : étoiles ramassées, chutes du spleef. */
    static void tick(MinecraftServer s) {
        if (++ticks % 2 != 0 || type == null || !enCours || fini) return;
        ServerLevel a = s.getLevel(ARENE);
        if (a == null) return;
        if ("chasse".equals(type)) chasseTick(a);
        else if ("spleef".equals(type)) spleefTick(s, a);
    }

    private static void barre(String titre, BossEvent.BossBarColor c, long duree) {
        if (barre != null) barre.removeAllPlayers();
        barre = new ServerBossEvent(Component.literal(titre), c, BossEvent.BossBarOverlay.PROGRESS);
        dureeMs = Math.max(1, duree);
        finMs = System.currentTimeMillis() + duree;
    }

    private static void demarrer(MinecraftServer s, ServerLevel a) {
        enCours = true;
        String titre = switch (type) {
            case "boss" -> "☄ Le Dévoreur arrive !"; case "drop" -> "🎁 Ça tombe du ciel !"; case "vagues" -> "🧟 Tenez bon !";
            case "pinata" -> "🪅 Tapez la piñata !"; case "chasse" -> "⭐ Ramassez les étoiles !"; case "spleef" -> "❄ Que le meilleur gagne !";
            case "quiz" -> "❓ Le quiz commence !"; default -> "🍀 C'est l'heure de chance !";
        };
        switch (type) {
            case "boss" -> invoquerBoss(a);
            case "drop" -> barre("🎁 Pluie de cadeaux", BossEvent.BossBarColor.YELLOW, 120_000);
            case "vagues" -> { vague = 0; prochaineVague = System.currentTimeMillis() + 3000; barre("🧟 Vague 1 / " + VAGUES, BossEvent.BossBarColor.RED, 12 * 60_000L); }
            case "pinata" -> { invoquerPinata(a); barre("🪅 Piñata géante", BossEvent.BossBarColor.PINK, 180_000); }
            case "chasse" -> { ETOILES.clear(); barre("⭐ Chasse aux étoiles", BossEvent.BossBarColor.YELLOW, 120_000); }
            case "spleef" -> { if (!debutSpleef(s, a)) return; barre("❄ Spleef", BossEvent.BossBarColor.WHITE, 300_000); }
            case "quiz" -> debutQuiz(s);
            case "chance" -> { barre("🍀 Heure de chance : XP ×2, Chance, Célérité", BossEvent.BossBarColor.GREEN, 20 * 60_000L); chanceEffets(s); }
            default -> { }
        }
        PlanetMC.LOGGER.info("[Événement] {} commence", type);
        for (ServerPlayer p : concernes(s, a)) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(titre).withStyle(ChatFormatting.GOLD)));
            if (arene(type)) a.playSound(null, p.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.7f, 1.2f);
            else p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 0.8f, 1.2f);
        }
    }

    private static void terminer(MinecraftServer s, String message) {
        fini = true; enCours = false;
        finMs = System.currentTimeMillis() + 30_000;
        if (barre != null) { barre.removeAllPlayers(); barre = null; }
        if ("spleef".equals(type)) finSpleef(s);
        s.getPlayerList().broadcastSystemMessage(Component.literal(message).withStyle(ChatFormatting.GOLD), false);
        Amis.annonceDiscord(s, "Événement terminé", message);
        PlanetMC.LOGGER.info("[Événement] {} terminé : {}", type, message);
        ServerLevel a = s.getLevel(ARENE);
        if (a != null && arene(type)) for (ServerPlayer p : a.players()) p.sendSystemMessage(Component.literal("Retour automatique dans 30 secondes (ou /evenement quitter).").withStyle(ChatFormatting.GRAY));
        if (!arene(type)) finMs = System.currentTimeMillis();   // rien à ranger : on libère tout de suite
    }

    // ------------------------------------------------------------------ classement et récompenses (vagues, piñata, chasse, spleef, quiz)
    private static String classement(MinecraftServer s, String titre, String unite) {
        List<Map.Entry<UUID, Integer>> top = new ArrayList<>(POINTS.entrySet());
        top.removeIf(e -> e.getValue() <= 0);
        top.sort((x, y) -> Integer.compare(y.getValue(), x.getValue()));
        StringBuilder msg = new StringBuilder(titre);
        for (int k = 0; k < Math.min(3, top.size()); k++) {
            ServerPlayer p = s.getPlayerList().getPlayer(top.get(k).getKey());
            msg.append(k == 0 ? "  🥇 " : k == 1 ? "  🥈 " : "  🥉 ").append(p != null ? nomJ(p) : "?").append(" (").append(top.get(k).getValue()).append(" ").append(unite).append(")");
        }
        if (top.isEmpty()) msg.append("  Personne n'a marqué de point…");
        for (int k = 0; k < top.size(); k++) {
            ServerPlayer p = s.getPlayerList().getPlayer(top.get(k).getKey());
            if (p == null) continue;
            String gain;
            if (k == 0) { Progression.donner(p, "cle:rare:1"); Progression.donner(p, "argent:1000"); gain = "1 clé rare + 1000 pièces (1re place !)"; }
            else if (k == 1) { Progression.donner(p, "cle:vote:2"); Progression.donner(p, "argent:500"); gain = "2 clés de vote + 500 pièces (2e place)"; }
            else if (k == 2) { Progression.donner(p, "cle:vote:1"); Progression.donner(p, "argent:300"); gain = "1 clé de vote + 300 pièces (3e place)"; }
            else { Progression.donner(p, "argent:100"); gain = "100 pièces de participation"; }
            Joueurs.stat(p, "evenements", 1);
            Progression.ajouterXp(p, k == 0 ? 120 : 60, nom(type));
            Progression.verifierSucces(p);
            Joueurs.sauver(p);
            p.sendSystemMessage(Component.literal("🎁 Récompense : " + gain).withStyle(ChatFormatting.GREEN));
        }
        return msg.toString();
    }
    private static void point(ServerPlayer p, int n) { POINTS.merge(p.getUUID(), n, Integer::sum); }

    // ------------------------------------------------------------------ boss
    private static void invoquerBoss(ServerLevel a) {
        WitherSkeleton b = EntityType.WITHER_SKELETON.create(a);
        if (b == null) return;
        int joueurs = Math.max(1, a.players().size());
        double pv = 300 + 200.0 * joueurs;
        b.getAttribute(Attributes.MAX_HEALTH).setBaseValue(pv);
        b.setHealth((float) pv);
        b.getAttribute(Attributes.SCALE).setBaseValue(2.5);
        b.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
        b.getAttribute(Attributes.ARMOR).setBaseValue(12);
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.3);
        b.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        b.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(64);
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
        b.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        for (EquipmentSlot sl : EquipmentSlot.values()) b.setDropChance(sl, 0f);
        b.setCustomName(Component.literal("☄ Le Dévoreur d'Étoiles").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD));
        b.setCustomNameVisible(true);
        b.setPersistenceRequired();
        b.setGlowingTag(true);
        b.addTag("pmc_evt");
        b.addTag("pmc_boss");
        b.moveTo(CENTRE.x, CENTRE.y, CENTRE.z, 0, 0);
        a.addFreshEntity(b);
        boss = b.getUUID();
        barre = new ServerBossEvent(b.getCustomName(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
        a.sendParticles(ParticleTypes.EXPLOSION_EMITTER, CENTRE.x, CENTRE.y + 1, CENTRE.z, 3, 1, 1, 1, 0);
        finMs = System.currentTimeMillis() + 15 * 60_000L;
    }

    private static void bossSeconde(MinecraftServer s, ServerLevel a, long now) {
        Entity e = boss == null ? null : a.getEntity(boss);
        if (!(e instanceof LivingEntity b) || !b.isAlive()) {
            if (e == null && now > debut + 5000) terminer(s, "☄ Le boss a disparu…");
            return;
        }
        float vie = b.getHealth() / b.getMaxHealth();
        if (barre != null) {
            barre.setProgress(vie);
            for (ServerPlayer p : a.players()) barre.addPlayer(p);
        }
        if (now > finMs) { b.discard(); terminer(s, "☄ Le Dévoreur d'Étoiles s'est échappé… Il reviendra !"); return; }
        if (b.position().distanceTo(CENTRE) > R + 4 || b.getY() < Y - 5) b.teleportTo(CENTRE.x, CENTRE.y, CENTRE.z);
        List<ServerPlayer> cibles = cibles(a);
        if (cibles.isEmpty()) return;
        // pluie d'étoiles
        if (secondes % 7 == 0) {
            for (int k = 0; k < Math.min(3, cibles.size()); k++) {
                ServerPlayer p = cibles.get(RND.nextInt(cibles.size()));
                LightningBolt l = EntityType.LIGHTNING_BOLT.create(a);
                if (l != null) { l.moveTo(p.getX(), p.getY(), p.getZ()); l.setVisualOnly(true); a.addFreshEntity(l); }
                p.hurt(a.damageSources().magic(), 5);
            }
        }
        // phase 2 : éclats stellaires
        if (vie < 0.66f && secondes % 15 == 0) {
            long sbires = a.getEntities((Entity) null, b.getBoundingBox().inflate(40), x -> x.getTags().contains("pmc_sbire")).size();
            for (int k = 0; k < 3 && sbires + k < 8; k++) {
                Vex v = EntityType.VEX.create(a);
                if (v == null) continue;
                v.moveTo(b.getX() + RND.nextGaussian() * 2, b.getY() + 3, b.getZ() + RND.nextGaussian() * 2, 0, 0);
                v.getAttribute(Attributes.MAX_HEALTH).setBaseValue(8);
                v.setHealth(8);
                v.setCustomName(Component.literal("Éclat stellaire").withStyle(ChatFormatting.LIGHT_PURPLE));
                v.addTag("pmc_evt");
                v.addTag("pmc_sbire");
                v.setLimitedLife(20 * 40);
                a.addFreshEntity(v);
            }
        }
        // phase 3 : onde de choc
        if (vie < 0.33f) {
            b.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 1, false, false));
            if (secondes % 6 == 0) {
                a.sendParticles(ParticleTypes.SONIC_BOOM, b.getX(), b.getY() + 1, b.getZ(), 1, 0, 0, 0, 0);
                a.playSound(null, b.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1f, 0.8f);
                for (ServerPlayer p : cibles) {
                    Vec3 d = p.position().subtract(b.position());
                    if (d.length() > 8) continue;
                    Vec3 pousse = d.normalize().scale(1.6).add(0, 0.6, 0);
                    p.setDeltaMovement(pousse);
                    p.hurtMarked = true;
                    p.hurt(a.damageSources().mobAttack(b), 6);
                }
            }
        }
    }

    private static List<ServerPlayer> cibles(ServerLevel a) { return a.players().stream().filter(p -> !p.isCreative() && !p.isSpectator()).toList(); }

    static void degats(LivingDamageEvent.Post e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p)) return;
        if (e.getEntity().getTags().contains("pmc_boss")) DEGATS.merge(p.getUUID(), e.getNewDamage(), Float::sum);
        if (e.getEntity().getTags().contains("pmc_pinata") && e.getEntity().level() instanceof ServerLevel a) pinataTouchee(a, e.getEntity(), p, e.getNewDamage());
    }

    static void mort(LivingDeathEvent e) {
        LivingEntity m = e.getEntity();
        if (m instanceof ServerPlayer p && p.level().dimension() == ARENE) {
            // pas de vraie mort dans l'arène : on garde ses objets et on repart du centre
            e.setCanceled(true);
            p.setHealth(p.getMaxHealth());
            p.clearFire();
            p.removeAllEffects();
            p.teleportTo((ServerLevel) p.level(), CENTRE.x, CENTRE.y, CENTRE.z, p.getYRot(), 0);
            p.sendSystemMessage(Component.literal("💫 K.O. ! Tu repars du centre de l'arène (tu gardes tes objets).").withStyle(ChatFormatting.LIGHT_PURPLE));
            return;
        }
        if (m.getServer() == null) return;
        if (m.getTags().contains("pmc_boss")) bossVaincu(m.getServer());
        if (m.getTags().contains("pmc_vague") && e.getSource().getEntity() instanceof ServerPlayer p) point(p, m.getTags().contains("pmc_gardien") ? 10 : 1);
        if (m.getTags().contains("pmc_pinata")) pinataCassee(m.getServer(), m);
    }

    static void butin(LivingDropsEvent e) {
        if (e.getEntity().getTags().contains("pmc_evt")) e.setCanceled(true);
    }

    private static void bossVaincu(MinecraftServer s) {
        List<Map.Entry<UUID, Float>> top = new ArrayList<>(DEGATS.entrySet());
        top.sort((x, y) -> Float.compare(y.getValue(), x.getValue()));
        StringBuilder msg = new StringBuilder("☄ Le Dévoreur d'Étoiles est vaincu !");
        for (int k = 0; k < Math.min(3, top.size()); k++) {
            ServerPlayer p = s.getPlayerList().getPlayer(top.get(k).getKey());
            msg.append(k == 0 ? "  🥇 " : k == 1 ? "  🥈 " : "  🥉 ").append(p != null ? nomJ(p) : "?")
                .append(" (").append(Math.round(top.get(k).getValue())).append(")");
        }
        for (Map.Entry<UUID, Float> x : top) {
            ServerPlayer p = s.getPlayerList().getPlayer(x.getKey());
            if (p == null || x.getValue() < 1) continue;
            Progression.donner(p, "cle:rare:1");
            Progression.donner(p, "argent:1500");
            if (top.get(0) == x) { Progression.donner(p, "cle:cosmetique:1"); Progression.donner(p, "cle:planete:1"); }
            Joueurs.stat(p, "boss", 1);
            Progression.ajouterXp(p, 150, "boss vaincu");
            Progression.verifierSucces(p);
            Joueurs.sauver(p);
            p.sendSystemMessage(Component.literal("🎁 Récompense : 1 clé rare + 1500 pièces" + (top.get(0) == x ? " + 1 clé cosmétique + 1 clé planète (meilleur dégâts !)" : "")).withStyle(ChatFormatting.GREEN));
        }
        ServerLevel a = s.getLevel(ARENE);
        if (a != null) {
            a.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, CENTRE.x, CENTRE.y + 2, CENTRE.z, 300, 4, 3, 4, 0.5);
            for (Entity e : a.getAllEntities()) if (e.getTags().contains("pmc_sbire")) e.discard();
        }
        terminer(s, msg.toString());
    }

    // ------------------------------------------------------------------ pluie de cadeaux
    private static void dropSeconde(MinecraftServer s, ServerLevel a, long now) {
        if (now > finMs) {
            for (UUID u : PARTICIPANTS) {
                ServerPlayer p = s.getPlayerList().getPlayer(u);
                if (p == null) continue;
                Joueurs.stat(p, "drops", 1);
                Progression.ajouterXp(p, 50, "pluie de cadeaux");
                Joueurs.sauver(p);
            }
            terminer(s, "🎁 La pluie de cadeaux est terminée ! Merci d'être venus.");
            return;
        }
        JsonObject cles = Donnees.clesGive(s);
        for (int k = 0; k < 2 + a.players().size() / 3; k++) {
            double ang = RND.nextDouble() * Math.PI * 2, r = Math.sqrt(RND.nextDouble()) * (R - 4);
            ItemEntity ie = new ItemEntity(a, Math.cos(ang) * r + 0.5, Y + 18, Math.sin(ang) * r + 0.5, tirage(a, cles));
            ie.setDefaultPickUpDelay();
            ie.addTag("pmc_evt");
            a.addFreshEntity(ie);
            a.sendParticles(ParticleTypes.FIREWORK, ie.getX(), ie.getY(), ie.getZ(), 6, 0.2, 0.2, 0.2, 0.05);
        }
    }

    private static ItemStack tirage(ServerLevel a, JsonObject cles) {
        int t = RND.nextInt(1000);
        if (t < 25 && cles.has("rare")) return depuisGive(a, cles.get("rare").getAsString());
        if (t < 90 && cles.has("vote")) return depuisGive(a, cles.get("vote").getAsString());
        if (t < 95) return new ItemStack(Items.ENCHANTED_GOLDEN_APPLE);
        if (t < 170) return new ItemStack(Items.DIAMOND, 1 + RND.nextInt(2));
        if (t < 290) return new ItemStack(Items.EMERALD, 2 + RND.nextInt(4));
        if (t < 360) return new ItemStack(Items.GOLDEN_APPLE);
        if (t < 470) return new ItemStack(Items.EXPERIENCE_BOTTLE, 2 + RND.nextInt(4));
        if (t < 520) return new ItemStack(Items.NAME_TAG);
        if (t < 760) return new ItemStack(Items.IRON_INGOT, 3 + RND.nextInt(6));
        return new ItemStack(Items.GOLD_INGOT, 2 + RND.nextInt(4));
    }

    private static ItemStack depuisGive(ServerLevel a, String give) {
        try {
            ItemParser.ItemResult r = new ItemParser(a.registryAccess()).parse(new StringReader(give));
            return new ItemStack(r.item(), 1, r.components());
        } catch (Exception e) { return new ItemStack(Items.DIAMOND); }
    }

    // ------------------------------------------------------------------ survie aux vagues
    private static Vec3 bord(double rMin, double rMax) {
        double ang = RND.nextDouble() * Math.PI * 2, r = rMin + RND.nextDouble() * (rMax - rMin);
        return new Vec3(Math.cos(ang) * r + 0.5, Y + 1, Math.sin(ang) * r + 0.5);
    }

    private static Mob monstre(ServerLevel a, EntityType<? extends Mob> t, Vec3 pos, String... tags) {
        Mob m = t.create(a);
        if (m == null) return null;
        m.moveTo(pos.x, pos.y, pos.z, RND.nextFloat() * 360, 0);
        m.setPersistenceRequired();
        m.addTag("pmc_evt");
        for (String x : tags) m.addTag(x);
        m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));   // pas de combustion au soleil
        for (EquipmentSlot sl : EquipmentSlot.values()) m.setDropChance(sl, 0f);
        if (m.getAttribute(Attributes.FOLLOW_RANGE) != null) m.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(64);
        a.addFreshEntity(m);
        return m;
    }

    private static void lancerVague(MinecraftServer s, ServerLevel a) {
        vague++;
        prochaineVague = 0;
        int joueurs = Math.max(1, cibles(a).size());
        int n = Math.min(30, (3 + vague * 2) * (1 + (joueurs - 1) / 2));
        List<EntityType<? extends Mob>> types = new ArrayList<>(List.of(EntityType.ZOMBIE));
        if (vague >= 2) types.add(EntityType.SKELETON);
        if (vague >= 3) { types.add(EntityType.SPIDER); types.add(EntityType.HUSK); }
        if (vague >= 4) { types.add(EntityType.STRAY); types.add(EntityType.VINDICATOR); }
        for (int k = 0; k < n; k++) monstre(a, types.get(RND.nextInt(types.size())), bord(14, R - 3), "pmc_vague");
        if (vague == VAGUES) {
            Mob g = monstre(a, EntityType.RAVAGER, bord(10, 14), "pmc_vague", "pmc_gardien");
            if (g != null) {
                g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100 + 50.0 * joueurs);
                g.setHealth(g.getMaxHealth());
                g.setCustomName(Component.literal("👑 Le Gardien de l'arène").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
                g.setCustomNameVisible(true);
                g.setGlowingTag(true);
            }
        }
        finVague = System.currentTimeMillis() + 120_000;
        if (barre != null) barre.setName(Component.literal("🧟 Vague " + vague + " / " + VAGUES + (vague == VAGUES ? " : le Gardien !" : "")));
        for (ServerPlayer p : a.players()) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("Vague " + vague).withStyle(ChatFormatting.RED)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(n + " monstres" + (vague == VAGUES ? " + le Gardien" : "")).withStyle(ChatFormatting.GRAY)));
        }
        a.playSound(null, BlockPos.containing(CENTRE), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2f, 1f);
    }

    private static void vaguesSeconde(MinecraftServer s, ServerLevel a, long now) {
        if (cibles(a).isEmpty() && now > debut + 30_000) { terminer(s, classement(s, "🧟 Plus personne dans l'arène : la survie s'arrête.", "monstres")); return; }
        if (now > finMs) { terminer(s, classement(s, "🧟 Le temps est écoulé !", "monstres")); return; }
        if (vague == 0) { if (now >= prochaineVague) lancerVague(s, a); return; }
        long restants = a.getEntities((Entity) null, new net.minecraft.world.phys.AABB(-40, Y - 20, -40, 40, Y + 40, 40), x -> x.getTags().contains("pmc_vague") && x.isAlive()).size();
        if (restants > 0 && now < finVague) return;
        if (restants > 0) for (Entity e : a.getAllEntities()) if (e.getTags().contains("pmc_vague")) e.discard();   // vague trop longue : on passe à la suite
        if (vague >= VAGUES) { terminer(s, classement(s, "🧟 Les 5 vagues sont repoussées, bravo !", "monstres")); return; }
        if (prochaineVague == 0) {   // vague finie : 5 s de pause, un peu de soin
            prochaineVague = now + 5000;
            for (ServerPlayer p : a.players()) p.sendSystemMessage(Component.literal("✔ Vague " + vague + " terminée ! La suivante arrive dans 5 secondes…").withStyle(ChatFormatting.GREEN));
            for (ServerPlayer p : cibles(a)) p.heal(6);
        } else if (now >= prochaineVague) lancerVague(s, a);
    }

    // ------------------------------------------------------------------ piñata géante
    private static void invoquerPinata(ServerLevel a) {
        Mob p = EntityType.PIG.create(a);
        if (p == null) return;
        int joueurs = Math.max(1, a.players().size());
        double pv = 150 + 100.0 * joueurs;
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(pv);
        p.setHealth((float) pv);
        p.getAttribute(Attributes.SCALE).setBaseValue(3);
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        p.setNoAi(true);
        p.setCustomName(Component.literal("🪅 Piñata").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
        p.setCustomNameVisible(true);
        p.setGlowingTag(true);
        p.setPersistenceRequired();
        p.addTag("pmc_evt");
        p.addTag("pmc_pinata");
        p.moveTo(CENTRE.x, CENTRE.y, CENTRE.z, 0, 0);
        a.addFreshEntity(p);
        boss = p.getUUID();
        a.sendParticles(ParticleTypes.HAPPY_VILLAGER, CENTRE.x, CENTRE.y + 2, CENTRE.z, 60, 2, 2, 2, 0);
    }

    private static void pinataTouchee(ServerLevel a, LivingEntity pin, ServerPlayer p, float degats) {
        point(p, Math.max(1, Math.round(degats)));
        if (RND.nextInt(3) != 0) return;
        ItemEntity ie = new ItemEntity(a, pin.getX(), pin.getY() + 2.5, pin.getZ(), tirage(a, Donnees.clesGive(a.getServer())));
        ie.setDeltaMovement(RND.nextGaussian() * 0.25, 0.45, RND.nextGaussian() * 0.25);
        ie.setPickUpDelay(10);
        a.addFreshEntity(ie);
        a.sendParticles(ParticleTypes.FIREWORK, pin.getX(), pin.getY() + 2, pin.getZ(), 8, 0.5, 0.5, 0.5, 0.1);
    }

    private static void pinataCassee(MinecraftServer s, LivingEntity pin) {
        if (!(pin.level() instanceof ServerLevel a)) return;
        JsonObject cles = Donnees.clesGive(s);
        for (int k = 0; k < 20 + 5 * a.players().size(); k++) {
            ItemEntity ie = new ItemEntity(a, pin.getX(), pin.getY() + 2, pin.getZ(), tirage(a, cles));
            ie.setDeltaMovement(RND.nextGaussian() * 0.4, 0.5 + RND.nextDouble() * 0.4, RND.nextGaussian() * 0.4);
            ie.setPickUpDelay(20);
            a.addFreshEntity(ie);
        }
        a.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, pin.getX(), pin.getY() + 2, pin.getZ(), 200, 2, 2, 2, 0.6);
        a.playSound(null, pin.blockPosition(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.MASTER, 2f, 1f);
        terminer(s, classement(s, "🪅 La piñata a éclaté ! Ramassez vite les cadeaux !", "coups"));
    }

    private static void pinataSeconde(MinecraftServer s, ServerLevel a, long now) {
        Entity e = boss == null ? null : a.getEntity(boss);
        if (e instanceof LivingEntity l && l.isAlive() && barre != null)
            barre.setName(Component.literal("🪅 Piñata : " + Math.round(l.getHealth()) + " PV"));
        if (now > finMs) { if (e != null) e.discard(); terminer(s, classement(s, "🪅 La piñata s'est envolée… Elle reviendra !", "coups")); }
    }

    // ------------------------------------------------------------------ chasse aux étoiles
    private static void chasseSeconde(MinecraftServer s, ServerLevel a, long now) {
        if (now > finMs) {
            for (ItemEntity e : ETOILES) e.discard();
            ETOILES.clear();
            terminer(s, classement(s, "⭐ La chasse aux étoiles est terminée !", "étoiles"));
            return;
        }
        ETOILES.removeIf(e -> e.isRemoved());
        int max = Math.min(40, 8 + 3 * cibles(a).size());
        for (int k = 0; k < 3 && ETOILES.size() < max; k++) etoile(a, false);
        if (secondes % 20 == 0) {
            etoile(a, true);
            for (ServerPlayer p : a.players()) p.sendSystemMessage(Component.literal("🌟 Une super étoile est apparue : elle vaut 5 points !").withStyle(ChatFormatting.GOLD));
        }
    }

    private static void etoile(ServerLevel a, boolean superE) {
        Vec3 v = bord(0, R - 3);
        ItemEntity e = new ItemEntity(a, v.x, Y + 1.2, v.z, new ItemStack(superE ? Items.END_CRYSTAL : Items.NETHER_STAR));
        e.setNeverPickUp();
        e.setUnlimitedLifetime();
        e.setDeltaMovement(0, 0.1, 0);
        e.setGlowingTag(true);
        e.addTag("pmc_evt");
        if (superE) e.addTag("pmc_super");
        a.addFreshEntity(e);
        ETOILES.add(e);
    }

    private static void chasseTick(ServerLevel a) {
        List<ServerPlayer> c = cibles(a);
        Iterator<ItemEntity> it = ETOILES.iterator();
        while (it.hasNext()) {
            ItemEntity e = it.next();
            if (e.isRemoved()) { it.remove(); continue; }
            for (ServerPlayer p : c) {
                if (p.distanceToSqr(e) > 2.2) continue;
                boolean sup = e.getTags().contains("pmc_super");
                point(p, sup ? 5 : 1);
                a.sendParticles(sup ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.END_ROD, e.getX(), e.getY() + 0.3, e.getZ(), sup ? 30 : 8, 0.3, 0.3, 0.3, 0.1);
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.7f, sup ? 0.8f : 1.4f);
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(Component.literal("⭐ " + POINTS.getOrDefault(p.getUUID(), 0) + " étoiles").withStyle(ChatFormatting.YELLOW)));
                e.discard();
                it.remove();
                break;
            }
        }
    }

    // ------------------------------------------------------------------ spleef
    private static boolean debutSpleef(MinecraftServer s, ServerLevel a) {
        BlockState neige = Blocks.SNOW_BLOCK.defaultBlockState();
        for (int x = -SPLEEF_R; x <= SPLEEF_R; x++) for (int z = -SPLEEF_R; z <= SPLEEF_R; z++)
            if (x * x + z * z <= SPLEEF_R * SPLEEF_R) pose(a, x, SPLEEF_Y, z, neige);
        VIVANTS.clear();
        for (ServerPlayer p : cibles(a)) {
            VIVANTS.add(p.getUUID());
            Vec3 v = bord(0, SPLEEF_R - 3);
            p.teleportTo(a, v.x, SPLEEF_Y + 1, v.z, RND.nextFloat() * 360, 0);
            p.fallDistance = 0;
            ItemStack pelle = new ItemStack(Items.NETHERITE_SHOVEL);
            CompoundTag t = new CompoundTag();
            t.putBoolean("pmc_evt", true);
            pelle.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
            pelle.set(DataComponents.CUSTOM_NAME, Component.literal("❄ Pelle de spleef").withStyle(st -> st.withColor(ChatFormatting.AQUA).withItalic(false)));
            if (!p.getInventory().add(pelle)) p.drop(pelle, false);
        }
        depart = VIVANTS.size();
        if (depart == 0) { terminer(s, "❄ Personne dans l'arène : pas de spleef cette fois."); return false; }
        for (ServerPlayer p : a.players()) p.sendSystemMessage(Component.literal("❄ Casse la neige sous les autres avec ta pelle. Le dernier sur la plateforme gagne !").withStyle(ChatFormatting.AQUA));
        return true;
    }

    private static void spleefTick(MinecraftServer s, ServerLevel a) {
        for (UUID u : new ArrayList<>(VIVANTS)) {
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            if (p == null || p.level() != a || p.getY() < SPLEEF_Y - 2) {
                VIVANTS.remove(u);
                POINTS.put(u, depart - VIVANTS.size());   // plus on tombe tard, plus on marque
                if (p != null && p.level() == a) {
                    Vec3 v = bord(15, R - 3);
                    p.teleportTo(a, v.x, Y + 1, v.z, p.getYRot(), 0);
                    p.fallDistance = 0;
                }
                String n = p != null ? nomJ(p) : "un joueur";
                for (ServerPlayer o : a.players()) o.sendSystemMessage(Component.literal("❄ " + n + " est tombé ! Encore " + VIVANTS.size() + " en jeu.").withStyle(ChatFormatting.GRAY));
            }
        }
    }

    private static void spleefSeconde(MinecraftServer s, ServerLevel a, long now) {
        if (barre != null) barre.setName(Component.literal("❄ Spleef : " + VIVANTS.size() + " en jeu"));
        boolean fin = depart >= 2 ? VIVANTS.size() <= 1 : VIVANTS.isEmpty();
        if (!fin && now <= finMs) return;
        for (UUID u : VIVANTS) POINTS.put(u, depart + 1);
        terminer(s, classement(s, VIVANTS.size() == 1 && depart >= 2 ? "❄ Spleef terminé : un seul survivant !" : "❄ Spleef terminé !", "pts"));
    }

    /** Plateforme retirée et pelles reprises. */
    private static void finSpleef(MinecraftServer s) {
        ServerLevel a = s.getLevel(ARENE);
        if (a != null) for (int x = -SPLEEF_R; x <= SPLEEF_R; x++) for (int z = -SPLEEF_R; z <= SPLEEF_R; z++)
            if (a.getBlockState(new BlockPos(x, SPLEEF_Y, z)).is(Blocks.SNOW_BLOCK)) pose(a, x, SPLEEF_Y, z, Blocks.AIR.defaultBlockState());
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            for (int k = 0; k < p.getInventory().getContainerSize(); k++) {
                ItemStack st = p.getInventory().getItem(k);
                CustomData cd = st.get(DataComponents.CUSTOM_DATA);
                if (cd != null && cd.copyTag().getBoolean("pmc_evt")) p.getInventory().setItem(k, ItemStack.EMPTY);
            }
        }
        VIVANTS.clear();
    }

    // ------------------------------------------------------------------ quiz express (dans le chat)
    private static final String[][] QUIZ = {
        { "Combien de blocs d'obsidienne faut-il au minimum pour un portail du Nether ?", "10", "dix" },
        { "Quel minerai faut-il pour fabriquer une table d'enchantement (en plus des livres et de l'obsidienne) ?", "diamant", "diamants" },
        { "Quel mob explose quand il s'approche de toi ?", "creeper", "le creeper" },
        { "Combien de cœurs a un joueur au maximum sans effet ?", "10", "dix" },
        { "Quel objet faut-il lancer pour trouver une forteresse de l'End ?", "oeil de l'ender", "oeil de l ender", "oeil d ender", "oeil de lender", "eye of ender" },
        { "Quelle nourriture redonne le plus de saturation : la carotte dorée ou le steak ?", "carotte doree", "la carotte doree" },
        { "Comment s'appelle le boss qui vit dans l'End ?", "ender dragon", "dragon", "dragon de l'end", "dragon de l end", "l'ender dragon", "enderdragon" },
        { "Quel bloc faut-il pour faire pousser des champignons géants (en plus d'un champignon) ?", "poudre d'os", "poudre d os", "os" },
        { "Combien de laine faut-il pour fabriquer un lit ?", "3", "trois" },
        { "Quel mob laisse tomber des perles de l'Ender ?", "enderman", "l'enderman", "endermen" },
        { "Quel minerai sert à fabriquer de la redstone ?", "redstone", "minerai de redstone" },
        { "Quel animal peut-on traire avec un seau ?", "vache", "la vache", "chevre", "mooshroom" },
        { "Combien de lingots de fer faut-il pour un golem de fer ?", "36", "trente-six", "trente six" },
        { "Quel est le bloc le plus résistant qu'on peut miner en survie ?", "obsidienne", "obsidienne pleureuse", "netherite", "bloc de netherite" },
        { "Avec quoi apprivoise-t-on un loup ?", "os", "un os", "des os" },
        { "Avec quoi apprivoise-t-on un chat ?", "poisson", "poisson cru", "morue", "saumon", "cabillaud" },
        { "Quelle potion permet de respirer sous l'eau ?", "respiration aquatique", "potion de respiration aquatique", "apnee" },
        { "Dans quelle dimension trouve-t-on des débris antiques ?", "nether", "le nether" },
        { "Combien de jours dure une journée Minecraft en minutes réelles ?", "20", "vingt", "20 minutes" },
        { "Quel mob a peur des chats ?", "creeper", "les creepers", "phantom", "phantoms" },
        { "Quelle plante pousse dans le Nether et sert aux potions ?", "verrue du nether", "verrues du nether", "netherwart" },
        { "Quel bloc tombe quand on casse de l'herbe avec une pelle en soie ?", "herbe", "bloc d'herbe", "bloc d herbe" },
        { "Combien de pièces d'armure un joueur peut-il porter en même temps ?", "4", "quatre" },
        { "Quel métal sert à fabriquer un paratonnerre ?", "cuivre", "lingot de cuivre", "lingots de cuivre" },
        { "Quel mob vole et attaque les joueurs qui ne dorment pas ?", "phantom", "le phantom", "phantoms", "fantome" },
        { "Quelle est la couleur du mouton le plus rare naturellement ?", "rose", "le rose" },
        { "Quelle hauteur maximale peut-on construire en 1.21 ?", "320", "319" },
        { "Quel outil faut-il pour récolter de la toile d'araignée et garder le bloc ?", "cisailles", "cisaille" },
        { "Quel mob se transforme en sorcière quand la foudre le touche ?", "villageois", "un villageois", "le villageois" },
        { "Combien de blocs de fer faut-il pour une enclume ?", "3", "trois" },
        { "Quelle nourriture rend la vie et donne Absorption ?", "pomme doree", "pomme en or", "pomme d'or", "pommes dorees" },
        { "Quel est le nom du serveur sur lequel tu joues ?", "planetmc", "planet mc" },
    };

    private static String normaliser(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        n = n.replace('’', '\'').replaceAll("[^a-z0-9' -]", " ").replaceAll("\\s+", " ").trim();
        return n.replaceAll("^(le |la |les |un |une |des |du |de |l')", "").trim();
    }

    private static void debutQuiz(MinecraftServer s) {
        RESTANTES.clear();
        Collections.addAll(RESTANTES, QUIZ);
        Collections.shuffle(RESTANTES, RND);
        posees = 0; question = null; prochaineQuestion = System.currentTimeMillis() + 3000;
        finMs = System.currentTimeMillis() + 10 * 60_000L;
        s.getPlayerList().broadcastSystemMessage(Component.literal("❓ Quiz express : " + QUESTIONS + " questions. Le premier qui écrit la bonne réponse dans le chat gagne le point !").withStyle(ChatFormatting.AQUA), false);
    }

    private static void quizSeconde(MinecraftServer s, long now) {
        if (question != null && now > finQuestion) {
            s.getPlayerList().broadcastSystemMessage(Component.literal("⌛ Personne n'a trouvé ! La réponse était : ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(question[1]).withStyle(ChatFormatting.YELLOW)), false);
            question = null; prochaineQuestion = now + 4000;
            return;
        }
        if (question != null || now < prochaineQuestion) return;
        if (posees >= QUESTIONS || RESTANTES.isEmpty() || now > finMs) { terminer(s, classement(s, "❓ Le quiz est terminé !", "pts")); return; }
        question = RESTANTES.remove(0);
        posees++;
        finQuestion = now + 30_000;
        s.getPlayerList().broadcastSystemMessage(Component.literal("❓ Question " + posees + "/" + QUESTIONS + " : ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
            .append(Component.literal(question[0]).withStyle(ChatFormatting.WHITE)), false);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.MASTER, 0.7f, 1.5f);
    }

    /** Message du chat : bonne réponse au quiz ? */
    static void chat(ServerChatEvent e) {
        if (!"quiz".equals(type) || !enCours || question == null) return;
        String r = normaliser(e.getRawText());
        boolean bon = false;
        for (int k = 1; k < question.length; k++) if (r.equals(normaliser(question[k]))) bon = true;
        if (!bon) return;
        ServerPlayer p = e.getPlayer();
        MinecraftServer s = p.server;
        String rep = question[1];
        question = null;
        prochaineQuestion = System.currentTimeMillis() + 4000;
        point(p, 1);
        s.execute(() -> {
            s.getPlayerList().broadcastSystemMessage(Component.literal("✔ " + nomJ(p) + " a trouvé : ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(rep).withStyle(ChatFormatting.YELLOW)).append(Component.literal(" (" + POINTS.get(p.getUUID()) + " pt)").withStyle(ChatFormatting.GRAY)), false);
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 0.8f, 1.4f);
        });
    }

    // ------------------------------------------------------------------ heure de chance (tout le serveur)
    private static void chanceEffets(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            p.addEffect(new MobEffectInstance(MobEffects.LUCK, 30 * 20, 0, true, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 30 * 20, 0, true, false, true));
            PARTICIPANTS.add(p.getUUID());
        }
    }

    private static void chanceSeconde(MinecraftServer s, long now) {
        if (secondes % 20 == 0) chanceEffets(s);
        if (now <= finMs) return;
        for (UUID u : PARTICIPANTS) {
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            if (p != null) { Progression.ajouterXp(p, 30, "heure de chance"); Joueurs.sauver(p); }
        }
        terminer(s, "🍀 L'heure de chance est terminée ! Merci d'en avoir profité.");
    }

    /** XP doublée pendant l'heure de chance. */
    static void xp(PlayerXpEvent.XpChange e) {
        if ("chance".equals(type) && enCours && e.getAmount() > 0) e.setAmount(e.getAmount() * 2);
    }

    // ------------------------------------------------------------------ arène
    private static void construireArene(MinecraftServer s) {
        ServerLevel a = s.getLevel(ARENE);
        if (a == null || a.getBlockState(new BlockPos(0, Y, 0)).is(Blocks.SEA_LANTERN)) return;   // déjà construite
        BlockState sol = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), bord = Blocks.PURPUR_BLOCK.defaultBlockState(),
            anneau = Blocks.AMETHYST_BLOCK.defaultBlockState(), coeur = Blocks.OBSIDIAN.defaultBlockState(), dessous = Blocks.SMOOTH_BASALT.defaultBlockState();
        for (int x = -R - 1; x <= R + 1; x++) for (int z = -R - 1; z <= R + 1; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > R + 0.5) continue;
            BlockState b = d >= R - 1.5 ? bord : Math.abs(d - 12) < 0.6 ? anneau : d <= 3.2 ? coeur : sol;
            pose(a, x, Y, z, b);
            pose(a, x, Y - 1, z, dessous);
            if (d > R - 0.5) for (int h = 1; h <= 6; h++) pose(a, x, Y + h, z, Blocks.BARRIER.defaultBlockState());   // mur invisible
        }
        pose(a, 0, Y, 0, Blocks.SEA_LANTERN.defaultBlockState());
        for (int k = 0; k < 8; k++) {
            double ang = k * Math.PI / 4;
            int lx = (int) Math.round(Math.cos(ang) * 17), lz = (int) Math.round(Math.sin(ang) * 17);
            pose(a, lx, Y, lz, Blocks.SEA_LANTERN.defaultBlockState());
            int px = (int) Math.round(Math.cos(ang + Math.PI / 8) * (R - 2)), pz = (int) Math.round(Math.sin(ang + Math.PI / 8) * (R - 2));
            for (int h = 1; h <= 6; h++) pose(a, px, Y + h, pz, Blocks.CRYING_OBSIDIAN.defaultBlockState());
            pose(a, px, Y + 7, pz, Blocks.END_ROD.defaultBlockState());
        }
        PlanetMC.LOGGER.info("Arène PlanetMC construite.");
    }

    private static void pose(ServerLevel a, int x, int y, int z, BlockState b) { a.setBlock(new BlockPos(x, y, z), b, Block.UPDATE_CLIENTS); }

    static void protegerCasse(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.level().dimension() != ARENE) return;
        // spleef : la neige de la plateforme se casse d'un coup, sans boule de neige
        if ("spleef".equals(type) && enCours && e.getPos().getY() == SPLEEF_Y && e.getState().is(Blocks.SNOW_BLOCK)) {
            e.setCanceled(true);
            ((ServerLevel) p.level()).setBlock(e.getPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        if (!p.hasPermissions(2)) e.setCanceled(true);
    }

    static void protegerPose(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.level().dimension() == ARENE && !p.hasPermissions(2)) e.setCanceled(true);
    }

    // ------------------------------------------------------------------ aller / revenir
    static void rejoindre(ServerPlayer p) {
        ServerLevel a = p.server.getLevel(ARENE);
        if (type == null) { p.sendSystemMessage(Component.literal("Aucun événement en cours. Le prochain est annoncé dans le chat et sur Discord.").withStyle(ChatFormatting.GRAY)); return; }
        if (fini) { p.sendSystemMessage(Component.literal("L'événement est terminé.").withStyle(ChatFormatting.GRAY)); return; }
        if (!arene(type)) {
            p.sendSystemMessage(Component.literal(nom(type) + " : ").withStyle(ChatFormatting.GOLD).append(Component.literal(
                "quiz".equals(type) ? "réponds aux questions directement dans le chat !" : "rien à faire, tout le serveur en profite où qu'il soit !").withStyle(ChatFormatting.YELLOW)));
            return;
        }
        if (a == null) return;
        if ("spleef".equals(type) && enCours) p.sendSystemMessage(Component.literal("Le spleef a déjà commencé : tu peux regarder depuis le bord de l'arène.").withStyle(ChatFormatting.GRAY));
        if (p.level().dimension() != ARENE) {
            CompoundTag r = new CompoundTag();
            r.putString("dim", p.level().dimension().location().toString());
            r.putDouble("x", p.getX()); r.putDouble("y", p.getY()); r.putDouble("z", p.getZ());
            r.putFloat("yaw", p.getYRot()); r.putFloat("pitch", p.getXRot());
            p.getPersistentData().put("pmc_retour", r);
        }
        double ang = RND.nextDouble() * Math.PI * 2, d = "spleef".equals(type) ? 17 : 9;
        p.teleportTo(a, Math.cos(ang) * d + 0.5, Y + 1, Math.sin(ang) * d + 0.5, (float) Math.toDegrees(ang) + 90, 0);
        p.sendSystemMessage(Component.literal("Bienvenue dans l'arène ! Ici tu ne perds rien en mourant. /evenement quitter pour repartir.").withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    static void retour(ServerPlayer p) {
        CompoundTag r = p.getPersistentData().getCompound("pmc_retour");
        ServerLevel l = null;
        if (r.contains("dim")) l = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(r.getString("dim"))));
        if (l == null || l.dimension() == ARENE) {
            l = p.server.overworld();
            BlockPos sp = l.getSharedSpawnPos();
            p.teleportTo(l, sp.getX() + 0.5, sp.getY(), sp.getZ() + 0.5, 0, 0);
        } else p.teleportTo(l, r.getDouble("x"), r.getDouble("y"), r.getDouble("z"), r.getFloat("yaw"), r.getFloat("pitch"));
        p.getPersistentData().remove("pmc_retour");
    }

    static void connexion(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.level().dimension() == ARENE && (type == null || fini)) retour(p);
    }

    /** Texte pour le menu (vide = rien en cours). */
    static String enCoursTexte() {
        if (type == null || fini) return "";
        if (!enCours) return nom(type) + " — dans " + Donnees.duree(Math.max(60000, debut - System.currentTimeMillis()));
        return nom(type) + " — en cours !";
    }

    /** État pour le panneau (ligne « [PlanetMC] EVT … » écrite dans la console par /evenement etat). */
    static String etatJson() {
        JsonObject o = new JsonObject();
        o.addProperty("type", type == null ? "" : type);
        o.addProperty("enCours", enCours);
        o.addProperty("fini", fini);
        o.addProperty("dans", type == null || enCours ? 0 : Math.max(0, (debut - System.currentTimeMillis()) / 1000));
        return o.toString();
    }

    // ------------------------------------------------------------------ commandes
    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("evenement")
            .executes(c -> { rejoindre(c.getSource().getPlayerOrException()); return 1; })
            .then(Commands.literal("quitter").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                if (p.level().dimension() == ARENE) retour(p);
                return 1;
            }))
            .then(Commands.literal("liste").requires(s -> s.hasPermission(2)).executes(c -> {
                for (Type t : TYPES.values()) c.getSource().sendSuccess(() -> Component.literal(t.id() + " : ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(t.nom() + " — " + t.desc()).withStyle(ChatFormatting.GRAY)), false);
                return 1;
            }))
            .then(Commands.literal("etat").requires(s -> s.hasPermission(2)).executes(c -> {
                c.getSource().sendSuccess(() -> Component.literal("[PlanetMC] EVT " + etatJson()), false);
                return 1;
            }))
            .then(Commands.literal("lancer").requires(s -> s.hasPermission(2))
                .then(Commands.argument("type", StringArgumentType.word()).suggests((c, b) -> { TYPES.keySet().forEach(b::suggest); return b.buildFuture(); })
                    .executes(c -> lancer(c.getSource(), StringArgumentType.getString(c, "type"), 1))
                    .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 120))
                        .executes(c -> lancer(c.getSource(), StringArgumentType.getString(c, "type"), IntegerArgumentType.getInteger(c, "minutes"))))))
            .then(Commands.literal("arreter").requires(s -> s.hasPermission(2)).executes(c -> {
                boolean rien = type == null;
                arreter(c.getSource().getServer(), true);
                c.getSource().sendSuccess(() -> Component.literal(rien ? "Aucun événement en cours." : "Événement arrêté."), true);
                return 1;
            })));
    }

    private static int lancer(CommandSourceStack src, String t, int minutes) {
        String deja = type;
        boolean ok = preparer(src.getServer(), t, minutes);
        src.sendSuccess(() -> Component.literal(ok ? "Événement « " + nom(t) + " » programmé dans " + minutes + " min." :
            deja != null ? "Impossible : « " + nom(deja) + " » est déjà prévu ou en cours (/evenement arreter d'abord)."
                : !TYPES.containsKey(t) ? "Type inconnu. Types : " + String.join(", ", TYPES.keySet())
                : "Impossible : arène pas encore chargée (redémarre le serveur une fois).")
            .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), true);
        return ok ? 1 : 0;
    }

    private Evenements() {}
}
