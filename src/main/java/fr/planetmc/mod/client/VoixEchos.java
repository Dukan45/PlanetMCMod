package fr.planetmc.mod.client;

import fr.planetmc.mod.PlanetMC;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Voix françaises des Échos de StoneBlock 4 : quand FTB Echoes joue « ftb:ftb.echo.… », on joue à la place
 * « planetmc:voix.ftb.echo.… », fourni par le pack de ressources du serveur (KubeJS met ses propres voix anglaises
 * au-dessus du pack du serveur : impossible de les remplacer directement). Rien ne change si le pack n'a pas la voix.
 */
@EventBusSubscriber(modid = PlanetMC.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class VoixEchos {
    /** son d'origine (gardé par FTB Echoes pour son bouton « stop ») → son français réellement joué */
    public static final Map<SoundInstance, SoundInstance> REMPLACES = new WeakHashMap<>();

    @SubscribeEvent
    public static void jouer(PlaySoundEvent e) {
        SoundInstance s = e.getOriginalSound();
        if (s == null || !"ftb".equals(s.getLocation().getNamespace()) || !s.getLocation().getPath().startsWith("ftb.echo.")) return;
        Minecraft mc = Minecraft.getInstance();
        if ("pt_br".equals(mc.getLanguageManager().getSelected())) return;   // version portugaise d'origine
        ResourceLocation fr = ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, "voix." + s.getLocation().getPath());
        if (mc.getSoundManager().getSoundEvent(fr) == null) return;   // le pack du serveur n'a pas cette voix
        SoundInstance nouveau = new SimpleSoundInstance(fr, SoundSource.VOICE, 1f, 1f, SoundInstance.createUnseededRandom(),
            false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        REMPLACES.put(s, nouveau);
        e.setSound(nouveau);
    }

    private VoixEchos() {}
}
