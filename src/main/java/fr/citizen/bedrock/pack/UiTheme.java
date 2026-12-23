package fr.citizen.bedrock.pack;

import fr.citizen.bedrock.CitizenBedrock;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Habillage Citizen des menus console : fenêtres des menus du serveur (cadre doré, boutons bruns),
 * coffres et inventaires en parchemin comme Citizen Interface sur PC.
 */
public final class UiTheme {
    private static final String ROOT = "/bedrockpack/";

    private UiTheme() {
    }

    public static void addTo(PackWriter writer) {
        try (InputStream index = UiTheme.class.getResourceAsStream(ROOT + "index.txt")) {
            if (index == null) return;
            BufferedReader reader = new BufferedReader(new InputStreamReader(index, StandardCharsets.UTF_8));
            String line;
            int count = 0;
            while ((line = reader.readLine()) != null) {
                String path = line.trim();
                if (path.isEmpty() || EntityModels.isModelFile(path)) continue;
                try (InputStream in = UiTheme.class.getResourceAsStream(ROOT + path)) {
                    if (in == null) continue;
                    writer.addFile(path, in.readAllBytes());
                    count++;
                }
            }
            CitizenBedrock.LOGGER.info("[Citizen Bedrock] Habillage Citizen des menus console : {} fichiers.", count);
        } catch (IOException e) {
            CitizenBedrock.LOGGER.warn("[Citizen Bedrock] Habillage des menus console impossible : {}", e.toString());
        }
    }
}
