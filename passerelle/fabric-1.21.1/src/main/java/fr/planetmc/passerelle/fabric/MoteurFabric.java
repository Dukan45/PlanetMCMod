package fr.planetmc.passerelle.fabric;

import com.mojang.brigadier.StringReader;
import fr.planetmc.jeu.Moteur;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.nio.file.Path;

/** Minecraft 1.21.1 (Fabric) : objets à composants, scores par « ScoreHolder », transfert entre serveurs. */
public class MoteurFabric implements Moteur {
    @Override public Path dossierServeur(MinecraftServer s) { return s.getServerDirectory(); }

    @Override public ItemStack objet(MinecraftServer s, String spec, int n) {
        try {
            CommandBuildContext ctx = CommandBuildContext.simple(s.registryAccess(), s.getWorldData().enabledFeatures());
            return ItemArgument.item(ctx).parse(new StringReader(spec)).createItemStack(Math.max(1, n), false);
        } catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    @Override public void nommer(ItemStack st, Component nom) { st.set(DataComponents.CUSTOM_NAME, nom); }

    @Override public String donnee(ItemStack st, String cle) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return "";
        CompoundTag t = cd.copyTag();
        return t.contains(cle) ? t.get(cle).getAsString() : "";
    }

    @Override public Component texte(MinecraftServer s, String json) {
        Component c = Component.Serializer.fromJson(json, s.registryAccess());
        return c == null ? Component.empty() : c;
    }

    @Override public ParticleOptions particule(MinecraftServer s, String spec) {
        try { return ParticleArgument.readParticle(new StringReader(spec), s.registryAccess()); }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    private static Objective obj(ServerPlayer p, String n) { return p.server.getScoreboard().getObjective(n); }

    @Override public void objectif(MinecraftServer s, String nom, String critere) {
        Scoreboard sb = s.getScoreboard();
        if (sb.getObjective(nom) != null) return;
        ObjectiveCriteria c = ObjectiveCriteria.byName(critere).orElse(ObjectiveCriteria.DUMMY);
        sb.addObjective(nom, c, Component.literal(nom), ObjectiveCriteria.RenderType.INTEGER, false, null);
    }

    @Override public int score(ServerPlayer p, String o) {
        Objective ob = obj(p, o);
        if (ob == null) return 0;
        ReadOnlyScoreInfo i = p.server.getScoreboard().getPlayerScoreInfo(p, ob);
        return i == null ? 0 : i.value();
    }

    @Override public boolean aScore(ServerPlayer p, String o) {
        Objective ob = obj(p, o);
        return ob != null && p.server.getScoreboard().getPlayerScoreInfo(p, ob) != null;
    }

    @Override public void score(ServerPlayer p, String o, int v) {
        Objective ob = obj(p, o);
        if (ob != null) p.server.getScoreboard().getOrCreatePlayerScore(p, ob).set(v);
    }

    @Override public void activer(ServerPlayer p, String o) {
        Objective ob = obj(p, o);
        if (ob != null) p.server.getScoreboard().getOrCreatePlayerScore(p, ob).unlock();
    }

    @Override public boolean transferer(ServerPlayer p, String hote, int port) {
        p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack().withSuppressedOutput(),
            "transfer " + hote + " " + port + " " + p.getGameProfile().getName());
        return true;
    }

    // ---- objets des menus coffre (1.21.1 : composants)
    @Override public void lore(ItemStack st, java.util.List<Component> lignes, boolean ajouter) {
        java.util.List<Component> l = new java.util.ArrayList<>();
        if (ajouter) l.addAll(st.getOrDefault(DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY).lines());
        l.addAll(lignes);
        st.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(l.size() > 256 ? l.subList(0, 256) : l));
    }
    @Override public void brille(ItemStack st) { st.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true); }
    @Override public void modele(ItemStack st, int n) { st.set(DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(n)); }
    @Override public void tete(ItemStack st, ServerPlayer c) { st.set(DataComponents.PROFILE, new net.minecraft.world.item.component.ResolvableProfile(c.getGameProfile())); }
    @Override public String versTexte(MinecraftServer s, ItemStack st) { return st.save(s.registryAccess()).toString(); }
    @Override public ItemStack deTexte(MinecraftServer s, String t) {
        try { return ItemStack.parseOptional(s.registryAccess(), net.minecraft.nbt.TagParser.parseTag(t)); }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }
    @Override public CompoundTag lireNbt(Path f) throws java.io.IOException { return net.minecraft.nbt.NbtIo.readCompressed(f, net.minecraft.nbt.NbtAccounter.unlimitedHeap()); }
}
