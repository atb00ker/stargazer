package io.github.atb00ker.stargazer;

final class Coordinates {
    private Coordinates() { }

    static double parse(String text, int maximum) {
        String value = text.trim().replace(',', '.').replace('−', '-');
        if (!value.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) return Double.NaN;
        double degrees = Double.parseDouble(value);
        return Math.abs(degrees) <= maximum ? degrees : Double.NaN;
    }
}
