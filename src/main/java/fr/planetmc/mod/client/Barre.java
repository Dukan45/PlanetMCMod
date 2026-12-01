package fr.planetmc.mod.client;

import com.google.gson.JsonObject;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Barre d'infos PlanetMC en haut à gauche : grade, argent, clés, kits disponibles. */
public final class Barre {
    public static void dessiner(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        JsonObject d = ClientEtat.infos();
        if (d == null || !ClientEtat.barre() || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen() || mc.screen != null) return;
        Font f = mc.font;
        StringBuilder l = new StringBuilder();
        String grade = Outils.s(d, "grade");
        int x = 4, y = 4;
        String argent = d.has("argent") ? "  §e⛃ " + String.format("%,d", d.get("argent").getAsLong()).replace(',', ' ') + " " + Outils.s(d, "symbole") : "";
        int cles = Outils.i(d, "cles"), kits = Outils.i(d, "kits");
        l.append(argent).append("  §6🔑 ").append(cles);
        if (kits > 0) l.append("  §a🎒 ").append(kits).append(" kit").append(kits > 1 ? "s" : "");
        String reste = l.toString();
        int lg = f.width(grade) + f.width(reste) + 8;
        g.fill(x - 2, y - 2, x + lg, y + 10, 0x66000000);
        g.drawString(f, grade, x + 2, y, Outils.couleur(Outils.s(d, "couleurGrade"), 0xAAAAAA), true);
        g.drawString(f, reste, x + 2 + f.width(grade), y, 0xFFFFFF, true);
    }

    private Barre() {}
}
