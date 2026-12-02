package fr.planetmc.jeu;

import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.function.Consumer;

/**
 * Menus « coffre » côté serveur (aucun mod nécessaire chez le joueur) : chaque case porte un objet et des actions
 * (clic gauche, clic droit). Rien ne peut être pris ni posé : tous les clics sont interceptés et l'affichage est resynchronisé.
 */
final class Gui {
    private static final MenuType<?>[] TYPES = { MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3, MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6 };

    /** Un écran ouvert : ses cases et leurs actions. */
    static final class Ecran {
        final int rangs;
        final SimpleContainer cases;
        final Runnable[] gauche, droite;
        /** Appelé quand le joueur ferme l'écran (ou en ouvre un autre). */
        Runnable ferme;

        Ecran(int rangs) {
            this.rangs = rangs;
            cases = new SimpleContainer(rangs * 9);
            gauche = new Runnable[rangs * 9];
            droite = new Runnable[rangs * 9];
        }

        void slot(int x, int y, ItemStack it, Runnable g, Runnable d) {
            if (x < 0 || x > 8 || y < 0 || y >= rangs) return;
            int i = y * 9 + x;
            cases.setItem(i, it == null ? ItemStack.EMPTY : it);
            gauche[i] = g;
            droite[i] = d;
        }
        void slot(int x, int y, ItemStack it, Runnable g) { slot(x, y, it, g, null); }
        void slot(int x, int y, ItemStack it) { slot(x, y, it, null, null); }
        /** Change seulement l'objet (animation de la roulette), sans toucher aux actions. */
        void objet(int x, int y, ItemStack it) { if (x >= 0 && x < 9 && y >= 0 && y < rangs) cases.setItem(y * 9 + x, it); }
        /** Ajoute une action à une case déjà remplie. */
        void action(int x, int y, Runnable g) { if (x >= 0 && x < 9 && y >= 0 && y < rangs) gauche[y * 9 + x] = g; }
    }

    private static final class Menu extends ChestMenu {
        private final Ecran e;
        private final ServerPlayer joueur;
        Menu(int id, Inventory inv, Ecran e, ServerPlayer joueur) {
            super(TYPES[e.rangs - 1], id, inv, e.cases, e.rangs);
            this.e = e;
            this.joueur = joueur;
        }

        @Override
        public void clicked(int slot, int bouton, ClickType type, Player pl) {
            // jamais de déplacement d'objet : on lance l'action (au tick suivant) puis on remet l'affichage du joueur d'aplomb
            if (slot >= 0 && slot < e.rangs * 9 && (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE)) {
                Runnable r = bouton == 1 && type == ClickType.PICKUP ? e.droite[slot] : e.gauche[slot];
                if (r != null) joueur.server.execute(() -> {
                    try { r.run(); } catch (Exception ex) { Jeu.LOG.warn("[PlanetMC] Erreur dans un menu : {}", ex.toString()); }
                });
            }
            setCarried(ItemStack.EMPTY);
            sendAllDataToRemote();
        }

        @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
        @Override public boolean stillValid(Player p) { return true; }

        @Override
        public void removed(Player p) {
            super.removed(p);
            if (e.ferme != null) {
                Runnable f = e.ferme;
                e.ferme = null;
                try { f.run(); } catch (Exception ex) { Jeu.LOG.warn("[PlanetMC] Erreur à la fermeture d'un menu : {}", ex.toString()); }
            }
        }
    }

