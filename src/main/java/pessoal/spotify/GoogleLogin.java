package pessoal.spotify;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

final class GoogleLogin {
    static final Path CONFIG = AppPaths.config("google-oauth.json");
    private static final Path PROTECTED = AppPaths.config("google-oauth.bin");

    static boolean configured() {
        return Files.exists(PROTECTED) || Files.exists(CONFIG);
    }

    static void importConfiguration(Path source) throws Exception {
        config(source);
        SecureFiles.protect(PROTECTED, SecureFiles.read(source, 65536));
        if (Files.exists(CONFIG)) {
            Files.delete(CONFIG);
        }
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    static JsonObject config(Path file) throws Exception {
        JsonObject json =
                HttpJson.object(
                        new String(
                                file.equals(CONFIG) && Files.exists(PROTECTED)
                                        ? SecureFiles.unprotect(PROTECTED, 65536)
                                        : SecureFiles.read(file, 65536),
                                StandardCharsets.UTF_8));
        if (!json.has("installed")) {
            throw new IllegalArgumentException(
                    "Escolha o JSON OAuth do tipo Aplicativo para computador.");
        }
        JsonObject installed = json.getAsJsonObject("installed");
        if (!installed.has("client_id")
                || !installed
                        .get("client_id")
                        .getAsString()
                        .endsWith(".apps.googleusercontent.com")) {
            throw new IllegalArgumentException("Client ID Google inválido.");
        }
        return installed;
    }

    static String login() throws Exception {
        OAuthCallback.limits();
        JsonObject config = config(CONFIG);
        if (Files.exists(CONFIG)) {
            if (!Files.exists(PROTECTED)) {
                importConfiguration(CONFIG);
            } else {
                Files.delete(CONFIG);
            }
        }
        String id = config.get("client_id").getAsString();
        SecureRandom random = new SecureRandom();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String challenge =
                Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(
                                MessageDigest.getInstance("SHA-256")
                                        .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        random.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        OAuthCallback callback = new OAuthCallback(state);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 16);
        String redirect = "http://127.0.0.1:" + server.getAddress().getPort() + "/callback";
        server.createContext("/callback", callback);
        server.start();
        try {
            Desktop.getDesktop()
                    .browse(
                            URI.create(
                                    "https://accounts.google.com/o/oauth2/v2/auth?prompt=select_account&response_type=code&client_id="
                                            + encode(id)
                                            + "&redirect_uri="
                                            + encode(redirect)
                                            + "&scope="
                                            + encode("openid email profile")
                                            + "&code_challenge_method=S256&code_challenge="
                                            + challenge
                                            + "&state="
                                            + state));
            String authorization = callback.code.get(5, TimeUnit.MINUTES);
            String form =
                    "grant_type=authorization_code&client_id="
                            + encode(id)
                            + "&code="
                            + encode(authorization)
                            + "&redirect_uri="
                            + encode(redirect)
                            + "&code_verifier="
                            + encode(verifier);
            if (config.has("client_secret")) {
                form += "&client_secret=" + encode(config.get("client_secret").getAsString());
            }
            HttpClient http =
                    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            var token =
                    http.send(
                            HttpRequest.newBuilder(
                                            URI.create("https://oauth2.googleapis.com/token"))
                                    .timeout(Duration.ofSeconds(20))
                                    .header("Content-Type", "application/x-www-form-urlencoded")
                                    .POST(HttpRequest.BodyPublishers.ofString(form))
                                    .build(),
                            HttpJson.body(1_048_576));
            if (token.statusCode() != 200) {
                throw new IllegalStateException(
                        "Google recusou o login (HTTP "
                                + token.statusCode()
                                + "). Confira o OAuth desktop.");
            }
            String access = OAuthTokens.read(HttpJson.object(token.body())).access();
            var user =
                    http.send(
                            HttpRequest.newBuilder(
                                            URI.create(
                                                    "https://openidconnect.googleapis.com/v1/userinfo"))
                                    .timeout(Duration.ofSeconds(20))
                                    .header("Authorization", "Bearer " + access)
                                    .build(),
                            HttpJson.body(1_048_576));
            if (user.statusCode() != 200) {
                throw new IllegalStateException("Não foi possível validar a conta Google.");
            }
            JsonObject profile = HttpJson.object(user.body());
            return validatedEmail(profile);
        } finally {
            server.stop(0);
        }
    }

    static String validatedEmail(JsonObject profile) {
        try {
            JsonPrimitive sub = profile.getAsJsonPrimitive("sub"),
                    verified = profile.getAsJsonPrimitive("email_verified"),
                    email = profile.getAsJsonPrimitive("email");
            if (sub == null
                    || !sub.isString()
                    || sub.getAsString().isBlank()
                    || sub.getAsString().length() > 255
                    || verified == null
                    || !verified.isBoolean()
                    || !verified.getAsBoolean()
                    || email == null
                    || !email.isString()) {
                throw new IllegalArgumentException();
            }
            String value = email.getAsString();
            if (value.length() > 254 || !value.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
                throw new IllegalArgumentException();
            }
            return value;
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Não foi possível validar o e-mail Google.");
        }
    }
}
