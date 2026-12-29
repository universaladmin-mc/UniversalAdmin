package dev.universaladmin.storage.jdbc;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import javax.crypto.Cipher;

/**
 * The login of MySQL 8 as the driver sees it after the database was started:
 * no SSL, {@code caching_sha2_password}, and nobody has logged in yet, so the
 * password itself is wanted. Remembers the password and refuses everybody.
 */
public final class MySql8Server implements AutoCloseable {

    private static final byte[] SEED = "0123456789abcdefghij".getBytes(StandardCharsets.US_ASCII);
    private static final String METHOD = "caching_sha2_password";

    private final ServerSocket socket = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
    private final KeyPair key;
    private volatile String password;

    public MySql8Server() throws IOException, GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        key = generator.generateKeyPair();
        Thread.ofVirtual().start(() -> {
            while (!socket.isClosed()) {
                try (Socket client = socket.accept()) {
                    logIn(new DataInputStream(client.getInputStream()), client.getOutputStream());
                } catch (IOException | GeneralSecurityException e) {
                    // The driver hung up: it did not want to send the password.
                }
            }
        });
    }

    public int port() {
        return socket.getLocalPort();
    }

    /** What the last login sent, {@code null} if none got that far. */
    public String password() {
        return password;
    }

    private void logIn(DataInputStream in, OutputStream out) throws IOException, GeneralSecurityException {
        ByteArrayOutputStream greeting = new ByteArrayOutputStream();
        greeting.write(10);
        greeting.write("8.0.40\0".getBytes(StandardCharsets.US_ASCII));
        greeting.write(new byte[] {1, 0, 0, 0});
        greeting.write(SEED, 0, 8);
        // Among others CLIENT_PROTOCOL_41, CLIENT_SECURE_CONNECTION and CLIENT_PLUGIN_AUTH, but not CLIENT_SSL.
        greeting.write(new byte[] {0, (byte) 0x0f, (byte) 0xa2, 45, 2, 0, (byte) 0x08, 0, 21});
        greeting.write(new byte[10]);
        greeting.write(SEED, 8, 12);
        greeting.write(0);
        greeting.write((METHOD + "\0").getBytes(StandardCharsets.US_ASCII));
        send(out, 0, greeting.toByteArray());
        int sequence = receive(in).sequence();
        ByteArrayOutputStream method = new ByteArrayOutputStream();
        method.write(0xfe);
        method.write((METHOD + "\0").getBytes(StandardCharsets.US_ASCII));
        method.write(SEED);
        method.write(0);
        send(out, sequence + 1, method.toByteArray());
        sequence = receive(in).sequence();
        // "I do not know this password yet, send it."
        send(out, sequence + 1, new byte[] {1, 4});
        Packet answer = receive(in);
        if (answer.body().length != 1 || answer.body()[0] != 2) {
            return;
        }
        // The driver asked for the key.
        String pem = "-----BEGIN PUBLIC KEY-----\n" + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(key.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----\n";
        send(out, answer.sequence() + 1, ("\1" + pem).getBytes(StandardCharsets.US_ASCII));
        answer = receive(in);
        Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
        cipher.init(Cipher.DECRYPT_MODE, key.getPrivate());
        byte[] text = cipher.doFinal(answer.body());
        for (int i = 0; i < text.length; i++) {
            text[i] ^= SEED[i % SEED.length];
        }
        password = new String(text, 0, text.length - 1, StandardCharsets.UTF_8);
        send(out, answer.sequence() + 1, "\u00ff\u0015\u0004#28000Access denied for user 'universaladmin'".getBytes(StandardCharsets.ISO_8859_1));
    }

    private record Packet(int sequence, byte[] body) {
    }

    private static Packet receive(DataInputStream in) throws IOException {
        int length = in.readUnsignedByte() | in.readUnsignedByte() << 8 | in.readUnsignedByte() << 16;
        int sequence = in.readUnsignedByte();
        return new Packet(sequence, in.readNBytes(length));
    }

    private static void send(OutputStream out, int sequence, byte[] body) throws IOException {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.write(new byte[] {(byte) body.length, (byte) (body.length >> 8), (byte) (body.length >> 16), (byte) sequence});
        packet.write(body);
        out.write(packet.toByteArray());
        out.flush();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
