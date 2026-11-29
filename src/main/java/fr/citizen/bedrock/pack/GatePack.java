package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;

/**
 * Portail des donjons de guilde (Citizen Guilds) pour les joueurs console.
 *
 * Sur PC, le portail est une créature décorative dessinée en lignes par le jeu du joueur (arche gothique,
 * anneaux qui tournent, vortex, cristal flottant et anneaux dorés). La console ne sait pas l'afficher :
 * on l'envoie comme un « crâne de wither » immobile, dont ce pack remplace l'apparence par le même portail,
 * redessiné en plans texturés et animés (mêmes couleurs, mêmes vitesses de rotation).
 */
public final class GatePack {
    private static final int PX = 64;        // pixels de texture par bloc
    private static final int ATLAS = 1024;

    private GatePack() {
    }

    public static void build(PackWriter writer) {
        BufferedImage atlas = new BufferedImage(ATLAS, ATLAS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = atlas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        // ---- arche (vue de face), zone 320x333 en (0,0) : x de -2,5 à 2,5 ; y de -2,1 à 3,1
        Canvas frame = new Canvas(g, 0, 0, -2.5, 3.1);
        frame(frame);
        // ---- anneaux de l'ouverture (tuiles 192x192 = 3x3 blocs centrées)
        int[][] tiles = {{0, 352}, {192, 352}, {384, 352}, {576, 352}, {768, 352}, {0, 544}, {192, 544}, {384, 544}, {576, 544}, {768, 544}};
        for (int ring = 0; ring < 4; ring++) {
            Canvas c = tile(g, tiles[ring]);
            float radius = 1.34f - ring * .19f;
            Color col = ring % 2 == 0 ? rgb(.88f, .22f, .95f) : rgb(.38f, .68f, 1f);
            c.circle(0, 0, radius, radius, col, 2.2f);
        }
        Canvas spiral = tile(g, tiles[4]);
        for (int arm = 0; arm < 3; arm++) {
            double px = 0, py = 0;
            for (int i = 0; i <= 120; i++) {
                double t = i / 120.0;
                double a = t * Math.PI * 5 + arm * Math.PI * 2 / 3;
                double r = .08 + t * 1.12;
                double x = Math.cos(a) * r, y = Math.sin(a) * r;
                if (i > 0) spiral.line(px, py, x, y, rgb(.88f, .28f + .25f * (float) t, 1f), 2.2f);
                px = x;
                py = y;
            }
        }
        Canvas cracks = tile(g, tiles[5]);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            cracks.line(Math.cos(a) * .98, Math.sin(a) * .98, Math.cos(a + .08) * 1.28, Math.sin(a + .08) * 1.28, rgb(.22f, .78f, 1f), 2f);
        }
        // ---- cristal (vue de face)
        Canvas crystal = tile(g, tiles[6]);
        for (int i = 0; i < 8; i++) {
            double x = Math.cos(i * Math.PI / 4) * .43;
            crystal.line(0, 1.05, x, 0, rgb(.72f, .36f, 1f), 2.2f);
            crystal.line(x, 0, 0, -1.05, rgb(.42f, .18f, .82f), 2.2f);
            crystal.line(x, 0, x * .42, .58, rgb(.92f, .72f, 1f), 1.6f);
            crystal.line(x, 0, x * .42, -.58, rgb(.52f, .28f, .92f), 1.6f);
        }
        crystal.line(-.43, 0, .43, 0, rgb(.92f, .62f, 1f), 2f);
        for (int side = -1; side <= 1; side += 2) {
            crystal.line(side * .24, .25, side * .78, .62, rgb(.85f, .45f, 1f), 2f);
            crystal.line(side * .78, .62, side * .72, -.12, rgb(.65f, .30f, .96f), 2f);
            crystal.line(side * .72, -.12, side * .24, .25, rgb(.75f, .38f, 1f), 2f);
        }
        // ---- anneaux dorés (vus de dessus)
        double[] gold = {.86, .98, 1.16};
        for (int i = 0; i < 3; i++) {
            tile(g, tiles[7 + i]).circle(0, 0, gold[i], gold[i], rgb(1f, .72f, .20f), 2.4f);
        }
        // ---- éclat satellite 32x32 en (960, 320) : losange de 0,5 bloc
        Canvas shard = new Canvas(g, 960, 352, -.25, .25);
        shard.line(0, .22, .12, 0, rgb(.72f, .34f, 1f), 2f);
        shard.line(.12, 0, 0, -.22, rgb(.92f, .58f, 1f), 2f);
        shard.line(0, -.22, -.12, 0, rgb(.62f, .28f, .92f), 2f);
        shard.line(-.12, 0, 0, .22, rgb(.92f, .58f, 1f), 2f);
        g.dispose();
        writer.addFile("textures/citizen/dungeon_gate.png", Images.png(atlas));

        // ---- géométrie (unités Bedrock : 16 par bloc)
        JsonArray bones = new JsonArray();
        bones.add(bone("root", null, 0, 0, 0));
        // arche : deux plans (avant / arrière) pour donner de l'épaisseur
        JsonObject frameBone = bone("frame", "root", 0, 0, 0);
        JsonArray fc = new JsonArray();
        fc.add(planeXY(-2.5, 2.5, -2.1, 3.1, -0.24, 0, 0, 320, 333));
        fc.add(planeXY(-2.5, 2.5, -2.1, 3.1, 0.28, 0, 0, 320, 333));
        frameBone.add("cubes", fc);
        bones.add(frameBone);
        // ouverture
        bones.add(bone("aperture", "root", 0, -0.12, -0.12));
        String[] apertureBones = {"ring0", "ring1", "ring2", "ring3", "spiral", "cracks"};
        for (int i = 0; i < apertureBones.length; i++) {
            JsonObject b = bone(apertureBones[i], "aperture", 0, -0.12, -0.12);
            JsonArray cubes = new JsonArray();
            cubes.add(planeXY(-1.5, 1.5, -1.62, 1.38, -0.16 - i * 0.01, tiles[i][0], tiles[i][1], 192, 192));
            b.add("cubes", cubes);
            bones.add(b);
        }
        // cristal flottant
        bones.add(bone("crystal_float", "root", 0, 3.28, -0.02));
        JsonObject crystalBone = bone("crystal", "crystal_float", 0, 3.28, -0.02);
        JsonArray cc = new JsonArray();
        cc.add(planeXY(-1.5, 1.5, 1.78, 4.78, -0.02, tiles[6][0], tiles[6][1], 192, 192));
        cc.add(planeZY(-1.5, 1.5, 1.78, 4.78, 0, tiles[6][0], tiles[6][1], 192, 192));
        crystalBone.add("cubes", cc);
        bones.add(crystalBone);
        double[][] tilts = {{52.7, 0}, {0, 52.7}, {10.3, 10.3}};
        for (int i = 0; i < 3; i++) {
            bones.add(bone("gold_spin" + i, "crystal_float", 0, 3.28, -0.02));
            JsonObject ring = bone("gold" + i, "gold_spin" + i, 0, 3.28, -0.02);
            ring.add("rotation", TabulaConverter.arr(tilts[i][0], 0, tilts[i][1]));
            JsonArray rc = new JsonArray();
            rc.add(planeXZ(-1.5, 1.5, -1.52, 1.48, 3.28, tiles[7 + i][0], tiles[7 + i][1], 192, 192));
            ring.add("cubes", rc);
            bones.add(ring);
        }
        JsonObject shards = bone("shards", "crystal_float", 0, 3.28, -0.02);
        JsonArray sc = new JsonArray();
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2;
            double x = Math.cos(a) * 1.28, z = Math.sin(a) * 1.28 - 0.02;
            sc.add(planeXY(x - .25, x + .25, 3.03, 3.53, z, 960, 352, 32, 32));
            sc.add(planeZY(z - .25, z + .25, 3.03, 3.53, x, 960, 352, 32, 32));
        }
        shards.add("cubes", sc);
        bones.add(shards);

