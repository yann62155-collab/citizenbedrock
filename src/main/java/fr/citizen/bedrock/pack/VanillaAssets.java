package fr.citizen.bedrock.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.citizen.bedrock.CitizenBedrock;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Textures et modèles de Minecraft lui-même (absents d'un serveur).
 * Beaucoup de mods réutilisent les textures vanilla (planches, livre, laine...) et les modèles vanilla
 * (plante en croix, escaliers...) : sans eux, ces objets et blocs n'avaient pas d'apparence sur console.
 * Le jar client officiel est téléchargé une seule fois depuis Mojang, puis gardé.
 */
public final class VanillaAssets {
    private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static FileSystem openJar;

    private VanillaAssets() {
    }

    /** Dossier « assets » du jar client vanilla, ou null s'il est indisponible (pas d'Internet...). */
    public static synchronized Path assetsRoot(Path folder, String version) {
        try {
            Path jar = folder.resolve("minecraft-client-" + version + ".jar");
            if (!Files.isRegularFile(jar) || Files.size(jar) < 1_000_000) download(jar, version);
            if (openJar == null || !openJar.isOpen()) openJar = FileSystems.newFileSystem(jar);
            Path assets = openJar.getPath("/assets");
            return Files.isDirectory(assets) ? assets : null;
        } catch (Exception e) {
            CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Textures vanilla indisponibles ({}) : les objets qui les utilisent gardent une icône approchante.", e.toString());
            return null;
        }
    }

    private static void download(Path jar, String version) throws IOException, InterruptedException {
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).connectTimeout(Duration.ofSeconds(20)).build();
        JsonObject manifest = JsonParser.parseString(get(http, MANIFEST)).getAsJsonObject();
        String versionUrl = null;
        for (var v : manifest.getAsJsonArray("versions")) {
            if (v.getAsJsonObject().get("id").getAsString().equals(version)) versionUrl = v.getAsJsonObject().get("url").getAsString();
        }
        if (versionUrl == null) throw new IOException("version " + version + " introuvable chez Mojang");
        JsonObject client = JsonParser.parseString(get(http, versionUrl)).getAsJsonObject()
                .getAsJsonObject("downloads").getAsJsonObject("client");
        String url = client.get("url").getAsString();
        String sha1 = client.get("sha1").getAsString();
        if (!url.startsWith("https://piston-data.mojang.com/") && !url.startsWith("https://launcher.mojang.com/")) {
            throw new IOException("adresse de téléchargement inattendue");
        }
        Files.createDirectories(jar.getParent());
        Path tmp = jar.resolveSibling(jar.getFileName() + ".part");
        CitizenBedrock.LOGGER.info("[Citizen Bedrock] Téléchargement des textures vanilla (une seule fois)...");
        HttpResponse<InputStream> resp = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(5)).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() != 200) throw new IOException("HTTP " + resp.statusCode());
        try (InputStream in = resp.body()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            md.update(Files.readAllBytes(tmp));
            if (!HexFormat.of().formatHex(md.digest()).equalsIgnoreCase(sha1)) {
                Files.deleteIfExists(tmp);
                throw new IOException("fichier corrompu");
            }
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String get(HttpClient http, String url) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " sur " + url);
        return r.body();
    }
}
