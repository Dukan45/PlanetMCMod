package fr.planetmc.mod;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(PlanetMC.MODID)
public class PlanetMC {
    public static final String MODID = "planetmc";
    public static final Logger LOGGER = LoggerFactory.getLogger("PlanetMC");

    public PlanetMC(IEventBus modBus, ModContainer container) {
        modBus.addListener(Reseau::enregistrer);
        NeoForge.EVENT_BUS.addListener(Serveur::tick);
        NeoForge.EVENT_BUS.addListener(Quetes::bloc);
        NeoForge.EVENT_BUS.addListener(Quetes::mort);
        NeoForge.EVENT_BUS.addListener(Quetes::peche);
        NeoForge.EVENT_BUS.addListener(Quetes::fabrication);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> Progression.commandes(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(Progression::connexion);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> Evenements.commandes(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(Evenements::connexion);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> Amis.commandes(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(Evenements::degats);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, Evenements::mort);
        NeoForge.EVENT_BUS.addListener(Evenements::butin);
        NeoForge.EVENT_BUS.addListener(Evenements::protegerCasse);
        NeoForge.EVENT_BUS.addListener(Evenements::protegerPose);
        NeoForge.EVENT_BUS.addListener(Progression::deconnexion);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Progression::nom);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Progression::nomTab);
        // fonctions du panneau chargées à chaud (remplace le datapack : plus de /reload)
        NeoForge.EVENT_BUS.addListener(DatapackInterne::demarrage);
        NeoForge.EVENT_BUS.addListener(DatapackInterne::tick);
        NeoForge.EVENT_BUS.addListener(DatapackInterne::apresReload);
        NeoForge.EVENT_BUS.addListener(DatapackInterne::clicDroit);
        NeoForge.EVENT_BUS.addListener(DatapackInterne::clicGauche);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> DatapackInterne.commandes(e.getDispatcher()));
    }
}
