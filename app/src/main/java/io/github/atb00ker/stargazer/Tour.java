package io.github.atb00ker.stargazer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A walk between things that are above the horizon right now, and the words that lead there. */
final class Tour {
    /** Stops lower than this usually hide behind houses, trees and haze. */
    private static final double LOWEST = Math.toRadians(15);
    private static final int LONGEST = 8;
    private static final List<String> SHOWPIECES = Arrays.asList("Ori", "UMa", "Cas", "Sco", "Cyg", "Leo", "Cru",
            "Tau", "Gem", "CMa", "Lyr", "Sgr", "Cen", "Aql", "Peg", "Per", "Boo", "Aur", "And", "Car", "Gru", "CrB");
    private static final List<String> ZODIAC = Arrays.asList("Ari", "Tau", "Gem", "Cnc", "Leo", "Vir", "Lib", "Sco",
            "Sgr", "Cap", "Aqr", "Psc");
    private static final List<String> LEGENDS = Arrays.asList("Per", "And", "Cas", "Cep", "Cet", "Peg", "Her", "Dra",
            "Hya", "Ori", "Tau", "Cen", "Sgr", "Oph", "Leo", "Boo", "Aqr", "Aql", "Cyg", "Lyr", "Phe", "Car");
    private static final Map<String, String> WANDERERS = new HashMap<>();

    static {
        WANDERERS.put(LunarPosition.NAME, "Our nearest neighbor, on average 384,000 km away. The edge between day and night on its face "
                + "shows craters and mountains best, even in small binoculars.");
        WANDERERS.put("Mercury", "The smallest planet and the closest to the Sun. It never strays far from the Sun, "
                + "so it shows only low in twilight.");
        WANDERERS.put("Venus", "The brightest planet, wrapped in white clouds. It shines in the west after sunset or in the "
                + "east before sunrise.");
        WANDERERS.put("Mars", "Rust in its dust gives Mars a warm color. It brightens a lot about every 26 months, when Earth "
                + "passes between it and the Sun.");
        WANDERERS.put("Jupiter", "The largest planet. Steady binoculars can show up to four of its moons as tiny dots in a line, "
                + "the ones Galileo saw in 1610.");
        WANDERERS.put("Saturn", "A steady golden light. Its rings need a small telescope with a magnification of about 25 or more.");
    }

    interface Sky {
        /** Direction of an object in east, north and up, or null if it is unknown. */
        SkyMath.Point find(String id);
    }

    final String title, detail;
    final List<String> stops;

    Tour(String title, String detail, List<String> stops) {
        this.title = title;
        this.detail = detail;
        this.stops = stops;
    }

    /** What is worth offering now. Each tour starts near the given direction and turns as little as it can. */
    static List<Tour> available(Catalog catalog, List<Planets.Body> planets, Sky sky, SkyMath.Point facing) {
        List<String> wanderers = new ArrayList<>(), stars = new ArrayList<>(), highlights = new ArrayList<>();
        wanderers.add(LunarPosition.NAME);
        for (Planets.Body planet : planets) if (planet.magnitude < 2) wanderers.add(planet.name);
        for (Catalog.Star star : catalog.stars) if (star.magnitude < 1.6) stars.add(Integer.toString(star.hip));
        stars.sort((first, second) -> Double.compare(catalog.starIndex.get(Integer.parseInt(first)).magnitude,
                catalog.starIndex.get(Integer.parseInt(second)).magnitude));
        for (String id : wanderers) if (highlights.size() < 3 && raised(sky, id)) highlights.add(id);
        for (String id : SHOWPIECES) if (highlights.size() < 7 && raised(sky, id)) highlights.add(id);

        List<Tour> tours = new ArrayList<>();
        offer(tours, "Tonight’s Highlights", "The best of the sky above you now", highlights, 2, sky, facing);
        offer(tours, "Moon and Planets", "Our neighbors in space", wanderers, 1, sky, facing);
        offer(tours, "Brightest Stars", "The easiest lights to find, even in a city", stars, 2, sky, facing);
        offer(tours, "Heroes and Monsters", "Figures from ancient stories", LEGENDS, 2, sky, facing);
        offer(tours, "The Zodiac", "The constellations along the Sun’s path", ZODIAC, 2, sky, facing);
        return tours;
    }

    private static void offer(List<Tour> tours, String title, String detail, List<String> ids, int least, Sky sky,
                              SkyMath.Point facing) {
        List<String> left = new ArrayList<>(), route = new ArrayList<>();
        for (String id : ids) if (left.size() < LONGEST && raised(sky, id)) left.add(id);
        if (left.size() < least) return;
        SkyMath.Point here = facing;
        while (!left.isEmpty()) {
            String next = left.get(0);
            for (String id : left) if (cosine(here, sky.find(id)) > cosine(here, sky.find(next))) next = id;
            left.remove(next);
            route.add(next);
            here = sky.find(next);
        }
        tours.add(new Tour(title, detail, route));
    }

    private static boolean raised(Sky sky, String id) {
        SkyMath.Point point = sky.find(id);
        return point != null && point.up > Math.sin(LOWEST);
    }

    private static double cosine(SkyMath.Point first, SkyMath.Point second) {
        return first.east * second.east + first.north * second.north + first.up * second.up;
    }

    /** The Moon and planets have no entry in the guide. Everything else starts with how to recognize it. */
    static String introduction(String id, String entry) {
        String own = WANDERERS.get(id);
        if (own != null) return own;
        int end = entry.indexOf("\n\n");
        return end < 0 ? entry : entry.substring(0, end);
    }

    /** How to move the phone, in degrees of the compass and above the horizon. */
    static String directions(double heading, double altitude, double targetHeading, double targetAltitude) {
        double turn = Math.IEEEremainder(targetHeading - heading, 360), climb = targetAltitude - altitude;
        String sideways = Math.abs(turn) > 135 ? "turn around" : turn > 6 ? "turn right" : turn < -6 ? "turn left" : "";
        // Near the zenith a turn moves the view very little, so raise the phone first.
        if (targetAltitude > 70 && climb > 20) sideways = "";
        String upward = climb > 6 ? "look up" : climb < -6 ? "look down" : "";
        String text = sideways.isEmpty() ? upward : upward.isEmpty() ? sideways : sideways + " and " + upward;
        return text.isEmpty() ? "Almost there" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
