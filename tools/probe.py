import sys
base = "app/src/main/java/io/github/atb00ker/stargazer/"
changes = {
    "gradient": ("SkyArt.java", "paint.setShader(shade);", "paint.setColor(sky ? 0xff122448 : 0xff0d151c);"),
    "milky": ("SkyView.java", "if (milkyWay != null) {", "if (false) {"),
    "glow": ("SkyArt.java", "canvas.drawBitmap(bitmap, null, target, paint);", "canvas.drawCircle(x, y, radius / 3, paint);"),
    "figures": ("SkyView.java", "if (figuresShown) drawFigures(canvas, axes);", ""),
}
if sys.argv[1] in changes:
    name, old, new = changes[sys.argv[1]]
    text = open(base + name).read()
    assert text.count(old) == 1, old
    open(base + name, "w").write(text.replace(old, new))
