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

    /** The server definitely did not take the message, so sending again cannot duplicate it. */
    static final class NotSent extends IOException {
        NotSent(String message) { super(message); }
    }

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
                BufferedReader in;
                Writer out;
                try {
                    socket.startHandshake();
                    in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
                } catch (IOException error) {
                    throw new NotSent(String.valueOf(error.getMessage()));
                }
                converse(in, out, user, password, to, subject, body);
            }
        } catch (java.net.ConnectException | java.net.UnknownHostException error) {
            throw new NotSent("Could not reach the mail server");
        }
    }

    static void converse(BufferedReader in, Writer out, String user, String password, String to, String subject, String body) throws IOException {
        // Rejecting odd addresses also keeps line breaks out of commands and headers.
        if (!isAddress(user) || !isAddress(to)) throw new NotSent("Invalid email address");
        try {
            expect(in, "220");
            command(in, out, "EHLO autoremind", "250");
            command(in, out, "AUTH LOGIN", "334");
            command(in, out, base64(user), "334");
            command(in, out, base64(password), "235");
            command(in, out, "MAIL FROM:<" + user + ">", "250");
            command(in, out, "RCPT TO:<" + to + ">", "250");
            command(in, out, "DATA", "354");
        } catch (IOException error) {
            // Nothing of the message has been written yet.
            throw new NotSent(String.valueOf(error.getMessage()));
        }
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
            if (!line.startsWith(code)) {
                String reply = "Mail server replied " + line.substring(0, 3);
                // A 4xx or 5xx reply is a clear refusal.
                if (line.charAt(0) == '4' || line.charAt(0) == '5') throw new NotSent(reply);
                throw new IOException(reply);
            }
        } while (line.length() > 3 && line.charAt(3) == '-');
    }
}
