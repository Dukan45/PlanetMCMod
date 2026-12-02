package fr.planetmc.mod.mixin;

import dev.architectury.impl.NetworkAggregator;
import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.transformers.PacketSink;
import fr.planetmc.mod.PlanetMC;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Protection anti-crash : si Architectury n'a pas l'encodeur d'un message réseau (inscription perdue au démarrage),
 * le message est ignoré avec un avertissement au lieu de faire planter le serveur (« "codec" is null »).
 * Ne s'applique que si Architectury est présent (@Pseudo + mixin facultatif).
 */
@Pseudo
@Mixin(targets = "dev.architectury.impl.NetworkAggregator", remap = false)
public abstract class ArchitecturyGardeMixin {
    @Unique
    private static final Set<ResourceLocation> planetmc$signales = new HashSet<>();

    @Inject(method = "collectPackets(Ldev/architectury/networking/transformers/PacketSink;Ldev/architectury/networking/NetworkManager$Side;Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;Lnet/minecraft/core/RegistryAccess;)V",
        at = @At("HEAD"), cancellable = true, remap = false)
    private static void planetmc$garde(PacketSink sink, NetworkManager.Side side, CustomPacketPayload payload, RegistryAccess access, CallbackInfo ci) {
        Map<ResourceLocation, ?> codecs = side == NetworkManager.Side.C2S ? NetworkAggregator.C2S_CODECS : NetworkAggregator.S2C_CODECS;
        ResourceLocation id = payload.type().id();
        if (codecs.get(id) != null) return;
        synchronized (planetmc$signales) {
            if (planetmc$signales.add(id))
                PlanetMC.LOGGER.warn("[PlanetMC] Message réseau {} sans encodeur dans Architectury : ignoré pour éviter un crash (inscription perdue au démarrage ?)", id);
        }
        ci.cancel();
    }
}
