package fr.planetmc.passerelle.fabric.mixin;

import fr.planetmc.passerelle.Passerelle;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Titre PlanetMC après le pseudo (chat, au-dessus de la tête). */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void planetmc$titre(CallbackInfoReturnable<Component> cir) {
        if ((Object) this instanceof ServerPlayer p) {
            MutableComponent t = Passerelle.titre(p);
            if (t != null && cir.getReturnValue() != null) cir.setReturnValue(cir.getReturnValue().copy().append(t));
        }
    }
}
