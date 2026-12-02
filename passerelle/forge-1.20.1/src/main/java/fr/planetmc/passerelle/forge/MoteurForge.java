package fr.planetmc.passerelle.forge;

import com.mojang.brigadier.StringReader;
import fr.planetmc.jeu.Moteur;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.nio.file.Path;

/** Minecraft 1.20.1 : objets en NBT, scores par pseudo. */
public class MoteurForge implements Moteur {
    @Override public Path dossierServeur(MinecraftServer s) { return s.getServerDirectory().toPath(); }

    @Override public ItemStack objet(MinecraftServer s, String spec, int n) {
        try {
            CommandBuildContext ctx = CommandBuildContext.simple(s.registryAccess(), s.getWorldData().enabledFeatures());
            return ItemArgument.item(ctx).parse(new StringReader(spec)).createItemStack(Math.max(1, n), false);
        } catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    @Override public void nommer(ItemStack st, Component nom) { st.setHoverName(nom); }

    @Override public String donnee(ItemStack st, String cle) {
        CompoundTag t = st.getTag();
        return t != null && t.contains(cle) ? t.get(cle).getAsString() : "";
    }

    @Override public Component texte(MinecraftServer s, String json) {
        Component c = Component.Serializer.fromJson(json);
        return c == null ? Component.empty() : c;
    }

    @Override public ParticleOptions particule(MinecraftServer s, String spec) {
        try { return ParticleArgument.readParticle(new StringReader(spec), s.registryAccess().lookupOrThrow(Registries.PARTICLE_TYPE)); }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    private static Objective obj(ServerPlayer p, String n) { return p.server.getScoreboard().getObjective(n); }

    @Override public void objectif(MinecraftServer s, String nom, String critere) {
        Scoreboard sb = s.getScoreboard();
        if (sb.getObjective(nom) != null) return;
        ObjectiveCriteria c = ObjectiveCriteria.byName(critere).orElse(ObjectiveCriteria.DUMMY);
        sb.addObjective(nom, c, Component.literal(nom), ObjectiveCriteria.RenderType.INTEGER);
    }

    @Override public int score(ServerPlayer p, String o) {
        Objective ob = obj(p, o);
        String n = p.getScoreboardName();
        return ob == null || !p.server.getScoreboard().hasPlayerScore(n, ob) ? 0 : p.server.getScoreboard().getOrCreatePlayerScore(n, ob).getScore();
    }

    @Override public boolean aScore(ServerPlayer p, String o) {
        Objective ob = obj(p, o);
        return ob != null && p.server.getScoreboard().hasPlayerScore(p.getScoreboardName(), ob);
    }

    @Override public void score(ServerPlayer p, String o, int v) {
        Objective ob = obj(p, o);
        if (ob != null) p.server.getScoreboard().getOrCreatePlayerScore(p.getScoreboardName(), ob).setScore(v);
    }

    @Override public void activer(ServerPlayer p, String o) {
        Objective ob = obj(p, o);
        if (ob != null) p.server.getScoreboard().getOrCreatePlayerScore(p.getScoreboardName(), ob).setLocked(false);
    }

    @Override public boolean transferer(ServerPlayer p, String hote, int port) { return false; }   // pas de transfert en 1.20.1

    // ---- objets des menus coffre (1.20.1 : NBT)
    @Override public void lore(ItemStack st, java.util.List<Component> lignes, boolean ajouter) {
        CompoundTag disp = st.getOrCreateTagElement("display");
        net.minecraft.nbt.ListTag l = ajouter ? disp.getList("Lore", net.minecraft.nbt.Tag.TAG_STRING) : new net.minecraft.nbt.ListTag();
        for (Component c : lignes) l.add(net.minecraft.nbt.StringTag.valueOf(Component.Serializer.toJson(c)));
        disp.put("Lore", l);
    }
    @Override public void brille(ItemStack st) {
        CompoundTag t = st.getOrCreateTag();
        if (!t.contains("Enchantments")) {
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            CompoundTag e = new CompoundTag();
            e.putString("id", "minecraft:unbreaking");
            e.putShort("lvl", (short) 1);
            l.add(e);
            t.put("Enchantments", l);
        }
        t.putInt("HideFlags", t.getInt("HideFlags") | 1);
    }
    @Override public void modele(ItemStack st, int n) { st.getOrCreateTag().putInt("CustomModelData", n); }
    @Override public void tete(ItemStack st, ServerPlayer c) { st.getOrCreateTag().put("SkullOwner", net.minecraft.nbt.NbtUtils.writeGameProfile(new CompoundTag(), c.getGameProfile())); }
    @Override public void cacher(ItemStack st) { st.getOrCreateTag().putInt("HideFlags", 63); }
    @Override public String versTexte(MinecraftServer s, ItemStack st) { return st.save(new CompoundTag()).toString(); }
    @Override public ItemStack deTexte(MinecraftServer s, String t) {
        try { return ItemStack.of(net.minecraft.nbt.TagParser.parseTag(t)); }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }
    @Override public CompoundTag lireNbt(Path f) throws java.io.IOException { return net.minecraft.nbt.NbtIo.readCompressed(f.toFile()); }
}
