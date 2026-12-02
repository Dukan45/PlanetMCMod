package fr.planetmc.mod.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Succès (cartes avec progression) et choix du titre affiché à côté du pseudo. */
public class SuccesScreen extends Screen {
    private final JsonObject d;
    private final List<JsonObject> succes = new ArrayList<>();
    private int cols, cl, x0;
    private static final int CH = 24, E = 3, Y0 = 34;

    public SuccesScreen(JsonObject d) {
        super(Component.literal("🏆 Succès"));
        this.d = d;
        for (JsonElement e : Outils.a(d, "succes")) succes.add(e.getAsJsonObject());
    }

    @Override
    protected void init() {
        cols = width >= 430 ? 3 : 2;
        cl = Math.min(150, (width - 20 - (cols - 1) * E) / cols);
        x0 = width / 2 - (cols * cl + (cols - 1) * E) / 2;
        int lignes = (succes.size() + cols - 1) / cols, y = Y0 + lignes * (CH + E) + 4;

        // titre affiché : un clic passe au suivant
        JsonArray t = Outils.a(d, "titres");
        String actuel = Outils.s(d, "titre");
        List<String> ids = new ArrayList<>();
        ids.add("aucun");
        String nomActuel = "aucun";
        int couleur = 0xAAAAAA;
        for (JsonElement e : t) {
            JsonObject o = e.getAsJsonObject();
            ids.add(Outils.s(o, "id"));
            if (Outils.s(o, "id").equals(actuel)) { nomActuel = Outils.s(o, "nom"); couleur = Outils.couleur(Outils.s(o, "couleur"), 0xFFFFFF); }
        }
        int i = Math.max(0, ids.indexOf(actuel.isEmpty() ? "aucun" : actuel));
        String suivant = ids.get((i + 1) % ids.size());
        int c = couleur;
        Button b = Button.builder(Component.literal("Titre affiché : ").withStyle(ChatFormatting.GRAY).append(Component.literal(nomActuel).withStyle(s -> s.withColor(c))).append(" ▶"),
            x -> Outils.demander("titre:" + suivant, "titre " + suivant)).bounds(x0, Math.min(y, height - 46), 200, 20).build();
        b.setTooltip(Tooltip.create(Component.literal(ids.size() > 1 ? "Clique pour changer (" + (ids.size() - 1) + " titre(s) débloqué(s))" : "Débloque des succès pour gagner des titres")));
        b.active = ids.size() > 1;
        addRenderableWidget(b);
        int yb = Math.min(y, height - 46);
        int fin = x0 + cols * cl + (cols - 1) * E;
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), x -> Outils.demander("menu", "menu")).bounds(fin - 124, yb, 60, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), x -> onClose()).bounds(fin - 60, yb, 60, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xF2050A1C, 0xF2160B33);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int faits = 0;
        for (JsonObject s : succes) if (Outils.b(s, "ok")) faits++;
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD).append(Component.literal("  " + faits + "/" + succes.size()).withStyle(ChatFormatting.YELLOW)), width / 2, 10, 0xFFFFFF);
        g.drawCenteredString(font, "§7Chaque succès débloque un titre et donne 100 XP de pass", width / 2, 21, 0xFFFFFF);
        List<Component> bulle = null;
        for (int k = 0; k < succes.size(); k++) {
            JsonObject s = succes.get(k);
            int x = x0 + (k % cols) * (cl + E), y = Y0 + (k / cols) * (CH + E);
            boolean ok = Outils.b(s, "ok");
            long val = Outils.i(s, "val"), but = Math.max(1, Outils.i(s, "but"));
            g.fill(x, y, x + cl, y + CH, ok ? 0xC0183A20 : 0xC0121735);
            g.renderOutline(x, y, cl, CH, ok ? 0xFFFFD54F : 0xFF3A4A8A);
            g.renderItem(Outils.objet(Outils.s(s, "icone")), x + 4, y + 4);
            String nom = Outils.s(s, "nom");
            float sc = Math.min(1f, (cl - 28) / (float) Math.max(1, font.width(nom)));
            g.pose().pushPose();
            g.pose().translate(x + 24, y + 4, 0);
            g.pose().scale(sc, sc, 1);
            g.drawString(font, nom, 0, 0, ok ? 0xFFD54F : 0xDDDDDD, true);
            g.pose().popPose();
            int lb = cl - 28;
            if (ok) g.drawString(font, "§a✔ obtenu", x + 24, y + 14, 0xFFFFFF, false);
            else {
                g.fill(x + 24, y + 15, x + 24 + lb, y + 19, 0xFF333344);
                g.fill(x + 24, y + 15, x + 24 + (int) (lb * Math.min(val, but) / but), y + 19, 0xFF55AAFF);
            }
            if (mx >= x && mx < x + cl && my >= y && my < y + CH)
                bulle = List.of(Component.literal(nom).withStyle(ChatFormatting.GOLD), Component.literal(Outils.s(s, "desc")).withStyle(ChatFormatting.GRAY),
                    Component.literal("Progression : " + val + " / " + but).withStyle(ChatFormatting.AQUA),
                    Component.literal("Titre : " + Outils.s(s, "titreNom")).withStyle(ChatFormatting.YELLOW));
        }
        if (bulle != null) g.renderComponentTooltip(font, bulle, mx, my);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
