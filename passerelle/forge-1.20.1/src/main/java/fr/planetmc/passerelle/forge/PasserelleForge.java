package fr.planetmc.passerelle.forge;

import fr.planetmc.passerelle.Passerelle;
import fr.planetmc.passerelle.Plateforme;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.nio.file.Path;

/** Passerelle PlanetMC pour Forge 1.20.1 (DeceasedCraft, Project Infinity…). */
@Mod("planetmc_passerelle")
public class PasserelleForge implements Plateforme {
    public PasserelleForge() {
        Plateforme.Ici.P = this;
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::commandes);
        MinecraftForge.EVENT_BUS.addListener(this::connexion);
        MinecraftForge.EVENT_BUS.addListener(this::deconnexion);
        MinecraftForge.EVENT_BUS.addListener(this::bloc);
        MinecraftForge.EVENT_BUS.addListener(this::mort);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::nom);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::nomTab);
    }

    private void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
        if (s != null) Passerelle.tick(s);
    }

    private void commandes(RegisterCommandsEvent e) { Passerelle.commandes(e.getDispatcher()); }
    private void connexion(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) Passerelle.connexion(p); }
    private void deconnexion(PlayerEvent.PlayerLoggedOutEvent e) { if (e.getEntity() instanceof ServerPlayer p) Passerelle.deconnexion(p); }
    private void bloc(BlockEvent.BreakEvent e) { if (e.getPlayer() instanceof ServerPlayer p) Passerelle.blocCasse(p); }
    private void mort(LivingDeathEvent e) {
        if (e.getEntity() instanceof Enemy && e.getSource().getEntity() instanceof ServerPlayer p) Passerelle.monstreTue(p);
    }

    private void nom(PlayerEvent.NameFormat e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            MutableComponent t = Passerelle.titre(p);
            if (t != null) e.setDisplayname(e.getDisplayname().copy().append(t));
        }
    }

    private void nomTab(PlayerEvent.TabListNameFormat e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            MutableComponent t = Passerelle.titre(p);
            if (t == null) return;
            net.minecraft.network.chat.Component base = e.getDisplayName() != null ? e.getDisplayName()
                : net.minecraft.world.scores.PlayerTeam.formatNameForTeam(p.getTeam(), net.minecraft.network.chat.Component.literal(p.getGameProfile().getName()));
            e.setDisplayName(base.copy().append(t));
        }
    }

    @Override public Path dossierServeur(MinecraftServer s) { return s.getServerDirectory().toPath(); }
    @Override public void rafraichirNom(ServerPlayer p) { p.refreshDisplayName(); p.refreshTabListName(); }
    @Override public boolean transferer(ServerPlayer p, String hote, int port) { return false; }   // pas de transfert en 1.20.1
}
