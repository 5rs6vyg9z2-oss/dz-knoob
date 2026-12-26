package pessoal.spotify;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

final class SpotifyApi {
    static final class DeviceUnavailable extends IllegalStateException {
        DeviceUnavailable() {
            super("O Spotify local está aberto, mas ainda não apareceu na API.");
        }
    }

    boolean controlAvailable() throws Exception {
        return availableDevice() != null;
    }

    static final String REDIRECT = "http://127.0.0.1:8888/callback";
    private final Path config;
    private final Properties settings = new Properties();
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final URI base, tokenEndpoint;
    private volatile String access = "", refreshToken = "";
    private final java.util.concurrent.atomic.AtomicLong authEpoch =
            new java.util.concurrent.atomic.AtomicLong();
    private volatile long expires, retryAfter;
    private final Object backgroundLock = new Object(), rateLock = new Object();
    private final java.util.concurrent.atomic.AtomicLong stateRevision =
            new java.util.concurrent.atomic.AtomicLong();

    private record Snapshot(JsonObject player, long observedAt, long revision, long account) {}

    private volatile Snapshot backgroundSnapshot;
    private volatile boolean panelVisible;
    private final ThreadLocal<Long> backgroundReadAt = ThreadLocal.withInitial(System::nanoTime);

    static int pollingSeconds(boolean visible, boolean playing) {
        return !playing ? 30 : visible ? 5 : 10;
    }

    void panelVisible(boolean visible) {
        panelVisible = visible;
    }

    private boolean backgroundDue(Snapshot snapshot) {
        return snapshot == null
                || snapshot.revision() != stateRevision.get()
                || snapshot.account() != authEpoch.get()
                || System.nanoTime() - snapshot.observedAt()
                        >= TimeUnit.SECONDS.toNanos(
                                pollingSeconds(
                                        panelVisible,
                                        snapshot.player() != null
                                                && flag(snapshot.player(), "is_playing")));
    }

    void observeDevice() throws Exception {
        if (!backgroundAllowed()) {
            return;
        }
        synchronized (backgroundLock) {
            if (backgroundDue(backgroundSnapshot)) {
                rawPlayback();
            }
        }
    }

    private volatile long commandUntil;

    long rateLimitSeconds() {
        return Math.max(0, (retryAfter - System.currentTimeMillis() + 999) / 1000);
    }

    boolean backgroundAllowed() {
        return rateLimitSeconds() == 0 && System.nanoTime() >= commandUntil;
    }

    private void invalidateBackground() {
        stateRevision.incrementAndGet();
        backgroundSnapshot = null;
    }

    private ApiError rateLimited() {
        return new ApiError(
                429,
                "Spotify limitou os pedidos. Aguarde "
                        + Math.max(1, rateLimitSeconds())
                        + " segundos; a atualização será retomada automaticamente.");
    }

    private final Object tokenLock = new Object(),
            volumeLock = new Object(),
            playbackLock = new Object();
    private JsonObject volumeDevice;
    private long volumeDeviceUntil;
    private Integer pendingVolume;
    private JsonObject recentPlayback;
    private long recentPlaybackUntil;
    private final PlaybackMemory memory;
    private final RequestMetrics metrics;

    RequestMetrics metrics() {
        return metrics;
    }

    private Main.Action launcher = SpotifyClient::open;
    private java.util.function.Consumer<String> feedback = text -> {};
    private volatile java.util.function.Consumer<Device> deviceObserver = device -> {};

    void deviceObserver(java.util.function.Consumer<Device> observer) {
        deviceObserver = observer;
    }

    private Runnable queueUnavailable = () -> {};
    private final Object launchLock = new Object();
    private long lastLaunch;
    private boolean checkLocalProcess = true;

    static final class ApiError extends IllegalStateException {
        final int status;
        final boolean playbackRestriction;

        ApiError(int status, String message) {
            this(status, message, false);
        }

        ApiError(int status, String message, boolean restriction) {
            super(message);
            this.status = status;
            this.playbackRestriction = restriction;
        }
    }

    void launcher(Main.Action value) {
        launcher = value;
        checkLocalProcess = false;
    }

    void feedback(java.util.function.Consumer<String> value) {
        feedback = value;
    }

    void queueUnavailable(Runnable value) {
        queueUnavailable = value;
    }

    String recoveryPlaylist() {
        return settings.getProperty("recovery_playlist", "");
    }

    boolean playlistScope() {
        return java.util.Arrays.asList(settings.getProperty("granted_scopes", "").split(" "))
                .contains("playlist-read-private");
    }

    record Playlist(String name, String owner, String uri, String image) {
        Playlist(String name, String owner, String uri) {
            this(name, owner, uri, "");
        }
    }

    Playlist searchLofi() throws Exception {
        ControlMode.remoteAllowed();
        JsonObject result =
                HttpJson.object(
                        request("GET", "search?q=lo-fi&type=playlist&limit=5", true).body());
        return lofiResult(result);
    }

    static Playlist lofiResult(JsonObject result) {
        JsonObject playlists = object(result, "playlists");
        if (playlists == null || !playlists.has("items") || !playlists.get("items").isJsonArray()) {
            throw new IllegalStateException("O Spotify não retornou playlists para lo-fi.");
        }
        JsonArray items = playlists.getAsJsonArray("items");
        if (items.size() > 5) {
            throw new IllegalStateException("Resultado de pesquisa inválido.");
        }
        for (JsonElement item : items) {
            if (!item.isJsonObject()) {
                continue;
            }
            JsonObject playlist = item.getAsJsonObject();
            String uri = text(playlist, "uri", "");
            if (uri.matches("spotify:playlist:[A-Za-z0-9]{22}")) {
                return new Playlist(playlistLabel(text(playlist, "name", "Lo-fi")), "", uri);
            }
        }
        throw new IllegalStateException(
                "Nenhuma playlist lo-fi disponível. Abra a pesquisa no Spotify.");
    }

