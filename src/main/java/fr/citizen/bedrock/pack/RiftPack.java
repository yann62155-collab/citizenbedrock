package fr.citizen.bedrock.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * Bedrock representation of Citizen Guilds' RiftMechanismRenderer.
 * Replaces the End Crystal appearance with the floating golden armillary:
 * three tilted rotating hoops, two meridians and a small central spindle.
 */
public final class RiftPack {
    private static final int TEXTURE = 64;
    private static final double CENTER_Y = 24.0;

    private RiftPack() {}

    public static void build(PackWriter writer) {
        writer.addFile("textures/entity/citizen_rift.png", Images.png(texture()));

        JsonArray bones = new JsonArray();
        bones.add(bone("root", null, 0, CENTER_Y, 0, null));

        addRing(writer, bones, "equator", 1.34, 0.26, 0.0, 0);
        addRing(writer, bones, "inclined_a", 1.13, 1.04, 0.0, 1);
        addRing(writer, bones, "inclined_b", 0.91, 0.0, 0.88, 2);
        addRing(writer, bones, "meridian_a", 1.29, 0.62, 0.0, 3);
        addRing(writer, bones, "meridian_b", 1.08, 0.0, 0.92, 4);
        addCore(bones);

        JsonObject desc = new JsonObject();
        desc.addProperty("identifier", "geometry.citizen.rift_mechanism");
        desc.addProperty("texture_width", TEXTURE);
        desc.addProperty("texture_height", TEXTURE);
        desc.addProperty("visible_bounds_width", 5.0);
        desc.addProperty("visible_bounds_height", 5.0);
        desc.add("visible_bounds_offset", vec(0, 1.5, 0));

        JsonObject geoEntry = new JsonObject();
        geoEntry.add("description", desc);
        geoEntry.add("bones", bones);
        JsonArray geoList = new JsonArray();
        geoList.add(geoEntry);
        JsonObject geo = new JsonObject();
        geo.addProperty("format_version", "1.12.0");
        geo.add("minecraft:geometry", geoList);
        writer.addJson("models/entity/citizen_rift.geo.json", geo);

        JsonObject anim = new JsonObject();
        anim.addProperty("loop", true);
        JsonObject animBones = new JsonObject();
        animBones.add("root", position("0", "math.sin(query.anim_time * 2.25) * 1.6", "0"));
        animBones.add("equator_spin", rotation("0", "query.anim_time * 40.1", "0"));
        animBones.add("inclined_a_spin", rotation("0", "query.anim_time * -50.1", "0"));
        animBones.add("inclined_b_spin", rotation("0", "query.anim_time * 40.1", "0"));
        animBones.add("meridian_a_spin", rotation("0", "query.anim_time * -24.0", "0"));
        animBones.add("meridian_b_spin", rotation("0", "query.anim_time * 19.0", "0"));
        animBones.add("core_spin", rotation("0", "query.anim_time * 84.0", "0"));
        anim.add("bones", animBones);
        JsonObject animations = new JsonObject();
        animations.add("animation.citizen.rift.idle", anim);
        JsonObject animFile = new JsonObject();
        animFile.addProperty("format_version", "1.8.0");
        animFile.add("animations", animations);
        writer.addJson("animations/citizen_rift.animation.json", animFile);

        // Geyser sends RiftMechanismEntity as an End Crystal only as a transport
        // carrier. This client definition replaces its vanilla crystal mesh entirely.
        JsonObject entityDesc = new JsonObject();
        entityDesc.addProperty("identifier", "minecraft:ender_crystal");
        JsonObject materials = new JsonObject();
        materials.addProperty("default", "entity_alphatest");
        entityDesc.add("materials", materials);
        JsonObject textures = new JsonObject();
        textures.addProperty("default", "textures/entity/citizen_rift");
        entityDesc.add("textures", textures);
        JsonObject geometry = new JsonObject();
        geometry.addProperty("default", "geometry.citizen.rift_mechanism");
        entityDesc.add("geometry", geometry);
        JsonObject entityAnimations = new JsonObject();
        entityAnimations.addProperty("idle", "animation.citizen.rift.idle");
        entityDesc.add("animations", entityAnimations);
        JsonObject scripts = new JsonObject();
        JsonArray animate = new JsonArray();
        animate.add("idle");
        scripts.add("animate", animate);
        entityDesc.add("scripts", scripts);
        JsonArray controllers = new JsonArray();
        controllers.add("controller.render.default");
        entityDesc.add("render_controllers", controllers);
        JsonObject clientEntity = new JsonObject();
        clientEntity.add("description", entityDesc);
        JsonObject entityFile = new JsonObject();
        entityFile.addProperty("format_version", "1.10.0");
        entityFile.add("minecraft:client_entity", clientEntity);
        writer.addJson("entity/ender_crystal.entity.json", entityFile);
    }

