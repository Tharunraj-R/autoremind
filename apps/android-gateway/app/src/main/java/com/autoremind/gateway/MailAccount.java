package com.autoremind.gateway;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The sender's mail account. The password is encrypted with a key that never leaves the phone. */
final class MailAccount {
    private static final String FILE = "mail_account", KEY = "autoremind_mail";
    private final SharedPreferences prefs;
    MailAccount(Context context) { prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    boolean configured() { return prefs.contains("secret"); }
    String address() { return prefs.getString("address", ""); }
    String host() { return prefs.getString("host", "smtp.gmail.com"); }
    int port() { return prefs.getInt("port", 465); }

    boolean save(String address, String password, String host, int port) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] sealed = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
            return prefs.edit().putString("address", address).putString("host", host).putInt("port", port)
                    .putString("iv", Base64.getEncoder().encodeToString(cipher.getIV()))
                    .putString("secret", Base64.getEncoder().encodeToString(sealed)).commit();
        } catch (GeneralSecurityException | IOException error) {
            return false;
        }
    }

    void remove() { prefs.edit().clear().commit(); }

    /** Blocking network call; keep it off the main thread. */
    void send(String to, String subject, String body) throws IOException {
        SmtpClient.send(host(), port(), address(), password(), to, subject, body);
    }

    private String password() throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.getDecoder().decode(prefs.getString("iv", ""))));
            return new String(cipher.doFinal(Base64.getDecoder().decode(prefs.getString("secret", ""))), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            throw new SmtpClient.NotSent("Saved mail password cannot be read; enter it again");
        }
    }

    private static SecretKey key() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY)) return (SecretKey) store.getKey(KEY, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
}
