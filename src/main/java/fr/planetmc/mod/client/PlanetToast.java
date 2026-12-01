package fr.planetmc.mod.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Notification PlanetMC (en haut à droite), avec une icône d'objet. */
public class PlanetToast implements Toast {
    private static final ResourceLocation FOND = ResourceLocation.withDefaultNamespace("toast/advancement");
    private final String titre, texte;
    private final ItemStack icone;

    public PlanetToast(String titre, String texte, String icone) {
        this.titre = titre;
        this.texte = texte;
        this.icone = Outils.objet(icone);
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent tc, long depuis) {
        g.blitSprite(FOND, 0, 0, width(), height());
        g.renderFakeItem(icone, 8, 8);
        g.drawString(tc.getMinecraft().font, titre, 30, 7, 0xFFFF55, false);
        g.drawString(tc.getMinecraft().font, texte, 30, 18, 0xFFFFFF, false);
        return depuis >= 5000L ? Visibility.HIDE : Visibility.SHOW;
    }
}
