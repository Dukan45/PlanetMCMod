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
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> Evenements.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(Evenements::chat);   // réponses du quiz
        NeoForge.EVENT_BUS.addListener(Evenements::xp);     // heure de chance : XP ×2
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, Evenements::mort);
        NeoForge.EVENT_BUS.addListener(Evenements::butin);
        NeoForge.EVENT_BUS.addListener(Evenements::protegerCasse);
        NeoForge.EVENT_BUS.addListener(Evenements::protegerPose);
        NeoForge.EVENT_BUS.addListener(Progression::deconnexion);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Progression::nom);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Progression::nomTab);
        // jeu PlanetMC en Java (box, roulette, auras, commandes…) : remplace le datapack, données dans config/planetmc/jeu.json
        fr.planetmc.jeu.Moteur.Ici.M = new MoteurNeo();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> fr.planetmc.jeu.Jeu.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> fr.planetmc.jeu.Jeu.commandes(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) fr.planetmc.jeu.Jeu.deconnexion(p); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) fr.planetmc.jeu.Jeu.connexion(p); });
        // joueur rendu muet par la modération : message bloqué
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.ServerChatEvent e) -> { if (fr.planetmc.jeu.Jeu.chatBloque(e.getPlayer())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (e.getLevel().isClientSide() || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND || !(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p)) return;
            if (fr.planetmc.jeu.Jeu.clic(p, e.getTarget(), true)) { e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS); e.setCanceled(true); } });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p && fr.planetmc.jeu.Jeu.clic(p, e.getTarget(), false)) e.setCanceled(true); });
    }
}