    private static void addRing(PackWriter writer, JsonArray bones, String name,
                                double radius, double tiltX, double tiltZ, int index) {
        String tilt = name + "_tilt";
        String spin = name + "_spin";
        bones.add(bone(tilt, "root", 0, CENTER_Y, 0, vec(Math.toDegrees(tiltX), 0, Math.toDegrees(tiltZ))));
        bones.add(bone(spin, tilt, 0, CENTER_Y, 0, null));

        // Bedrock cubes do not support independent cube rotations reliably.
        // Each short rail segment therefore gets its own pivoted bone; the
        // parent spin bone rotates the complete hoop continuously.
        int segments = 96;
        double r = radius * 16.0;
        double length = (Math.PI * 2.0 * r / segments) * 1.10;
        for (int i = 0; i < segments; i++) {
            double angle = Math.PI * 2.0 * i / segments;
            double x = Math.cos(angle) * r;
            double z = Math.sin(angle) * r;
            JsonObject segment = bone(name + "_segment_" + i, spin, x, CENTER_Y, z,
                    vec(0, Math.toDegrees(angle), 0));
            JsonArray cubes = new JsonArray();
            JsonObject rail = new JsonObject();
            rail.add("origin", vec(x - 0.48, CENTER_Y - 0.48, z - length / 2.0));
            rail.add("size", vec(0.96, 0.96, length));
            rail.add("uv", uv());
            cubes.add(rail);
            if (i % 12 == 0) {
                JsonObject stud = new JsonObject();
                stud.add("origin", vec(x - 0.78, CENTER_Y - 0.78, z - 0.78));
                stud.add("size", vec(1.56, 1.56, 1.56));
                stud.add("uv", uv());
                cubes.add(stud);
            }
            segment.add("cubes", cubes);
            bones.add(segment);
        }
    }

    private static void addCore(JsonArray bones) {
        JsonObject core = bone("core_spin", "root", 0, CENTER_Y, 0, null);
        JsonArray cubes = new JsonArray();
        addCube(cubes, -2.0, CENTER_Y - 2.0, -2.0, 4.0, 4.0, 4.0);
        addCube(cubes, -0.45, CENTER_Y - 8.0, -0.45, 0.9, 16.0, 0.9);
        addCube(cubes, -7.0, CENTER_Y - 0.45, -0.45, 14.0, 0.9, 0.9);
        addCube(cubes, -0.45, CENTER_Y - 0.45, -7.0, 0.9, 0.9, 14.0);
        core.add("cubes", cubes);
        bones.add(core);
    }

    private static void addCube(JsonArray cubes, double x, double y, double z,
                                double sx, double sy, double sz) {
        JsonObject cube = new JsonObject();
        cube.add("origin", vec(x, y, z));
        cube.add("size", vec(sx, sy, sz));
        cube.add("uv", uv());
        cubes.add(cube);
    }

    private static JsonObject bone(String name, String parent, double x, double y, double z, JsonArray rotation) {
        JsonObject bone = new JsonObject();
        bone.addProperty("name", name);
        if (parent != null) bone.addProperty("parent", parent);
        bone.add("pivot", vec(x, y, z));
        if (rotation != null) bone.add("rotation", rotation);
        return bone;
    }

    private static JsonObject position(String x, String y, String z) {
        JsonObject out = new JsonObject();
        JsonArray value = new JsonArray();
        value.add(x); value.add(y); value.add(z);
        out.add("position", value);
        return out;
    }

    private static JsonObject rotation(String x, String y, String z) {
        JsonObject out = new JsonObject();
        JsonArray value = new JsonArray();
        value.add(x); value.add(y); value.add(z);
        out.add("rotation", value);
        return out;
    }

    private static JsonArray uv() {
        JsonArray out = new JsonArray();
        out.add(0); out.add(0);
        return out;
    }

    private static JsonArray vec(double x, double y, double z) {
        JsonArray out = new JsonArray();
        out.add(x); out.add(y); out.add(z);
        return out;
    }

    private static BufferedImage texture() {
        BufferedImage image = new BufferedImage(TEXTURE, TEXTURE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(255, 242, 165, 255),
                TEXTURE, TEXTURE, new Color(139, 75, 12, 255)));
        g.fillRect(0, 0, TEXTURE, TEXTURE);
        g.setColor(new Color(255, 255, 220, 220));
        g.drawLine(1, 2, TEXTURE - 2, 2);
        g.setColor(new Color(255, 190, 62, 255));
        g.fillRect(0, TEXTURE - 5, TEXTURE, 5);
        g.dispose();
        return image;
    }
}
