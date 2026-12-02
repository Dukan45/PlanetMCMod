package fr.planetmc.jeu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Box PlanetMC : clés, coffres posés dans le monde, roulette, lots, aperçu des lots, emplacement de /box. */
final class Boxes {
    private static final Random R = new Random();
    private static final int[] IMAGES = { 2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 23, 26, 29, 32, 36, 40, 45, 50, 56, 63 };
    private static final int FIN = 71, DISPARAIT = 120;

    private static final class Roulette {
        final ServerLevel level; final UUID entite, joueur; final String box; int t = 0;
        Roulette(ServerLevel l, UUID e, UUID j, String b) { level = l; entite = e; joueur = j; box = b; }
    }
    private static final Map<UUID, Roulette> ROULETTES = new HashMap<>();
    private static final List<Display.ItemDisplay> CLES = new ArrayList<>(), MODELES = new ArrayList<>();

    static Moteur M() { return Moteur.Ici.M; }

    // ------------------------------------------------------------ clés
    static int cles(ServerPlayer p, String type) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && type.equals(M().donnee(s, "pmc_cle"))) n += s.getCount();
        return n;
    }
    private static boolean prendreCle(ServerPlayer p, String type) {
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && type.equals(M().donnee(s, "pmc_cle"))) { s.shrink(1); return true; }
        return false;
    }

    // ------------------------------------------------------------ ouverture
    static void ouvrir(ServerPlayer p, String t) {
        JsonObject b = Jeu.box(t);
        if (b == null) return;
        if (cles(p, t) == 0) { Jeu.dire(p, Jeu.t("Tu n'as pas de " + Jeu.txt(b, "cle").toLowerCase(Locale.ROOT) + ". Vote pour PlanetMC pour en gagner !", "red")); return; }
        if (Jeu.kubejs()) {   // roulette en menu coffre (en Java, ou par l'ancien script KubeJS du panneau)
            if (p.getTags().contains("pmc_tirage")) { Jeu.dire(p, Jeu.t("Ton tirage est déjà en cours !", "yellow")); return; }
            prendreCle(p, t);
            if (Jeu.menusJava()) Menus.roulette(p, t);
            else Jeu.lancer(p, "pmcgui roulette " + t);
            return;
        }
        ServerLevel lvl = p.serverLevel();
        for (Roulette r : ROULETTES.values()) {
            Entity e = r.level.getEntity(r.entite);
            if (r.level == lvl && e != null && e.distanceTo(p) <= 6) { Jeu.dire(p, Jeu.t("Un tirage est déjà en cours ici, attends quelques secondes !", "yellow")); return; }
        }
        prendreCle(p, t);
        Jeu.dire(p, Jeu.t("📦 ", Jeu.txt(b, "couleur")).append(Component.literal("Tirage de la " + Jeu.txt(b, "nom").toLowerCase(Locale.ROOT) + "…").withStyle(Jeu.couleur(Jeu.txt(b, "couleur")), ChatFormatting.BOLD)));
        // au-dessus du coffre de cette box le plus proche, sinon devant le joueur
        Vec3 pos = null;
        double best = 36;
        for (Entity e : lvl.getEntities((Entity) null, p.getBoundingBox().inflate(6), x -> x.getTags().contains("pmc_box_" + t))) {
            double d = e.distanceToSqr(p);
            if (d <= best) { best = d; pos = e.position().add(0, 2.9, 0); }
        }
        if (pos == null) {
            double yaw = Math.toRadians(p.getYRot());
            pos = p.position().add(-Math.sin(yaw) * 2, 1.6, Math.cos(yaw) * 2);
        }
        Display.ItemDisplay d = afficheur(lvl, pos, "{Tags:[\"pmc_roll\",\"pmc_roll_" + t + "\"],billboard:\"fixed\",item_display:\"ground\","
            + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1.1f,1.1f,1.1f]},brightness:{sky:15,block:15}}");
        if (d == null) return;
        d.getSlot(0).set(objetLot(p.server, tirer(b)));
        ROULETTES.put(d.getUUID(), new Roulette(lvl, d.getUUID(), p.getUUID(), t));
    }

    static JsonObject tirer(JsonObject b) {
        JsonArray lots = Jeu.arr(b, "lots");
        double total = 0;
        for (JsonElement e : lots) total += Jeu.nb(e.getAsJsonObject(), "poids", 0);
        double r = R.nextDouble() * total;
        for (JsonElement e : lots) { r -= Jeu.nb(e.getAsJsonObject(), "poids", 0); if (r < 0) return e.getAsJsonObject(); }
        return lots.size() > 0 ? lots.get(lots.size() - 1).getAsJsonObject() : new JsonObject();
    }

    /** L'objet qui représente un lot (dans la roulette ou donné au joueur). */
    static ItemStack objetLot(MinecraftServer s, JsonObject l) {
        String type = Jeu.txt(l, "type");
        int min = (int) Jeu.nb(l, "min", 1), max = Math.max(min, (int) Jeu.nb(l, "max", min));
        ItemStack st;
        try { st = M().objet(s, Jeu.txt(l, "give"), type.equals("objet") ? min + R.nextInt(max - min + 1) : 1); }
        catch (Exception e) { Jeu.LOG.warn("[PlanetMC] Lot « {} » invalide : {}", Jeu.txt(l, "give"), e.getMessage()); return new ItemStack(net.minecraft.world.item.Items.BARRIER); }
        switch (type) {
            case "aura" -> M().nommer(st, Jeu.t("Aura " + Jeu.txt(l, "nom"), "aqua").withStyle(x -> x.withItalic(false)));
            case "kit" -> M().nommer(st, Jeu.t("Kit " + Jeu.txt(l, "id"), "gold").withStyle(x -> x.withItalic(false)));
            case "poke" -> M().nommer(st, Jeu.t(Jeu.txt(l, "nom"), Jeu.oui(l, "leg") ? "light_purple" : "yellow").withStyle(x -> x.withItalic(false)));
            default -> { }
        }
        return st;
    }

    /** Fait apparaître un afficheur d'objet (item_display) avec ces données NBT, et le renvoie. */
    private static Display.ItemDisplay afficheur(ServerLevel lvl, Vec3 pos, String nbt) {
        String tmp = "pmc_tmp" + R.nextInt(1_000_000);
        String n = nbt.replaceFirst("Tags:\\[", "Tags:[\"" + tmp + "\",");
        Jeu.serveur(lvl.getServer(), String.format(Locale.ROOT, "execute in %s run summon minecraft:item_display %.3f %.3f %.3f %s", lvl.dimension().location(), pos.x, pos.y, pos.z, n));
        for (Display.ItemDisplay d : lvl.getEntities(EntityTypeTest.forClass(Display.ItemDisplay.class), e -> e.getTags().contains(tmp))) {
            d.removeTag(tmp);
            return d;
        }
        return null;
    }

    // ------------------------------------------------------------ boucle : roulettes et animation des coffres
    static void tick(MinecraftServer s, int ticks) {
        Iterator<Roulette> it = ROULETTES.values().iterator();
        while (it.hasNext()) {
            Roulette r = it.next();
            Entity e = r.level.getEntity(r.entite);
            if (!(e instanceof Display.ItemDisplay d)) { it.remove(); continue; }
            r.t++;
            if (r.t <= FIN) {
                d.setYRot(d.getYRot() + 18);
                r.level.sendParticles(ParticleTypes.ENCHANT, d.getX(), d.getY(), d.getZ(), 3, 0.3, 0.3, 0.3, 0.5);
            }
            for (int k = 0; k < IMAGES.length; k++) if (IMAGES[k] == r.t) {
                JsonObject b = Jeu.box(r.box);
                if (b != null) d.getSlot(0).set(objetLot(s, tirer(b)));
                r.level.playSound(null, d.getX(), d.getY(), d.getZ(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.MASTER, 0.8f, (float) (0.6 + k * 0.07));
            }
            if (r.t == FIN) fin(s, r, d);
            if (r.t >= DISPARAIT) { d.discard(); it.remove(); }
        }
        if (ticks % 100 == 1) chercherCoffres(s);
        if (ticks % 2 == 0) for (Display.ItemDisplay c : CLES) if (!c.isRemoved()) c.setYRot(c.getYRot() + 6);
        if (ticks % 10 == 0) {
            for (Display.ItemDisplay c : CLES) if (!c.isRemoved())
                ((ServerLevel) c.level()).sendParticles(ParticleTypes.END_ROD, c.getX(), c.getY() + 0.2, c.getZ(), 1, 0.12, 0.12, 0.12, 0.01);
            for (Display.ItemDisplay m : MODELES) {
                if (m.isRemoved()) continue;
                for (String tag : m.getTags()) {
                    if (!tag.startsWith("pmc_modele_")) continue;
                    JsonObject b = Jeu.box(tag.substring(11));
                    JsonObject pa = Jeu.obj(b, "particule");
                    ParticleOptions part = Jeu.particule(s, Jeu.txt(pa, "p"));
                    if (part == null) continue;
                    JsonArray o = Jeu.arr(pa, "o"), dd = Jeu.arr(pa, "d");
                    ((ServerLevel) m.level()).sendParticles(part, m.getX() + o.get(0).getAsDouble(), m.getY() + o.get(1).getAsDouble(), m.getZ() + o.get(2).getAsDouble(),
                        (int) Jeu.nb(pa, "n", 1), dd.get(0).getAsDouble(), dd.get(1).getAsDouble(), dd.get(2).getAsDouble(), Jeu.nb(pa, "v", 0));
                }
            }
        }
    }

    private static void chercherCoffres(MinecraftServer s) {
        CLES.clear();
        MODELES.clear();
        for (ServerLevel l : s.getAllLevels())
            for (Display.ItemDisplay d : l.getEntities(EntityTypeTest.forClass(Display.ItemDisplay.class), e -> e.getTags().contains("pmc_box"))) {
                if (d.getTags().contains("pmc_box_cle")) CLES.add(d);
                if (d.getTags().contains("pmc_box_modele")) MODELES.add(d);
            }
    }

    /** Fin de la roulette : le dernier objet affiché est le lot gagné. */
    private static void fin(MinecraftServer s, Roulette r, Display.ItemDisplay d) {
        JsonObject b = Jeu.box(r.box);
        if (b == null) return;
        JsonObject lot = tirer(b);
        ItemStack prix = objetLot(s, lot);
        d.getSlot(0).set(prix.copy());
        d.setGlowingTag(true);
        Jeu.serveur(s, "data merge entity " + d.getUUID() + " {transformation:{scale:[1.5f,1.5f,1.5f]}}");
        r.level.playSound(null, d.getX(), d.getY(), d.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 1f, 1f);
        r.level.playSound(null, d.getX(), d.getY(), d.getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.MASTER, 1f, 1f);
        r.level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, d.getX(), d.getY(), d.getZ(), 60, 0.4, 0.4, 0.4, 0.5);
        ServerPlayer p = s.getPlayerList().getPlayer(r.joueur);
        String nom = p == null ? "" : p.getGameProfile().getName();
        String couleur = Jeu.txt(b, "couleur");
        Jeu.LOG.info("[PlanetMC] Tirage {} : {} gagne {} ({})", r.box, nom.isEmpty() ? "joueur déconnecté" : nom, prix.getCount() + " × " + Jeu.txt(lot, "nom"), Jeu.txt(lot, "type"));
        switch (Jeu.txt(lot, "type")) {
            case "kit" -> {
                if (p == null) return;
                Jeu.serveur(s, "kit give " + nom + " " + Jeu.txt(lot, "id"));
                Jeu.dire(p, Component.literal("🎉 Tu as gagné le kit ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD).append(Jeu.t(Jeu.txt(lot, "id"), "yellow")).append(Jeu.t(" !", "gold")));
            }
            case "aura" -> {
                if (p == null) return;
                p.addTag("pmc_a_" + Jeu.txt(lot, "id"));
                Jeu.dire(p, Component.literal("✨ Nouvelle aura débloquée : ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                    .append(Jeu.t(Jeu.txt(lot, "nom"), "yellow")).append(" ").append(Jeu.clic("[Mes cosmétiques]", "/cosmetiques", "gold")));
            }
            case "poke" -> {
                if (p == null) return;
                boolean shiny = R.nextInt(50) == 0;
                Jeu.serveur(s, "pokegiveother " + nom + " " + Jeu.txt(lot, "id") + (shiny ? " shiny=yes" : ""));
                MutableComponent n = Component.literal(Jeu.txt(lot, "nom")).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
                Jeu.dire(p, Component.literal("🎉 Tu as obtenu ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD).append(n).append(Jeu.t(" ! Il t'attend dans ton équipe (ou ton PC).", "gold")));
                if (shiny) {
                    Jeu.tous(s, Component.literal("✨ SHINY ! ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD).append(Jeu.t(nom, "yellow"))
                        .append(Jeu.t(" a obtenu un ", "light_purple")).append(Component.literal(Jeu.txt(lot, "nom")).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)).append(Jeu.t(" chromatique !", "light_purple")));
                    p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
                }
                if (Jeu.oui(lot, "leg")) Jeu.tous(s, Component.literal("🌟 LÉGENDAIRE ! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD).append(Jeu.t(nom, "yellow"))
                    .append(Jeu.t(" a obtenu ", "gold")).append(Component.literal(Jeu.txt(lot, "nom")).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)).append(Jeu.t(" dans la " + Jeu.txt(b, "nom") + " !", "gold")));
            }
            default -> {
                Vec3 ou = p != null && p.level() == r.level ? p.position().add(0, 0.3, 0) : d.position();
                ItemEntity ie = new ItemEntity(r.level, ou.x, ou.y, ou.z, prix.copy());
                ie.setNoPickUpDelay();
                r.level.addFreshEntity(ie);
                Component gain = prix.getHoverName().copy().withStyle(ChatFormatting.YELLOW).append(Jeu.t(" ×" + prix.getCount(), "yellow"));
                if (p != null) Jeu.dire(p, Component.literal("🎉 Tu as gagné : ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD).append(gain));
                if (Jeu.oui(b, "annonce")) Jeu.tous(s, Jeu.t("🌟 ", couleur).append(Jeu.t(nom, "yellow")).append(Jeu.t(" a gagné ", couleur))
                    .append(prix.getHoverName().copy().withStyle(ChatFormatting.GOLD)).append(Jeu.t(" dans la " + Jeu.txt(b, "nom").toLowerCase(Locale.ROOT) + " !", couleur)));
            }
        }
    }

    // ------------------------------------------------------------ aperçu des lots (clic gauche sur le coffre)
    static void apercu(ServerPlayer p, String t) {
        JsonObject b = Jeu.box(t);
        if (b == null) return;
        if (Jeu.coffres()) { Menus.apercu(p, t); return; }
        if (Jeu.kubejs() && !Jeu.menusJava()) { Jeu.lancer(p, "pmcgui apercu " + t); return; }
        String c = Jeu.txt(b, "couleur");
        Jeu.dire(p, Component.literal("── 📦 " + Jeu.txt(b, "nom") + " : lots possibles ──").withStyle(Jeu.couleur(c), ChatFormatting.BOLD));
        JsonArray lots = Jeu.arr(b, "lots");
        double total = 0;
        for (JsonElement e : lots) total += Jeu.nb(e.getAsJsonObject(), "poids", 0);
        if (lots.size() > 30) {
            Map<Integer, List<String>> parPoids = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
            for (JsonElement e : lots) parPoids.computeIfAbsent((int) Jeu.nb(e.getAsJsonObject(), "poids", 0), k -> new ArrayList<>()).add(Jeu.txt(e.getAsJsonObject(), "nom"));
            Map<Integer, String> rang = Map.of(20, "Communs", 14, "Peu communs", 10, "Rares", 8, "Très rares", 7, "🌟 Légendaires");
            for (Map.Entry<Integer, List<String>> g : parPoids.entrySet()) {
                List<String> n = g.getValue();
                String pct = String.format(Locale.ROOT, "%.2f", g.getKey() * 100 / total).replace('.', ',');
                Jeu.dire(p, Jeu.t(" • " + rang.getOrDefault(g.getKey(), "Poids " + g.getKey()) + " (" + n.size() + ", " + pct + " % chacun) : ", c)
                    .append(Jeu.t(String.join(", ", n.subList(0, Math.min(8, n.size()))) + (n.size() > 8 ? "… (+" + (n.size() - 8) + ")" : ""), "white")));
            }
        } else for (JsonElement e : lots) {
            JsonObject l = e.getAsJsonObject();
            String pct = String.format(Locale.ROOT, "%.1f", Jeu.nb(l, "poids", 0) * 100 / total).replace('.', ',') + " %";
            int min = (int) Jeu.nb(l, "min", 1), max = (int) Jeu.nb(l, "max", min);
            String qte = Jeu.txt(l, "type").equals("objet") ? " ×" + (min == max ? String.valueOf(min) : min + "-" + max) : "";
            Jeu.dire(p, Jeu.t(" • ", "dark_gray").append(Jeu.t(Jeu.txt(l, "nom") + qte, Jeu.txt(l, "type").equals("aura") ? "aqua" : "white")).append(Jeu.t("  " + pct, c)));
        }
        Jeu.dire(p, Component.literal("Clic droit avec ta " + Jeu.txt(b, "cle").toLowerCase(Locale.ROOT) + " pour lancer la roulette !").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    // ------------------------------------------------------------ coffres posés dans le monde (fondateur)
    static String snbtTexte(String json) { return "'" + json.replace("\\", "\\\\").replace("'", "\\'") + "'"; }

    /** Pose la box au bloc où se tient le joueur (ou à la position donnée, pour le spawn). */
    static void placer(ServerPlayer p, String t) { placer(p.serverLevel(), p.blockPosition(), t, p.position(), true, p); }

    static void placer(ServerLevel lvl, BlockPos bp, String t, Vec3 regard, boolean message, ServerPlayer p) {
        JsonObject b = Jeu.box(t);
        if (b == null) return;
        MinecraftServer s = lvl.getServer();
        lvl.setBlock(bp, Blocks.BARRIER.defaultBlockState(), 3);
        Vec3 c = Vec3.atBottomCenterOf(bp);
        Display.ItemDisplay modele = afficheur(lvl, c.add(0, 0.5, 0), "{Tags:[\"pmc_box\",\"pmc_box_modele\",\"pmc_modele_" + t + "\"],item_display:\"none\"}");
        if (modele != null) {
            modele.getSlot(0).set(M().objet(s, Jeu.txt(b, "modele"), 1));
            modele.setYRot((float) (Math.toDegrees(Math.atan2(regard.z - c.z, regard.x - c.x)) - 90));   // serrure face au joueur
        }
        Display.ItemDisplay cle = afficheur(lvl, c.add(0, 1.45, 0), "{Tags:[\"pmc_box\",\"pmc_box_cle\"],item_display:\"fixed\",teleport_duration:2,"
            + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.7f,0.7f,0.7f]}}");
        if (cle != null) cle.getSlot(0).set(M().objet(s, Jeu.txt(b, "cleModele"), 1));
        String in = "execute in " + lvl.dimension().location() + " run summon ";
        Jeu.serveur(s, String.format(Locale.ROOT, in + "minecraft:interaction %.3f %.3f %.3f {width:1.02f,height:1.02f,response:1b,Tags:[\"pmc_box\",\"pmc_box_%s\"]}", c.x, c.y, c.z, t));
        Jeu.serveur(s, String.format(Locale.ROOT, in + "minecraft:text_display %.3f %.3f %.3f {billboard:\"center\",Tags:[\"pmc_box\"],text:%s}", c.x, c.y + 2.25, c.z,
            snbtTexte("{\"text\":\"📦 " + Jeu.txt(b, "nom").replace("\"", "") + "\",\"color\":\"" + Jeu.txt(b, "couleur") + "\",\"bold\":true}")));
        Jeu.serveur(s, String.format(Locale.ROOT, in + "minecraft:text_display %.3f %.3f %.3f {billboard:\"center\",Tags:[\"pmc_box\"],text:%s}", c.x, c.y + 1.95, c.z,
            snbtTexte("{\"text\":\"Clic droit avec ta " + Jeu.txt(b, "cle").toLowerCase(Locale.ROOT).replace("\"", "") + "\",\"color\":\"gray\"}")));
        CLES.clear();
        chercherCoffres(s);
        if (message && p != null) Jeu.dire(p, Jeu.t(Jeu.txt(b, "nom") + " placée ici. Pour la retirer : outil « Retirer la box » (à moins de 3 blocs).", "green"));
    }

    static void retirer(ServerPlayer p) {
        ServerLevel lvl = p.serverLevel();
        for (Entity e : lvl.getEntities((Entity) null, p.getBoundingBox().inflate(3), x -> x instanceof net.minecraft.world.entity.Interaction && x.getTags().stream().anyMatch(g -> g.startsWith("pmc_box_")))) {
            BlockPos bp = BlockPos.containing(e.getX(), e.getY() + 0.5, e.getZ());
            if (lvl.getBlockState(bp).is(Blocks.BARRIER)) lvl.setBlock(bp, Blocks.AIR.defaultBlockState(), 3);
            break;
        }
        for (Entity e : lvl.getEntities((Entity) null, p.getBoundingBox().inflate(3.5), x -> x.getTags().contains("pmc_box"))) e.discard();
        chercherCoffres(p.server);
        Jeu.dire(p, Jeu.t("Box retirée.", "yellow"));
    }

    // ------------------------------------------------------------ emplacement de /box (config/planetmc/etat.json)
    private static Path etat(MinecraftServer s) { return M().dossierServeur(s).resolve("config").resolve("planetmc").resolve("etat.json"); }
    private static JsonObject lireEtat(MinecraftServer s) {
        try { return JsonParser.parseString(Files.readString(etat(s), StandardCharsets.UTF_8)).getAsJsonObject(); } catch (Exception e) { return new JsonObject(); }
    }
    private static void ecrireEtat(MinecraftServer s, JsonObject o) {
        try { Files.createDirectories(etat(s).getParent()); Files.writeString(etat(s), o.toString(), StandardCharsets.UTF_8); }
        catch (Exception e) { Jeu.LOG.warn("[PlanetMC] Écriture de etat.json impossible : {}", e.toString()); }
    }

    static void definirTp(ServerPlayer p) { definirTp(p.server, p.level().dimension().location().toString(), p.getX(), p.getY(), p.getZ(), p.getYRot()); Jeu.dire(p, Jeu.t("Emplacement des box enregistré ici. Les joueurs y vont avec /box.", "green")); }

    static void definirTp(MinecraftServer s, String dim, double x, double y, double z, float yaw) {
        JsonObject o = lireEtat(s), b = new JsonObject();
        b.addProperty("dim", dim); b.addProperty("x", x); b.addProperty("y", y); b.addProperty("z", z); b.addProperty("yaw", yaw);
        o.add("box", b);
        ecrireEtat(s, o);
    }

    static void allerTp(ServerPlayer p) {
        JsonObject b = Jeu.obj(lireEtat(p.server), "box");
        if (!b.has("x")) { Jeu.dire(p, Jeu.t("L'emplacement des box n'est pas encore défini.", "red")); return; }
        ServerLevel l = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.tryParse(Jeu.txt(b, "dim"))));
        if (l == null) l = p.server.overworld();
        p.teleportTo(l, Jeu.nb(b, "x", 0), Jeu.nb(b, "y", 64), Jeu.nb(b, "z", 0), (float) Jeu.nb(b, "yaw", 0), 0);
        Jeu.dire(p, Jeu.t("📦 Bienvenue aux box !", "gold"));
    }

    /** Premier chargement : reprend l'emplacement de /box de l'ancien datapack, et retire les roulettes interrompues. */
    static void demarrage(MinecraftServer s) {
        Jeu.serveur(s, "kill @e[tag=pmc_roll]");
        if (lireEtat(s).has("box")) return;
        net.minecraft.nbt.CompoundTag st = s.getCommandStorage().get(ResourceLocation.tryParse("planetmc:cfg"));
        if (st != null && st.contains("box")) {
            net.minecraft.nbt.CompoundTag b = st.getCompound("box");
            if (b.contains("x")) { definirTp(s, b.getString("dim").isEmpty() ? "minecraft:overworld" : b.getString("dim"), b.getDouble("x"), b.getDouble("y"), b.getDouble("z"), b.getFloat("yaw")); return; }
        }
        for (ServerLevel l : s.getAllLevels())
            for (Entity e : l.getEntities(EntityTypeTest.forClass(Entity.class), x -> x.getTags().contains("pmc_box_tp"))) {
                definirTp(s, l.dimension().location().toString(), e.getX(), e.getY(), e.getZ(), e.getYRot());
                return;
            }
    }

    static Level niveau(Entity e) { return e.level(); }

    private Boxes() {}
}
