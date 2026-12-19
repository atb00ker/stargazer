package io.github.atb00ker.stargazer;

import android.content.res.AssetManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CitySearch {
    static final String CREDITS = "City coordinates adapted from GeoNames (geonames.org), "
            + "filtered and rounded under CC BY 4.0 (creativecommons.org/licenses/by/4.0/).";
    private static final int LIMIT = 20;
    private final List<String> rows = new ArrayList<>();

    static final class City {
        final String label;
        final double latitude;
        final double longitude;

        private City(String row) {
            String[] fields = row.split("\t");
            label = fields[1];
            latitude = Double.parseDouble(fields[2]);
            longitude = Double.parseDouble(fields[3]);
        }

        @Override public String toString() {
            return label;
        }
    }

    static CitySearch load(AssetManager assets) throws IOException {
        return new CitySearch(assets.open("cities.tsv"));
    }

    CitySearch(InputStream stream) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) rows.add(line);
        }
    }

    private static String key(String text) {
        String normalized = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD);
        StringBuilder result = new StringBuilder();
        normalized.codePoints().filter(Character::isLetterOrDigit).forEach(result::appendCodePoint);
        return result.toString();
    }

    List<City> search(String query) {
        int comma = query.indexOf(',');
        String name = key(comma < 0 ? query : query.substring(0, comma));
        String area = comma < 0 ? "" : key(query.substring(comma + 1));
        List<City> exact = new ArrayList<>();
        if (name.isEmpty()) return exact;
        List<City> prefixes = new ArrayList<>();
        // Rows are ordered by population. Only decode coordinates on a match.
        for (String row : rows) {
            int end = row.indexOf('\t');
            boolean prefix = false;
            boolean full = false;
            for (int start = 0; start < end;) {
                int next = row.indexOf('|', start);
                if (next < 0 || next > end) next = end;
                if (row.startsWith(name, start)) {
                    prefix = true;
                    if (start + name.length() == next) full = true;
                }
                start = next + 1;
            }
            if (!prefix || (!full && prefixes.size() == LIMIT)) continue;
            if (!area.isEmpty() && !key(row.substring(row.indexOf(',') + 1, row.indexOf('\t', end + 1)))
                    .contains(area)) continue;
            if (full) {
                exact.add(new City(row));
                if (exact.size() == LIMIT) return exact;
            } else {
                prefixes.add(new City(row));
            }
        }
        exact.addAll(prefixes.subList(0, Math.min(LIMIT - exact.size(), prefixes.size())));
        return exact;
    }
}
