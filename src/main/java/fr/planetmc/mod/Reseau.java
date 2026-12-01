package fr.planetmc.mod;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

/** Messages entre le serveur et le client. Tous facultatifs : un joueur sans le mod peut se connecter. */
public final class Reseau {

    private static ResourceLocation id(String chemin) { return ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, chemin); }

    /** Serveur → client : cosmétiques portés par chaque joueur, en JSON { uuid: { emplacement: id } }. */
    public record Portes(String json) implements CustomPacketPayload {
        public static final Type<Portes> TYPE = new Type<>(id("portes"));
        public static final StreamCodec<ByteBuf, Portes> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Portes::json, Portes::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur → client : ouvre un écran (« menu », « kits », « moderation », « cosmetiques », « serveurs ») avec ses données en JSON. */
    public record Ecran(String nom, String json) implements CustomPacketPayload {
        public static final Type<Ecran> TYPE = new Type<>(id("ecran"));
        public static final StreamCodec<ByteBuf, Ecran> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), Ecran::nom, ByteBufCodecs.STRING_UTF8, Ecran::json, Ecran::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur → client : infos de la barre d'infos (JSON), toutes les 5 secondes. */
    public record Infos(String json) implements CustomPacketPayload {
        public static final Type<Infos> TYPE = new Type<>(id("infos"));
        public static final StreamCodec<ByteBuf, Infos> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Infos::json, Infos::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur → client : petite notification en haut à droite. */
    public record Notif(String titre, String texte, String icone) implements CustomPacketPayload {
        public static final Type<Notif> TYPE = new Type<>(id("notif"));
        public static final StreamCodec<ByteBuf, Notif> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(128), Notif::titre, ByteBufCodecs.stringUtf8(256), Notif::texte, ByteBufCodecs.stringUtf8(128), Notif::icone, Notif::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur → client : un joueur fait une émote. */
    public record Emote(UUID joueur, String emote) implements CustomPacketPayload {
        public static final Type<Emote> TYPE = new Type<>(id("emote"));
        public static final StreamCodec<ByteBuf, Emote> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Emote::joueur, ByteBufCodecs.stringUtf8(32), Emote::emote, Emote::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → serveur : action demandée depuis un écran (voir Serveur.demande). */
    public record Demande(String action) implements CustomPacketPayload {
        public static final Type<Demande> TYPE = new Type<>(id("demande"));
        public static final StreamCodec<ByteBuf, Demande> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(256), Demande::action, Demande::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void enregistrer(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("2").optional();
        // le code client n'est chargé que côté client (lambda : la classe n'est lue qu'à l'exécution)
        r.playToClient(Portes.TYPE, Portes.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.recevoir(p)));
        r.playToClient(Ecran.TYPE, Ecran.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.ouvrirEcran(p)));
        r.playToClient(Infos.TYPE, Infos.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.infos(p)));
        r.playToClient(Notif.TYPE, Notif.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.notif(p)));
        r.playToClient(Emote.TYPE, Emote.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.emote(p)));
        r.playToServer(Demande.TYPE, Demande.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) Serveur.demande(sp, p.action());
        }));
    }

    private Reseau() {}
}
