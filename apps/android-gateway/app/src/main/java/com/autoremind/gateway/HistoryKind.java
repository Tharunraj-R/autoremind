package com.autoremind.gateway;

/** Groups a stored history line so the UI can colour it. */
public enum HistoryKind {
    SUCCESS, FAILURE, NOTICE;

    public static HistoryKind of(String line) {
        if (line.contains("failed") || line.contains("Failed:")) return FAILURE;
        if (line.contains("Handed to Android") || line.contains("handed to Android")
                || line.contains("Carrier accepted") || line.contains("report: delivered")) return SUCCESS;
        return NOTICE;
    }
}
