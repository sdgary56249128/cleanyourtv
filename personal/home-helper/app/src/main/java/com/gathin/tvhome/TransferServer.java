package com.gathin.tvhome;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** A very small web server for the transfer page: one page, one upload address, and nothing without the key. */
final class TransferServer {
    /** Where a received file goes. Called on the connection's own thread. */
    interface Receiver {
        String page();
        /** Reads exactly {@code length} bytes; returns null when saved, else what to tell the phone. */
        String receive(boolean wallpaper, String name, long length, InputStream body) throws IOException;
    }

    private static final int LINE_BYTES = 8192;
    private final Receiver receiver;
    private final String key;
    private final Set<Socket> open = Collections.synchronizedSet(new HashSet<>());
    private ServerSocket server;

    TransferServer(Receiver receiver, String key) {
        this.receiver = receiver;
        this.key = key;
    }

    /** Listens on this one address only; port 0 lets Android choose a free one. */
    int start(InetAddress address, int port) throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(address, port));
        server = socket;
        new Thread(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket client = socket.accept();
                    open.add(client);
                    new Thread(() -> serve(client), "transfer").start();
                } catch (IOException closed) { /* stop() closed it, or one phone gave up */ }
            }
        }, "transfer-accept").start();
        return socket.getLocalPort();
    }

    void stop() {
        try { if (server != null) server.close(); } catch (IOException ignored) { /* already closed */ }
        synchronized (open) {
            for (Socket client : open) try { client.close(); } catch (IOException ignored) { /* already closed */ }
            open.clear();
        }
    }

    private void serve(Socket client) {
        try (Socket socket = client) {
            socket.setSoTimeout(60_000);
            InputStream in = new BufferedInputStream(socket.getInputStream(), 65536);
            OutputStream out = socket.getOutputStream();
            String[] request = line(in).split(" ");
            long length = -1;
            boolean waits = false;
            for (String header; !(header = line(in)).isEmpty(); ) {
                String lower = header.toLowerCase(java.util.Locale.ROOT);
                if (lower.startsWith("content-length:")) length = Long.parseLong(lower.substring(15).trim());
                if (lower.startsWith("expect:")) waits = lower.contains("100-continue");
            }
            if (request.length < 2) return;
            int question = request[1].indexOf('?');
            String path = question < 0 ? request[1] : request[1].substring(0, question);
            String query = question < 0 ? "" : request[1].substring(question + 1);
            if (!same(key, value(query, "k"))) { answer(out, "403 Forbidden", "text/plain", ""); return; }
            if ("GET".equals(request[0]) && "/".equals(path)) {
                answer(out, "200 OK", "text/html", receiver.page());
            } else if ("POST".equals(request[0]) && "/upload".equals(path)) {
                if (length < 0) { answer(out, "411 Length Required", "text/plain", ""); return; }
                if (waits) out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                String problem = receiver.receive("wallpaper".equals(value(query, "to")), value(query, "name"), length, in);
                answer(out, problem == null ? "200 OK" : "422 Unprocessable Content", "text/plain", problem == null ? "" : problem);
            } else answer(out, "404 Not Found", "text/plain", "");
        } catch (IOException | RuntimeException gone) {
            // The phone left or sent nonsense: receive() has already dropped its partial file.
        } finally { open.remove(client); }
    }

    private static boolean same(String key, String given) {
        return java.security.MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    private static String line(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();
        for (int value; (value = in.read()) != '\n'; ) {
            if (value < 0) throw new EOFException();
            if (value != '\r') line.write(value);
            if (line.size() > LINE_BYTES) throw new IOException("Header too long");
        }
        return new String(line.toByteArray(), StandardCharsets.UTF_8);
    }

    static String value(String query, String name) throws IOException {
        for (String part : query.split("&")) {
            if (part.startsWith(name + "=")) return URLDecoder.decode(part.substring(name.length() + 1), "UTF-8");
        }
        return "";
    }

    private static void answer(OutputStream out, String status, String type, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    /** The phone's file name without anything that could point outside a folder. */
    static String safeName(String name) {
        String clean = name.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]", "_").trim();
        while (clean.startsWith(".")) clean = clean.substring(1);
        return clean.isEmpty() ? "file" : clean;
    }
}