        JsonObject desc = new JsonObject();
        desc.addProperty("identifier", "geometry.citizen.dungeon_gate");
        desc.addProperty("texture_width", ATLAS);
        desc.addProperty("texture_height", ATLAS);
        desc.addProperty("visible_bounds_width", 8);
        desc.addProperty("visible_bounds_height", 9);
        desc.add("visible_bounds_offset", TabulaConverter.arr(0, 1.5, 0));
        JsonObject geoEntry = new JsonObject();
        geoEntry.add("description", desc);
        geoEntry.add("bones", bones);
        JsonArray geoList = new JsonArray();
        geoList.add(geoEntry);
        JsonObject geo = new JsonObject();
        geo.addProperty("format_version", "1.12.0");
        geo.add("minecraft:geometry", geoList);
        writer.addJson("models/entity/citizen_dungeon_gate.geo.json", geo);

        // ---- animation (vitesses du PC : temps = ticks x 0,035 rad)
        JsonObject anim = new JsonObject();
        anim.addProperty("loop", true);
        JsonObject ab = new JsonObject();
        double[] ringSpeed = {40.1, -50.1, 40.1, -50.1};
        for (int i = 0; i < 4; i++) ab.add("ring" + i, rot("0", "0", "query.anim_time * " + ringSpeed[i] + " + " + (i * 45.8)));
        ab.add("spiral", rot("0", "0", "query.anim_time * 84.2"));
        ab.add("cracks", rot("0", "0", "query.anim_time * 28.1"));
        JsonObject floatBone = new JsonObject();
        floatBone.add("position", expr("0", "math.sin(query.anim_time * 56.1) * 1.6", "0"));
        ab.add("crystal_float", floatBone);
        ab.add("crystal", rot("0", "query.anim_time * 14.0", "0"));
        ab.add("gold_spin0", rot("0", "query.anim_time * 46.1", "0"));
        ab.add("gold_spin1", rot("0", "query.anim_time * -32.9", "0"));
        ab.add("gold_spin2", rot("0", "query.anim_time * 11.2", "0"));
        ab.add("shards", rot("0", "query.anim_time * 16.8", "0"));
        anim.add("bones", ab);
        JsonObject anims = new JsonObject();
        anims.add("animation.citizen.dungeon_gate.idle", anim);
        JsonObject animFile = new JsonObject();
        animFile.addProperty("format_version", "1.8.0");
        animFile.add("animations", anims);
        writer.addJson("animations/citizen_dungeon_gate.animation.json", animFile);

