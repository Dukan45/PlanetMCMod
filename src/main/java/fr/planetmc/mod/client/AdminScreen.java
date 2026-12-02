package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Outils du fondateur : warps, spawn, météo, mode de jeu, serveur. Le serveur revérifie le grade à chaque action. */
public class AdminScreen extends Screen {
    private final Screen parent;
    private final JsonObject d;
    private final List<Object[]> titres = new ArrayList<>();
    private EditBox nom;
    private int x0, lb;

    public AdminScreen(Screen parent, JsonObject d) {
        super(Component.literal("👑 Outils du fondateur"));
        this.parent = parent;
        this.d = d;
    }

    private static final int H = 17, E = 2;

    private void envoyer(String a) { Outils.demander("admin:" + a, null); }

    private void warp(String a) {
        String n = nom.getValue().trim();
        if (n.isEmpty()) { nom.setFocused(true); setFocused(nom); return; }
        envoyer(a + ":" + n);
    }

    private Button b(String texte, ChatFormatting c, String aide, int col, int y, int span, Button.OnPress action) {
        Button bt = Button.builder(Component.literal(texte).withStyle(c), action)
            .bounds(x0 + col * (lb + E), y, lb * span + E * (span - 1), H).build();
        if (aide != null) bt.setTooltip(Tooltip.create(Component.literal(aide)));
        return addRenderableWidget(bt);
    }

