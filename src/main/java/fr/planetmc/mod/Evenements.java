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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Événements : boss et pluie de cadeaux (« drop party »), dans une arène construite dans une dimension à part
 * (planetmc:arene). Aucune perte d'objets dans l'arène : un joueur « mort » est remis au centre.
 * Planning dans config/planetmc-evenements.json ; lancement manuel : /evenement lancer boss|drop [minutes].
 */
public final class Evenements {
    static final ResourceKey<Level> ARENE = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("planetmc", "arene"));
    private static final int Y = 64, R = 22;
    private static final Vec3 CENTRE = new Vec3(0.5, Y + 1, 0.5);
    private static final Random RND = new Random();

    // ---- état de l'événement en cours
    private static String type = null;            // "boss" ou "drop"
    private static long debut = 0;                // heure de début (ms)
    private static boolean enCours = false, fini = false;
    private static long finMs = 0;
    private static UUID boss = null;
    private static ServerBossEvent barre = null;
    private static final Map<UUID, Float> DEGATS = new HashMap<>();
    private static final Set<UUID> PARTICIPANTS = new HashSet<>();
    private static final Set<Integer> ANNONCES = new HashSet<>();
    private static int secondes = 0;
    private static String dernierPlanning = "";

    static String nom(String t) { return "boss".equals(t) ? "☄ Boss : le Dévoreur d'Étoiles" : "🎁 Pluie de cadeaux"; }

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
            o.addProperty("aide", "jour : MONDAY…SUNDAY, heure : HH:MM (heure du serveur), type : boss ou drop. L'annonce commence 10 min avant.");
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
        if (type != null || !(t.equals("boss") || t.equals("drop"))) return false;
        if (s.getLevel(ARENE) == null) {
            PlanetMC.LOGGER.warn("Arène indisponible : redémarre le serveur une fois après l'installation du mod.");
            return false;
        }
        construireArene(s);
        type = t; debut = System.currentTimeMillis() + minutes * 60000L; enCours = false; fini = false;
        boss = null; DEGATS.clear(); PARTICIPANTS.clear(); ANNONCES.clear();
        annoncer(s, minutes);
        return true;
    }

    static void arreter(MinecraftServer s, boolean rendre) {
        ServerLevel a = s.getLevel(ARENE);
        if (a != null) for (Entity e : a.getAllEntities()) if (e.getTags().contains("pmc_evt")) e.discard();
        if (barre != null) { barre.removeAllPlayers(); barre = null; }
        if (rendre && a != null) for (ServerPlayer p : new ArrayList<>(a.players())) retour(p);
        type = null; enCours = false; fini = false; boss = null;
    }

    // ------------------------------------------------------------------ annonces
    private static void annoncer(MinecraftServer s, int minutes) {
        String quand = minutes <= 0 ? "maintenant" : "dans " + minutes + " minute" + (minutes > 1 ? "s" : "");
        s.getPlayerList().broadcastSystemMessage(Component.literal("📣 Événement " + quand + " : ").withStyle(ChatFormatting.LIGHT_PURPLE)
            .append(Component.literal(nom(type)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
            .append(Component.literal("  [Rejoindre l'arène]").withStyle(st -> st.withColor(ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/evenement")))), false);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            Serveur.notif(p, "📣 " + nom(type), "Commence " + quand + " — /evenement pour rejoindre", "boss".equals(type) ? "minecraft:wither_skeleton_skull" : "minecraft:chest");
            if (minutes <= 1) {
                p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(nom(type)).withStyle(ChatFormatting.GOLD)));
                p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("/evenement pour rejoindre").withStyle(ChatFormatting.GRAY)));
            }
        }
        // ligne lue par le panneau (annonce Discord)
        if (minutes >= 10 || minutes == 1) Amis.annonceDiscord(s, nom(type), "Commence " + quand + " sur **" + Serveur.nomServeur(s) + "** ! Connecte-toi et tape `/evenement` pour rejoindre l'arène.");
    }

    // ------------------------------------------------------------------ boucle (chaque seconde)
    static void seconde(MinecraftServer s) {
        secondes++;
        if (secondes % 60 == 0) planning(s);
        ServerLevel a = s.getLevel(ARENE);
        if (a == null) return;
        // sécurité : chute dans le vide
        for (ServerPlayer p : a.players()) if (p.getY() < Y - 12) { p.teleportTo(a, CENTRE.x, CENTRE.y, CENTRE.z, p.getYRot(), 0); p.fallDistance = 0; }
        if (type == null) {
            if (secondes % 10 == 0) for (ServerPlayer p : new ArrayList<>(a.players())) if (!p.isCreative() && !p.isSpectator()) retour(p);
            return;
        }
        long now = System.currentTimeMillis();
        if (!enCours && !fini) {
            int reste = (int) ((debut - now + 999) / 1000);
            for (int m : new int[] { 5, 1 }) if (reste == m * 60 && ANNONCES.add(m)) annoncer(s, m);
            if (reste == 10 && ANNONCES.add(0)) for (ServerPlayer p : a.players())
                p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("10").withStyle(ChatFormatting.RED)));
            if (reste <= 0) demarrer(s, a);
            return;
        }
        if (fini) {
            if (now > finMs) arreter(s, true);
            return;
        }
        for (ServerPlayer p : a.players()) PARTICIPANTS.add(p.getUUID());
        if ("boss".equals(type)) bossSeconde(s, a, now);
        else dropSeconde(s, a, now);
    }

    private static void demarrer(MinecraftServer s, ServerLevel a) {
        enCours = true;
        if ("boss".equals(type)) invoquerBoss(a);
        else finMs = System.currentTimeMillis() + 120_000;
        for (ServerPlayer p : a.players()) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("boss".equals(type) ? "☄ Le Dévoreur arrive !" : "🎁 Ça tombe du ciel !").withStyle(ChatFormatting.GOLD)));
            a.playSound(null, p.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.7f, 1.2f);
        }
    }

    private static void terminer(MinecraftServer s, String message) {
        fini = true; enCours = false;
        finMs = System.currentTimeMillis() + 30_000;
        if (barre != null) { barre.removeAllPlayers(); barre = null; }
        s.getPlayerList().broadcastSystemMessage(Component.literal(message).withStyle(ChatFormatting.GOLD), false);
        Amis.annonceDiscord(s, "Événement terminé", message);
        ServerLevel a = s.getLevel(ARENE);
        if (a != null) for (ServerPlayer p : a.players()) p.sendSystemMessage(Component.literal("Retour automatique dans 30 secondes (ou /evenement quitter).").withStyle(ChatFormatting.GRAY));
    }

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
        List<ServerPlayer> cibles = a.players().stream().filter(p -> !p.isCreative() && !p.isSpectator()).toList();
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

    static void degats(LivingDamageEvent.Post e) {
        if (e.getEntity().getTags().contains("pmc_boss") && e.getSource().getEntity() instanceof ServerPlayer p)
            DEGATS.merge(p.getUUID(), e.getNewDamage(), Float::sum);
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
        if (m.getTags().contains("pmc_boss") && m.getServer() != null) bossVaincu(m.getServer());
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
            msg.append(k == 0 ? "  🥇 " : k == 1 ? "  🥈 " : "  🥉 ").append(p != null ? p.getGameProfile().getName() : "?")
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
            ItemStack it = tirage(a, cles);
            ItemEntity ie = new ItemEntity(a, Math.cos(ang) * r + 0.5, Y + 18, Math.sin(ang) * r + 0.5, it);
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
        if (e.getPlayer() instanceof ServerPlayer p && p.level().dimension() == ARENE && !p.hasPermissions(2)) e.setCanceled(true);
    }

    static void protegerPose(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.level().dimension() == ARENE && !p.hasPermissions(2)) e.setCanceled(true);
    }

    // ------------------------------------------------------------------ aller / revenir
    static void rejoindre(ServerPlayer p) {
        ServerLevel a = p.server.getLevel(ARENE);
        if (type == null || a == null) { p.sendSystemMessage(Component.literal("Aucun événement en cours. Le prochain est annoncé dans le chat et sur Discord.").withStyle(ChatFormatting.GRAY)); return; }
        if (fini) { p.sendSystemMessage(Component.literal("L'événement est terminé.").withStyle(ChatFormatting.GRAY)); return; }
        if (p.level().dimension() != ARENE) {
            CompoundTag r = new CompoundTag();
            r.putString("dim", p.level().dimension().location().toString());
            r.putDouble("x", p.getX()); r.putDouble("y", p.getY()); r.putDouble("z", p.getZ());
            r.putFloat("yaw", p.getYRot()); r.putFloat("pitch", p.getXRot());
            p.getPersistentData().put("pmc_retour", r);
        }
        double ang = RND.nextDouble() * Math.PI * 2;
        p.teleportTo(a, Math.cos(ang) * 9 + 0.5, Y + 1, Math.sin(ang) * 9 + 0.5, (float) Math.toDegrees(ang) + 90, 0);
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

    // ------------------------------------------------------------------ commandes
    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("evenement")
            .executes(c -> { rejoindre(c.getSource().getPlayerOrException()); return 1; })
            .then(Commands.literal("quitter").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                if (p.level().dimension() == ARENE) retour(p);
                return 1;
            }))
            .then(Commands.literal("lancer").requires(s -> s.hasPermission(2))
                .then(Commands.argument("type", StringArgumentType.word()).suggests((c, b) -> b.suggest("boss").suggest("drop").buildFuture())
                    .executes(c -> lancer(c.getSource(), StringArgumentType.getString(c, "type"), 1))
                    .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 60))
                        .executes(c -> lancer(c.getSource(), StringArgumentType.getString(c, "type"), IntegerArgumentType.getInteger(c, "minutes"))))))
            .then(Commands.literal("arreter").requires(s -> s.hasPermission(2)).executes(c -> {
                arreter(c.getSource().getServer(), true);
                c.getSource().sendSuccess(() -> Component.literal("Événement arrêté."), true);
                return 1;
            })));
    }

    private static int lancer(CommandSourceStack src, String t, int minutes) {
        boolean ok = preparer(src.getServer(), t, minutes);
        src.sendSuccess(() -> Component.literal(ok ? "Événement « " + nom(t) + " » programmé dans " + minutes + " min." :
            "Impossible : un événement est déjà prévu, type inconnu (boss/drop) ou arène pas encore chargée (redémarre le serveur une fois).")
            .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), true);
        return ok ? 1 : 0;
    }

    private Evenements() {}
}