        // ---- nouvelle apparence du crâne de wither côté console
        JsonObject d = new JsonObject();
        d.addProperty("identifier", "minecraft:wither_skull");
        JsonObject materials = new JsonObject();
        materials.addProperty("default", "entity_alphatest");
        d.add("materials", materials);
        JsonObject textures = new JsonObject();
        textures.addProperty("default", "textures/citizen/dungeon_gate");
        d.add("textures", textures);
        JsonObject geometry = new JsonObject();
        geometry.addProperty("default", "geometry.citizen.dungeon_gate");
        d.add("geometry", geometry);
        JsonObject entityAnims = new JsonObject();
        entityAnims.addProperty("idle", "animation.citizen.dungeon_gate.idle");
        d.add("animations", entityAnims);
        JsonObject scripts = new JsonObject();
        JsonArray animate = new JsonArray();
        animate.add("idle");
        scripts.add("animate", animate);
        d.add("scripts", scripts);
        JsonArray rcs = new JsonArray();
        rcs.add("controller.render.default");
        d.add("render_controllers", rcs);
        JsonObject client = new JsonObject();
        client.add("description", d);
        JsonObject entity = new JsonObject();
        entity.addProperty("format_version", "1.10.0");
        entity.add("minecraft:client_entity", client);
        writer.addJson("entity/wither_skull.entity.json", entity);
    }

    // ------------------------------------------------------------------ dessin

    private static void frame(Canvas f) {
        Color dark = rgb(.12f, .10f, .16f), rail = rgb(.34f, .22f, .39f), pink = rgb(.95f, .28f, .78f),
                violet = rgb(.70f, .31f, .66f), mauve = rgb(.58f, .31f, .64f), goldC = rgb(.95f, .62f, .22f);
        for (double x : new double[]{-1.72, 1.72}) {
            double s = Math.signum(x);
            f.line(x, -1.95, x, 1.35, dark, 4f);
            f.line(x + s * .13, -1.82, x + s * .13, 1.28, rail, 2.5f);
            f.line(x, -1.95, x + s * .18, -1.76, rgb(.62f, .38f, .68f), 2f);
            for (int y = -1; y <= 1; y++) f.line(x - .12, y * .82, x + .12, y * .82, rgb(.72f, .35f, .68f), 2f);
            f.line(x, 1.35, x, 1.67, mauve, 2.5f);
            f.line(x, 1.67, x - s * .19, 1.42, mauve, 2f);
            f.line(x, 1.67, x + s * .19, 1.42, mauve, 2f);
            for (double y : new double[]{-.95, 0, .95}) {
                f.line(x, y + .18, x + .12, y, pink, 2f);
                f.line(x + .12, y, x, y - .18, pink, 2f);
                f.line(x, y - .18, x - .12, y, pink, 2f);
                f.line(x - .12, y, x, y + .18, pink, 2f);
            }
            // contreforts et nervures
            f.line(s * 1.78, -1.82, s * 1.78, 1.22, rgb(.19f, .14f, .22f), 3f);
            f.line(s * 1.60, -1.72, s * 1.60, 1.12, rgb(.42f, .29f, .43f), 2f);
            for (double y : new double[]{-.95, -.05, .85}) {
                f.line(s * 1.55, y, s * 2.02, y, rgb(.31f, .22f, .35f), 2.5f);
                f.line(s * 2.02, y, s * 2.02, y + .16, goldC, 2f);
            }
            f.line(s * 1.78, 1.0, s * 2.12, 1.48, rgb(.38f, .25f, .42f), 2.5f);
            f.line(s * 2.12, 1.48, s * 1.94, 1.12, rgb(.72f, .48f, .18f), 2f);
            f.line(s * 2.12, 1.48, s * 2.30, 1.12, rgb(.72f, .48f, .18f), 2f);
        }
        // arche brisée et contour intérieur
        for (int i = 0; i < 48; i++) {
            double a0 = Math.PI * i / 48, a1 = Math.PI * (i + 1) / 48;
            f.line(Math.cos(a0) * 1.72, 1.25 + Math.sin(a0) * .78, Math.cos(a1) * 1.72, 1.25 + Math.sin(a1) * .78, dark, 4f);
            f.line(Math.cos(a0) * 1.565, 1.13 + Math.sin(a0) * .78, Math.cos(a1) * 1.565, 1.13 + Math.sin(a1) * .78, violet, 2f);
        }
        for (int i = 0; i < 64; i++) {
            double a0 = Math.PI * i / 64, a1 = Math.PI * (i + 1) / 64;
            f.line(Math.cos(a0) * 1.58, .08 + Math.sin(a0) * 1.58, Math.cos(a1) * 1.58, .08 + Math.sin(a1) * 1.58, rgb(.24f, .17f, .29f), 2.5f);
        }
        for (double y : new double[]{-1.94, -1.78, 1.26}) f.line(-1.78, y, 1.78, y, rgb(.22f, .16f, .25f), 3f);
        f.line(-2.08, -1.98, 2.08, -1.98, rgb(.24f, .18f, .27f), 3f);
        f.line(-1.92, -1.78, 1.92, -1.78, rgb(.55f, .38f, .18f), 2f);
        for (double x : new double[]{-1.92, 1.92}) {
            f.line(x - .10, -1.88, x, -1.76, rgb(.95f, .68f, .24f), 2f);
            f.line(x, -1.76, x + .10, -1.88, rgb(.95f, .68f, .24f), 2f);
        }
        // chaînes vers le cristal
        for (int side = -1; side <= 1; side += 2) {
            double lx = side * 1.18, ly = 2.02;
            for (int i = 1; i <= 12; i++) {
                double t = i / 12.0;
                double x = side * (1.18 + (.62 - 1.18) * t), y = 2.02 + (3.02 - 2.02) * t;
                f.line(lx, ly, x, y, rgb(.78f, .48f, .16f), 1.6f);
                lx = x;
                ly = y;
            }
        }
        // runes flottantes autour de l'ouverture
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            double x = Math.cos(a) * 2.28, y = Math.sin(a) * 1.82 - .1;
            Color c = rgb(.45f, .28f, 1f);
            f.line(x - .07, y, x, y + .10, c, 2f);
            f.line(x, y + .10, x + .07, y, c, 2f);
            f.line(x + .07, y, x, y - .10, c, 2f);
            f.line(x, y - .10, x - .07, y, c, 2f);
        }
    }

    /** Tuile 192x192 = 3x3 blocs, centre (0,0). */
    private static Canvas tile(Graphics2D g, int[] at) {
        return new Canvas(g, at[0], at[1], -1.5, 1.5);
    }

    /** Zone de dessin : coordonnées en blocs -> pixels (y vers le haut). */
    private record Canvas(Graphics2D g, int x0, int y0, double minX, double maxY) {
        void line(double ax, double ay, double bx, double by, Color c, float width) {
            g.setColor(c);
            g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(px(ax), py(ay), px(bx), py(by)));
        }

        void circle(double cx, double cy, double rx, double ry, Color c, float width) {
            for (int i = 0; i < 96; i++) {
                double a0 = Math.PI * 2 * i / 96, a1 = Math.PI * 2 * (i + 1) / 96;
                line(cx + Math.cos(a0) * rx, cy + Math.sin(a0) * ry, cx + Math.cos(a1) * rx, cy + Math.sin(a1) * ry, c, width);
            }
        }

        double px(double x) {
            return x0 + (x - minX) * PX;
        }

        double py(double y) {
            return y0 + (maxY - y) * PX;
        }
    }

    private static Color rgb(float r, float g, float b) {
        return new Color(Math.min(1f, r * 1.15f), Math.min(1f, g * 1.15f), Math.min(1f, b * 1.15f), 1f);
    }

    // ------------------------------------------------------------------ géométrie

    private static JsonObject bone(String name, String parent, double x, double y, double z) {
        JsonObject b = new JsonObject();
        b.addProperty("name", name);
        if (parent != null) b.addProperty("parent", parent);
        b.add("pivot", TabulaConverter.arr(-x * 16, y * 16, z * 16));
        return b;
    }

    /** Plan vertical face à Z (texture visible des deux côtés). x et y en blocs. */
    private static JsonObject planeXY(double x1, double x2, double y1, double y2, double z, int u, int v, int w, int h) {
        JsonObject c = new JsonObject();
        c.add("origin", TabulaConverter.arr(-x2 * 16, y1 * 16, z * 16));
        c.add("size", TabulaConverter.arr((x2 - x1) * 16, (y2 - y1) * 16, 0));
        JsonObject uv = new JsonObject();
        uv.add("north", face(u + w, v, -w, h));
        uv.add("south", face(u, v, w, h));
        c.add("uv", uv);
        return c;
    }

    /** Plan vertical face à X. */
    private static JsonObject planeZY(double z1, double z2, double y1, double y2, double x, int u, int v, int w, int h) {
        JsonObject c = new JsonObject();
        c.add("origin", TabulaConverter.arr(-x * 16, y1 * 16, z1 * 16));
        c.add("size", TabulaConverter.arr(0, (y2 - y1) * 16, (z2 - z1) * 16));
        JsonObject uv = new JsonObject();
        uv.add("east", face(u, v, w, h));
        uv.add("west", face(u + w, v, -w, h));
        c.add("uv", uv);
        return c;
    }

    /** Plan horizontal (vu de dessus et de dessous). */
    private static JsonObject planeXZ(double x1, double x2, double z1, double z2, double y, int u, int v, int w, int h) {
        JsonObject c = new JsonObject();
        c.add("origin", TabulaConverter.arr(-x2 * 16, y * 16, z1 * 16));
        c.add("size", TabulaConverter.arr((x2 - x1) * 16, 0, (z2 - z1) * 16));
        JsonObject uv = new JsonObject();
        uv.add("up", face(u, v, w, h));
        uv.add("down", face(u, v + h, w, -h));
        c.add("uv", uv);
        return c;
    }

    private static JsonObject face(int u, int v, int w, int h) {
        JsonObject f = new JsonObject();
        f.add("uv", TabulaConverter.arr(u, v));
        f.add("uv_size", TabulaConverter.arr(w, h));
        return f;
    }

    private static JsonObject rot(String x, String y, String z) {
        JsonObject b = new JsonObject();
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        b.add("rotation", a);
        return b;
    }

    private static JsonArray expr(String x, String y, String z) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }
}