    record PlaylistPage(java.util.List<Playlist> items, Integer nextOffset) {}

    PlaylistPage playlists(int offset) throws Exception {
        ControlMode.remoteAllowed();
        if (offset < 0 || offset > 100000) {
            throw new IllegalArgumentException("Página de playlists inválida.");
        }
        JsonObject page =
                HttpJson.object(
                        request("GET", "me/playlists?limit=50&offset=" + offset, true).body());
        JsonArray items =
                page.has("items") && page.get("items").isJsonArray()
                        ? page.getAsJsonArray("items")
                        : null;
        if (items == null || items.size() > 50) {
            throw new IllegalStateException("Spotify retornou uma lista de playlists inválida.");
        }
        java.util.List<Playlist> result = new ArrayList<>();
        for (JsonElement item : items) {
            if (!item.isJsonObject()) {
                continue;
            }
            JsonObject entry = item.getAsJsonObject();
            String uri = text(entry, "uri", "");
            if (!uri.matches("spotify:playlist:[A-Za-z0-9]{22}")) {
                continue;
            }
            JsonObject owner = object(entry, "owner");
            String name = playlistLabel(text(entry, "name", "Playlist Spotify"));
            result.add(
                    new Playlist(
                            name.isBlank() ? "Playlist Spotify" : name,
                            owner == null ? "" : playlistLabel(text(owner, "display_name", "")),
                            uri,
                            playlistImage(entry)));
        }
        boolean more = page.has("next") && !page.get("next").isJsonNull();
        return new PlaylistPage(
                java.util.List.copyOf(result),
                more && offset < 100000 ? Math.min(100000, offset + 50) : null);
    }

    static String playlistImage(JsonObject playlist) {
        JsonArray images =
                playlist.has("images") && playlist.get("images").isJsonArray()
                        ? playlist.getAsJsonArray("images")
                        : null;
        if (images == null || images.size() > 20) {
            return "";
        }
        String chosen = "";
        int best = Integer.MAX_VALUE;
        for (JsonElement item : images) {
            if (!item.isJsonObject()) {
                continue;
            }
            JsonObject image = item.getAsJsonObject();
            String url = text(image, "url", "");
            try {
                if (!MediaImages.allowed(URI.create(url))) {
                    continue;
                }
            } catch (IllegalArgumentException ex) {
                continue;
            }
            int width = 0;
            try {
                width =
                        image.has("width") && !image.get("width").isJsonNull()
                                ? image.get("width").getAsInt()
                                : 0;
            } catch (RuntimeException ignored) {
            }
            int distance = width <= 0 ? 10000 : Math.abs(width - 300);
            if (distance < best) {
                best = distance;
                chosen = url;
            }
        }
        return chosen;
    }

    private static String playlistLabel(String value) {
        String label = value.replaceAll("[\\p{Cntrl}]", "");
        return label.substring(0, Math.min(label.length(), 140));
    }

