package pessoal.spotify;

import com.sun.net.httpserver.HttpServer;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

/** Ataques apenas contra fixtures locais: não acessa contas ou servidores de terceiros. */
final class SecuritySelfTest {
    private static int checks;

    private interface Probe {
        void run() throws Exception;
    }

    private static void expectFailure(Probe probe) throws Exception {
        try {
            probe.run();
        } catch (Exception expected) {
            checks++;
            return;
        }
        throw new AssertionError("Entrada maliciosa foi aceita");
    }

    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
        checks++;
    }

    static void verify() throws Exception {
        OAuthCallback.limits();
        oauth();
        jsonAndImages();
        tokenSchemas();
        sessionsAndQueues();
        credentials();
        RememberedLogin.verify();
        System.out.println(
                "Segurança: "
                        + checks
                        + " verificações adversariais passaram, mais testes de sessão e revogação.");
    }

    private static void tokenSchemas() throws Exception {
        for (String json :
                List.of(
                        "{}",
                        "{\"access_token\":\"x\",\"expires_in\":-1}",
                        "{\"access_token\":\"x\",\"expires_in\":1.5}",
                        "{\"access_token\":\"x\",\"expires_in\":99999999999999999999}",
                        "{\"access_token\":\"x\\r\\nSecret\",\"expires_in\":3600}",
                        "{\"access_token\":\"x\",\"expires_in\":3600,\"token_type\":\"Other\"}")) {
            expectFailure(() -> OAuthTokens.read(HttpJson.object(json)));
        }
        check(
                OAuthTokens.read(
                                        HttpJson.object(
                                                "{\"access_token\":\"valid-token\",\"expires_in\":3600,\"token_type\":\"Bearer\"}"))
                                .seconds()
                        == 3600,
                "Token válido recusado");
        for (String json :
                List.of(
                        "{}",
                        "{\"sub\":\"u\",\"email_verified\":false,\"email\":\"u@example.com\"}",
                        "{\"sub\":\"u\",\"email_verified\":\"true\",\"email\":\"u@example.com\"}",
                        "{\"sub\":\"\",\"email_verified\":true,\"email\":\"u@example.com\"}",
                        "{\"sub\":\"u\",\"email_verified\":true,\"email\":\"invalid\"}")) {
            expectFailure(() -> GoogleLogin.validatedEmail(HttpJson.object(json)));
        }
        check(
                GoogleLogin.validatedEmail(
                                HttpJson.object(
                                        "{\"sub\":\"fixture-user\",\"email_verified\":true,\"email\":\"u@example.com\"}"))
                        .equals("u@example.com"),
                "Perfil válido recusado");
        System.out.println(
                "Provedores: tokens inválidos, expiração exagerada e perfil Google não verificado bloqueados.");
    }

    private static void oauth() throws Exception {
        String state = "fixture-state-6Hf9aqP4cR";
        OAuthCallback callback = new OAuthCallback(state);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 16);
        server.createContext("/callback", callback);
        server.start();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        try {
            String[] attacks = {
                "/callback",
                "/callback?code=x",
                "/callback?state=wrong&code=x",
                "/callback?state=" + state,
                "/callback?state=" + state + "&code=",
                "/callback?state=" + state + "&code=x&error=denied",
                "/callback?state=" + state + "&state=wrong&code=x",
                "/callback?state=" + state + "&%73tate=" + state + "&code=x",
                "/callback?state=" + state + "&code=x&code=y",
                "/callback?state=" + state + "&code=x%0A",
                "/callback?state=" + state + "&code=" + "x".repeat(5000),
                "/callback/extra?state=" + state + "&code=x"
            };
            for (String path : attacks) {
                var response =
                        http.send(
                                HttpRequest.newBuilder(base.resolve(path))
                                        .timeout(Duration.ofSeconds(3))
                                        .GET()
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                check(response.statusCode() == 400, "Callback aceitou entrada maliciosa");
                check(!callback.code.isDone(), "Entrada maliciosa concluiu OAuth");
            }
            for (String method : List.of("POST", "PUT", "DELETE")) {
                var response =
                        http.send(
                                HttpRequest.newBuilder(
                                                base.resolve(
                                                        "/callback?state=" + state + "&code=x"))
                                        .timeout(Duration.ofSeconds(3))
                                        .method(method, HttpRequest.BodyPublishers.noBody())
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                check(response.statusCode() == 400, "Método errado aceito");
            }
            try (Socket socket = new Socket("127.0.0.1", server.getAddress().getPort())) {
                socket.setSoTimeout(3000);
                socket.getOutputStream()
                        .write(
                                ("GET /callback?state="
                                                + state
                                                + "&code=x HTTP/1.1\r\nHost: attacker.example\r\nConnection: close\r\n\r\n")
                                        .getBytes(StandardCharsets.US_ASCII));
                check(
                        new BufferedReader(new InputStreamReader(socket.getInputStream()))
                                .readLine()
                                .contains("400"),
                        "Host de DNS rebinding aceito");
            }
            check(!callback.code.isDone(), "Host falso concluiu OAuth");
            Random random = new Random(42187);
            for (int i = 0; i < 2500; i++) {
                String raw =
                        "state=wrong-"
                                + random.nextInt()
                                + "&code="
                                + random.nextLong()
                                + "&code="
                                + random.nextLong();
                expectFailure(() -> OAuthCallback.parse(raw));
            }
            for (int i = 0; i < 80; i++) {
                var response =
                        http.send(
                                HttpRequest.newBuilder(
                                                base.resolve(
                                                        "/callback?state=wrong"
                                                                + i
                                                                + "&code=payload"
                                                                + i))
                                        .timeout(Duration.ofSeconds(3))
                                        .GET()
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                check(
                        response.statusCode() == 400 && !callback.code.isDone(),
                        "Fuzzing passou pelo state");
            }
            expectFailure(() -> OAuthCallback.parse("state=%ZZ&code=x"));
            expectFailure(() -> OAuthCallback.parse("state=x&code=" + "a".repeat(9000)));
            HttpRequest valid =
                    HttpRequest.newBuilder(
                                    base.resolve(
                                            "/callback?state="
                                                    + state
                                                    + "&code=valid-fixture-code"))
                            .timeout(Duration.ofSeconds(3))
                            .GET()
                            .build();
            var a = http.sendAsync(valid, HttpResponse.BodyHandlers.ofString());
            var b = http.sendAsync(valid, HttpResponse.BodyHandlers.ofString());
            int first = a.get(4, TimeUnit.SECONDS).statusCode(),
                    second = b.get(4, TimeUnit.SECONDS).statusCode();
            check(
                    first == 200 && second == 409 || first == 409 && second == 200,
                    "Replay simultâneo não foi bloqueado");
            check(callback.code.get().equals("valid-fixture-code"), "Código errado recebido");
            var replay = http.send(valid, HttpResponse.BodyHandlers.ofString());
            check(replay.statusCode() == 409, "Replay sequencial foi aceito");
            check(
                    replay.headers().firstValue("Cache-Control").orElse("").equals("no-store"),
                    "Callback permite cache");
        } finally {
            server.stop(0);
        }
        System.out.println(
                "OAuth local: state, duplicação, codificação, Host, método, tamanho e replay bloqueados.");
    }

    private static void jsonAndImages() throws Exception {
        for (String json :
                List.of(
                        "null",
                        "{x:1}",
                        "{'x':1}",
                        "{\"token\":1,\"token\":2}",
                        "{\"x\":1}{}",
                        "{\"x\":/*comment*/1}")) {
            expectFailure(() -> HttpJson.object(json));
        }
        for (int depth = 65; depth < 265; depth++) {
            String json = "{\"x\":" + "[".repeat(depth) + "0" + "]".repeat(depth) + "}";
            expectFailure(() -> HttpJson.object(json));
        }
        check(
                HttpJson.object("{\"ok\":[1,true,null,\"{literal}\"]}").has("ok"),
                "JSON válido recusado");
        AtomicBoolean canceled = new AtomicBoolean();
        HttpJson.BoundedBody body = new HttpJson.BoundedBody(8);
        body.onSubscribe(
                new Flow.Subscription() {
                    public void request(long count) {}

                    public void cancel() {
                        canceled.set(true);
                    }
                });
        body.onNext(List.of(java.nio.ByteBuffer.wrap(new byte[9])));
        expectFailure(() -> body.getBody().toCompletableFuture().get());
        check(canceled.get(), "Resposta grande não foi cancelada");
        for (String url :
                List.of(
                        "http://i.scdn.co/image/x",
                        "https://localhost/x",
                        "https://127.0.0.1/x",
                        "https://169.254.169.254/x",
                        "file:///C:/Windows/win.ini",
                        "https://i.scdn.co.attacker.example/x",
                        "https://attacker.example/i.scdn.co",
                        "https://user:password@i.scdn.co/image/x",
                        "https://i.scdn.co:8443/image/x",
                        "https://i.scdn.co/image/x#fragment")) {
            check(!MediaImages.allowed(URI.create(url)), "Imagem aceita fora do domínio confiável");
        }
        check(
                MediaImages.allowed(URI.create("https://i.scdn.co/image/fixture")),
                "CDN legítimo recusado");
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        check(MediaImages.decode(png.toByteArray()) != null, "PNG válido recusado");
        check(MediaImages.decode(new byte[2_000_001]) == null, "Imagem grande aceita");
        ByteArrayOutputStream bomb = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bomb);
        output.write(new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10});
        ByteArrayOutputStream chunk = new ByteArrayOutputStream();
        DataOutputStream header = new DataOutputStream(chunk);
        header.writeBytes("IHDR");
        header.writeInt(100000);
        header.writeInt(100000);
        header.write(new byte[] {8, 2, 0, 0, 0});
        byte[] bytes = chunk.toByteArray();
        output.writeInt(13);
        output.write(bytes);
        CRC32 crc = new CRC32();
        crc.update(bytes);
        output.writeInt((int) crc.getValue());
        check(MediaImages.decode(bomb.toByteArray()) == null, "Bomba de pixels aceita");
        check(
                UiKit.escape("<img src='https://attacker.example'>").startsWith("&lt;"),
                "HTML não escapado");
        System.out.println(
                "Dados externos: JSON profundo/duplicado, respostas grandes, URLs indevidas e bomba de pixels bloqueados.");
    }

    private static void sessionsAndQueues() throws Exception {
        AppAccess.logout();
        expectFailure(AppAccess::ticket);
        long pending = AppAccess.begin();
        AtomicBoolean saved = new AtomicBoolean();
        AppAccess.logout();
        expectFailure(() -> AppAccess.complete(pending, () -> saved.set(true)));
        check(!saved.get(), "Login pendente reviveu sessão");
        AppAccess.resume();
        long stale = AppAccess.ticket();
        AppAccess.logout();
        AppAccess.resume();
        expectFailure(() -> AppAccess.require(stale));
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        AtomicLong generation = new AtomicLong(1);
        AtomicInteger calls = new AtomicInteger();
        CoalescedVolume volume =
                new CoalescedVolume(
                        queue::add, (delta, epoch) -> calls.addAndGet(delta), generation::get);
        volume.add(4);
        generation.incrementAndGet();
        queue.remove().run();
        check(calls.get() == 0, "Volume antigo aplicado à conta nova");
        volume.add(2);
        queue.remove().run();
        check(calls.get() == 2, "Volume atual bloqueado");
        AppAccess.logout();
        System.out.println(
                "Sessões: autorização pendente, tarefa antiga e volume de outra conta bloqueados.");
    }

    private static void credentials() throws Exception {
        Path folder = Files.createTempDirectory("knoob-security-fixture"),
                config = folder.resolve("spotify.properties");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ExecutorService serverThreads = Executors.newFixedThreadPool(2),
                caller = Executors.newSingleThreadExecutor();
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        server.setExecutor(serverThreads);
        server.createContext(
                "/",
                exchange -> {
                    String response;
                    if (exchange.getRequestURI().getPath().equals("/token")) {
                        response = "{\"access_token\":\"fixture-token\",\"expires_in\":3600}";
                    } else {
                        started.countDown();
                        try {
                            release.await(4, TimeUnit.SECONDS);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                        response = "{\"display_name\":\"Fixture\",\"product\":\"premium\"}";
                    }
                    byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (var out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                });
        server.start();
        try {
            Properties properties = new Properties();
            properties.setProperty("client_id", "fixture-client");
            properties.setProperty("refresh_token", "fixture-secret-must-not-be-plain");
            try (var out = Files.newOutputStream(config)) {
                properties.store(out, "fixture");
            }
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            SpotifyApi api = new SpotifyApi(config, base, base.resolve("token"));
            Path secret = config.resolveSibling(config.getFileName() + ".secrets");
            check(
                    !Files.readString(config).contains("fixture-secret"),
                    "Token permaneceu em texto puro");
            check(
                    !new String(Files.readAllBytes(secret), StandardCharsets.ISO_8859_1)
                            .contains("fixture-secret"),
                    "Token privado não foi cifrado");
            check(
                    new SpotifyApi(config, base, base.resolve("token")).connected(),
                    "Migração perdeu vínculo");
            api.connectSaved();
            Future<?> request =
                    caller.submit(
                            () -> {
                                try {
                                    api.profile();
                                    throw new AssertionError("Resposta da conta antiga foi aceita");
                                } catch (IllegalStateException expected) {
                                } catch (Exception ex) {
                                    throw new RuntimeException(ex);
                                }
                            });
            check(started.await(3, TimeUnit.SECONDS), "Consulta de teste não começou");
            api.disconnect();
            release.countDown();
            request.get(4, TimeUnit.SECONDS);
            check(!Files.exists(secret) && !api.connected(), "Logout manteve token");
            Path oversized = folder.resolve("oversized");
            Files.write(oversized, new byte[65537]);
            expectFailure(() -> SecureFiles.read(oversized, 65536));
            check(
                    Files.getFileAttributeView(
                                            config,
                                            java.nio.file.attribute.AclFileAttributeView.class)
                                    .getAcl()
                                    .size()
                            == 1,
                    "ACL não foi restringida");
        } finally {
            release.countDown();
            server.stop(0);
            serverThreads.shutdownNow();
            caller.shutdownNow();
            try (var files = Files.list(folder)) {
                for (Path path : files.toList()) {
                    Files.deleteIfExists(path);
                }
            }
            Files.delete(folder);
        }
        System.out.println(
                "Credenciais: migração cifrada, ACL privada, logout durante resposta e tamanho de arquivo verificados.");
    }
}
