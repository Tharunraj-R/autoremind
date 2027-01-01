package com.autoremind.gateway;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Checks GitHub Releases and hands a newer APK to Android's installer. Android asks the user to
 * confirm and rejects any APK not signed with the installed app's key. Call off the main thread.
 */
final class AppUpdater {
    static final class Release {
        final String tag, url;
        Release(String tag, String url) { this.tag = tag; this.url = url; }
    }
    /** GitHub has no readable release: none is published, or the repository is missing or private. */
    static final class NoReleaseException extends IOException { }

    private AppUpdater() { }

    static String installedVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            return "";
        }
    }

    /** The newer release, or null when the installed version is current. */
    static Release findNewer(Context context) throws IOException, JSONException {
        HttpURLConnection connection = open("https://api.github.com/repos/" + UpdateRules.REPOSITORY + "/releases/latest");
        try {
            if (connection.getResponseCode() == HttpURLConnection.HTTP_NOT_FOUND) throw new NoReleaseException();
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("Unexpected response");
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) { copy(in, body); }
            JSONObject release = new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
            String tag = release.getString("tag_name");
            if (!UpdateRules.isNewer(tag, installedVersion(context))) return null;
            JSONArray assets = release.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                String url = assets.getJSONObject(i).getString("browser_download_url");
                if (UpdateRules.isTrustedDownload(url)) return new Release(tag, url);
            }
            return null;
        } finally {
            connection.disconnect();
        }
    }

    static void install(Context context, Release release) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            HttpURLConnection connection = open(release.url);
            try {
                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("Download failed");
                try (InputStream in = connection.getInputStream(); OutputStream out = session.openWrite("update.apk", 0, -1)) {
                    copy(in, out);
                    session.fsync(out);
                }
            } finally {
                connection.disconnect();
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(context, id, new Intent(context, UpdateReceiver.class), flags).getIntentSender());
            committed = true;
        } finally {
            if (!committed) installer.abandonSession(id);
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setRequestProperty("User-Agent", "AutoRemind");
        return connection;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16_384];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }
}