    static String playlistUri(String input) {
        String value = input.strip();
        if (value.matches("spotify:playlist:[A-Za-z0-9]{22}")) {
            return value;
        }
        try {
            URI uri = URI.create(value);
            if (value.length() <= 2048
                    && "https".equalsIgnoreCase(uri.getScheme())
                    && "open.spotify.com".equalsIgnoreCase(uri.getHost())
                    && uri.getUserInfo() == null
                    && uri.getPort() == -1
                    && uri.getFragment() == null
                    && uri.getPath().matches("/(intl-[a-zA-Z]{2}/)?playlist/[A-Za-z0-9]{22}")) {
                return "spotify:playlist:"
                        + uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1);
            }
        } catch (IllegalArgumentException ignored) {
        }
        throw new IllegalArgumentException(
                "Cole o link de uma playlist do Spotify: Compartilhar → Copiar link da playlist.");
    }

    void startPlaylist(String input) throws Exception {
        String uri = playlistUri(input);
        ControlMode.remoteAllowed();
        long epoch = authEpoch.get();
        synchronized (playbackLock) {
            if (clientClosed()) {
                launchClient(true);
            }
            JsonObject device = ensureDevice();
            JsonObject body = new JsonObject();
            body.addProperty("context_uri", uri);
            request(
                    "PUT",
                    "me/player/play?device_id=" + encode(device.get("id").getAsString()),
                    true,
                    body);
            recentPlayback = null;
            synchronized (tokenLock) {
                if (epoch != authEpoch.get()) {
                    throw new IllegalStateException("A conta foi desconectada.");
                }
                settings.setProperty("recovery_playlist", uri);
                save();
            }
        }
    }

    SpotifyApi(Path config) throws Exception {
        this(
                config,
                URI.create("https://api.spotify.com/v1/"),
                URI.create("https://accounts.spotify.com/api/token"));
    }

    SpotifyApi(Path config, URI base, URI tokenEndpoint) throws Exception {
        this.config = config;
        this.base = base;
        this.tokenEndpoint = tokenEndpoint;
        metrics = new RequestMetrics(config.resolveSibling("request-metrics.properties"));
        retryAfter = metrics.retryDeadlineMillis();
        memory = new PlaybackMemory(config.resolveSibling("playback.properties"));
        if (Files.exists(config)) {
            try (var in = new java.io.ByteArrayInputStream(SecureFiles.read(config, 65536))) {
                settings.load(in);
            }
        }
        String legacy = settings.getProperty("refresh_token", "");
        Path secret = secretFile();
        if (Files.exists(secret)) {
            refreshToken = new String(SecureFiles.unprotect(secret, 8192), StandardCharsets.UTF_8);
        } else {
            refreshToken = legacy;
        }
        settings.remove("refresh_token");
        if (!legacy.isBlank()) {
            save();
        }
    }

    boolean connected() {
        return !refreshToken.isBlank();
    }

    boolean playbackAuthorized() {
        if (!connected() || Boolean.parseBoolean(settings.getProperty("profile_only", "false"))) {
            return false;
        }
        String scope = settings.getProperty("granted_scopes", "");
        return scope.isBlank()
                || java.util.Arrays.asList(scope.split(" "))
                        .containsAll(
                                java.util.List.of(
                                        "user-read-playback-state", "user-modify-playback-state"));
    }

    void connectSaved() throws Exception {
        refresh(false);
    }

    void disconnect() throws Exception {
        invalidateBackground();
        synchronized (tokenLock) {
            authEpoch.incrementAndGet();
            refreshToken = "";
            access = "";
            expires = 0;
            settings.remove("recovery_playlist");
            save();
        }
        synchronized (volumeLock) {
            volumeDevice = null;
            volumeDeviceUntil = 0;
            pendingVolume = null;
        }
        synchronized (playbackLock) {
            recentPlayback = null;
            recentPlaybackUntil = 0;
            memory.clear();
        }
    }

    String clientId() {
        return SpotifyAuthorization.clientId(settings.getProperty("client_id", ""));
    }

    private java.util.function.Consumer<String> authorizationLink = url -> {};

    void authorizationLink(java.util.function.Consumer<String> listener) {
        authorizationLink = listener;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private Path secretFile() {
        return config.resolveSibling(config.getFileName() + ".secrets");
    }

    private synchronized void save() throws Exception {
        if (refreshToken.isBlank()) {
            Files.deleteIfExists(secretFile());
        } else {
            SecureFiles.protect(secretFile(), refreshToken.getBytes(StandardCharsets.UTF_8));
        }
        Properties publicSettings = new Properties();
        publicSettings.putAll(settings);
        publicSettings.remove("refresh_token");
        try (var out = new java.io.ByteArrayOutputStream()) {
            publicSettings.store(out, "Spotify pessoal - preferencias sem credenciais");
            SecureFiles.write(config, out.toByteArray());
        }
    }

    void login(String clientId) throws Exception {
        login(clientId, false);
    }

    void loginProfile(String clientId) throws Exception {
        login(clientId, true);
    }

    private void login(String clientId, boolean profileOnly) throws Exception {
        long epoch = authEpoch.get();
        OAuthCallback.limits();
        if (!clientId.matches("[a-fA-F0-9]{32}")) {
            throw new IllegalArgumentException("Client ID deve conter 32 caracteres hexadecimais.");
        }
        byte[] random = new byte[32];
        SecureRandom secure = new SecureRandom();
        secure.nextBytes(random);
        String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        String challenge =
                Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(
                                MessageDigest.getInstance("SHA-256")
                                        .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        secure.nextBytes(random);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        OAuthCallback callback = new OAuthCallback(state);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8888), 16);
        server.createContext("/callback", callback);
        server.start();
        try {
            String url =
                    "https://accounts.spotify.com/authorize?response_type=code&client_id="
                            + encode(clientId)
                            + "&redirect_uri="
                            + encode(REDIRECT)
                            + "&scope="
                            + encode(
                                    profileOnly
                                            ? "user-read-private"
                                            : "user-read-playback-state user-modify-playback-state user-read-private user-read-recently-played playlist-read-private playlist-read-collaborative")
                            + "&show_dialog=true&code_challenge_method=S256&code_challenge="
                            + challenge
                            + "&state="
                            + state;
            authorizationLink.accept(url);
            try {
                SpotifyAuthorization.open(URI.create(url));
            } catch (Exception browserUnavailable) {
                // O link permanece disponível enquanto o callback aguarda o consentimento.
                feedback.accept("Use Abrir navegador ou Copiar link para continuar sua entrada.");
            }
            String authorizationCode = callback.code.get(5, TimeUnit.MINUTES);
            JsonObject tokens =
                    token(
                            "grant_type=authorization_code&client_id="
                                    + encode(clientId)
                                    + "&code="
                                    + encode(authorizationCode)
                                    + "&redirect_uri="
                                    + encode(REDIRECT)
                                    + "&code_verifier="
                                    + encode(verifier));
            if (!tokens.has("refresh_token")) {
                throw new IllegalStateException("Spotify não retornou autorização persistente.");
            }
            synchronized (tokenLock) {
                if (epoch != authEpoch.get()) {
                    throw new IllegalStateException(
                            "A autorização foi cancelada ao sair da conta.");
                }
                authEpoch.incrementAndGet();
                invalidateBackground();
                settings.setProperty("client_id", clientId);
                settings.setProperty("profile_only", Boolean.toString(profileOnly));
                accept(tokens);
                save();
            }
        } finally {
            server.stop(0);
            authorizationLink.accept("");
        }
    }

    private JsonObject token(String form) throws Exception {
        var response =
                http.send(
                        HttpRequest.newBuilder(tokenEndpoint)
                                .timeout(Duration.ofSeconds(15))
                                .header("Content-Type", "application/x-www-form-urlencoded")
                                .POST(HttpRequest.BodyPublishers.ofString(form))
                                .build(),
                        HttpJson.body(1_048_576));
        if (response.statusCode() != 200) {
            throw new IllegalStateException(
                    "Login Spotify falhou (HTTP "
                            + response.statusCode()
                            + "). Refaça a conexão no menu.");
        }
        return HttpJson.object(response.body());
    }

    private void accept(JsonObject tokens) {
        OAuthTokens value = OAuthTokens.read(tokens);
        if (tokens.has("scope") && !tokens.get("scope").isJsonNull()) {
            String scope = tokens.get("scope").getAsString();
            if (scope.length() > 4096 || !scope.matches("[a-z -]*")) {
                throw new IllegalStateException("Escopos inválidos retornados pelo Spotify.");
            }
            settings.setProperty("granted_scopes", scope.strip());
        }
        access = value.access();
        expires = System.currentTimeMillis() + value.seconds() * 1000 - 30_000;
        if (value.refresh() != null) {
            refreshToken = value.refresh();
        }
    }

    private void refresh(boolean force) throws Exception {
        synchronized (tokenLock) {
            if (!force && !access.isEmpty() && System.currentTimeMillis() < expires) {
                return;
            }
            if (!connected()) {
                throw new IllegalStateException("Use Conectar Spotify no menu da bandeja.");
            }
            accept(
                    token(
                            "grant_type=refresh_token&refresh_token="
                                    + encode(refreshToken)
                                    + "&client_id="
                                    + encode(clientId())));
            save();
        }
    }

    private HttpResponse<String> request(String method, String path, boolean retry)
            throws Exception {
        return request(method, path, retry, null);
    }

    private static long retryDelay(HttpResponse<String> response) {
        if (response.statusCode() != 429) {
            return 0;
        }
        return response.headers()
                .firstValue("Retry-After")
                .map(
                        value -> {
                            try {
                                return Math.max(1, Math.min(604800, Long.parseLong(value)));
                            } catch (NumberFormatException invalidHeader) {
                                return 5L;
                            }
                        })
                .orElse(5L);
    }

    private static String quotaReason(HttpResponse<String> response) {
        if (response.statusCode() != 429) {
            return "UNKNOWN";
        }
        try {
            JsonObject error = object(HttpJson.object(response.body()), "error");
            return error == null ? "UNKNOWN" : text(error, "reason", "UNKNOWN");
        } catch (RuntimeException invalidResponse) {
            // O diagnóstico não deve impedir o cumprimento do Retry-After.
            return "UNKNOWN";
        }
    }

    private HttpResponse<String> request(String method, String path, boolean retry, JsonObject body)
            throws Exception {
        if (ControlMode.local() && !path.equals("me")) {
            ControlMode.remoteAllowed();
        }
        long epoch = authEpoch.get();
        if (!method.equals("GET")) {
            commandUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            invalidateBackground();
        }
        if (System.currentTimeMillis() < retryAfter) {
            throw rateLimited();
        }
        if (access.isEmpty() || System.currentTimeMillis() >= expires) {
            refresh(false);
        }
        RequestMetrics.Attempt attempt = metrics.begin();
        var response =
                http.send(
                        HttpRequest.newBuilder(base.resolve(path))
                                .timeout(Duration.ofSeconds(10))
                                .header("Authorization", "Bearer " + access)
                                .header("Content-Type", "application/json")
                                .method(
                                        method,
                                        body == null
                                                ? HttpRequest.BodyPublishers.noBody()
                                                : HttpRequest.BodyPublishers.ofString(
                                                        body.toString()))
                                .build(),
                        HttpJson.body(1_048_576));
        long retrySeconds = retryDelay(response);
        String limitReason = quotaReason(response);
        metrics.end(attempt, response.statusCode(), limitReason, retrySeconds);
        if (epoch != authEpoch.get()) {
            throw new IllegalStateException("A conta foi desconectada durante o pedido.");
        }
        int status = response.statusCode();
        if (status == 401 && retry) {
            refresh(true);
            return request(method, path, false, body);
        }
        if (status == 429) {
            long seconds = retrySeconds;
            synchronized (rateLock) {
                retryAfter =
                        Math.max(
                                retryAfter,
                                System.currentTimeMillis()
                                        + Math.max(1, Math.min(604800, seconds)) * 1000);
            }
            throw rateLimited();
        }
        if (!method.equals("GET")) {
            invalidateBackground();
            commandUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        }
        if (status == 403 && response.body().contains("Restriction violated")) {
            throw new ApiError(
                    status,
                    "O Spotify está aberto, mas não conseguiu retomar a reprodução (403). Pode não haver uma lista de reprodução ativa. Escolha uma playlist para iniciar.",
                    true);
        }
        if (status == 403) {
            throw new ApiError(
                    status,
                    path.equals("me")
                            ? "Spotify negou acesso ao perfil (403). O proprietário precisa cadastrar o e-mail desta conta em Spotify Developer Dashboard → aplicativo → Users Management. Liberar o site não libera o Spotify. Confira também o Premium exigido pelo modo de desenvolvimento."
                            : "Spotify negou este controle (403). Confira Premium, permissões de reprodução e o cadastro do e-mail em Spotify Developer Dashboard → aplicativo → Users Management. Depois, reautorize a conta em Sua conta. Acesso público ao site não concede permissão na API.");
        }
        if (status == 404) {
            throw new ApiError(status, "Spotify ainda não disponibilizou a sessão de reprodução.");
        }
        if (status < 200 || status >= 300) {
            throw new ApiError(status, "Spotify respondeu HTTP " + status + ".");
        }
        return response;
    }

    private JsonObject playback() throws Exception {
        return playback(false);
    }

    private JsonObject playback(boolean allowCache) throws Exception {
        if (allowCache && recentPlayback != null && System.nanoTime() < recentPlaybackUntil) {
            return recentPlayback;
        }
        JsonObject player = readPlayback();
        recentPlayback = player;
        recentPlaybackUntil = System.nanoTime() + 1_000_000_000L;
        return player;
    }

    private JsonObject readPlayback() throws Exception {
        JsonObject player = rawPlayback();
        if (player == null) {
            return null;
        }
        JsonObject device =
                player.has("device") && player.get("device").isJsonObject()
                        ? player.getAsJsonObject("device")
                        : null;
        if (!matches(device)) {
            return null;
        }
        if (!remoteTarget()) {
            memory.remember(player);
        }
        return player;
    }

    private JsonObject rawPlayback() throws Exception {
        long revision = stateRevision.get(), account = authEpoch.get();
        var response = request("GET", "me/player", true);
        JsonObject player =
                response.statusCode() == 204 || response.body().isBlank()
                        ? null
                        : HttpJson.object(response.body());
        if (revision == stateRevision.get() && account == authEpoch.get()) {
            backgroundSnapshot =
                    new Snapshot(
                            player == null ? null : player.deepCopy(),
                            System.nanoTime(),
                            revision,
                            account);
            deviceObserver.accept(playbackDevice(player));
        }
        return player;
    }

    private JsonObject backgroundPlayback() throws Exception {
        synchronized (backgroundLock) {
            Snapshot snapshot = backgroundSnapshot;
            if (backgroundDue(snapshot)) {
                rawPlayback();
                snapshot = backgroundSnapshot;
            }
            if (snapshot == null
                    || snapshot.revision() != stateRevision.get()
                    || snapshot.account() != authEpoch.get()) {
                throw new IllegalStateException("A reprodução mudou durante a atualização.");
            }
            backgroundReadAt.set(snapshot.observedAt());
            return snapshot.player() == null ? null : snapshot.player().deepCopy();
        }
    }

    private boolean matches(JsonObject device) {
        if (device == null || !device.has("id") || device.get("id").isJsonNull()) {
            return false;
        }
        String selected = settings.getProperty("target_name", "");
        if (!selected.isBlank()) {
            String id = settings.getProperty("target_id", "");
            return id.isBlank()
                    ? selected.equalsIgnoreCase(text(device, "name", ""))
                            && settings.getProperty("target_type", "")
                                    .equalsIgnoreCase(text(device, "type", ""))
                    : id.equals(text(device, "id", ""));
        }
        return device != null
                && device.has("id")
                && !device.get("id").isJsonNull()
                && device.has("type")
                && device.get("type").getAsString().equalsIgnoreCase("Computer")
                && (deviceName().isBlank()
                        || deviceName().equalsIgnoreCase(device.get("name").getAsString()));
    }

    private JsonObject availableDevice() throws Exception {
        JsonObject result =
                JsonParser.parseString(request("GET", "me/player/devices", true).body())
                        .getAsJsonObject();
        java.util.List<JsonObject> sameName = new ArrayList<>();
        for (JsonElement element : result.getAsJsonArray("devices")) {
            JsonObject device = element.getAsJsonObject();
            if (matches(device)) {
                return device;
            }
            if (settings.getProperty("target_name", "").equalsIgnoreCase(text(device, "name", ""))
                    && settings.getProperty("target_type", "")
                            .equalsIgnoreCase(text(device, "type", ""))) {
                sameName.add(device);
            }
        }
        if (sameName.size() == 1) {
            JsonObject found = sameName.get(0);
            String id = text(found, "id", "");
            if (!id.isBlank()) {
                settings.setProperty("target_id", id);
                return found;
            }
        }
        return null;
    }

    private void launchClient() throws Exception {
        launchClient(false);
    }

    private void launchClient(boolean force) throws Exception {
        synchronized (launchLock) {
            if (force
                    || System.nanoTime() - lastLaunch > TimeUnit.SECONDS.toNanos(20)
                    || lastLaunch == 0) {
                feedback.accept("Abrindo Spotify e aguardando este computador…");
                launcher.run();
                lastLaunch = System.nanoTime();
            }
        }
    }

    private boolean clientClosed() {
        if (remoteTarget() || !checkLocalProcess || !base.getHost().equals("api.spotify.com")) {
            return false;
        }
        return !SpotifyClient.hasWindow();
    }

    private JsonObject ensureDevice() throws Exception {
        if (clientClosed()) {
            launchClient();
        }
        JsonObject device = availableDevice();
        if (device != null) {
            return device;
        }
        if (remoteTarget()) {
            throw new IllegalStateException(
                    "O dispositivo "
                            + targetName()
                            + " não está disponível. Abra o Spotify nele e atualize Dispositivos.");
        }
        if (checkLocalProcess
                && base.getHost().equals("api.spotify.com")
                && SpotifyClient.hasWindow()
                && LocalPlayers.list().stream().anyMatch(PlayerRouting::spotify)) {
            throw new DeviceUnavailable();
        }
        launchClient();
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
        do {
            Thread.sleep(500);
            device = availableDevice();
            if (device != null) {
                return device;
            }
        } while (System.nanoTime() < until);
        throw new IllegalStateException(
                "O Spotify abriu, mas este computador ainda não apareceu. Confira o login no Spotify e o nome do dispositivo configurado.");
    }

    private volatile long memoryObservedAt;

    void rememberPlayback() throws Exception {
        if (connected()) {
            JsonObject player = backgroundPlayback();
            long observed = backgroundReadAt.get();
            if (player != null
                    && observed != memoryObservedAt
                    && !remoteTarget()
                    && matches(object(player, "device"))) {
                memory.remember(player);
                memoryObservedAt = observed;
            }
        }
    }

    void deviceName(String name) throws Exception {
        invalidateBackground();
        settings.setProperty("device_name", name.strip());
        settings.remove("target_name");
        settings.remove("target_type");
        settings.remove("target_id");
        synchronized (volumeLock) {
            volumeDevice = null;
        }
        synchronized (playbackLock) {
            recentPlayback = null;
        }
        save();
    }

    String deviceName() {
        return settings.getProperty(
                "device_name",
                System.getenv("COMPUTERNAME") == null ? "" : System.getenv("COMPUTERNAME"));
    }

    String targetName() {
        return settings.getProperty("target_name", deviceName());
    }

    boolean remoteTarget() {
        String selected = settings.getProperty("target_name", "");
        return !selected.isBlank()
                && (!settings.getProperty("target_type", "").equalsIgnoreCase("Computer")
                        || !selected.equalsIgnoreCase(deviceName()));
    }

    record Device(
            String id,
            String name,
            String type,
            boolean active,
            boolean restricted,
            boolean volumeSupported,
            Integer volume) {}

    private static Device playbackDevice(JsonObject state) {
        if (state == null) {
            return null;
        }
        JsonObject d = object(state, "device");
        if (d == null) {
            return null;
        }
        String id = text(d, "id", "");
        if (id.isBlank()) {
            return null;
        }
        return new Device(
                id,
                text(d, "name", "Dispositivo Spotify"),
                text(d, "type", "Unknown"),
                true,
                flag(d, "is_restricted"),
                flag(d, "supports_volume"),
                number(d, "volume_percent"));
    }

    Device activePlayingDevice() throws Exception {
        ControlMode.remoteAllowed();
        JsonObject state = rawPlayback();
        if (state == null || !flag(state, "is_playing")) {
            return null;
        }
        JsonObject d = object(state, "device");
        if (d == null) {
            return null;
        }
        String id = text(d, "id", "");
        if (id.isBlank()) {
            return null;
        }
        return new Device(
                id,
                text(d, "name", "Dispositivo Spotify"),
                text(d, "type", "Unknown"),
                true,
                flag(d, "is_restricted"),
                flag(d, "supports_volume"),
                number(d, "volume_percent"));
    }

    java.util.List<Device> devices() throws Exception {
        ControlMode.remoteAllowed();
        JsonObject result =
                JsonParser.parseString(request("GET", "me/player/devices", true).body())
                        .getAsJsonObject();
        java.util.List<Device> devices = new ArrayList<>();
        JsonArray entries = result.getAsJsonArray("devices");
        if (entries == null) {
            return devices;
        }
        for (JsonElement entry : entries) {
            JsonObject d = entry.getAsJsonObject();
            String id = text(d, "id", "");
            if (id.isBlank()) {
                continue;
            }
            devices.add(
                    new Device(
                            id,
                            text(d, "name", "Dispositivo Spotify"),
                            text(d, "type", "Unknown"),
                            flag(d, "is_active"),
                            flag(d, "is_restricted"),
                            flag(d, "supports_volume"),
                            number(d, "volume_percent")));
        }
        return devices;
    }

    void selectDevice(Device device) throws Exception {
        invalidateBackground();
        ControlMode.remoteAllowed();
        synchronized (playbackLock) {
            synchronized (volumeLock) {
                if (device.restricted()) {
                    throw new IllegalStateException(
                            "O Spotify não permite controlar este dispositivo.");
                }
                settings.setProperty("target_name", device.name());
                settings.setProperty("target_type", device.type());
                settings.setProperty("target_id", device.id());
                volumeDevice = null;
                recentPlayback = null;
                pendingVolume = null;
                save();
            }
        }
    }

    void useComputer() throws Exception {
        invalidateBackground();
        synchronized (playbackLock) {
            synchronized (volumeLock) {
                settings.remove("target_name");
                settings.remove("target_type");
                settings.remove("target_id");
                volumeDevice = null;
                recentPlayback = null;
                pendingVolume = null;
                save();
            }
        }
    }

    void transfer(Device device) throws Exception {
        ControlMode.remoteAllowed();
        synchronized (playbackLock) {
            if (device.restricted()) {
                throw new IllegalStateException(
                        "O Spotify não permite controlar este dispositivo.");
            }
            JsonObject body = new JsonObject();
            JsonArray ids = new JsonArray();
            ids.add(device.id());
            body.add("device_ids", ids);
            body.addProperty("play", true);
            request("PUT", "me/player", true, body);
            selectDevice(device);
        }
    }

    record NowPlaying(
            String title,
            String artist,
            String imageUrl,
            String url,
            String device,
            boolean playing,
            int progress,
            int duration,
            Integer volume,
            boolean volumeSupported,
            long observedNanos) {}

    NowPlaying nowPlaying() throws Exception {
        JsonObject player = backgroundPlayback();
        if (player == null) {
            return null;
        }
        JsonObject item = object(player, "item"), device = object(player, "device");
        if (item == null) {
            return null;
        }
        StringJoiner names = new StringJoiner(", ");
        JsonArray artists =
                item.has("artists") && item.get("artists").isJsonArray()
                        ? item.getAsJsonArray("artists")
                        : null;
        if (artists != null) {
            for (JsonElement artist : artists) {
                names.add(text(artist.getAsJsonObject(), "name", ""));
            }
        }
        JsonObject album = object(item, "album"), show = object(item, "show");
        if (artists == null && show != null) {
            names.add(text(show, "publisher", text(show, "name", "Spotify")));
        }
        JsonObject artwork = album == null ? item : album;
        String image = "";
        JsonArray images =
                artwork.has("images") && artwork.get("images").isJsonArray()
                        ? artwork.getAsJsonArray("images")
                        : null;
        if (images != null && !images.isEmpty()) {
            image = text(images.get(0).getAsJsonObject(), "url", "");
        }
        JsonObject links = object(item, "external_urls");
        Integer position = number(player, "progress_ms"), duration = number(item, "duration_ms");
        return new NowPlaying(
                text(item, "name", "Reprodução Spotify"),
                names.toString(),
                image,
                links == null ? "" : text(links, "spotify", ""),
                device == null ? "Spotify" : text(device, "name", "Spotify"),
                flag(player, "is_playing"),
                position == null ? 0 : position,
                duration == null ? 0 : duration,
                device == null ? null : number(device, "volume_percent"),
                device != null && flag(device, "supports_volume"),
                backgroundReadAt.get());
    }

    private static JsonObject object(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonObject()
                ? object.getAsJsonObject(key)
                : null;
    }

    private static String text(JsonObject object, String key, String fallback) {
        return object.has(key) && !object.get(key).isJsonNull()
                ? object.get(key).getAsString()
                : fallback;
    }

    private static boolean flag(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() && object.get(key).getAsBoolean();
    }

    private static Integer number(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsInt() : null;
    }

    String status() throws Exception {
        synchronized (playbackLock) {
            return readStatus();
        }
    }

    record Profile(String name, String plan, String imageUrl, String url) {}

    Profile profileData() throws Exception {
        JsonObject profile =
                JsonParser.parseString(request("GET", "me", true).body()).getAsJsonObject();
        String name =
                profile.has("display_name") && !profile.get("display_name").isJsonNull()
                        ? profile.get("display_name").getAsString()
                        : "Conta Spotify";
        String plan =
                profile.has("product") && !profile.get("product").isJsonNull()
                        ? profile.get("product").getAsString()
                        : "Não informado pelo Spotify";
        String image = "", url = "";
        JsonArray images =
                profile.has("images") && profile.get("images").isJsonArray()
                        ? profile.getAsJsonArray("images")
                        : null;
        if (images != null && !images.isEmpty()) {
            JsonObject first = images.get(0).getAsJsonObject();
            if (first.has("url") && !first.get("url").isJsonNull()) {
                image = first.get("url").getAsString();
            }
        }
        JsonObject links =
                profile.has("external_urls") && profile.get("external_urls").isJsonObject()
                        ? profile.getAsJsonObject("external_urls")
                        : null;
        if (links != null && links.has("spotify") && !links.get("spotify").isJsonNull()) {
            url = links.get("spotify").getAsString();
        }
        return new Profile(name, plan, image, url);
    }

    String profile() throws Exception {
        Profile profile = profileData();
        return "Nome: "
                + profile.name()
                + "\nPlano: "
                + profile.plan()
                + "\nDispositivo configurado: "
                + deviceName();
    }

    private String readStatus() throws Exception {
        JsonObject player = playback();
        JsonObject device = player == null ? availableDevice() : player.getAsJsonObject("device");
        if (device == null) {
            return remoteTarget()
                    ? "Abra o Spotify em " + targetName() + " para controlar esse aparelho."
                    : "Conta conectada. Um clique abre o Spotify e retoma a reprodução.";
        }
        Integer volume = number(device, "volume_percent");
        return "Conectado: "
                + device.get("name").getAsString()
                + (volume == null ? "" : ", volume " + volume + "%");
    }

    record VolumeStatus(String id, String name, Integer percent, boolean supported) {}

    private java.util.function.BiConsumer<VolumeStatus, Long> volumeFeedback =
            (state, ticket) -> {};

    void volumeFeedback(java.util.function.BiConsumer<VolumeStatus, Long> callback) {
        volumeFeedback = callback;
    }

    VolumeStatus volumeStatus() throws Exception {
        ControlMode.remoteAllowed();
        JsonObject player = backgroundPlayback();
        JsonObject d = player == null ? null : object(player, "device");
        if (!matches(d)) {
            d = availableDevice();
        }
        if (d == null) {
            throw new IllegalStateException("Aparelho Spotify indisponível");
        }
        return new VolumeStatus(
                text(d, "id", ""),
                text(d, "name", "Spotify"),
                number(d, "volume_percent"),
                flag(d, "supports_volume"));
    }

    void setVolume(int value, String expectedId) throws Exception {
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException("Volume inválido");
        }
        ControlMode.remoteAllowed();
        synchronized (volumeLock) {
            JsonObject d = availableDevice();
            if (d == null || !text(d, "id", "").equals(expectedId)) {
                throw new IllegalStateException("O aparelho mudou. Atualize o volume.");
            }
            if (!flag(d, "supports_volume")) {
                throw new IllegalStateException("Aparelho sem controle de volume");
            }
            request(
                    "PUT",
                    "me/player/volume?volume_percent=" + value + "&device_id=" + encode(expectedId),
                    true);
            volumeDevice = null;
            pendingVolume = null;
        }
    }

    void volume(int delta) throws Exception {
        ControlMode.remoteAllowed();
        synchronized (volumeLock) {
            adjustVolume(delta);
        }
    }

    private void adjustVolume(int delta) throws Exception {
        long volumeTicket = AppAccess.ticket();
        // Cache curto mantém passos consecutivos coerentes e evita um GET por passo.
        if (volumeDevice == null || System.nanoTime() >= volumeDeviceUntil) {
            JsonObject player = readPlayback();
            volumeDevice =
                    (player == null ? ensureDevice() : player.getAsJsonObject("device")).deepCopy();
            volumeDeviceUntil = System.nanoTime() + 1_000_000_000L;
        }
        JsonObject device = volumeDevice;
        if (device.has("supports_volume") && !device.get("supports_volume").getAsBoolean()) {
            throw new IllegalStateException(
                    "Este dispositivo não permite ajustar volume pela API.");
        }
        if (!device.has("volume_percent") || device.get("volume_percent").isJsonNull()) {
            throw new IllegalStateException("Spotify não informou o volume.");
        }
        int value =
                Math.max(
                        0,
                        Math.min(
                                100,
                                (pendingVolume == null
                                                ? device.get("volume_percent").getAsInt()
                                                : pendingVolume)
                                        + delta));
        try {
            request(
                    "PUT",
                    "me/player/volume?volume_percent="
                            + value
                            + "&device_id="
                            + encode(device.get("id").getAsString()),
                    true);
            device.addProperty("volume_percent", value);
            pendingVolume = null;
            volumeFeedback.accept(
                    new VolumeStatus(
                            text(device, "id", ""), text(device, "name", "Spotify"), value, true),
                    volumeTicket);
        } catch (ApiError ex) {
            if (ex.status != 404) {
                volumeDevice = null;
                throw ex;
            }
            pendingVolume = value;
            device.addProperty("volume_percent", value);
            feedback.accept("Volume guardado. Será aplicado quando a reprodução for retomada.");
        } catch (Exception ex) {
            volumeDevice = null;
            throw ex;
        }
    }

    void clicks(int count) throws Exception {
        ControlMode.remoteAllowed();
        synchronized (playbackLock) {
            applyClicks(count);
        }
    }

    private void applyClicks(int count) throws Exception {
        if (clientClosed()) {
            recentPlayback = null;
            resumePlayback();
            if (count == 1) {
                return;
            }
        }
        JsonObject player = playback(true);
        if (player == null) {
            resumePlayback();
            if (count == 1) {
                return;
            }
            player = playback(false);
        }
        JsonObject device = player == null ? ensureDevice() : player.getAsJsonObject("device");
        if (count == 1 && !player.get("is_playing").getAsBoolean()) {
            resumePlayback();
            return;
        }
        String id = encode(device.get("id").getAsString());
        String action =
                count == 1
                        ? (player.get("is_playing").getAsBoolean() ? "pause" : "play")
                        : count == 2 ? "next" : "previous";
        try {
            request(count == 1 ? "PUT" : "POST", "me/player/" + action + "?device_id=" + id, true);
            if (count == 1 && player != null) {
                player.addProperty("is_playing", action.equals("play"));
            }
        } catch (ApiError ex) {
            recentPlayback = null;
            if (ex.status != 404) {
                throw ex;
            }
            resumePlayback();
            if (count > 1) {
                request(
                        "POST",
                        "me/player/"
                                + action
                                + "?device_id="
                                + encode(ensureDevice().get("id").getAsString()),
                        true);
            }
        } catch (Exception ex) {
            recentPlayback = null;
            throw ex;
        }
    }

    void resume() throws Exception {
        ControlMode.remoteAllowed();
        synchronized (playbackLock) {
            resumePlayback();
        }
    }

    private void resumePlayback() throws Exception {
        if (clientClosed()) {
            launchClient(true);
            recentPlayback = null;
        }
        JsonObject player = playback(true);
        JsonObject device = player == null ? ensureDevice() : player.getAsJsonObject("device");
        String path = "me/player/play?device_id=" + encode(device.get("id").getAsString());
        try {
            request("PUT", path, true);
        } catch (ApiError ex) {
            if (ex.playbackRestriction) {
                queueUnavailable.run();
                throw ex;
            }
            if (ex.status != 404) {
                throw ex;
            }
            JsonObject restore = remoteTarget() ? null : memory.restore(true);
            if (restore == null) {
                JsonObject history =
                        JsonParser.parseString(
                                        request("GET", "me/player/recently-played?limit=1", true)
                                                .body())
                                .getAsJsonObject();
                JsonArray items = history.getAsJsonArray("items");
                if (items == null || items.isEmpty()) {
                    queueUnavailable.run();
                    throw new IllegalStateException(
                            "O Spotify está aberto, mas não há uma reprodução disponível para retomar. Escolha uma playlist para iniciar.");
                }
                restore = new JsonObject();
                JsonArray uris = new JsonArray();
                uris.add(items.get(0).getAsJsonObject().getAsJsonObject("track").get("uri"));
                restore.add("uris", uris);
            }
            JsonObject transfer = new JsonObject();
            JsonArray ids = new JsonArray();
            ids.add(device.get("id"));
            transfer.add("device_ids", ids);
            transfer.addProperty("play", false);
            request("PUT", "me/player", true, transfer);
            feedback.accept("Restaurando a última música…");
            for (int attempt = 0; ; attempt++) {
                try {
                    request("PUT", path, true, restore);
                    break;
                } catch (ApiError retry) {
                    if (retry.status == 400 && restore.has("context_uri")) {
                        restore = memory.restore(false);
                        continue;
                    }
                    if (retry.status != 404 || attempt >= 8) {
                        if (retry.status == 404) {
                            queueUnavailable.run();
                        }
                        throw retry;
                    }
                    Thread.sleep(500);
                }
            }
        }
        recentPlayback = null;
        if (player != null) {
            player.addProperty("is_playing", true);
            recentPlayback = player;
            recentPlaybackUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        }
        synchronized (volumeLock) {
            if (pendingVolume != null) {
                for (int attempt = 0; ; attempt++) {
                    try {
                        request(
                                "PUT",
                                "me/player/volume?volume_percent="
                                        + pendingVolume
                                        + "&device_id="
                                        + encode(device.get("id").getAsString()),
                                true);
                        pendingVolume = null;
                        volumeDevice = null;
                        break;
                    } catch (ApiError ex) {
                        if (ex.status != 404 || attempt >= 4) {
                            throw ex;
                        }
                        Thread.sleep(500);
                    }
                }
            }
        }
    }
}
