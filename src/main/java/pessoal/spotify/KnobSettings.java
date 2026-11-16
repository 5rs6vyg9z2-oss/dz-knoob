package pessoal.spotify;

import java.nio.file.*;
import java.util.Properties;

/** Preferências locais, separadas da autorização Spotify. */
final class KnobSettings {
    private static final Path FILE = AppPaths.config("knob.properties");
    private static final Properties values = new Properties();

    static void load() throws Exception {
        if (Files.exists(FILE)) {
            try (var input = new java.io.ByteArrayInputStream(SecureFiles.read(FILE, 65536))) {
                values.load(input);
            }
        }
    }

    static synchronized String workPlaylist() {
        String uri = values.getProperty("work_playlist_uri", "");
        try {
            return uri.isBlank() ? "" : SpotifyApi.playlistUri(uri);
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    static synchronized String workPlaylistName() {
        return values.getProperty("work_playlist_name", "Lo-fi");
    }

    static synchronized void workPlaylist(String name, String uri) throws Exception {
        String clean = name.strip();
        if (clean.isBlank()
                || clean.length() > 140
                || clean.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Use um nome de playlist válido.");
        }
        String checked = uri.isBlank() ? "" : SpotifyApi.playlistUri(uri);
        Properties previous = new Properties();
        previous.putAll(values);
        values.setProperty("work_playlist_name", clean);
        values.setProperty("work_playlist_uri", checked);
        try {
            save(step(), interval());
        } catch (Exception ex) {
            values.clear();
            values.putAll(previous);
            throw ex;
        }
    }

    static int step() {
        return number("volume_step", 2, 1, 10);
    }

    static int interval() {
        return number("click_interval_ms", 350, 100, 800);
    }

    static int fontScale() {
        return number("font_scale", 100, 80, 130);
    }

    static int widgetScale() {
        return number("widget_scale", 100, 80, 130);
    }

    static String signatureName() {
        String name = values.getProperty("signature_name", "DZ").strip();
        return validName(name) ? name : "DZ";
    }

    static boolean validName(String name) {
        return !name.isBlank()
                && name.codePointCount(0, name.length()) <= 9
                && name.codePoints().noneMatch(Character::isISOControl);
    }

    static boolean rgb() {
        return Boolean.parseBoolean(values.getProperty("audio_rgb", "true"));
    }

    static String spectrumPreset() {
        return SpectrumStyle.find(values.getProperty("spectrum_preset", "neon")).id();
    }

    static int spectrumIntensity() {
        return number("spectrum_intensity", 70, 20, 100);
    }

    static int spectrumSpeed() {
        return number("spectrum_speed", 100, 50, 150);
    }

    static boolean spectrumMotion() {
        return Boolean.parseBoolean(values.getProperty("spectrum_motion", "true"));
    }

    static KeyBindings bindings() {
        try {
            return new KeyBindings(
                    number("key_up", 0xAF, 4, 254),
                    number("key_down", 0xAE, 4, 254),
                    number("key_playback", 0xAD, 4, 254));
        } catch (IllegalArgumentException ex) {
            return KeyBindings.DEFAULT;
        }
    }

    static synchronized void bindings(KeyBindings bindings) throws Exception {
        Properties previous = new Properties();
        previous.putAll(values);
        values.setProperty("key_up", Integer.toString(bindings.up()));
        values.setProperty("key_down", Integer.toString(bindings.down()));
        values.setProperty("key_playback", Integer.toString(bindings.playback()));
        try {
            save(step(), interval());
        } catch (Exception ex) {
            values.clear();
            values.putAll(previous);
            throw ex;
        }
    }

    static java.awt.Color color(String key, int fallback) {
        try {
            return new java.awt.Color(Integer.parseInt(values.getProperty(key, ""), 16));
        } catch (NumberFormatException ex) {
            return java.util.Set.of("background", "text", "accent").contains(key)
                    ? ThemePalette.standard(key)
                    : new java.awt.Color(fallback);
        }
    }

    static synchronized void appearance(
            java.awt.Color background,
            java.awt.Color text,
            java.awt.Color accent,
            int font,
            int widget,
            String name,
            boolean rgb)
            throws Exception {
        appearance(
                background,
                text,
                accent,
                font,
                widget,
                name,
                rgb,
                spectrumPreset(),
                spectrumIntensity(),
                spectrumSpeed(),
                spectrumMotion());
    }

    static synchronized void appearance(
            java.awt.Color background,
            java.awt.Color text,
            java.awt.Color accent,
            int font,
            int widget,
            String name,
            boolean rgb,
            String preset,
            int intensity,
            int speed,
            boolean motion)
            throws Exception {
        name = name.strip();
        if (!validName(name)) {
            throw new IllegalArgumentException("Use um nome de 1 a 9 caracteres.");
        }
        ThemePalette.validate(background, text, accent);
        if (!SpectrumStyle.find(preset).id().equals(preset)
                || intensity < 20
                || intensity > 100
                || speed < 50
                || speed > 150
                || font < 80
                || font > 130
                || widget < 80
                || widget > 130) {
            throw new IllegalArgumentException("Escolha valores válidos para a aparência.");
        }
        Properties previous = new Properties();
        previous.putAll(values);
        values.setProperty("spectrum_preset", preset);
        values.setProperty("spectrum_intensity", Integer.toString(intensity));
        values.setProperty("spectrum_speed", Integer.toString(speed));
        values.setProperty("spectrum_motion", Boolean.toString(motion));
        values.setProperty("signature_name", name);
        values.setProperty("audio_rgb", Boolean.toString(rgb));
        values.setProperty("background", String.format("%06x", background.getRGB() & 0xffffff));
        values.setProperty("text", String.format("%06x", text.getRGB() & 0xffffff));
        values.setProperty("accent", String.format("%06x", accent.getRGB() & 0xffffff));
        values.setProperty("font_scale", Integer.toString(font));
        values.setProperty("widget_scale", Integer.toString(widget));
        try {
            save(step(), interval());
        } catch (Exception ex) {
            values.clear();
            values.putAll(previous);
            throw ex;
        }
    }

    private static int number(String key, int fallback, int min, int max) {
        try {
            int result = Integer.parseInt(values.getProperty(key, ""));
            return result >= min && result <= max ? result : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    static synchronized void save(int step, int interval) throws Exception {
        values.setProperty("volume_step", Integer.toString(step));
        values.setProperty("click_interval_ms", Integer.toString(interval));
        try (var output = new java.io.ByteArrayOutputStream()) {
            values.store(output, "Preferencias DZ KnooB");
            SecureFiles.write(FILE, output.toByteArray());
        }
    }
}
