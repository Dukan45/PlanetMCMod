package fr.planetmc.mod;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Enchantement libre pour le fondateur (écran « Enchantements ») : tout enchantement, niveau 1 à 255, même incompatible. */
final class Enchants {
    private static Registry<Enchantment> registre(ServerPlayer p) { return p.server.registryAccess().registryOrThrow(Registries.ENCHANTMENT); }

    /** Liste des enchantements du serveur (mods compris), avec le niveau actuel sur l'objet en main. */
    static String json(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        JsonObject o = new JsonObject();
        o.addProperty("objet", st.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
        o.addProperty("nomObjet", st.isEmpty() ? "" : st.getHoverName().getString());
        ItemEnchantments actuels = st.isEmpty() ? ItemEnchantments.EMPTY : EnchantmentHelper.getEnchantmentsForCrafting(st);
        boolean livre = st.is(Items.BOOK) || st.is(Items.ENCHANTED_BOOK);
        List<JsonObject> l = new ArrayList<>();
        for (Holder.Reference<Enchantment> h : registre(p).holders().toList()) {
            JsonObject x = new JsonObject();
            x.addProperty("id", h.key().location().toString());
            Component desc = h.value().description();
            x.addProperty("cle", desc.getContents() instanceof TranslatableContents tc ? tc.getKey() : "");
            x.addProperty("max", h.value().getMaxLevel());
            x.addProperty("ok", !st.isEmpty() && (livre || h.value().canEnchant(st)));
            x.addProperty("niveau", actuels.getLevel(h));
            l.add(x);
        }
        // d'abord ceux déjà posés, puis ceux qui vont sur cet objet, puis les autres ; par identifiant
        l.sort((a, b) -> {
            int na = a.get("niveau").getAsInt() > 0 ? 0 : a.get("ok").getAsBoolean() ? 1 : 2, nb = b.get("niveau").getAsInt() > 0 ? 0 : b.get("ok").getAsBoolean() ? 1 : 2;
            return na != nb ? Integer.compare(na, nb) : a.get("id").getAsString().compareTo(b.get("id").getAsString());
        });
        JsonArray arr = new JsonArray();
        l.forEach(arr::add);
        o.add("liste", arr);
        return o.toString();
    }

    /** « <id>:<niveau> » ; niveau 0 = retirer. Revérifié ici (le client ne décide de rien). */
    static void appliquer(ServerPlayer p, String a) {
        int i = a.lastIndexOf(':');
        if (i <= 0) return;
        ResourceLocation id = ResourceLocation.tryParse(a.substring(0, i));
        int niveau;
        try { niveau = Math.max(0, Math.min(255, Integer.parseInt(a.substring(i + 1)))); } catch (NumberFormatException e) { return; }
        if (id == null) return;
        Optional<Holder.Reference<Enchantment>> h = registre(p).getHolder(ResourceKey.create(Registries.ENCHANTMENT, id));
        if (h.isEmpty()) return;
        ItemStack st = p.getMainHandItem();
        if (st.isEmpty()) { p.sendSystemMessage(Component.literal("Prends en main l'objet à enchanter.").withStyle(ChatFormatting.RED)); return; }
        if (st.is(Items.BOOK) && niveau > 0) {   // un livre devient un livre enchanté
            st = st.transmuteCopy(Items.ENCHANTED_BOOK, st.getCount());
            p.setItemInHand(InteractionHand.MAIN_HAND, st);
        }
        final int n = niveau;
        EnchantmentHelper.updateEnchantments(st, m -> m.set(h.get(), n));
        String nom = h.get().value().description().getString();
        p.sendSystemMessage(n > 0 ? Component.literal("✨ " + nom + " " + n + " appliqué.").withStyle(ChatFormatting.LIGHT_PURPLE)
            : Component.literal(nom + " retiré.").withStyle(ChatFormatting.GRAY));
        PlanetMC.LOGGER.info("[PlanetMC] {} : enchantement {} niveau {} sur {}", p.getGameProfile().getName(), id, n, BuiltInRegistries.ITEM.getKey(st.getItem()));
    }

    private Enchants() {}
}
