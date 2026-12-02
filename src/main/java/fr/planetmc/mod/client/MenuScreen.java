package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Menu principal PlanetMC (touche K ou /menu) : fond spatial animé, fiche du joueur, tuiles par catégorie. */
public class MenuScreen extends Screen {
    private final JsonObject d;
    private final float[][] etoiles = new float[130][];
    private final List<Object[]> titres = new ArrayList<>();   // { texte, x, y, couleur }
    private int px0, py0, px1, py1;                            // fiche du joueur

    public MenuScreen(JsonObject donnees) {
        super(Component.literal("PlanetMC"));
        this.d = donnees;
        Random r = new Random(7);
        for (int k = 0; k < etoiles.length; k++)
            etoiles[k] = new float[] { r.nextFloat(), r.nextFloat(), r.nextFloat() * 6.28f, 0.6f + r.nextFloat() * 2f, r.nextFloat() < 0.12f ? 2 : 1 };
    }

    // ---------------------------------------------------------------- disposition
    private record T(String nom, Item icone, int couleur, String aide, Runnable action, int pastille) {}

    private void cmd(String c) { onClose(); Outils.demander("cmd:" + c, c); }

    @Override
    protected void init() {
        titres.clear();
        int kits = Outils.i(d, "kitsDispo"), cles = Outils.i(d, "totalCles");
        StringBuilder detail = new StringBuilder("Tes clés :");
        for (JsonElement e : Outils.a(d, "cles")) {
            JsonObject c = e.getAsJsonObject();
            detail.append("\n• ").append(Outils.s(c, "nom")).append(" : ").append(Outils.i(c, "n"));
        }

        List<Object[]> sections = new ArrayList<>();
        sections.add(new Object[] { "🚀 Jouer", 0x55E0FF, List.of(
            new T("Serveurs", Items.ENDER_EYE, 0x55E0FF, "Changer de serveur PlanetMC", () -> Outils.demander("serveurs", null), 0),
            Outils.b(d, "dansArene") ? new T("Quitter l'arène", Items.OAK_DOOR, 0xFF5555, "Revenir là où tu étais", () -> { onClose(); Outils.demander("evenement_quitter", "evenement quitter"); }, 0)
                : !Outils.s(d, "evenement").isEmpty() ? new T("Événement", Items.WITHER_SKELETON_SKULL, 0xFF77DD, Outils.s(d, "evenement") + "\nClique pour rejoindre l'arène", () -> { onClose(); Outils.demander("evenement", "evenement"); }, 1)
                : new T("Lobby", Items.COMPASS, 0x55E0FF, "Retour au lobby", () -> cmd("lobby"), 0),
            new T("Quêtes", Items.WRITABLE_BOOK, 0x55FF88, "3 objectifs par jour = des clés gratuites", () -> Outils.demander("quetes", null), 0),
            new T("Kits", Items.CHEST, 0xFFAA33, kits > 0 ? kits + " kit(s) à prendre !" : "Tes kits gratuits et ceux de ton grade", () -> Outils.demander("kits", "kits"), kits)) });
        boolean cadeau = Outils.b(d, "cadeau");
        int passP = Outils.i(d, "passPrendre");
        sections.add(new Object[] { "🎁 Récompenses", 0xFFD54F, List.of(
            new T("Cadeau du jour", Items.CAKE, 0xFF77DD, cadeau ? "Ton cadeau t'attend !" : "Déjà pris aujourd'hui : reviens demain", () -> Outils.demander("cadeau", "cadeau"), cadeau ? 1 : 0),
            new T("Pass de saison", Items.NETHER_STAR, 0x55E0FF, "Palier " + Outils.i(d, "palier") + "/30" + (passP > 0 ? " — " + passP + " récompense(s) à prendre" : ""), () -> Outils.demander("pass", "pass"), passP),
            new T("Succès", Items.GOLDEN_APPLE, 0xFFD54F, "Succès et titres à afficher à côté de ton pseudo", () -> Outils.demander("succes", "succes"), 0),
            new T("Box", Items.ENDER_CHEST, 0xFFD54F, "Voir les chances et ouvrir une box", () -> Outils.demander("boxes", "boxes"), 0),
            new T("Mes clés", Items.TRIPWIRE_HOOK, 0xFFD54F, detail.toString(), () -> cmd("cles"), cles),
            new T("Profil", Items.PLAYER_HEAD, 0xFFAA33, "Tes stats, ta série de votes, voter", () -> Outils.demander("profil", null), 0),
            new T("Classement", Items.TOTEM_OF_UNDYING, 0xFFAA33, "Les meilleurs joueurs du mois", () -> cmd("classement"), 0)) });
        sections.add(new Object[] { "✨ Style", 0xC08CFF, List.of(
            new T("Cosmétiques", Items.ELYTRA, 0xC08CFF, "Auras, ailes, capes, chapeaux, familiers, traînées", () -> Outils.demander("ouvrir", "cosmetiques"), 0),
            new T("Émotes", Items.NOTE_BLOCK, 0xFF77DD, "Saluer, dire GG… (touche Y)", () -> minecraft.setScreen(new EmotesScreen()), 0),
            new T("Boutique", Items.EMERALD, 0x55FF88, "Grades et cosmétiques", () -> cmd("boutique"), 0)) });
        List<T> commu = new ArrayList<>(List.of(
            new T("Amis", Items.SUNFLOWER, 0x55FF88, "Tes amis sur tout le réseau, reliés à Discord", () -> Outils.demander("amis", "amis"), 0),
            new T("Discord", Items.BELL, 0x8C9EFF, "Rejoindre la communauté", () -> cmd("discord"), 0),
            new T("Le site", Items.FILLED_MAP, 0x55E0FF, "planetmc.fr", () -> cmd("site"), 0),
            new T("Règlement", Items.BOOK, 0xDDDDDD, "Le résumé des règles", () -> cmd("regles"), 0),
            new T("Staff", Items.SHIELD, 0xFFD54F, "Qui peut t'aider maintenant", () -> cmd("staff"), 0),
            new T("Signaler", Items.REDSTONE_TORCH, 0xFF5555, "Signaler un joueur à l'équipe", () -> Outils.demander("signaler", null), 0)));
        if (Outils.b(d, "staff"))
            commu.add(new T("Modération", Items.NETHERITE_SWORD, 0xFF5555, "Joueurs en ligne, sanctions, signalements", () -> Outils.demander("moderation", "moderation"), 0));
        if (Outils.b(d, "fondateur"))
            commu.add(new T("Fondateur", Items.COMMAND_BLOCK, 0xFF4444, "Warps, spawn, météo, mode de jeu… (toi seul)", () -> minecraft.setScreen(new AdminScreen(this, d)), 0));
        sections.add(new Object[] { "💬 Communauté", 0x8C9EFF, commu });

        // fiche à gauche, tuiles à droite
        int fiche = Math.max(90, Math.min(120, width / 4));
        px0 = 8; py0 = 38; px1 = px0 + fiche; py1 = height - 28;
        int zx = px1 + 10, zl = width - zx - 8, cols = 4, e = 3;
        int tl = Math.min(110, (zl - (cols - 1) * e) / cols), th = height >= 260 ? 22 : 20, ev = height >= 260 ? 3 : 2;
        int gx = zx + (zl - (cols * tl + (cols - 1) * e)) / 2, y = 36;
        for (Object[] s : sections) {
            titres.add(new Object[] { s[0], gx, y, s[1] });
            y += 10;
            @SuppressWarnings("unchecked") List<T> ts = (List<T>) s[2];
            for (int k = 0; k < ts.size(); k++)
                addRenderableWidget(new Tuile(gx + (k % cols) * (tl + e), y + (k / cols) * (th + ev), tl, th, ts.get(k)));
            y += ((ts.size() + cols - 1) / cols) * (th + ev) + (height >= 260 ? 3 : 1);
        }

        addRenderableWidget(Button.builder(Component.literal("Barre d'infos : " + (ClientEtat.barre() ? "oui" : "non")).withStyle(ChatFormatting.GRAY),
                b -> { ClientEtat.barre(!ClientEtat.barre()); rebuildWidgets(); })
            .bounds(gx, height - 22, 100, 16).tooltip(Tooltip.create(Component.literal("Grade, argent, clés et kits en haut à gauche"))).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose())
            .bounds(gx + cols * tl + (cols - 1) * e - 60, height - 22, 60, 16).build());
    }

    // ---------------------------------------------------------------- dessin
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        long t = Util.getMillis();
        g.fillGradient(0, 0, width, height, 0xF2050A1C, 0xF2160B33);
        // nébuleuses
        disque(g, width / 5, height / 3, height / 2, 0x0E7B3FE4);
        disque(g, width * 3 / 4, height / 5, height / 3, 0x0C3FA9F5);
        // étoiles qui scintillent
        for (float[] s : etoiles) {
            float lum = 0.45f + 0.55f * (float) Math.sin(t / 1000f * s[3] + s[2]);
            int a = (int) (60 + 195 * Math.max(0, Math.min(1, lum)));
            int x = (int) (s[0] * width), y = (int) (s[1] * height), z = (int) s[4];
            g.fill(x, y, x + z, y + z, a << 24 | 0xFFFFFF);
        }
        // étoile filante toutes les 7 s
        long cyc = t / 7000;
        float p = (t % 7000) / 900f;
        if (p < 1f) {
            Random r = new Random(cyc);
            float sx = r.nextFloat() * width * 0.7f, sy = r.nextFloat() * height * 0.4f;
            float hx = sx + p * 140, hy = sy + p * 55;
            for (int k = 0; k < 18; k++) {
                int a = (int) (230 * (1 - k / 18f) * (1 - p * 0.6f));
                int x = (int) (hx - k * 2.5f), y = (int) (hy - k);
                g.fill(x, y, x + 2, y + 1, a << 24 | 0xFFFFFF);
            }
        }
        // la planète, en bas à droite
        int r = Math.max(34, Math.min(60, height / 4));
        planete(g, width - r / 3 - 6, height - r / 4, r, t);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        long t = Util.getMillis();
        renderBackground(g, mx, my, pt);
        // fiche du joueur
        carte(g, px0, py0, px1, py1, 0xB00B1030, 0xFF3A4A8A);
        int cx = (px0 + px1) / 2, y = py0 + 6;
        if (minecraft != null && minecraft.player != null) {
            g.drawCenteredString(font, minecraft.player.getName().getString(), cx, y, 0xFFFFFF);
            y += 11;
            Component grade = Component.literal(Outils.s(d, "grade"))
                .withStyle(s -> s.withColor(Outils.couleur(Outils.s(d, "couleurGrade"), 0xAAAAAA)).withBold(true));
            g.drawCenteredString(font, grade, cx, y, 0xFFFFFF);
            y += 12;
            int bas = py1 - 40;
            if (bas - y > 40)
                InventoryScreen.renderEntityInInventoryFollowsMouse(g, px0 + 4, y, px1 - 4, bas, Math.min(45, (bas - y) / 2), 0.0625f, mx, my, minecraft.player);
            JsonObject inf = ClientEtat.infos();
            int ly = py1 - 36;
            if (inf != null && inf.has("argent")) {
                String a = String.format("%,d", inf.get("argent").getAsLong()).replace(',', ' ').replace(' ', ' ').replace(' ', ' ');
                g.drawString(font, "§e⛃ §f" + a + " " + Outils.s(inf, "symbole"), px0 + 7, ly, 0xFFFFFF, true);
            }
            g.drawString(font, "§6🔑 §f" + Outils.i(d, "totalCles") + " clé(s)", px0 + 7, ly + 11, 0xFFFFFF, true);
            int k = Outils.i(d, "kitsDispo");
            g.drawString(font, (k > 0 ? "§a" : "§7") + "🎒 §f" + k + " kit(s) dispo", px0 + 7, ly + 22, 0xFFFFFF, true);
        }
        // titre en dégradé animé
        String nom = "PLANETMC";
        int lt = 0;
        for (int k = 0; k < nom.length(); k++) lt += font.width(String.valueOf(nom.charAt(k))) + 1;
        g.pose().pushPose();
        g.pose().translate(width / 2f - lt, 6, 0);
        g.pose().scale(2f, 2f, 1f);
        int ox = 0;
        for (int k = 0; k < nom.length(); k++) {
            float m = 0.5f + 0.5f * (float) Math.sin(t / 500f - k * 0.55f);
            String c = String.valueOf(nom.charAt(k));
            g.drawString(font, c, ox, 0, melange(0x55E0FF, 0xB57BFF, m), true);
            ox += font.width(c) + 1;
        }
        g.pose().popPose();
        JsonObject inf = ClientEtat.infos();
        String srv = inf != null ? Outils.s(inf, "serveur") : "";
        g.drawCenteredString(font, "§7Réseau de serveurs moddés" + (srv.isEmpty() ? "" : "  §8•  §b" + srv), width / 2, 25, 0xFFFFFF);
        // titres des catégories
        for (Object[] ti : titres) {
            int x = (int) ti[1], yy = (int) ti[2], c = (int) ti[3];
            g.drawString(font, (String) ti[0], x, yy, c, true);
            int fin = x + font.width((String) ti[0]) + 4;
            g.fill(fin, yy + 4, fin + 60, yy + 5, 0x60000000 | c);
        }
        for (var w : renderables) w.render(g, mx, my, pt);
        g.drawCenteredString(font, "§8planetmc.fr", (px0 + px1) / 2, py1 + 6, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ---------------------------------------------------------------- tuile
    private class Tuile extends AbstractButton {
        private final T t;
        private final ItemStack objet;

        Tuile(int x, int y, int w, int h, T t) {
            super(x, y, w, h, Component.literal(t.nom()));
            this.t = t;
            this.objet = new ItemStack(t.icone());
            if (t.aide() != null) setTooltip(Tooltip.create(Component.literal(t.aide())));
        }

        @Override
        public void onPress() { t.action().run(); }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY(), w = width, h = height, c = t.couleur();
            boolean survol = isHoveredOrFocused();
            carte(g, x, y, x + w, y + h, survol ? 0xE8222B5C : 0xC8121735, survol ? 0xFF000000 | c : 0x50000000 | c);
            g.fill(x + 1, y + 3, x + 3, y + h - 3, 0xFF000000 | c);
            int dy = survol ? (int) Math.round(Math.sin(Util.getMillis() / 120.0)) : 0;
            g.renderItem(objet, x + 6, y + (h - 16) / 2 + dy);
            int dispo = w - 30, lt = font.width(t.nom());
            float sc = lt > dispo ? Math.max(0.6f, dispo / (float) lt) : 1f;
            g.pose().pushPose();
            g.pose().translate(x + 26, y + (h - 8 * sc) / 2f, 200);
            g.pose().scale(sc, sc, 1);
            g.drawString(font, t.nom(), 0, 0, survol ? 0xFFFFFF : 0xD8DCFF, true);
            g.pose().popPose();
            if (t.pastille() > 0) {
                String n = t.pastille() > 99 ? "99+" : String.valueOf(t.pastille());
                int bw = font.width(n) + 5, bx = x + w - bw - 2;
                g.pose().pushPose();
                g.pose().translate(0, 0, 250);
                carte(g, bx, y + 2, bx + bw, y + 12, 0xFFD23B3B, 0xFFFF7777);
                g.drawString(font, n, bx + 3, y + 3, 0xFFFFFF, false);
                g.pose().popPose();
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput o) { defaultButtonNarrationText(o); }
    }

    // ---------------------------------------------------------------- outils de dessin
    /** Rectangle aux coins arrondis avec bordure. */
    private static void carte(GuiGraphics g, int x0, int y0, int x1, int y1, int fond, int bord) {
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fond);
        g.fill(x0 + 1, y0, x1 - 1, y0 + 1, bord);
        g.fill(x0 + 1, y1 - 1, x1 - 1, y1, bord);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, bord);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, bord);
    }

    private static void disque(GuiGraphics g, int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int hw = (int) Math.sqrt(r * r - dy * dy);
            if (hw > 0) g.fill(cx - hw, cy + dy, cx + hw, cy + dy + 1, argb);
        }
    }

    private static int melange(int a, int b, float m) {
        int r = (int) (((a >> 16) & 255) * (1 - m) + ((b >> 16) & 255) * m);
        int v = (int) (((a >> 8) & 255) * (1 - m) + ((b >> 8) & 255) * m);
        int bl = (int) ((a & 255) * (1 - m) + (b & 255) * m);
        return r << 16 | v << 8 | bl;
    }

    private static int ombre(int c, float l) {
        l = Math.max(0.08f, Math.min(1.15f, l));
        int r = Math.min(255, (int) (((c >> 16) & 255) * l)), v = Math.min(255, (int) (((c >> 8) & 255) * l)), b = Math.min(255, (int) ((c & 255) * l));
        return 0xFF000000 | r << 16 | v << 8 | b;
    }

    /** Planète qui tourne (océans, continents, pôles, ombre) avec atmosphère et anneau. */
    private static void planete(GuiGraphics g, int cx, int cy, int r, long t) {
        disque(g, cx, cy, r + 7, 0x183FA9F5);
        disque(g, cx, cy, r + 3, 0x303FA9F5);
        anneau(g, cx, cy, r, false);
        float rot = t / 4000f;
        int n = 16;
        for (int dy = -r; dy <= r; dy++) {
            int hw = (int) Math.sqrt(r * r - dy * dy);
            if (hw <= 0) continue;
            float lat = dy / (float) r;
            double clat = Math.max(0.05, Math.cos(Math.asin(lat)));
            for (int s = 0; s < n; s++) {
                int xa = cx - hw + s * 2 * hw / n, xb = cx - hw + (s + 1) * 2 * hw / n;
                if (xb <= xa) continue;
                float lon = ((xa + xb) / 2f - cx) / r;
                double u = Math.asin(Math.max(-1, Math.min(1, lon / clat)));
                double terre = Math.sin(u * 3 + rot) * Math.cos(lat * 5 + 1) + 0.6 * Math.sin(u * 5 - rot * 1.3 + lat * 4);
                int base = Math.abs(lat) > 0.82 ? 0xE8F4FF : terre > 0.55 ? 0x3FAF5A : terre > 0.35 ? 0xC9B26B : 0x2F6FD0;
                float lum = 0.25f + 0.95f * (float) Math.max(0, -lon * 0.55 - lat * 0.45 + 0.55);
                g.fill(xa, cy + dy, xb, cy + dy + 1, ombre(base, lum));
            }
        }
        anneau(g, cx, cy, r, true);
    }

    private static void anneau(GuiGraphics g, int cx, int cy, int r, boolean devant) {
        float a = r * 1.75f, b = r * 0.32f;
        for (int k = 0; k < 360; k++) {
            double ang = k * Math.PI / 180;
            if ((Math.sin(ang) > 0) != devant) continue;
            for (int bande = 0; bande < 3; bande++) {
                float f = 1f - bande * 0.07f;
                int x = (int) (cx + Math.cos(ang) * a * f), y = (int) (cy + Math.sin(ang) * b * f - Math.cos(ang) * r * 0.18f);
                g.fill(x, y, x + 2, y + 1, bande == 1 ? 0xC0E0C8FF : 0x80B7A0F0);
            }
        }
    }
}
