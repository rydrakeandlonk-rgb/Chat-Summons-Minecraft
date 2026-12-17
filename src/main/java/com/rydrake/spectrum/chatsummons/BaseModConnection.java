package com.rydrake.spectrum.chatsummons;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import java.awt.Desktop;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Lightweight client for the existing Spectrum Game Mods Base Mod protocol. */
final class BaseModConnection {
    static final String GAME_MODS_URL = "https://spectrum-game-mods.rydrakeandlonk.workers.dev";
    static final String CONTROL_CENTER_URL = "https://spectrum-control-center.rydrakeandlonk.workers.dev";
    static final String MOD_VERSION = "0.1.0-alpha.6";
    private static final Path CONFIG = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
            .resolve("spectrum-chat-summons").resolve("connection.json");
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "Spectrum-Chat-Summons");
        thread.setDaemon(true);
        return thread;
    });
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .executor(EXECUTOR)
            .build();

    private final Minecraft minecraft;
    private final Consumer<String> statusListener;
    private final AtomicBoolean connecting = new AtomicBoolean(false);
    private final AtomicBoolean disconnectedByUser = new AtomicBoolean(false);
    private volatile String installationId = "";
    private volatile String credential = "";
    private volatile String broadcasterId = "";
    private volatile String pairingCode = "";
    private volatile String status = "Not connected";
    private volatile WebSocket socket;
    private final Set<String> processedInstructionIds = ConcurrentHashMap.newKeySet();
    private final Set<String> inFlightInstructionIds = ConcurrentHashMap.newKeySet();

    BaseModConnection(Minecraft minecraft, Consumer<String> statusListener) {
        this.minecraft = minecraft;
        this.statusListener = statusListener;
        loadConfig();
        if (!credential.isBlank() && !installationId.isBlank()) {
            setStatus("Reconnecting to Spectrum…");
            EXECUTOR.execute(this::connectSocket);
        }
    }

    String status() { return status; }
    boolean isConnected() { return status.startsWith("Connected"); }
    boolean hasCredential() { return !credential.isBlank() && !installationId.isBlank(); }
    String pairingCode() { return pairingCode; }

    void startPairing() {
        if (!connecting.compareAndSet(false, true)) return;
        disconnectedByUser.set(false);
        setStatus("Starting secure pairing…");
        EXECUTOR.execute(() -> {
            try {
                installationId = UUID.randomUUID().toString();
                JsonObject requestBody = new JsonObject();
                requestBody.addProperty("game_id", "minecraft-chat-summons");
                requestBody.addProperty("installation_id", installationId);
                requestBody.addProperty("protocol_version", 1);
                requestBody.addProperty("adapter_version", MOD_VERSION);
                JsonObject started = post(GAME_MODS_URL + "/pair/base-mod/start", requestBody);
                pairingCode = started.get("pairing_code").getAsString();
                String connectUrl = started.get("connect_url").getAsString();
                setStatus("Waiting for Control Center authorisation…");
                String browserUrl = CONTROL_CENTER_URL + "/?base_mod_pair=" + pairingCode;
                try {
                    openBrowser(browserUrl);
                    minecraft.execute(() -> {
                        if (minecraft.player != null) minecraft.player.sendSystemMessage(Component.literal(
                                "[Spectrum Summons] Opened Control Center. Sign in with the Twitch channel you want to connect."
                        ));
                    });
                } catch (Exception exception) {
                    LOGGER_WARN("Could not open the browser automatically: " + exception.getMessage());
                    setStatus("Browser did not open. Visit Control Center manually: " + browserUrl);
                }

                long deadline = System.currentTimeMillis() + Duration.ofMinutes(10).toMillis();
                while (System.currentTimeMillis() < deadline && !disconnectedByUser.get()) {
                    JsonObject poll = new JsonObject();
                    poll.addProperty("pairing_code", pairingCode);
                    HttpResponse<String> response = send(HttpRequest.newBuilder()
                            .uri(URI.create(GAME_MODS_URL + "/pair/base-mod/result/" + installationId))
                            .timeout(Duration.ofSeconds(15))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(poll.toString()))
                            .build());
                    JsonObject result = parse(response.body());
                    if (response.statusCode() == 200 && "paired".equals(string(result, "status"))) {
                        credential = string(result, "credential");
                        broadcasterId = string(result, "broadcaster_user_id");
                        if (credential.isBlank() || broadcasterId.isBlank()) throw new IllegalStateException("Pairing completed without a valid installation credential.");
                        saveConfig();
                        setStatus("Authorised. Connecting…");
                        connectSocket(connectUrl);
                        return;
                    }
                    if (response.statusCode() >= 400 && response.statusCode() != 202) {
                        throw new IllegalStateException(string(result, "error", "Pairing was rejected."));
                    }
                    Thread.sleep(7000);
                }
                if (!disconnectedByUser.get()) setStatus("Pairing expired. Please try again.");
            } catch (Exception exception) {
                setStatus("Pairing failed: " + safeMessage(exception));
                LOGGER_WARN("Spectrum pairing failed: " + safeMessage(exception));
            } finally {
                connecting.set(false);
                pairingCode = "";
            }
        });
    }

    private static void openBrowser(String browserUrl) throws Exception {
        URI uri = URI.create(browserUrl);
        if (Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().browse(uri);
                return;
            } catch (Exception exception) {
                LOGGER_WARN("Desktop browser launch failed; trying the operating-system opener: " + exception.getMessage());
            }
        }

        String os = System.getProperty("os.name", "").toLowerCase();
        ProcessBuilder opener;
        if (os.contains("win")) {
            opener = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", browserUrl);
        } else if (os.contains("mac")) {
            opener = new ProcessBuilder("open", browserUrl);
        } else {
            opener = new ProcessBuilder("xdg-open", browserUrl);
        }
        opener.start();
    }

    void disconnect() {
        disconnectedByUser.set(true);
        setStatus("Disconnecting…");
        EXECUTOR.execute(() -> {
            try {
                WebSocket current = socket;
                if (current != null) current.sendClose(WebSocket.NORMAL_CLOSURE, "Disconnected from Minecraft mod");
                if (!credential.isBlank() && !installationId.isBlank()) {
                    HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create(GAME_MODS_URL + "/disconnect/base-mod/" + installationId))
                            .timeout(Duration.ofSeconds(10))
                            .header("Authorization", "Bearer " + credential)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build();
                    send(request);
                }
            } catch (Exception exception) {
                LOGGER_WARN("Server disconnect request failed: " + safeMessage(exception));
            } finally {
                socket = null;
                credential = "";
                broadcasterId = "";
                installationId = "";
                pairingCode = "";
                saveConfig();
                setStatus("Disconnected");
            }
        });
    }

    private void connectSocket() {
        connectSocket(null);
    }

    private void connectSocket(String suppliedUrl) {
        if (credential.isBlank() || installationId.isBlank() || disconnectedByUser.get()) return;
        try {
            String base = suppliedUrl == null || suppliedUrl.isBlank()
                    ? "wss://spectrum-game-mods.rydrakeandlonk.workers.dev/connect/base-mod/" + installationId
                    : suppliedUrl;
            String sessionId = UUID.randomUUID().toString();
            URI uri = URI.create(base + (base.contains("?") ? "&" : "?") + "session_id=" + sessionId + "&mod_version=" + MOD_VERSION);
            WebSocket connectedSocket = HTTP.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + credential)
                    .buildAsync(uri, new SocketListener())
                    .join();
            socket = connectedSocket;
        } catch (Exception exception) {
            if (!disconnectedByUser.get()) {
                setStatus("Connection lost. Retrying…");
                EXECUTOR.execute(() -> {
                    try { Thread.sleep(5000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                    if (!disconnectedByUser.get()) connectSocket();
                });
            }
            LOGGER_WARN("Spectrum connection failed: " + safeMessage(exception));
        }
    }

    private final class SocketListener implements WebSocket.Listener {
        private final StringBuilder fragments = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            socket = webSocket;
            webSocket.request(1);
            setStatus("Connected to Spectrum");
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            fragments.append(data);
            if (last) {
                String message = fragments.toString();
                fragments.setLength(0);
                try { handleMessage(webSocket, parse(message)); }
                catch (Exception exception) { LOGGER_WARN("Invalid Spectrum message: " + safeMessage(exception)); }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            socket = null;
            if (!disconnectedByUser.get() && !credential.isBlank()) {
                setStatus("Connection lost. Reconnecting…");
                EXECUTOR.execute(() -> {
                    try { Thread.sleep(5000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                    if (!disconnectedByUser.get()) connectSocket();
                });
            }
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            LOGGER_WARN("Spectrum WebSocket error: " + safeMessage(error));
            if (!disconnectedByUser.get()) setStatus("Connection issue. Reconnecting…");
        }
    }

    private void handleMessage(WebSocket webSocket, JsonObject message) {
        String type = string(message, "type");
        if ("session.ready".equals(type)) {
            setStatus("Connected to Spectrum");
            return;
        }
        JsonObject target = message.has("target") && message.get("target").isJsonObject()
                ? message.getAsJsonObject("target") : new JsonObject();
        if (!"instruction".equals(type) ||
                !"minecraft-chat-summons".equals(string(target, "game_id")) ||
                !installationId.equals(string(target, "installation_id")) ||
                !broadcasterId.equals(string(target, "broadcaster_user_id")) ||
                !"minecraft.spawn_mob".equals(string(message, "instruction_type"))) return;

        String instructionId = string(message, "instruction_id");
        if (instructionId.isBlank()) return;
        if (processedInstructionIds.contains(instructionId)) {
            sendAcknowledgement(webSocket, instructionId, "handled", "Duplicate instruction delivery ignored; this redemption was already processed.");
            return;
        }
        if (!inFlightInstructionIds.add(instructionId)) return;
        minecraft.execute(() -> {
            String outcome = "handled";
            String detail;
            try {
                JsonObject payload = message.has("payload") && message.get("payload").isJsonObject()
                        ? message.getAsJsonObject("payload") : new JsonObject();
                JsonObject mob = payload.has("mob") && payload.get("mob").isJsonObject()
                        ? payload.getAsJsonObject("mob") : new JsonObject();
                String entity = string(mob, "entity");
                JsonObject nbt = mob.has("nbt") && mob.get("nbt").isJsonObject()
                        ? mob.getAsJsonObject("nbt") : new JsonObject();
                if (!entity.isBlank()) {
                    detail = ChatSummonsClient.executeSummon(minecraft, entity, nbt);
                } else if (payload.has("test") && payload.get("test").getAsBoolean()) {
                    // Backward-compatible Control Center test spawn; live redemptions must include the shared selection.
                    detail = ChatSummonsClient.executeSummon(minecraft, false);
                } else {
                    detail = null;
                }
                if (detail == null) {
                    outcome = "failed";
                    detail = "No valid centrally selected mob or active player/world was available.";
                } else {
                    processedInstructionIds.add(instructionId);
                    if (processedInstructionIds.size() > 100) processedInstructionIds.remove(processedInstructionIds.iterator().next());
                    saveConfig();
                }
            } catch (Exception exception) {
                outcome = "failed";
                detail = safeMessage(exception);
            } finally {
                inFlightInstructionIds.remove(instructionId);
            }
            sendAcknowledgement(webSocket, instructionId, outcome, detail);
        });
    }

    private void sendAcknowledgement(WebSocket webSocket, String instructionId, String outcome, String detail) {
        JsonObject ack = new JsonObject();
        ack.addProperty("type", "instruction.ack");
        ack.addProperty("protocol_version", 1);
        ack.addProperty("instruction_id", instructionId);
        ack.addProperty("status", outcome);
        ack.addProperty("handler", "spectrum-chat-summons");
        ack.addProperty("handled_at", Instant.now().toString());
        ack.addProperty("message", detail);
        try { webSocket.sendText(ack.toString(), true); }
        catch (Exception exception) { LOGGER_WARN("Could not acknowledge summon instruction: " + safeMessage(exception)); }
    }

    private void loadConfig() {
        try {
            if (Files.exists(CONFIG)) {
                JsonObject config = JsonParser.parseString(Files.readString(CONFIG, StandardCharsets.UTF_8)).getAsJsonObject();
                installationId = string(config, "installation_id");
                credential = string(config, "credential");
                broadcasterId = string(config, "broadcaster_user_id");
                if (config.has("processed_instruction_ids") && config.get("processed_instruction_ids").isJsonArray()) {
                    for (var item : config.getAsJsonArray("processed_instruction_ids")) {
                        if (item.isJsonPrimitive()) processedInstructionIds.add(item.getAsString());
                    }
                }
            }
        } catch (Exception exception) {
            LOGGER_WARN("Could not read connection config: " + safeMessage(exception));
            credential = "";
            installationId = "";
        }
    }

    private void saveConfig() {
        try {
            Files.createDirectories(CONFIG.getParent());
            JsonObject config = new JsonObject();
            if (!installationId.isBlank()) config.addProperty("installation_id", installationId);
            if (!credential.isBlank()) config.addProperty("credential", credential);
            if (!broadcasterId.isBlank()) config.addProperty("broadcaster_user_id", broadcasterId);
            JsonArray processed = new JsonArray();
            processedInstructionIds.stream().limit(100).forEach(id -> processed.add(id));
            config.add("processed_instruction_ids", processed);
            Files.writeString(CONFIG, config.toString(), StandardCharsets.UTF_8);
        } catch (Exception exception) {
            LOGGER_WARN("Could not save connection config: " + safeMessage(exception));
        }
    }

    private static JsonObject post(String url, JsonObject body) throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder().uri(URI.create(url))
                .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build());
        JsonObject payload = parse(response.body());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException(string(payload, "error", "Spectrum request failed (" + response.statusCode() + ")."));
        }
        return payload;
    }

    private static HttpResponse<String> send(HttpRequest request) throws Exception {
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static JsonObject parse(String value) {
        return JsonParser.parseString(value == null || value.isBlank() ? "{}" : value).getAsJsonObject();
    }

    private static String string(JsonObject object, String key) { return string(object, key, ""); }
    private static String string(JsonObject object, String key, String fallback) {
        return object != null && object.has(key) && !object.get(key).isJsonNull()
                ? object.get(key).getAsString() : fallback;
    }

    private void setStatus(String next) {
        status = next;
        minecraft.execute(() -> statusListener.accept(next));
    }

    private static String safeMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        return String.valueOf(current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage());
    }

    private static void LOGGER_WARN(String message) {
        ChatSummonsClient.LOGGER.warn(message);
    }
}