    /** Ouvre un écran de « rangs » lignes (1 à 6), rempli par « remplir ». */
    static Ecran ouvrir(ServerPlayer p, Component titre, int rangs, Consumer<Ecran> remplir) {
        Ecran e = new Ecran(Math.max(1, Math.min(6, rangs)));
        remplir.accept(e);
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new Menu(id, inv, e, p), titre));
        return e;
    }

    static void fermer(ServerPlayer p) { p.closeContainer(); }

    // ------------------------------------------------------------ objets des menus
    static Moteur M() { return Moteur.Ici.M; }

    /** Objet par identifiant (« minecraft:chest »), ou décrit comme dans /give ; barrière s'il n'existe pas sur ce serveur. */
    static ItemStack brut(MinecraftServer s, String id, int n) {
        try {
            ItemStack st = M().objet(s, id, Math.max(1, n));
            if (!st.isEmpty()) return st;
        } catch (Exception ignored) { }
        return new ItemStack(Items.BARRIER);
    }
    static boolean existe(String id) {
        ResourceLocation r = ResourceLocation.tryParse(id.split("[\\[{]")[0]);
        return r != null && BuiltInRegistries.ITEM.containsKey(r);
    }

    /** Objet de menu : nom, description, brillance. */
    static ItemStack objet(MinecraftServer s, String id, int n, JsonObject nom, List<?> lore, boolean brille) {
        ItemStack st = brut(s, id, n);
        return habiller(s, st, nom, lore, brille);
    }
    static ItemStack habiller(MinecraftServer s, ItemStack st, JsonObject nom, List<?> lore, boolean brille) {
        if (nom != null) M().nommer(st, Txt.nom(s, nom));
        if (lore != null && !lore.isEmpty()) M().lore(st, Txt.lignes(s, lore), false);
        if (brille) M().brille(st);
        M().cacher(st);
        return st;
    }
    static ItemStack objet(MinecraftServer s, String id, int n, JsonObject nom) { return objet(s, id, n, nom, null, false); }

    static ItemStack vitre(MinecraftServer s, String couleur) { return objet(s, "minecraft:" + couleur + "_stained_glass_pane", 1, Txt.t(" ", null)); }

    /** Bouton invisible (papier au modèle vide du pack) posé sur un bouton dessiné dans l'image de l'écran. */
    static ItemStack invisible(MinecraftServer s, JsonObject nom, List<?> lore) {
        ItemStack st = new ItemStack(Items.PAPER);
        M().modele(st, 7701);
        return habiller(s, st, nom, lore, false);
    }

    /** Bouton dessiné : toutes les cases de la zone réagissent au clic et montrent la même bulle. */
    static void bouton(MinecraftServer s, Ecran g, int c, int r, int w, int h, JsonObject nom, List<?> lore, Runnable gauche, Runnable droite) {
        ItemStack it = invisible(s, nom, lore);
        for (int y = r; y < r + h; y++) for (int x = c; x < c + w; x++) g.slot(x, y, it.copy(), gauche, droite);
    }
    /** Bouton classique : un objet sur une case. */
    static void bouton2(MinecraftServer s, Ecran g, int x, int y, String id, JsonObject nom, List<?> lore, Runnable gauche, Runnable droite, boolean brille) {
        g.slot(x, y, objet(s, id, 1, nom, lore, brille), gauche, droite);
    }
    static void bouton2(MinecraftServer s, Ecran g, int x, int y, String id, JsonObject nom, List<?> lore, Runnable gauche) { bouton2(s, g, x, y, id, nom, lore, gauche, null, false); }

    /** Titre d'un écran dessiné : un caractère de la police « planetmc:menu » dessine tout l'écran par-dessus le coffre
     * (précédé d'une espace de -8 px, car le titre commence 8 px après le bord de la fenêtre). */
    static Component titreEcran(MinecraftServer s, String nom) {
        int cp = switch (nom) {
            case "principal" -> 0xE010; case "cosmetiques" -> 0xE011; case "boxes" -> 0xE012; case "roulette" -> 0xE013;
            case "apercu_3" -> 0xE014; case "apercu_4" -> 0xE015; case "apercu_5" -> 0xE016; default -> 0xE017;
        };
        JsonObject o = Txt.t("", null), x = Txt.t("\uF801" + new String(Character.toChars(cp)), "white");   // espace de -8 px : l'image part du bord gauche de la fenêtre
        x.addProperty("font", "planetmc:menu");
        com.google.gson.JsonArray ex = new com.google.gson.JsonArray();
        ex.add(x);
        o.add("extra", ex);
        return Txt.c(s, o);
    }

    private Gui() {}
}
