package fr.planetmc.mod.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.planetmc.mod.Reseau;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/** Petits outils communs aux écrans. */
public final class Outils {
    /** Envoie une action au serveur ; si le serveur n'a pas le mod, lance la commande classique à la place. */
    public static void demander(String action, String commandeSinon) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener co = mc.getConnection();
        if (co == null) return;
        if (co.hasChannel(Reseau.Demande.TYPE)) PacketDistributor.sendToServer(new Reseau.Demande(action));
        else if (commandeSinon != null) co.send(new ServerboundChatCommandPacket(commandeSinon));
        else if (mc.player != null) mc.player.displayClientMessage(Component.literal("Ce serveur n'a pas encore le mod PlanetMC.").withStyle(ChatFormatting.GRAY), true);
    }

    /** Couleur Minecraft (« gold », « green »…) → couleur RGB. */
    public static int couleur(String nom, int def) {
        ChatFormatting f = ChatFormatting.getByName(nom == null ? "" : nom);
        return f != null && f.getColor() != null ? f.getColor() : def;
    }

    /** Objet à afficher pour une commande « give » (« minecraft:diamond », « minecraft:tripwire_hook[...] »). */
    public static ItemStack objet(String give) {
        try {
            ResourceLocation id = ResourceLocation.tryParse(give.split("[\\[{]")[0]);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) return new ItemStack(BuiltInRegistries.ITEM.get(id));
        } catch (Exception ignored) { }
        return new ItemStack(Items.BARRIER);
    }

    public static String s(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : ""; }
    public static boolean b(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
    public static int i(JsonObject o, String k) { return o.has(k) ? o.get(k).getAsInt() : 0; }
    public static JsonArray a(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray(); }

    private Outils() {}
}
