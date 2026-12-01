package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.planetmc.mod.Cosmetiques;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Menu des cosmétiques : onglets (auras, capes, chapeaux, familiers, traînées), aperçu 3D du joueur à gauche. */
public class CosmetiquesScreen extends Screen {
    private final JsonObject portes;
    private final List<String> debloques = new ArrayList<>();
    private static String onglet = "aura";

    public CosmetiquesScreen(JsonObject d) {
        super(Component.literal("✨ Mes cosmétiques"));
        this.portes = d.has("portes") ? d.getAsJsonObject("portes") : new JsonObject();
        for (JsonElement e : Outils.a(d, "debloques")) debloques.add(e.getAsString());
    }

    private static final int COLONNES = 3, L = 118, H = 18, ESPACE = 3;

    private int x0() { return Math.max(150, width / 2 - (COLONNES * (L + ESPACE)) / 2 + 60); }

    @Override
    protected void init() {
        int x0 = x0(), largeur = COLONNES * (L + ESPACE) - ESPACE;
        // onglets
        int lo = (largeur - 4 * 2) / 5;
        for (int k = 0; k < Cosmetiques.EMPLACEMENTS.size(); k++) {
            String e = Cosmetiques.EMPLACEMENTS.get(k);
            int n = 0, total = 0;
            for (Cosmetiques.Cosmetique c : Cosmetiques.LISTE) if (c.emplacement().equals(e)) { total++; if (debloques.contains(c.id())) n++; }
            Button b = Button.builder(Component.literal(Cosmetiques.nomEmplacement(e)).withStyle(e.equals(onglet) ? ChatFormatting.YELLOW : ChatFormatting.WHITE),
                    btn -> { onglet = e; rebuildWidgets(); })
                .bounds(x0 + k * (lo + 2), 34, lo, 18).build();
            b.setTooltip(Tooltip.create(Component.literal(n + " / " + total + " débloqué" + (n > 1 ? "s" : ""))));
            b.active = !e.equals(onglet);
            addRenderableWidget(b);
        }
        // cosmétiques de l'onglet
        String porte = Outils.s(portes, onglet);
        int i = 0, y0 = 58;
        for (Cosmetiques.Cosmetique c : Cosmetiques.LISTE) {
            if (!c.emplacement().equals(onglet)) continue;
            boolean ok = debloques.contains(c.id()), equipe = c.id().equals(porte);
            Component nom = Component.literal((equipe ? "★ " : ok ? "" : "🔒 ") + c.nom())
                .withStyle(equipe ? ChatFormatting.GOLD : ok ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY);
            Button b = Button.builder(nom, btn -> Outils.demander("equiper:" + c.id(), null))
                .bounds(x0 + (i % COLONNES) * (L + ESPACE), y0 + (i / COLONNES) * (H + 2), L, H).build();
            b.active = ok && !equipe;
            b.setTooltip(Tooltip.create(Component.literal(equipe ? "Équipé" : ok ? "Clic : équiper" : "Pas encore débloqué : à gagner dans la Box Cosmétique ou la Box Planète")));
            addRenderableWidget(b);
            i++;
        }
        int yBas = Math.min(height - 26, y0 + ((i + COLONNES - 1) / COLONNES) * (H + 2) + 8);
        Button retirer = Button.builder(Component.literal("Retirer"), btn -> Outils.demander("retirer:" + onglet, null)).bounds(x0, yBas, L, 20).build();
        retirer.active = !porte.isEmpty();
        addRenderableWidget(retirer);
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), btn -> Outils.demander("menu", "menu")).bounds(x0 + (L + ESPACE), yBas, L, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), btn -> onClose()).bounds(x0 + 2 * (L + ESPACE), yBas, L, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        g.drawCenteredString(font, Component.literal(debloques.size() + " / " + Cosmetiques.LISTE.size() + " débloqués")
            .withStyle(ChatFormatting.GRAY), width / 2, 21, 0xFFFFFF);
        if (minecraft != null && minecraft.player != null) {
            int x1 = 10, x2 = x0() - 10, y1 = 40, y2 = height - 30;
            if (x2 - x1 > 60) InventoryScreen.renderEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, 60, 0.0625f, mouseX, mouseY, minecraft.player);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
