package com.autoremind.gateway;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Sends one plain-text message over SMTP with TLS from the first byte (normally port 465).
 * Errors carry only the server's status code, never the password or message.
 */
public final class SmtpClient {
    private static final Pattern ADDRESS = Pattern.compile("[^\\s@<>,;:\"]+@[^\\s@<>,;:\"]+\\.[^\\s@<>,;:\"]+");
    private static final int TIMEOUT_MILLIS = 8_000;
    private SmtpClient() { }

    public static boolean isAddress(String text) {
        return text != null && text.length() <= 254 && ADDRESS.matcher(text).matches();
    }

    static void send(String host, int port, String user, String password, String to, String subject, String body) throws IOException {
        try (Socket plain = new Socket()) {
            plain.connect(new InetSocketAddress(host, port), TIMEOUT_MILLIS);
            plain.setSoTimeout(TIMEOUT_MILLIS);
            try (SSLSocket socket = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true)) {
                SSLParameters parameters = socket.getSSLParameters();
                // Without this the certificate is not checked against the host name.
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                socket.setSSLParameters(parameters);
                socket.startHandshake();
                converse(new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)),
                        new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), user, password, to, subject, body);
            }
        }
    }

    static void converse(BufferedReader in, Writer out, String user, String password, String to, String subject, String body) throws IOException {
        // Rejecting odd addresses also keeps line breaks out of commands and headers.
        if (!isAddress(user) || !isAddress(to)) throw new IOException("Invalid email address");
        expect(in, "220");
        command(in, out, "EHLO autoremind", "250");
        command(in, out, "AUTH LOGIN", "334");
        command(in, out, base64(user), "334");
        command(in, out, base64(password), "235");
        command(in, out, "MAIL FROM:<" + user + ">", "250");
        command(in, out, "RCPT TO:<" + to + ">", "250");
        command(in, out, "DATA", "354");
        String encoded = Base64.getMimeEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8));
        command(in, out, "From: <" + user + ">\r\nTo: <" + to + ">\r\n"
                + "Subject: =?UTF-8?B?" + base64(subject) + "?=\r\n"
                + "Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(Scheduling.INDIA)) + "\r\n"
                + "MIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"
                + encoded + "\r\n.", "250");
        // The message is accepted; a failure while saying goodbye does not matter.
        try { command(in, out, "QUIT", "221"); } catch (IOException ignored) { }
    }

    private static String base64(String text) { return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)); }

    private static void command(BufferedReader in, Writer out, String line, String expected) throws IOException {
        out.write(line + "\r\n");
        out.flush();
        expect(in, expected);
    }

    private static void expect(BufferedReader in, String code) throws IOException {
        String line;
        do {
            line = in.readLine();
            if (line == null || line.length() < 3) throw new IOException("Mail server closed the connection");
            if (!line.startsWith(code)) throw new IOException("Mail server replied " + line.substring(0, 3));
        } while (line.length() > 3 && line.charAt(3) == '-');
    }
}
