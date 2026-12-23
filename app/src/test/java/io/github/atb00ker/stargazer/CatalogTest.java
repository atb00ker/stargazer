package io.github.atb00ker.stargazer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import org.junit.BeforeClass;
import org.junit.Test;

public class CatalogTest {
    private static Catalog catalog;

    @BeforeClass public static void loadAssets() throws IOException {
        catalog = Catalog.load(asset("stars.tsv"), asset("constellations.tsv"));
    }

    private static BufferedReader asset(String name) throws IOException {
        return Files.newBufferedReader(Paths.get("src/main/assets", name));
    }

    @Test public void findsStarsByEveryFormOfTheirDesignation() {
        for (String query : new String[]{"Alpha Orionis", "alpha ori", "α Ori", "58 Ori", "Betelgeuse", "HIP 27989", "27989"}) {
            assertTrue(query, catalog.search(query).contains("27989"));
        }
        assertEquals("22449", catalog.search("pi3 orionis").get(0));
        assertEquals("71683", catalog.search("Alpha Centauri").get(0));
        assertEquals("11767", catalog.search("north star").get(0));
    }

    @Test public void findsConstellationsByNameAliasAndUnaccentedSpelling() {
        assertEquals("UMa", catalog.search("big dipper").get(0));
        assertEquals("Boo", catalog.search("Bootes").get(0));
        assertEquals("Com", catalog.search("berenice's hair").get(0));
        assertEquals("Ori", catalog.search("  ORION ").get(0));
    }

    @Test public void matchesStartAtWordsAndListBrightStarsFirst() {
        assertTrue(catalog.search("etelgeuse").isEmpty());
        assertTrue(catalog.search("zzzz").isEmpty());
        List<String> orion = catalog.search("orionis");
        assertEquals("24436", orion.get(0));
        assertEquals("27989", orion.get(1));
    }

    @Test public void blankOrPunctuationOnlyQueriesBrowseConstellations() {
        assertEquals(88, catalog.search("").size());
        assertEquals(88, catalog.search(" - ").size());
    }

    @Test public void identificationNeverRepeatsTheTitle() {
        assertEquals("Alpha Orionis · HIP 27989", catalog.starIndex.get(27989).identification());
        for (Catalog.Star star : catalog.stars) {
            assertTrue(star.name, !star.identification().contains(star.name));
        }
    }
}
