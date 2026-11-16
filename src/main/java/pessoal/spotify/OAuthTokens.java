package pessoal.spotify;

import com.google.gson.*;

record OAuthTokens(String access, String refresh, long seconds) {
    static OAuthTokens read(JsonObject json) {
        try {
            JsonElement access = json.get("access_token"), expires = json.get("expires_in");
            if (access == null
                    || !access.isJsonPrimitive()
                    || !access.getAsJsonPrimitive().isString()
                    || !access.getAsString().matches("[A-Za-z0-9._~+/=-]{1,8192}")) {
                throw new IllegalArgumentException();
            }
            if (expires == null
                    || !expires.isJsonPrimitive()
                    || !expires.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException();
            }
            long seconds = expires.getAsBigDecimal().longValueExact();
            if (seconds < 1 || seconds > 86400) {
                throw new IllegalArgumentException();
            }
            if (json.has("token_type")
                    && !"Bearer".equalsIgnoreCase(json.get("token_type").getAsString())) {
                throw new IllegalArgumentException();
            }
            String refresh = null;
            if (json.has("refresh_token")) {
                JsonElement value = json.get("refresh_token");
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException();
                }
                refresh = value.getAsString();
                if (refresh.isBlank()
                        || refresh.length() > 8192
                        || refresh.codePoints().anyMatch(Character::isISOControl)) {
                    throw new IllegalArgumentException();
                }
            }
            return new OAuthTokens(access.getAsString(), refresh, seconds);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Resposta de autorização inválida.");
        }
    }
}
