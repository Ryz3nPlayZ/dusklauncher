package dev.dusk.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

import javax.naming.directory.InitialDirContext;

/**
 * The 1.8.9 tab-list latency is whatever the server cares to report, and
 * behind proxies (Hypixel: 1 ms) that number is fiction. The 1.8.9 play
 * protocol has no packet the server echoes, so this measures the round trip
 * the way the multiplayer server list does, on a status connection to the
 * same address (the same SRV lookup included):
 *
 * - Servers that keep the connection open (vanilla) are pinged once a second
 *   with the status ping, whose pong echoes our own timestamp — precise, and
 *   a proxy cannot serve it from a cache.
 * - Servers that close after the status response (Hypixel's edge does, and
 *   it rate-limits bursts) are sampled with one fresh connection every 30 s,
 *   timing request to first response byte, backing off to 4 minutes while
 *   refused. A once-real number is kept over the fiction: the display only
 *   falls back to the tab-list value before the first successful sample.
 */
public final class PingTracker {
    private static final int MAX = 10;
    /** Pong mode: one ping per second on the kept-open status connection. */
    private static final long PONG_MS = 1000;
    /** A working pong connection that dropped is redialled after this long. */
    private static final long REDIAL_MS = 2000;
    /** Sampling mode: one fresh status query every 30 s. */
    private static final long SAMPLE_MS = 30_000;
    /** Sampling mode, while the server refuses: double the interval up to this. */
    private static final long BACKOFF_MAX_MS = 240_000;
    /** Nobody refreshed interest for this long (left the server, closed the game): the worker exits. */
    private static final long IDLE_MS = 5000;

    private static volatile Probe probe;

    private PingTracker() {}

    /** The local player's latency: measured when a sample exists, the tab-list value otherwise. */
    public static int measure(Minecraft mc) {
        if (mc.thePlayer == null || mc.getNetHandler() == null) return reported(mc);
        if (mc.isSingleplayer() || mc.getCurrentServerData() == null) return reported(mc);
        String ip = mc.getCurrentServerData().serverIP;
        if (ip == null || ip.isEmpty()) return reported(mc);
        Probe p = probe;
        if (p == null || !p.isAlive() || !p.target.equals(ip)) {
            if (p != null) p.shutdown();
            p = new Probe(ip);
            probe = p;
            Thread worker = new Thread(p, "Dusk Ping");
            worker.setDaemon(true);
            worker.start();
        }
        p.ensure();
        int measured = p.display();
        return measured >= 0 ? measured : reported(mc);
    }

    /** A tab-list row: our own measurement for ourselves, the server's number for everyone else. */
    public static int ownLatency(Minecraft mc, NetworkPlayerInfo info) {
        if (info == null) return 0;
        if (mc.thePlayer == null || !info.getGameProfile().getId().equals(mc.thePlayer.getUniqueID())) {
            return Math.max(0, info.getResponseTime());
        }
        return measure(mc);
    }

    private static int reported(Minecraft mc) {
        NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
        return info == null ? 0 : Math.max(0, info.getResponseTime());
    }

    /**
     * The measurement worker. All socket state lives on this thread; callers
     * only read the two volatiles.
     */
    private static final class Probe implements Runnable {
        final String target;
        private volatile boolean running = true;
        private volatile long lastEnsure = System.currentTimeMillis();
        private volatile int display = -1;
        private volatile Socket socket;

        private final Deque<Long> samples = new ArrayDeque<>();
        private long sum;
        private boolean pongMode;
        private long interval = PONG_MS;
        private InetSocketAddress address; // resolved once per target
        private DataOutputStream out;
        private DataInputStream in;

        Probe(String target) { this.target = target; }

        boolean isAlive() { return running; }
        void ensure() { lastEnsure = System.currentTimeMillis(); }
        void shutdown() {
            running = false;
            close();
        }

        int display() { return display; }

        @Override
        public void run() {
            try {
                while (running && System.currentTimeMillis() - lastEnsure < IDLE_MS) {
                    boolean hadSocket = socket != null;
                    boolean ok;
                    try {
                        if (socket == null) {
                            open(); // connects and records a sample from the status exchange
                            pongMode = ping(); // the Hypixel pattern: served, then closed
                            if (!pongMode) close();
                        } else {
                            pongMode = ping();
                            if (!pongMode) close();
                        }
                        ok = true;
                    } catch (Exception e) {
                        close();
                        ok = false;
                        pongMode = false; // unknown until the next open() rediscovers it
                    }
                    if (ok && hadSocket && !pongMode) {
                        interval = REDIAL_MS; // a working pong connection dropped: redial, don't wait a cycle
                    } else if (ok) {
                        interval = pongMode ? PONG_MS : SAMPLE_MS;
                    } else {
                        interval = Math.min(interval * 2, BACKOFF_MAX_MS); // refused: back off
                    }
                    sleep(interval);
                }
            } finally {
                // mark the probe dead so measure() replaces it instead of reading a frozen average
                running = false;
                close();
            }
        }

