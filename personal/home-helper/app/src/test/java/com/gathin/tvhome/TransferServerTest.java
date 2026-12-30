package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class TransferServerTest {
    private final StringBuilder got = new StringBuilder();
    private final TransferServer server = new TransferServer(new TransferServer.Receiver() {
        @Override public String page() { return "<p>頁"; }
        @Override public String receive(boolean wallpaper, String name, long length, InputStream body) throws IOException {
            byte[] bytes = new byte[(int) length];
            new java.io.DataInputStream(body).readFully(bytes);
            got.append(wallpaper).append('|').append(name).append('|').append(new String(bytes, StandardCharsets.UTF_8));
            return "bad".equals(name) ? "不行" : null;
        }
    }, "secret");
    private int port;

    @Before public void start() throws IOException { port = server.start(InetAddress.getLoopbackAddress(), 0); }
    @After public void stop() { server.stop(); }

    private HttpURLConnection ask(String path, String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path).openConnection();
        if (body != null) {
            connection.setDoOutput(true);
            connection.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        }
        return connection;
    }

    @Test public void nothingAnswersWithoutTheKey() throws IOException {
        assertEquals(403, ask("/", null).getResponseCode());
        assertEquals(403, ask("/?k=wrong", null).getResponseCode());
        assertEquals(403, ask("/upload?to=download&name=a", "x").getResponseCode());
        assertEquals("", got.toString());
    }

    @Test public void servesThePageAndPassesTheFileOn() throws IOException {
        assertEquals(200, ask("/?k=secret", null).getResponseCode());
        assertEquals(200, ask("/upload?k=secret&to=wallpaper&name=%E5%B1%B1%26%201.jpg", "照片").getResponseCode());
        assertEquals("true|山& 1.jpg|照片", got.toString());
        assertEquals(422, ask("/upload?k=secret&to=download&name=bad", "x").getResponseCode());
        assertEquals(404, ask("/other?k=secret", null).getResponseCode());
    }

    @Test public void namesCannotLeaveTheFolder() {
        assertEquals("_.._etc_passwd", TransferServer.safeName("../../etc/passwd"));
        assertEquals("file", TransferServer.safeName(".."));
        assertEquals("影片 1.mp4", TransferServer.safeName("影片 1.mp4"));
    }

    /** Printed for a real decoder to read as well; see README. */
    @Test public void qrCodeHasItsFixedParts() {
        boolean[][] dark = QrCode.encode("http://192.168.100.100:65535/?k=0123456789abcdef");
        assertTrue(dark[0][0] && dark[3][3] && !dark[1][1] && !dark[7][7]);
        assertTrue(dark[QrCode.SIZE - 8][8] && dark[26][26] && !dark[25][26]);
        StringBuilder text = new StringBuilder();
        for (boolean[] row : dark) { for (boolean on : row) text.append(on ? '#' : '.'); text.append('\n'); }
        System.out.println(text);
    }
}
