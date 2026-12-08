package meteorshower;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;

/** Simple JSON config at config/meteorshower.json. Restart the server to apply changes. */
public final class MeteorConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // --- scheduling ---
    public boolean randomShowers = true;
    public double averageMinutesBetweenShowers = 20.0;
    public int minDurationSeconds = 60;
    public int maxDurationSeconds = 180;
    public boolean announceShowers = true;

    // --- meteors ---
    public double meteorsPerSecondPerPlayer = 1.5;
    public int maxActiveMeteors = 64;
    public int minSpawnDistance = 30;
    public int maxSpawnDistance = 110;
    public double meteorSpeed = 1.6; // blocks per tick

    // --- impact ---
    public float explosionPower = 2.5f;
    public boolean breakBlocks = true;
    public boolean setFires = true;
    public double meteoriteChance = 0.25; // chance to leave a magma block in the crater

    public static MeteorConfig load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("meteorshower.json");
        MeteorConfig config = null;
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path)) {
                config = GSON.fromJson(reader, MeteorConfig.class);
            } catch (Exception e) {
                System.err.println("[meteorshower] Could not read config, using defaults: " + e);
            }
        }
        if (config == null) {
            config = new MeteorConfig();
        }
        config.sanitize();
        try {
            Files.writeString(path, GSON.toJson(config)); // rewrite so new fields appear
        } catch (IOException e) {
            System.err.println("[meteorshower] Could not write config: " + e);
        }
        return config;
    }

    private void sanitize() {
        averageMinutesBetweenShowers = Math.max(0.1, averageMinutesBetweenShowers);
        minDurationSeconds = Math.max(1, minDurationSeconds);
        maxDurationSeconds = Math.max(minDurationSeconds, maxDurationSeconds);
        meteorsPerSecondPerPlayer = Math.max(0.0, meteorsPerSecondPerPlayer);
        maxActiveMeteors = Math.max(1, maxActiveMeteors);
        minSpawnDistance = Math.max(0, minSpawnDistance);
        maxSpawnDistance = Math.max(minSpawnDistance, maxSpawnDistance);
        meteorSpeed = Math.max(0.2, meteorSpeed);
        explosionPower = Math.max(0f, explosionPower);
        meteoriteChance = Math.max(0.0, Math.min(1.0, meteoriteChance));
    }
}
