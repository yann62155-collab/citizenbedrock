package fr.citizen.bedrock.bridge;

import fr.citizen.bedrock.CitizenBedrock;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * Client for the local Citizen Cinematics Geyser extension.
 * This is intentionally loopback-only: never expose the IPC port publicly.
 */
public final class BedrockCameraBridge {
    private static final int PORT = 38741;

    private BedrockCameraBridge() {
    }

    public static boolean move(UUID player, double x, double y, double z, int pitch, int yaw) {
        if (player == null || !finite(x) || !finite(y) || !finite(z)) return false;
        String line = String.format(Locale.ROOT, "CAMERA|%s|%.3f|%.3f|%.3f|%d|%d|true%n",
                player, x, y, z, Math.max(-90, Math.min(90, pitch)), yaw);
        return send(line);
    }

    public static boolean reset(UUID player) {
        return player != null && send("RESET|" + player + System.lineSeparator());
    }

    private static boolean send(String line) {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), PORT);
             OutputStreamWriter writer = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)) {
            socket.setSoTimeout(1500);
            writer.write(line);
            writer.flush();
            return true;
        } catch (IOException exception) {
            CitizenBedrock.LOGGER.debug("[Citizen Bedrock] Extension caméra Geyser indisponible : {}", exception.getMessage());
            return false;
        }
    }

    private static boolean finite(double value) {
        return Double.isFinite(value) && Math.abs(value) < 30_000_000;
    }
}
