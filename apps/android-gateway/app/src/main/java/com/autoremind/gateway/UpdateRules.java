package com.autoremind.gateway;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides which published release may be offered as an update. */
public final class UpdateRules {
    /** Public repository that holds only release APKs. */
    public static final String REPOSITORY = "Tharunraj-R/autoremind-releases";
    private static final Pattern TAG = Pattern.compile("android-v(\\d{1,4})\\.(\\d{1,2})\\.(\\d{1,2})");
    private static final Pattern VERSION = Pattern.compile("(\\d{1,4})\\.(\\d{1,2})\\.(\\d{1,2})");
    private UpdateRules() { }

    /** True only for a well-formed release tag that is higher than the installed version. */
    public static boolean isNewer(String tag, String installedVersion) {
        long published = code(TAG, tag), installed = code(VERSION, installedVersion);
        return published >= 0 && installed >= 0 && published > installed;
    }

    public static boolean isTrustedDownload(String url) {
        return url != null && url.startsWith("https://github.com/" + REPOSITORY + "/releases/download/") && url.endsWith(".apk");
    }

    private static long code(Pattern pattern, String text) {
        Matcher m = text == null ? null : pattern.matcher(text);
        if (m == null || !m.matches()) return -1;
        return Long.parseLong(m.group(1)) * 10_000 + Long.parseLong(m.group(2)) * 100 + Long.parseLong(m.group(3));
    }
}
