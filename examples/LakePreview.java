import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.dynamisengine.terrain.core.landscape.LakeWater;
import org.dynamisengine.terrain.core.landscape.LandscapeBuilder;
import org.dynamisengine.terrain.core.landscape.LandscapeLake;
import org.dynamisengine.terrain.core.landscape.LandscapeRecipe;
import org.dynamisengine.terrain.core.landscape.PreparedLandscape;

/** Source-launchable CPU preview of the bounded lake on the two-tile acceptance fixture. */
public class LakePreview {
    private static final int TILE = 257;
    private static final int WIDTH = 2 * TILE - 1;
    private static final int GUTTER = 24;
    private static final int MAP_TOP = 94;
    private static final Color INK = new Color(36, 50, 49);
    private static final Color SHORE = new Color(239, 211, 146);
    private static final Color OUTLET = new Color(151, 52, 39);

    public static void main(String[] args) throws Exception {
        if (args.length != 1 && args.length != 3) {
            throw new IllegalArgumentException("Usage: LakePreview.java output.png [firstLevel secondLevel]");
        }
        float low = args.length == 3 ? Float.parseFloat(args[1]) : 22;
        float high = args.length == 3 ? Float.parseFloat(args[2]) : 42;
        var lake = new LandscapeLake("seam lake", new LandscapeRecipe.Region(160, 64, 352, 192),
            new LandscapeLake.Ellipse(256, 128, 66, 45, 28, 15, 38, 45, 35), low);
        var landscape = LandscapeBuilder.create(783L).baseElevation(30)
            .rollingHills("lake hills", new LandscapeRecipe.Region(-64, -64, 580, 320), 80, 32, 24)
            .lake(lake).build().prepare(List.of());

        var image = new BufferedImage(2 * WIDTH + 3 * GUTTER, 437, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(247, 246, 239));
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            label(g, "Lake level and shoreline", GUTTER, 33, 24, Font.BOLD);
            panel(g, GUTTER, landscape);
            panel(g, WIDTH + 2 * GUTTER, landscape.withWaterLevel(high));
            label(g, "Gold line  ·  dry bank     /     Red diamond  ·  lowest outlet     /     Dashed line  ·  shared tile edge",
                GUTTER, 418, 14, Font.PLAIN);
        } finally {
            g.dispose();
        }
        ImageIO.write(image, "png", Path.of(args[0]).toFile());
    }

    private static void panel(Graphics2D g, int left, PreparedLandscape landscape) {
        LakeWater water = landscape.lake().orElseThrow();
        label(g, String.format(Locale.ROOT, "Requested %.1f m", water.requestedLevel()), left, 78, 18, Font.BOLD);
        var map = new BufferedImage(WIDTH, TILE, BufferedImage.TYPE_INT_RGB);
        for (int start : new int[] {0, TILE - 1}) {
            var tile = landscape.evaluate(start, 0, TILE, TILE);
            var heights = tile.copyHeightmap();
            float[] normals = tile.normals();
            for (int z = 0; z < TILE; z++) {
                for (int x = 0; x < TILE; x++) {
                    int i = (z * TILE + x) * 3;
                    double shade = 0.54 + 0.55 * (-0.5 * normals[i] + 0.72 * normals[i + 1] - 0.48 * normals[i + 2]);
                    double elevation = Math.clamp((heights.pixelAt(x, z) - 12) / 36, 0, 1);
                    int wx = start + x;
                    double depth = water.depthAt(wx, z);
                    int rgb;
                    if (depth > 0) {
                        double t = Math.min(1, depth / 20);
                        rgb = rgb(78 - 45 * t, 168 - 66 * t, 182 - 52 * t);
                    } else if (water.isShoreSample(wx, z)) {
                        rgb = SHORE.getRGB();
                    } else {
                        rgb = rgb(shade * (112 + 86 * elevation), shade * (143 + 49 * elevation),
                            shade * (105 + 45 * elevation));
                    }
                    map.setRGB(wx, z, rgb);
                }
            }
        }
        g.drawImage(map, left, MAP_TOP, null);
        g.setColor(new Color(255, 255, 255, 160));
        g.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[] {4, 5}, 0));
        g.drawLine(left + TILE - 1, MAP_TOP, left + TILE - 1, MAP_TOP + TILE - 1);
        g.setStroke(new BasicStroke(1.5f));
        int x = left + (int) Math.round(water.outlet().x());
        int y = MAP_TOP + (int) Math.round(water.outlet().z());
        int[] xs = {x, x + 5, x, x - 5}, ys = {y - 5, y, y + 5, y};
        g.setColor(OUTLET);
        g.fillPolygon(xs, ys, 4);
        g.setColor(Color.WHITE);
        g.drawPolygon(xs, ys, 4);
        String result = String.format(Locale.ROOT, "Retained %.2f m     Outlet %.2f m     Shortfall %.2f m",
            water.level(), water.spillElevation(), water.shortfall());
        label(g, result, left, 377, 15, Font.BOLD);
        System.out.printf(Locale.ROOT, "Requested %.2f m. %s. %,d wet samples.%n",
            water.requestedLevel(), result, water.wetSamples());
    }

    private static int rgb(double r, double g, double b) {
        return (int) Math.round(r) << 16 | (int) Math.round(g) << 8 | (int) Math.round(b);
    }

    private static void label(Graphics2D g, String text, int x, int y, int size, int style) {
        g.setColor(INK);
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.drawString(text, x, y);
    }
}