    @Override
    protected void init() {
        titres.clear();
        lb = Math.min(100, (width - 20 - 3 * E) / 4);
        x0 = width / 2 - (4 * lb + 3 * E) / 2;
        int y = 26;

        titres.add(new Object[] { "📍 Warps et spawn", y }); y += 11;
        String garde = nom == null ? "" : nom.getValue();
        nom = new EditBox(font, x0 + 1, y + 1, lb * 2 + E - 2, H - 2, Component.literal("Nom du warp"));
        nom.setMaxLength(32);
        nom.setFilter(s -> s.matches("[A-Za-z0-9_-]*"));
        nom.setHint(Component.literal("nom du warp…").withStyle(ChatFormatting.DARK_GRAY));
        nom.setValue(garde);
        addRenderableWidget(nom);
        b("Créer ici", ChatFormatting.GREEN, "Crée (ou déplace) le warp à ta position", 2, y, 1, x -> warp("setwarp"));
        b("Supprimer", ChatFormatting.RED, "Supprime ce warp", 3, y, 1, x -> warp("delwarp"));
        y += H + E;
        b("Y aller", ChatFormatting.AQUA, "Te téléporte à ce warp", 0, y, 1, x -> warp("warp"));
        b("Liste des warps", ChatFormatting.WHITE, "Affiche les warps dans le chat", 1, y, 1, x -> envoyer("warps"));
        b("Spawn du monde ici", ChatFormatting.GOLD, "Les nouveaux joueurs et les morts sans lit apparaîtront ici", 2, y, 1, x -> envoyer("spawn_monde"));
        b("Mon spawn ici", ChatFormatting.YELLOW, "Ton point de réapparition personnel", 3, y, 1, x -> envoyer("spawn_perso"));
        y += H + E + 3;

        titres.add(new Object[] { "📦 Coffres des box", y }); y += 11;
        int k = 0;
        for (JsonElement e : Outils.a(d, "cles")) {
            JsonObject c = e.getAsJsonObject();
            String id = Outils.s(c, "id");
            if (id.isEmpty()) continue;
            String nb = Outils.s(c, "box").isEmpty() ? id : Outils.s(c, "box");
            Button bt = b("＋ " + nb, ChatFormatting.WHITE, "Pose le coffre « " + nb + " » là où tu te tiens, serrure tournée vers toi",
                k % 4, y + (k / 4) * (H + E), 1, x -> envoyer("placer:" + id));
            bt.setMessage(Component.literal("＋ " + nb).withStyle(s -> s.withColor(Outils.couleur(Outils.s(c, "couleur"), 0xFFFFFF))));
            k++;
        }
        y += ((k + 3) / 4) * (H + E);
        b("✖ Retirer la box proche", ChatFormatting.RED, "Retire le coffre de box à moins de 3 blocs", 0, y, 2, x -> envoyer("retirer_box"));
        b("Point de TP des box ici", ChatFormatting.GOLD, "Là où /box emmène les joueurs", 2, y, 2, x -> envoyer("tp_box"));
        y += H + E + 3;

        titres.add(new Object[] { "🧍 Moi", y }); y += 11;
        b("Créatif", ChatFormatting.LIGHT_PURPLE, null, 0, y, 1, x -> envoyer("creatif"));
        b("Survie", ChatFormatting.GREEN, null, 1, y, 1, x -> envoyer("survie"));
        b("Spectateur", ChatFormatting.GRAY, null, 2, y, 1, x -> envoyer("spectateur"));
        b("Vol on/off", ChatFormatting.AQUA, "Voler en survie (FTB Essentials)", 3, y, 1, x -> envoyer("vol"));
        y += H + E;
        b("Invincible on/off", ChatFormatting.GOLD, "Mode dieu (FTB Essentials)", 0, y, 1, x -> envoyer("dieu"));
        b("Soigner", ChatFormatting.RED, null, 1, y, 1, x -> envoyer("soigner"));
        b("Nourrir", ChatFormatting.GOLD, null, 2, y, 1, x -> envoyer("nourrir"));
        b("⛔ Arrêter l'évén.", ChatFormatting.RED, "Arrête l'événement en cours et ramène tout le monde", 3, y, 1, x -> envoyer("evt_stop"));
        y += H + E + 3;

        titres.add(new Object[] { "🌤 Monde et serveur", y }); y += 11;
        b("☀ Jour", ChatFormatting.YELLOW, null, 0, y, 1, x -> envoyer("jour"));
        b("☾ Nuit", ChatFormatting.BLUE, null, 1, y, 1, x -> envoyer("nuit"));
        b("Beau temps", ChatFormatting.AQUA, null, 2, y, 1, x -> envoyer("soleil"));
        b("Pluie", ChatFormatting.GRAY, null, 3, y, 1, x -> envoyer("pluie"));
        y += H + E;
        b("Sauvegarder le monde", ChatFormatting.GREEN, null, 0, y, 1, x -> envoyer("sauver"));
        b("Relire les données", ChatFormatting.YELLOW, "Relit les données du jeu PlanetMC écrites par le panneau (sans /reload)", 1, y, 1, x -> envoyer("recharger"));
        b("☄ Boss dans 1 min", ChatFormatting.LIGHT_PURPLE, "Lance l'événement boss (annonce + arène)", 2, y, 1, x -> envoyer("evt_boss"));
        b("🎁 Pluie dans 1 min", ChatFormatting.GOLD, "Lance une pluie de cadeaux dans l'arène", 3, y, 1, x -> envoyer("evt_drop"));
        y += H + E;
        b("✨ Enchanter l'objet en main", ChatFormatting.LIGHT_PURPLE, "Tous les enchantements, niveau 1 à 255, même incompatibles (comme NEI)", 0, y, 2, x -> Outils.demander("enchants", null));
        addRenderableWidget(Button.builder(Component.literal("← Retour"), x -> minecraft.setScreen(parent)).bounds(width - 64, 4, 60, 16).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xF2050A1C, 0xF2160B33);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD), width / 2, 10, 0xFFFFFF);
        for (Object[] t : titres) {
            int y = (int) t[1];
            g.drawString(font, (String) t[0], x0, y, 0xFFD54F, true);
            int fin = x0 + font.width((String) t[0]) + 4;
            g.fill(fin, y + 4, x0 + 4 * lb + 3 * E, y + 5, 0x40FFD54F);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
