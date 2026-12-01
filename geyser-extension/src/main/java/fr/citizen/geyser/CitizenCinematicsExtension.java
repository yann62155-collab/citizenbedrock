package fr.citizen.geyser;

import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.bedrock.camera.CameraPosition;
import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.extension.Extension;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local IPC endpoint for the NeoForge CitizenBedrock mod.
 * Protocol: RESET|uuid or CAMERA|uuid|x|y|z|pitch|yaw
 * The socket is loopback-only; no public network port is opened.
 */
public final class CitizenCinematicsExtension implements Extension {
    private static final int PORT = 38741;
    private volatile boolean running;
    private ExecutorService executor;

    @Subscribe
    public void onPostInitialize(GeyserPostInitializeEvent event) {
        if (running) return;
        running = true;
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "CitizenCinematics-IPC");
            thread.setDaemon(true);
            return thread;
        });
        executor.submit(this::listen);
        logger().info("Citizen Cinematics camera extension loaded; local IPC port " + PORT);
    }

    private void listen() {
        try (ServerSocket server = new ServerSocket(PORT, 16, InetAddress.getLoopbackAddress())) {
            while (running) {
                try (Socket socket = server.accept();
                     BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
                    socket.setSoTimeout(3000);
                    String line = reader.readLine();
                    if (line != null) handle(line);
                } catch (Exception exception) {
                    logger().warning("Rejected local cinematic command: " + exception.getMessage());
                }
            }
        } catch (IOException exception) {
            logger().severe("Could not start Citizen Cinematics IPC: " + exception.getMessage());
            running = false;
        }
    }

    private void handle(String line) {
        String[] parts = line.split("\\|");
        if (parts.length < 2) return;
        UUID uuid = UUID.fromString(parts[1]);
        GeyserApi api = GeyserApi.api();
        if (api == null) return;
        GeyserConnection connection = api.connectionByUuid(uuid);
        if (connection == null) return;

        if ("RESET".equals(parts[0])) {
            connection.camera().clearCameraInstructions();
            return;
        }
        if ("CAMERA".equals(parts[0]) && parts.length == 8) {
            float x = Float.parseFloat(parts[2]);
            float y = Float.parseFloat(parts[3]);
            float z = Float.parseFloat(parts[4]);
            int pitch = Integer.parseInt(parts[5]);
            int yaw = Integer.parseInt(parts[6]);
            boolean keepAudioAtPlayer = Boolean.parseBoolean(parts[7]);
            CameraPosition position = CameraPosition.builder()
                    .position(Vector3f.from(x, y, z))
                    .rotationX(Math.max(-90, Math.min(90, pitch)))
                    .rotationY(yaw)
                    .playerPositionForAudio(keepAudioAtPlayer)
                    .build();
            connection.camera().sendCameraPosition(position);
        }
    }
}
