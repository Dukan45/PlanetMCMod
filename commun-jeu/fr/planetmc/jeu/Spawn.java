package fr.planetmc.jeu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Construit le spawn PlanetMC (île ou schéma du panneau) là où se tient le fondateur, y pose les box et le point d'apparition. */
final class Spawn {
    static void construire(ServerPlayer p) {
        JsonObject sp = Jeu.obj(Jeu.D, "spawn");
        if (!sp.has("blocs")) { Jeu.dire(p, Jeu.t("Pas de plan de spawn dans les données du panneau.", "red")); return; }
        ServerLevel lvl = p.serverLevel();
        BlockPos o = p.blockPosition();
        double rayon = Jeu.nb(sp, "rayon", 25);
        for (Entity e : lvl.getEntities((Entity) null, new AABB(o).inflate(rayon), x -> x.getTags().contains("pmc_spawn") || x.getTags().contains("pmc_box"))) e.discard();
        Map<String, BlockState> etats = new HashMap<>();
        int n = 0, erreurs = 0;
        for (JsonElement e : Jeu.arr(sp, "blocs")) {
            JsonArray b = e.getAsJsonArray();
            String nom = b.get(6).getAsString();
            BlockState st = etats.get(nom);
            if (st == null && !etats.containsKey(nom)) {
                try { st = BlockStateParser.parseForBlock(lvl.registryAccess().lookupOrThrow(Registries.BLOCK), nom, false).blockState(); }
                catch (Exception ex) { erreurs++; }
                etats.put(nom, st);
            }
            if (st == null) continue;
            int x1 = Math.min(b.get(0).getAsInt(), b.get(3).getAsInt()), x2 = Math.max(b.get(0).getAsInt(), b.get(3).getAsInt());
            int y1 = Math.min(b.get(1).getAsInt(), b.get(4).getAsInt()), y2 = Math.max(b.get(1).getAsInt(), b.get(4).getAsInt());
            int z1 = Math.min(b.get(2).getAsInt(), b.get(5).getAsInt()), z2 = Math.max(b.get(2).getAsInt(), b.get(5).getAsInt());
            for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) { lvl.setBlock(o.offset(x, y, z), st, 2); n++; }
        }
        for (JsonElement e : Jeu.arr(sp, "arbres")) {
            JsonArray a = e.getAsJsonArray();
            try {
                ResourceKey<ConfiguredFeature<?, ?>> k = ResourceKey.create(Registries.CONFIGURED_FEATURE, ResourceLocation.tryParse(a.get(3).getAsString()));
                BlockPos pos = o.offset(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
                lvl.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolder(k)
                    .ifPresent(f -> f.value().place(lvl, lvl.getChunkSource().getGenerator(), lvl.getRandom(), pos));
            } catch (Exception ex) { erreurs++; }
        }
        JsonArray s = Jeu.arr(sp, "spawn");
        int sx = s.size() > 1 ? s.get(0).getAsInt() : 0, sz = s.size() > 1 ? s.get(1).getAsInt() : 0;
        Vec3 centre = Vec3.atBottomCenterOf(o);
        for (JsonElement e : Jeu.arr(sp, "boxes")) {
            JsonArray b = e.getAsJsonArray();
            Boxes.placer(lvl, o.offset(b.get(1).getAsInt(), 0, b.get(2).getAsInt()), b.get(0).getAsString(), centre, false, null);
        }
        if (sp.has("texte")) Jeu.serveur(p.server, String.format(Locale.ROOT, "execute in %s run summon minecraft:text_display %.3f %.3f %.3f {billboard:\"center\",Tags:[\"pmc_spawn\"],background:1073741824,text:%s}",
            lvl.dimension().location(), o.getX() + sx + 0.5, o.getY() + Jeu.nb(sp, "texteY", 3.2), o.getZ() + sz + 0.5, Boxes.snbtTexte(sp.get("texte").toString())));
        Boxes.definirTp(p.server, lvl.dimension().location().toString(), o.getX() + sx + 0.5, o.getY(), o.getZ() + sz + 0.5, p.getYRot());
        lvl.setDefaultSpawnPos(o.offset(sx, 0, sz), 0);
        Jeu.serveur(p.server, "gamerule spawnRadius 0");
        Jeu.dire(p, Jeu.t("Spawn PlanetMC construit ici (" + n + " blocs" + (erreurs > 0 ? ", " + erreurs + " erreurs" : "") + ") : point d'apparition et emplacement de /box définis.", "green"));
    }

    private Spawn() {}
}
