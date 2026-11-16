package pessoal.spotify;

import com.google.gson.*;
import com.google.gson.stream.*;

import java.io.*;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Flow;

final class HttpJson {
    static HttpResponse.BodyHandler<String> body(int maximum) {
        return info ->
                HttpResponse.BodySubscribers.mapping(
                        new BoundedBody(maximum),
                        bytes -> new String(bytes, StandardCharsets.UTF_8));
    }

    static HttpResponse.BodyHandler<byte[]> bytes(int maximum) {
        return info -> new BoundedBody(maximum);
    }

    static JsonObject object(String json) {
        if (json.length() > 1_048_576) {
            throw new IllegalArgumentException("Resposta JSON excede o limite.");
        }
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            validate(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IllegalArgumentException("Resposta JSON contém dados extras.");
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Resposta JSON inválida.", ex);
        }
        JsonObject object =
                new GsonBuilder()
                        .setStrictness(Strictness.STRICT)
                        .create()
                        .fromJson(json, JsonObject.class);
        if (object == null) {
            throw new IllegalArgumentException("Resposta JSON vazia.");
        }
        return object;
    }

    private static void validate(JsonReader reader, int depth) throws IOException {
        if (depth > 64) {
            throw new IllegalArgumentException("Resposta JSON excede a profundidade permitida.");
        }
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                reader.beginObject();
                Set<String> names = new HashSet<>();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (name.length() > 256 || !names.add(name) || names.size() > 4096) {
                        throw new IllegalArgumentException(
                                "Resposta JSON contém campos inválidos ou duplicados.");
                    }
                    validate(reader, depth + 1);
                }
                reader.endObject();
            }
            case BEGIN_ARRAY -> {
                reader.beginArray();
                int count = 0;
                while (reader.hasNext()) {
                    if (++count > 16384) {
                        throw new IllegalArgumentException("Lista JSON excede o limite.");
                    }
                    validate(reader, depth + 1);
                }
                reader.endArray();
            }
            case STRING, NUMBER -> {
                if (reader.nextString().length() > 65536) {
                    throw new IllegalArgumentException("Valor JSON excede o limite.");
                }
            }
            case BOOLEAN -> reader.nextBoolean();
            case NULL -> reader.nextNull();
            default -> throw new IllegalArgumentException("Resposta JSON inválida.");
        }
    }

    static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int maximum;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private Flow.Subscription subscription;

        BoundedBody(int maximum) {
            this.maximum = maximum;
        }

        public CompletionStage<byte[]> getBody() {
            return result;
        }

        public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            value.request(1);
        }

        public void onNext(List<ByteBuffer> buffers) {
            try {
                for (ByteBuffer buffer : buffers) {
                    int length = buffer.remaining();
                    if (length > maximum - bytes.size()) {
                        subscription.cancel();
                        result.completeExceptionally(
                                new IOException("Resposta HTTP excede o limite."));
                        return;
                    }
                    byte[] chunk = new byte[length];
                    buffer.get(chunk);
                    bytes.writeBytes(chunk);
                }
                subscription.request(1);
            } catch (RuntimeException ex) {
                subscription.cancel();
                result.completeExceptionally(ex);
            }
        }

        public void onError(Throwable error) {
            result.completeExceptionally(error);
        }

        public void onComplete() {
            result.complete(bytes.toByteArray());
        }
    }
}
