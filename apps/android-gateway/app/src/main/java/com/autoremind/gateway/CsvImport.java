package com.autoremind.gateway;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads subscriptions from a CSV file: name, amount, renewal date, monthly/yearly/once, alert days.
 * Only the name and date are required. Names already saved are not added twice.
 */
final class CsvImport {
    static final int MAX_ITEMS = 200;
    private static final DateTimeFormatter[] DATES = {
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("d-M-uuuu").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT)};
    final List<Subscription> items = new ArrayList<>();
    int skipped;

    static CsvImport parse(String text, List<Subscription> existing) {
        CsvImport result = new CsvImport();
        Set<String> names = new HashSet<>();
        for (Subscription s : existing) names.add(s.name.toLowerCase(Locale.ROOT));
        boolean first = true;
        for (String line : text.replace("\uFEFF", "").split("\\r?\\n")) {
            if (line.trim().isEmpty()) continue;
            boolean header = first;
            first = false;
            List<String> cells = cells(line);
            String name = cells.get(0);
            LocalDate renewal = cells.size() > 2 ? date(cells.get(2)) : null;
            if (name.isEmpty() || name.length() > 60 || renewal == null) {
                if (!header) result.skipped++;
                continue;
            }
            if (existing.size() + result.items.size() >= MAX_ITEMS || !names.add(name.toLowerCase(Locale.ROOT))) {
                result.skipped++;
                continue;
            }
            Subscription s = new Subscription();
            s.name = name;
            s.amount = cells.get(1);
            s.renewal = renewal;
            String cycle = cells.size() > 3 ? cells.get(3).toLowerCase(Locale.ROOT) : "";
            s.cycleMonths = cycle.startsWith("year") ? 12 : cycle.startsWith("once") ? 0 : 1;
            if (cells.size() > 4 && cells.get(4).matches("\\d{1,3}")) s.notifyDays = Math.min(60, Integer.parseInt(cells.get(4)));
            result.items.add(s);
        }
        return result;
    }

    private static LocalDate date(String text) {
        for (DateTimeFormatter format : DATES) {
            try { return LocalDate.parse(text, format); }
            catch (DateTimeParseException tryNext) { /* another format may fit */ }
        }
        return null;
    }

    /** Comma separated, where quotes protect commas and a doubled quote is a quote. */
    static List<String> cells(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted && c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cell.append('"'); i++; }
            else if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) { cells.add(cell.toString().trim()); cell.setLength(0); }
            else cell.append(c);
        }
        cells.add(cell.toString().trim());
        while (cells.size() < 2) cells.add("");
        return cells;
    }
}
