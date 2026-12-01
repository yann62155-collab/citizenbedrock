package fr.citizen.bedrock.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Lecture et petits traitements des textures (sans Minecraft). */
public final class Images {
    /** Teinte par défaut des feuillages / herbes (les vraies couleurs dépendent du biome). */
    public static final int FOLIAGE = 0x59AE30;

    private final AssetIndex assets;
    private final Map<String, BufferedImage> cache = new ConcurrentHashMap<>();

    public Images(AssetIndex assets) {
        this.assets = assets;
    }

    /** Texture « ns:chemin », première image si elle est animée. */
    public BufferedImage texture(String tex) {
        return cache.computeIfAbsent(ModelResolver.norm(tex), t -> {
            byte[] bytes = assets.read(ModelResolver.texturePath(t));
            if (bytes == null) return null;
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
                if (img == null) return null;
                BufferedImage argb = toArgb(img);
                if (argb.getHeight() > argb.getWidth() && argb.getHeight() % argb.getWidth() == 0) {
                    return argb.getSubimage(0, 0, argb.getWidth(), argb.getWidth());
                }
                return argb;
            } catch (IOException | RuntimeException e) {
                return null;
            }
        });
    }

    /** A Java vertical animation sheet and its Bedrock flipbook frame sequence. */
    public record Animation(BufferedImage sheet, int ticksPerFrame, List<Integer> frames) {
    }

    /**
     * Reads a Java animated texture without flattening it to the first frame.
     * Variable frame times are expanded into repeated Bedrock frames using their
     * greatest common divisor, bounded to avoid pathological pack sizes.
     */
    public Animation animation(String tex) {
        String n = ModelResolver.norm(tex);
        byte[] imageBytes = assets.read(ModelResolver.texturePath(n));
        if (imageBytes == null) return null;
        try {
            BufferedImage raw = ImageIO.read(new ByteArrayInputStream(imageBytes));
            if (raw == null || raw.getHeight() <= raw.getWidth() || raw.getHeight() % raw.getWidth() != 0) return null;
            int frameCount = raw.getHeight() / raw.getWidth();
            JsonObject meta = assets.json(ModelResolver.texturePath(n) + ".mcmeta");
            if (meta == null || !meta.has("animation") || !meta.get("animation").isJsonObject()) return null;
            JsonObject animation = meta.getAsJsonObject("animation");
            int defaultTime = animation.has("frametime") ? Math.max(1, animation.get("frametime").getAsInt()) : 1;
            List<int[]> sourceFrames = new ArrayList<>();
            if (animation.has("frames") && animation.get("frames").isJsonArray()) {
                for (JsonElement element : animation.getAsJsonArray("frames")) {
                    int index;
                    int time = defaultTime;
                    if (element.isJsonPrimitive()) index = element.getAsInt();
                    else if (element.isJsonObject()) {
                        JsonObject frame = element.getAsJsonObject();
                        if (!frame.has("index")) continue;
                        index = frame.get("index").getAsInt();
                        if (frame.has("time")) time = Math.max(1, frame.get("time").getAsInt());
                    } else continue;
                    if (index >= 0 && index < frameCount) sourceFrames.add(new int[]{index, time});
                }
            } else {
                for (int i = 0; i < frameCount; i++) sourceFrames.add(new int[]{i, defaultTime});
            }
            if (sourceFrames.isEmpty()) return null;
            int gcd = 0;
            for (int[] frame : sourceFrames) gcd = gcd(gcd, frame[1]);
            gcd = Math.max(1, gcd);
            List<Integer> bedrockFrames = new ArrayList<>();
            for (int[] frame : sourceFrames) {
                int repeats = frame[1] / gcd;
                if (bedrockFrames.size() + repeats > 512) {
                    // Fall back to the source order if an unusual animation would explode the flipbook.
                    bedrockFrames.clear();
                    for (int[] fallback : sourceFrames) bedrockFrames.add(fallback[0]);
                    gcd = defaultTime;
                    break;
                }
                for (int i = 0; i < repeats; i++) bedrockFrames.add(frame[0]);
            }
            return new Animation(toArgb(raw), gcd, List.copyOf(bedrockFrames));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int r = a % b;
            a = b;
            b = r;
        }
        return Math.abs(a);
    }

    public static BufferedImage toArgb(BufferedImage img) {
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(img, 0, 0, null);
        g.dispose();
        return out;
    }

    public static BufferedImage tint(BufferedImage img, int rgb) {
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int tr = (rgb >> 16) & 255, tg = (rgb >> 8) & 255, tb = rgb & 255;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int p = img.getRGB(x, y);
                int a = p >>> 24;
                int r = ((p >> 16) & 255) * tr / 255, g = ((p >> 8) & 255) * tg / 255, b = (p & 255) * tb / 255;
                out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return out;
    }

    /** Calques empilés (objets « generated » à plusieurs couches). */
    public BufferedImage layers(List<String> layers) {
        BufferedImage base = null;
        for (String l : layers) {
            BufferedImage img = texture(l);
            if (img == null) continue;
            if (base == null) {
                base = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
            }
            Graphics2D g = base.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(img, 0, 0, base.getWidth(), base.getHeight(), null);
            g.dispose();
        }
        return base;
    }

    /** Icône en 3D isométrique d'un bloc (dessus, face avant gauche, face droite), comme dans l'inventaire PC. */
    public static BufferedImage isometric(BufferedImage top, BufferedImage left, BufferedImage right) {
        int n = 64;
        BufferedImage out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setComposite(AlphaComposite.SrcOver);
        draw(g, shade(left, 0.80), 32, 16, 0, 32, 0, 16);
        draw(g, shade(right, 0.62), 32, -16, 0, 32, 32, 32);
        draw(g, top, 32, -16, 32, 16, 0, 16);
        g.dispose();
        return out;
    }

    /** Dessine une texture sur un parallélogramme : axe u = (ux, uy), axe v = (vx, vy), origine (ox, oy). */
    private static void draw(Graphics2D g, BufferedImage tex, double ux, double uy, double vx, double vy, double ox, double oy) {
        if (tex == null) return;
        double w = tex.getWidth(), h = tex.getHeight();
        // léger agrandissement pour éviter les fentes entre les faces
        AffineTransform t = new AffineTransform(ux / w * 1.02, uy / w * 1.02, vx / h * 1.02, vy / h * 1.02, ox, oy);
        g.drawImage(tex, t, null);
    }

    private static BufferedImage shade(BufferedImage img, double f) {
        if (img == null) return null;
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int p = img.getRGB(x, y);
                int r = (int) (((p >> 16) & 255) * f), gg = (int) (((p >> 8) & 255) * f), b = (int) ((p & 255) * f);
                out.setRGB(x, y, (p & 0xFF000000) | (r << 16) | (gg << 8) | b);
            }
        }
        return out;
    }

    /** opaque / alpha_test / blend selon la transparence de la texture. */
    public static String renderMethod(BufferedImage img) {
        if (img == null) return "opaque";
        boolean cut = false;
        int partial = 0;
        int total = img.getWidth() * img.getHeight();
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int a = img.getRGB(x, y) >>> 24;
                if (a == 0) cut = true;
                else if (a < 250) partial++;
            }
        }
        if (partial > total / 10) return "blend";
        return cut || partial > 0 ? "alpha_test" : "opaque";
    }

    public static byte[] png(BufferedImage img) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
