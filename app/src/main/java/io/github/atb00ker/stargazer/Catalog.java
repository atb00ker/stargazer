package io.github.atb00ker.stargazer;

import android.content.res.AssetManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Catalog {
    static final class Star {
        final int hip;
        final String name;
        final double ra;
        final double dec;
        final double magnitude;
        final String abbreviation;

        Star(int hip, String name, double ra, double dec, double magnitude, String abbreviation) {
            this.hip = hip;
            this.name = name;
            this.ra = ra;
            this.dec = dec;
            this.magnitude = magnitude;
            this.abbreviation = abbreviation;
        }
    }

    static final class Constellation {
        final String abbreviation;
        final String latin;
        final String name;
        final List<Edge> edges;
        final List<Integer> notable;
        final List<String> related;

        Constellation(String abbreviation, String latin, String name, List<Edge> edges,
                List<Integer> notable, List<String> related) {
            this.abbreviation = abbreviation;
            this.latin = latin;
            this.name = name;
            this.edges = edges;
            this.notable = notable;
            this.related = related;
        }
    }

    static final class Edge {
        final int first;
        final int second;

        Edge(int first, int second) {
            this.first = first;
            this.second = second;
        }
    }

    final List<Star> stars = new ArrayList<>();
    final List<Constellation> constellations = new ArrayList<>();
    final Map<Integer, Star> starIndex = new HashMap<>();
    final Map<String, Constellation> constellationIndex = new HashMap<>();

    static Catalog load(AssetManager assets) throws IOException {
        Catalog result = new Catalog();
        try (BufferedReader reader = reader(assets, "stars.tsv")) {
            for (String row; (row = reader.readLine()) != null;) {
                String[] value = row.split("\t", -1);
                Star star = new Star(Integer.parseInt(value[0]), value[1], Double.parseDouble(value[2]),
                        Double.parseDouble(value[3]), Double.parseDouble(value[4]), value[5]);
                result.stars.add(star);
                result.starIndex.put(star.hip, star);
            }
        }
        try (BufferedReader reader = reader(assets, "constellations.tsv")) {
            for (String row; (row = reader.readLine()) != null;) {
                String[] value = row.split("\t", -1);
                List<Edge> edges = new ArrayList<>();
                for (String pair : tokens(value[3])) {
                    String[] endpoints = pair.split("-");
                    edges.add(new Edge(Integer.parseInt(endpoints[0]), Integer.parseInt(endpoints[1])));
                }
                List<Integer> notable = new ArrayList<>();
                for (String hip : tokens(value[5])) notable.add(Integer.parseInt(hip));
                Constellation constellation = new Constellation(value[0], value[1], value[2], edges,
                        notable, java.util.Arrays.asList(tokens(value[6])));
                result.constellations.add(constellation);
                result.constellationIndex.put(constellation.abbreviation, constellation);
            }
        }
        result.constellations.sort((first, second) -> first.latin.compareToIgnoreCase(second.latin));
        return result;
    }

    String entryText(AssetManager assets, String id) {
        boolean constellation = constellationIndex.containsKey(id);
        try (BufferedReader reader = reader(assets, constellation ? "constellations.tsv" : "stars.tsv")) {
            String prefix = id + '\t';
            for (String row; (row = reader.readLine()) != null;) {
                if (row.startsWith(prefix)) return paragraphs(row.split("\t", -1)[constellation ? 4 : 6]);
            }
        } catch (IOException failure) {
            return "This bundled entry could not be opened.";
        }
        return "This bundled entry is missing.";
    }

    static String readText(AssetManager assets, String path) {
        try (BufferedReader reader = reader(assets, path)) {
            StringBuilder content = new StringBuilder();
            for (String row; (row = reader.readLine()) != null;) content.append(row).append('\n');
            return content.toString().trim();
        } catch (IOException failure) {
            return "This bundled document could not be opened.";
        }
    }

    private static BufferedReader reader(AssetManager assets, String path) throws IOException {
        return new BufferedReader(new InputStreamReader(assets.open(path), StandardCharsets.UTF_8));
    }

    private static String[] tokens(String value) {
        return value.trim().isEmpty() ? new String[0] : value.trim().split(" +");
    }

    private static String paragraphs(String value) {
        return value.replace("\\n", "\n");
    }

    String title(String id) {
        Constellation constellation = constellationIndex.get(id);
        if (constellation != null) return constellation.latin;
        return starIndex.get(Integer.parseInt(id)).name;
    }
}
