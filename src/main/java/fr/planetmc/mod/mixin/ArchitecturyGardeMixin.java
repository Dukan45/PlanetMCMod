package fr.planetmc.mod.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.transformers.PacketSink;
import fr.planetmc.mod.PlanetMC;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

import java.util.HashSet;
import java.util.Set;

/**
 * Protection anti-crash « "codec" is null » (Architectury + FTB Teams à la déconnexion d'un joueur).
 * N'intervient QUE si Architectury plante vraiment : le message est alors ignoré au lieu de faire planter le serveur.
 * (L'ancienne version vérifiait l'encodeur à l'avance et bloquait à tort tous les messages FTB sur ATM10.)
 */
@Pseudo
@Mixin(targets = "dev.architectury.impl.NetworkAggregator", remap = false)
public abstract class ArchitecturyGardeMixin {
    @Unique
    private static final Set<ResourceLocation> planetmc$signales = new HashSet<>();

    @WrapMethod(method = "collectPackets(Ldev/architectury/networking/transformers/PacketSink;Ldev/architectury/networking/NetworkManager$Side;Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;Lnet/minecraft/core/RegistryAccess;)V", remap = false)
    private static void planetmc$garde(PacketSink sink, NetworkManager.Side side, CustomPacketPayload payload, RegistryAccess access, Operation<Void> original) {
        try {
            original.call(sink, side, payload, access);
        } catch (NullPointerException e) {
            ResourceLocation id = payload.type().id();
            synchronized (planetmc$signales) {
                if (planetmc$signales.add(id)) PlanetMC.LOGGER.warn("[PlanetMC] Architectury a planté en envoyant {} : message ignoré pour éviter un crash du serveur ({})", id, e.getMessage());
            }
        }
    }
}