        /**
         * Connects, runs the status handshake and times the request to the
         * first response byte — that much is a real round trip even when the
         * rest of the response is built or cached upstream. The sample counts
         * even if the server then refuses pongs; precise pongs will wash it
         * out of the average within seconds where they exist.
         */
        private void open() throws IOException {
            String host = target;
            int port = 25565;
            int colon = target.lastIndexOf(':');
            if (colon > 0 && target.indexOf(':') == colon) {
                try {
                    port = Integer.parseInt(target.substring(colon + 1));
                    host = target.substring(0, colon);
                } catch (NumberFormatException ignored) {
                }
            }
            if (address == null) address = resolve(host, port);
            Socket s = new Socket();
            s.setTcpNoDelay(true);
            s.connect(address, 5000);
            s.setSoTimeout(10000);
            in = new DataInputStream(s.getInputStream());
            out = new DataOutputStream(new java.io.BufferedOutputStream(s.getOutputStream()));
            socket = s;

            // the handshake carries the address as typed, like vanilla; proxies route by it
            byte[] hostBytes = host.getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream handshake = new ByteArrayOutputStream(16 + hostBytes.length);
            handshake.write(0); // handshake
            writeVarInt(handshake, 47); // our protocol version, 1.8.9
            writeVarInt(handshake, hostBytes.length);
            handshake.write(hostBytes);
            handshake.write(port >>> 8);
            handshake.write(port & 0xFF);
            handshake.write(1); // next state: status
            writeFrame(handshake.toByteArray());

            long sentAt = System.currentTimeMillis();
            writeFrame(new byte[]{0}); // status request
            int first = in.read();
            if (first < 0) throw new EOFException("no status response");
            record(System.currentTimeMillis() - sentAt);
            skipStatusResponse(first);
        }

        /** Sends one status ping and waits for the pong that echoes its timestamp. */
        private boolean ping() {
            try {
                long now = System.currentTimeMillis();
                byte[] ping = new byte[9];
                ping[0] = 1; // ping
                putLong(ping, now);
                writeFrame(ping);
                byte[] pong = readFrame();
                if (pong.length != 9 || pong[0] != 1) throw new IOException("not a pong");
                record(System.currentTimeMillis() - getLong(pong, 1));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        private void record(long rtt) {
            if (rtt < 0 || rtt > 60_000) return;
            synchronized (samples) {
                samples.addLast(rtt);
                sum += rtt;
                if (samples.size() > MAX) sum -= samples.removeFirst();
                display = (int) (sum / samples.size());
            }
        }

        /** Consumes the status payload, whose length varint starts with the given first byte. */
        private void skipStatusResponse(int first) throws IOException {
            int length = first & 0x7F, shift = 7, b = first;
            while ((b & 0x80) != 0) {
                b = in.read();
                if (b < 0) throw new EOFException("eof in length");
                length |= (b & 0x7F) << shift;
                shift += 7;
            }
            if (length < 0 || length > 1048576) throw new IOException("bad frame length " + length);
            in.readFully(new byte[length]);
        }

        /** The address, doing the same SRV lookup vanilla does when no port is given. */
        private static InetSocketAddress resolve(String host, int port) {
            if (port != 25565) return new InetSocketAddress(host, port);
            try {
                var attrs = new InitialDirContext().getAttributes("dns:/_minecraft._tcp." + host, new String[]{"SRV"});
                var record = attrs.get("SRV");
                if (record != null) {
                    String[] parts = record.get().toString().trim().split("\\s+");
                    if (parts.length == 4) {
                        return new InetSocketAddress(parts[3].replaceFirst("\\.$", ""), Integer.parseInt(parts[2]));
                    }
                }
            } catch (Exception ignored) {
                // no SRV record (or no DNS provider): the plain address
            }
            return new InetSocketAddress(host, 25565);
        }

        private void writeFrame(byte[] body) throws IOException {
            writeVarInt(out, body.length);
            out.write(body);
            out.flush();
        }

        private byte[] readFrame() throws IOException {
            int length = readVarInt();
            if (length < 0 || length > 1048576) throw new IOException("bad frame length " + length);
            byte[] body = new byte[length];
            in.readFully(body);
            return body;
        }

        private int readVarInt() throws IOException {
            int value = 0, shift = 0, b;
            do {
                b = in.read();
                if (b < 0) throw new EOFException("end of stream");
                value |= (b & 0x7F) << shift;
                shift += 7;
            } while ((b & 0x80) != 0 && shift < 35);
            if ((b & 0x80) != 0) throw new IOException("varint too long");
            return value;
        }

        private static void writeVarInt(OutputStream to, int value) throws IOException {
            while ((value & ~0x7F) != 0) {
                to.write((value & 0x7F) | 0x80);
                value >>>= 7;
            }
            to.write(value);
        }

        private static void putLong(byte[] b, long v) { // b[1..8]; b[0] is the packet id
            for (int i = 8; i >= 1; i--) { b[i] = (byte) v; v >>>= 8; }
        }

        private static long getLong(byte[] b, int off) {
            long v = 0;
            for (int i = 0; i < 8; i++) v = (v << 8) | (b[off + i] & 0xFF);
            return v;
        }

        private void close() {
            Socket s = socket;
            socket = null;
            if (s != null) try { s.close(); } catch (IOException ignored) {}
        }

        private static void sleep(long ms) {
            try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }
}
