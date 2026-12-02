package fr.planetmc.passerelle.fabric.mixin;

import fr.planetmc.passerelle.Passerelle;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Titre PlanetMC dans la liste des joueurs (Tab). */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true)
    private void planetmc$titreTab(CallbackInfoReturnable<Component> cir) {
        ServerPlayer p = (ServerPlayer) (Object) this;
        MutableComponent t = Passerelle.titre(p);
        if (t == null) return;
        Component base = cir.getReturnValue() != null ? cir.getReturnValue()
            : PlayerTeam.formatNameForTeam(p.getTeam(), Component.literal(p.getGameProfile().getName()));
        cir.setReturnValue(base.copy().append(t));
    }
}
