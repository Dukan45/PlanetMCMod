package fr.planetmc.mod.mixin;

import fr.planetmc.mod.client.VoixEchos;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Le bouton « stop » et l'état « en cours » de FTB Echoes suivent la voix française qui a remplacé l'originale. */
@Mixin(SoundManager.class)
public abstract class SonEchoMixin {
    @Inject(method = "stop(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"))
    private void planetmc$stop(SoundInstance s, CallbackInfo ci) {
        SoundInstance fr = VoixEchos.REMPLACES.remove(s);
        if (fr != null) ((SoundManager) (Object) this).stop(fr);
    }

    @Inject(method = "isActive", at = @At("RETURN"), cancellable = true)
    private void planetmc$actif(SoundInstance s, CallbackInfoReturnable<Boolean> cir) {
        SoundInstance fr = VoixEchos.REMPLACES.get(s);
        if (fr != null && !cir.getReturnValue()) cir.setReturnValue(((SoundManager) (Object) this).isActive(fr));
    }
}
