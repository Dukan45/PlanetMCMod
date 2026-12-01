package fr.planetmc.mod.client;

import fr.planetmc.mod.Cosmetiques;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Roue des émotes (touche Y) : un clic et l'émote s'affiche au-dessus de ta tête. */
public class EmotesScreen extends Screen {
    public EmotesScreen() { super(Component.literal("😀 Émotes")); }

    @Override
    protected void init() {
        int n = Cosmetiques.EMOTES.size(), cx = width / 2, cy = height / 2 + 6, r = Math.min(90, height / 2 - 40);
        for (int k = 0; k < n; k++) {
            String[] e = Cosmetiques.EMOTES.get(k);
            double a = -Math.PI / 2 + 2 * Math.PI * k / n;
            int x = (int) (cx + Math.cos(a) * r) - 40, y = (int) (cy + Math.sin(a) * r) - 10;
            addRenderableWidget(Button.builder(Component.literal(e[1]), b -> { onClose(); Outils.demander("emote:" + e[0], null); }).bounds(x, y, 80, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), width / 2, height / 2, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
