package fr.planetmc.mod;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Messages entre le serveur et le client. Tous facultatifs : un joueur sans le mod peut se connecter. */
public final class Reseau {

    private static ResourceLocation id(String chemin) { return ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, chemin); }

    /** Serveur → client : cosmétique porté par chaque joueur (UUID → score pmc_aura). */
    public record Portes(Map<UUID, Integer> scores) implements CustomPacketPayload {
        public static final Type<Portes> TYPE = new Type<>(id("portes"));
        public static final StreamCodec<FriendlyByteBuf, Portes> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.scores.size());
                p.scores.forEach((u, s) -> { buf.writeUUID(u); buf.writeVarInt(s); });
            },
            buf -> {
                int n = buf.readVarInt();
                Map<UUID, Integer> m = new HashMap<>();
                for (int k = 0; k < n; k++) m.put(buf.readUUID(), buf.readVarInt());
                return new Portes(m);
            });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur → client : ouvre le menu des cosmétiques (aura portée + auras débloquées). */
    public record Menu(int porte, List<String> debloques) implements CustomPacketPayload {
        public static final Type<Menu> TYPE = new Type<>(id("menu"));
        public static final StreamCodec<ByteBuf, Menu> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Menu::porte,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), Menu::debloques,
            Menu::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Serveur → client : ouvre un écran (« menu », « kits », « moderation ») avec ses données en JSON. */
    public record Ecran(String nom, String json) implements CustomPacketPayload {
        public static final Type<Ecran> TYPE = new Type<>(id("ecran"));
        public static final StreamCodec<ByteBuf, Ecran> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), Ecran::nom, ByteBufCodecs.STRING_UTF8, Ecran::json, Ecran::new);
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
        PayloadRegistrar r = event.registrar("1").optional();
        // le code client n'est chargé que côté client (lambda : la classe n'est lue qu'à l'exécution)
        r.playToClient(Portes.TYPE, Portes.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.recevoir(p)));
        r.playToClient(Menu.TYPE, Menu.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.ouvrirMenu(p)));
        r.playToClient(Ecran.TYPE, Ecran.CODEC, (p, ctx) -> ctx.enqueueWork(() -> fr.planetmc.mod.client.ClientEtat.ouvrirEcran(p)));
        r.playToServer(Demande.TYPE, Demande.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) Serveur.demande(sp, p.action());
        }));
    }

    private Reseau() {}
}
