package io.github.atb00ker.stargazer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;

import org.junit.BeforeClass;
import org.junit.Test;

public class CitySearchTest {
    private static CitySearch cities;

    @BeforeClass public static void loadAsset() throws IOException {
        cities = new CitySearch(new FileInputStream("src/main/assets/cities.tsv"));
    }

    @Test public void searchFoldsAccentsAndPunctuation() {
        CitySearch.City brazil = cities.search("  SAO-paULO ").get(0);
        assertEquals(brazil.label, cities.search("São Paulo").get(0).toString());
        assertTrue(brazil.label.endsWith("Brazil"));
        assertEquals(-23.55, brazil.latitude, 0.02);
        assertEquals(-46.64, brazil.longitude, 0.02);
        assertTrue(cities.search("reykja").get(0).label.startsWith("Reykjavík"));
    }

    @Test public void exactCitiesPrecedeLargerPrefixMatches() {
        List<CitySearch.City> london = cities.search("London");
        assertEquals("London, England, United Kingdom", london.get(0).label);
        assertEquals("London, Ontario, Canada", london.get(1).label);
        assertEquals(london.get(1).label, cities.search("London, Ontario").get(0).label);
        assertTrue(cities.search("Paris, Texas").get(0).longitude < -95);
        assertTrue(cities.search("Bangalore").get(0).label.startsWith("Bengaluru"));
    }

    @Test public void repeatedLabelsInSameRegionIncludeCoordinates() {
        List<CitySearch.City> matches = cities.search("Springfield, Pennsylvania");
        assertEquals(2, matches.size());
        assertTrue(!matches.get(0).label.equals(matches.get(1).label));
    }

    @Test public void limitAndEmptyQueries() {
        assertTrue(cities.search("  ").isEmpty());
        assertTrue(cities.search("no such city xyz").isEmpty());
        assertTrue(cities.search(", Canada").isEmpty());
        assertEquals(20, cities.search("s").size());
    }
}
