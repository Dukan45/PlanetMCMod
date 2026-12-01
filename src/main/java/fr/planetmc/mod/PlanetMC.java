package fr.planetmc.mod;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

@Mod(PlanetMC.MODID)
public class PlanetMC {
    public static final String MODID = "planetmc";

    public PlanetMC(IEventBus modBus, ModContainer container) {
        modBus.addListener(Reseau::enregistrer);
        NeoForge.EVENT_BUS.addListener(Serveur::tick);
    }
}
