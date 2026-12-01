package fr.planetmc.mod;

import java.util.List;

/**
 * Liste des cosmétiques PlanetMC, dans le MÊME ORDRE que AURAS dans le panneau (recompenses.js).
 * Le score « pmc_aura » d'un joueur = 10 + position dans cette liste (0 = aucune aura).
 * Débloquée = le joueur a le tag « pmc_a_<id> » (posé par les box).
 */
public final class Cosmetiques {
    public enum Forme { PARTICULES, AILES, HALO }

    public record Cosmetique(String id, String nom, Forme forme) {
        public int score() { return 10 + LISTE.indexOf(this); }
    }

    private static Cosmetique p(String id, String nom) { return new Cosmetique(id, nom, Forme.PARTICULES); }
    private static Cosmetique a(String id, String nom) { return new Cosmetique(id, nom, Forme.AILES); }

    public static final List<Cosmetique> LISTE = List.of(
        p("coeurs", "Cœurs"), p("notes", "Notes de musique"), p("etoiles", "Étoiles"), p("neige", "Neige"),
        p("flammes", "Flammes"), p("ame", "Flammes d'âme"), p("enchant", "Runes magiques"), p("cerises", "Pétales de cerisier"),
        p("bulles", "Bulles"), p("dragon", "Souffle du dragon"), p("totem", "Aura dorée"),
        p("etincelles", "Étincelles"), p("feux", "Feux d'artifice"), p("portail", "Énergie de l'End"), p("nature", "Nature"),
        p("lucioles", "Lucioles"), p("miel", "Pluie de miel"), p("sculk", "Âmes du sculk"), p("spores", "Spores enchantées"),
        p("sortilege", "Sortilège"), p("larmes", "Larmes d'obsidienne"), p("cendres", "Cendres"), p("colere", "Nuage de colère"),
        a("ailes_ange", "Ailes d'ange"), a("ailes_demon", "Ailes de démon"), a("ailes_fee", "Ailes de fée"),
        a("ailes_ombre", "Ailes de l'ombre"), a("ailes_feu", "Ailes de feu"),
        new Cosmetique("halo", "Halo", Forme.HALO), p("anneau_feu", "Anneau de feu")
    );

    public static Cosmetique parScore(int score) {
        int i = score - 10;
        return i >= 0 && i < LISTE.size() ? LISTE.get(i) : null;
    }

    public static Cosmetique parId(String id) {
        for (Cosmetique c : LISTE) if (c.id().equals(id)) return c;
        return null;
    }

    private Cosmetiques() {}
}
