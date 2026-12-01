package fr.planetmc.mod.client;

import fr.planetmc.mod.Cosmetiques;
import fr.planetmc.mod.Reseau;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** Menu des cosmétiques : aperçu 3D du joueur à gauche, liste des auras à droite. */
public class CosmetiquesScreen extends Screen {
    private final int porte;
    private final List<String> debloques;

    public CosmetiquesScreen(int porte, List<String> debloques) {
        super(Component.literal("✨ Mes cosmétiques"));
        this.porte = porte;
        this.debloques = debloques;
    }

    private static final int COLONNES = 3, L = 118, H = 18, ESPACE = 3;

    private int x0() { return Math.max(150, width / 2 - (COLONNES * (L + ESPACE)) / 2 + 60); }

    @Override
    protected void init() {
        int x0 = x0(), y0 = 34;
        List<Cosmetiques.Cosmetique> liste = Cosmetiques.LISTE;
        for (int i = 0; i < liste.size(); i++) {
            Cosmetiques.Cosmetique c = liste.get(i);
            boolean ok = debloques.contains(c.id()), equipe = c.score() == porte;
            Component nom = Component.literal((equipe ? "★ " : "") + c.nom())
                .withStyle(equipe ? ChatFormatting.GOLD : ok ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY);
            Button b = Button.builder(nom, btn -> envoyer("equiper:" + c.id()))
                .bounds(x0 + (i % COLONNES) * (L + ESPACE), y0 + (i / COLONNES) * (H + 2), L, H).build();
            b.active = ok && !equipe;
            b.setTooltip(Tooltip.create(Component.literal(
                equipe ? "Équipée" : ok ? "Clic : équiper" : "Pas encore débloquée : à gagner dans la Box Cosmétique ou la Box Planète")
                .append(c.forme() == Cosmetiques.Forme.PARTICULES ? "" : "\n(en 3D avec le mod PlanetMC)")));
            addRenderableWidget(b);
        }
        int yBas = y0 + ((liste.size() + COLONNES - 1) / COLONNES) * (H + 2) + 8;
        Button retirer = Button.builder(Component.literal("Retirer mon aura"), btn -> envoyer("retirer"))
            .bounds(x0, yBas, L, 20).build();
        retirer.active = porte != 0;
        addRenderableWidget(retirer);
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), btn -> Outils.demander("menu", "menu"))
            .bounds(x0 + (L + ESPACE), yBas, L, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), btn -> onClose())
            .bounds(x0 + 2 * (L + ESPACE), yBas, L, 20).build());
    }

    private void envoyer(String action) { PacketDistributor.sendToServer(new Reseau.Demande(action)); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        g.drawCenteredString(font, Component.literal(debloques.size() + " / " + Cosmetiques.LISTE.size() + " débloquées")
            .withStyle(ChatFormatting.GRAY), width / 2, 22, 0xFFFFFF);
        // aperçu du joueur (avec ses ailes) qui suit la souris
        if (minecraft != null && minecraft.player != null) {
            int x1 = 10, x2 = x0() - 10, y1 = 40, y2 = height - 30;
            if (x2 - x1 > 60) InventoryScreen.renderEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, 60, 0.0625f, mouseX, mouseY, minecraft.player);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
