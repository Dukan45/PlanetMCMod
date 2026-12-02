package fr.planetmc.mod.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.planetmc.mod.PlanetMC;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Statut Discord (« Rich Presence ») : « Joue sur PlanetMC — StoneBlock 4 ».
 * Parle directement à l'application Discord de l'ordinateur (tube nommé / socket local), sans bibliothèque.
 * Désactivé tant que APP_ID est vide (identifiant de l'application créée sur discord.com/developers).
 */
public final class DiscordRpc {
    public static final String APP_ID = "904416062123171841";
    private static final String LIEN_DISCORD = "https://discord.gg/AJJRjsvAh5";

    private static volatile String serveur = null;
    private static volatile boolean change = true;
    private static Thread fil = null;
    private static final long DEBUT = System.currentTimeMillis() / 1000;

    /** Serveur sur lequel on joue (null = dans les menus). */
    public static synchronized void maj(String srv) {
        if (APP_ID.isEmpty()) return;
        if (srv == null ? serveur == null : srv.equals(serveur)) return;
        serveur = srv;
        change = true;
        if (fil == null) {
            fil = new Thread(DiscordRpc::boucle, "PlanetMC Discord");
            fil.setDaemon(true);
            fil.start();
        }
    }

    private static void boucle() {
        while (true) {
            try (Tube t = ouvrir()) {
                if (t == null) { Thread.sleep(30000); continue; }
                JsonObject h = new JsonObject();
                h.addProperty("v", 1);
                h.addProperty("client_id", APP_ID);
                t.envoyer(0, h);
                t.lire();
                change = true;
                while (true) {
                    if (change) { change = false; t.envoyer(1, activite()); t.lire(); }
                    Thread.sleep(2000);
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                PlanetMC.LOGGER.debug("Discord : {}", e.toString());
                try { Thread.sleep(30000); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private static JsonObject activite() {
        JsonObject a = new JsonObject(), ts = new JsonObject(), assets = new JsonObject(), b = new JsonObject();
        a.addProperty("details", serveur != null ? "Joue sur PlanetMC" : "Dans les menus");
        if (serveur != null) a.addProperty("state", serveur);
        ts.addProperty("start", DEBUT);
        a.add("timestamps", ts);
        assets.addProperty("large_image", "planetmc");
        assets.addProperty("large_text", "PlanetMC");
        a.add("assets", assets);
        JsonArray boutons = new JsonArray();
        b.addProperty("label", "Rejoindre le Discord");
        b.addProperty("url", LIEN_DISCORD);
        boutons.add(b);
        a.add("buttons", boutons);
        JsonObject args = new JsonObject(), cmd = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        args.add("activity", a);
        cmd.addProperty("cmd", "SET_ACTIVITY");
        cmd.add("args", args);
        cmd.addProperty("nonce", UUID.randomUUID().toString());
        return cmd;
    }

    // ---- connexion locale à Discord : \\.\pipe\discord-ipc-N (Windows) ou <dossier temporaire>/discord-ipc-N
    private interface Tube extends AutoCloseable {
        InputStream entree();
        OutputStream sortie();
        @Override void close() throws IOException;

        default void envoyer(int op, JsonObject o) throws IOException {
            byte[] d = o.toString().getBytes(StandardCharsets.UTF_8);
            ByteBuffer b = ByteBuffer.allocate(8 + d.length).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(op).putInt(d.length).put(d);
            sortie().write(b.array());
            sortie().flush();
        }

        default void lire() throws IOException {
            byte[] tete = entree().readNBytes(8);
            if (tete.length < 8) throw new IOException("Discord fermé");
            int n = ByteBuffer.wrap(tete).order(ByteOrder.LITTLE_ENDIAN).getInt(4);
            if (n < 0 || n > 1 << 20) throw new IOException("réponse invalide");
            entree().readNBytes(n);
        }
    }

    private static Tube ouvrir() {
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        for (int k = 0; k < 10; k++) {
            try {
                if (windows) {
                    RandomAccessFile f = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + k, "rw");
                    InputStream in = Channels.newInputStream(f.getChannel());
                    OutputStream out = Channels.newOutputStream(f.getChannel());
                    return new Tube() {
                        public InputStream entree() { return in; }
                        public OutputStream sortie() { return out; }
                        public void close() throws IOException { f.close(); }
                    };
                }
                for (String var : new String[] { "XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP" }) {
                    String dossier = System.getenv(var);
                    if (dossier == null) continue;
                    Path p = Path.of(dossier, "discord-ipc-" + k);
                    if (!Files.exists(p)) continue;
                    SocketChannel c = SocketChannel.open(StandardProtocolFamily.UNIX);
                    c.connect(UnixDomainSocketAddress.of(p));
                    InputStream in = Channels.newInputStream(c);
                    OutputStream out = Channels.newOutputStream(c);
                    return new Tube() {
                        public InputStream entree() { return in; }
                        public OutputStream sortie() { return out; }
                        public void close() throws IOException { c.close(); }
                    };
                }
            } catch (IOException ignored) { }
        }
        return null;
    }

    private DiscordRpc() {}
}
