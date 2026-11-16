package pessoal.spotify;

import com.sun.jna.*;
import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.*;

/** WASAPI loopback: somente amostras em memória, sem gravação ou envio. */
final class AudioSpectrum implements AutoCloseable {
    record Levels(double bass, double treble) {
        static final Levels ZERO = new Levels(0, 0);
    }

    static final class Analyzer {
        private double low, highLow;

        Levels analyze(float[] samples, int rate) {
            double bass = 0, treble = 0;
            double a = 1 - Math.exp(-2 * Math.PI * 250 / rate),
                    b = 1 - Math.exp(-2 * Math.PI * 2000 / rate);
            for (float sample : samples) {
                low += a * (sample - low);
                highLow += b * (sample - highLow);
                bass += low * low;
                double high = sample - highLow;
                treble += high * high;
            }
            return new Levels(
                    Math.sqrt(bass / Math.max(1, samples.length)),
                    Math.sqrt(treble / Math.max(1, samples.length)));
        }
    }

    private volatile boolean active, closed;
    private volatile Levels levels = Levels.ZERO;
    private volatile String status = "RGB • áudio do PC";
    private volatile boolean ready;
    private final Thread worker;

    AudioSpectrum() {
        worker = new Thread(this::run, "knob-audio-loopback");
        worker.setDaemon(true);
        worker.start();
    }

    void active(boolean value) {
        active = value;
        if (!value) {
            levels = Levels.ZERO;
        }
    }

    Levels levels() {
        return levels;
    }

    String status() {
        return status;
    }

    private static int call(Pointer p, int slot, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = p;
        System.arraycopy(args, 0, all, 1, args.length);
        return Function.getFunction(
                        p.getPointer(0).getPointer((long) slot * Native.POINTER_SIZE),
                        Function.ALT_CONVENTION)
                .invokeInt(all);
    }

    private static void check(int hr) {
        if (hr < 0) {
            throw new IllegalStateException("WASAPI " + Integer.toHexString(hr));
        }
    }

    private static Guid.GUID guid(String value) {
        return new Guid.GUID(value);
    }

    private static void release(Pointer p) {
        if (p != null) {
            call(p, 2);
        }
    }

    private void run() {
        check(Ole32.INSTANCE.CoInitializeEx(null, 2).intValue());
        try {
            while (!closed) {
                if (!active) {
                    Thread.sleep(100);
                    continue;
                }
                try {
                    capture();
                } catch (Exception ex) {
                    levels = Levels.ZERO;
                    status = "RGB • saída de áudio indisponível";
                    Thread.sleep(1000);
                }
            }
        } catch (InterruptedException ignored) {
        } finally {
            Ole32.INSTANCE.CoUninitialize();
        }
    }

    private void capture() throws Exception {
        Pointer root = null, endpoint = null, client = null, capture = null, format = null;
        boolean started = false;
        try {
            PointerByReference out = new PointerByReference();
            check(
                    Ole32.INSTANCE
                            .CoCreateInstance(
                                    guid("{BCDE0395-E52F-467C-8E3D-C4579291692E}"),
                                    null,
                                    23,
                                    guid("{A95664D2-9614-4F35-A746-DE8DB63617E6}"),
                                    out)
                            .intValue());
            root = out.getValue();
            check(call(root, 4, 0, 1, out));
            endpoint = out.getValue();
            check(call(endpoint, 3, guid("{1CB9AD4C-DBFA-4C32-B178-C2F568A703B2}"), 23, null, out));
            client = out.getValue();
            check(call(client, 8, out));
            format = out.getValue();
            int tag = Short.toUnsignedInt(format.getShort(0)),
                    channels = Short.toUnsignedInt(format.getShort(2)),
                    rate = format.getInt(4),
                    align = Short.toUnsignedInt(format.getShort(12)),
                    bits = Short.toUnsignedInt(format.getShort(14));
            if (tag == 0xfffe) {
                tag = format.getInt(24);
            }
            if (channels < 1
                    || rate < 1
                    || !(tag == 3 && bits == 32
                            || tag == 1 && (bits == 16 || bits == 24 || bits == 32))) {
                throw new IllegalStateException("Formato de áudio não suportado");
            }
            check(call(client, 3, 0, 0x20000, 1_000_000L, 0L, format, null));
            check(call(client, 14, guid("{C8ADBD64-E71E-48A0-A4DE-185C395CD317}"), out));
            capture = out.getValue();
            check(call(client, 10));
            started = true;
            ready = true;
            status = "RGB • áudio do PC";
            Analyzer analyzer = new Analyzer();
            IntByReference size = new IntByReference(),
                    frames = new IntByReference(),
                    flags = new IntByReference();
            PointerByReference data = new PointerByReference();
            long last = System.nanoTime();
            while (active && !closed) {
                check(call(capture, 5, size));
                while (size.getValue() > 0) {
                    check(call(capture, 3, data, frames, flags, null, null));
                    int count = frames.getValue();
                    try {
                        float[] samples = new float[count];
                        if ((flags.getValue() & 2) == 0) {
                            Pointer buffer = data.getValue();
                            int bytes = bits / 8;
                            for (int i = 0; i < count; i++) {
                                double sum = 0;
                                for (int c = 0; c < channels; c++) {
                                    long offset = (long) i * align + c * bytes;
                                    double value;
                                    if (tag == 3) {
                                        value = buffer.getFloat(offset);
                                    } else if (bits == 16) {
                                        value = buffer.getShort(offset) / 32768.0;
                                    } else if (bits == 32) {
                                        value = buffer.getInt(offset) / 2147483648.0;
                                    } else {
                                        int v =
                                                (buffer.getByte(offset) & 255)
                                                        | ((buffer.getByte(offset + 1) & 255) << 8)
                                                        | (buffer.getByte(offset + 2) << 16);
                                        value = v / 8388608.0;
                                    }
                                    sum += Double.isFinite(value) ? value : 0;
                                }
                                samples[i] = (float) (sum / channels);
                            }
                        }
                        Levels raw = analyzer.analyze(samples, rate), old = levels;
                        levels =
                                new Levels(
                                        smooth(old.bass, raw.bass), smooth(old.treble, raw.treble));
                        last = System.nanoTime();
                    } finally {
                        if (count > 0) {
                            check(call(capture, 4, count));
                        }
                    }
                    check(call(capture, 5, size));
                }
                if (System.nanoTime() - last > 150_000_000L) {
                    Levels old = levels;
                    levels = new Levels(old.bass * .9, old.treble * .9);
                }
                Thread.sleep(10);
            }
        } finally {
            if (started) {
                call(client, 11);
            }
            if (format != null) {
                Ole32.INSTANCE.CoTaskMemFree(format);
            }
            release(capture);
            release(client);
            release(endpoint);
            release(root);
        }
    }

    private static double smooth(double old, double value) {
        return old + (value - old) * (value > old ? .65 : .15);
    }

    public void close() {
        closed = true;
        active = false;
        worker.interrupt();
    }

    static void verify() {
        Analyzer low = new Analyzer(), high = new Analyzer();
        float[] bass = new float[48000], treble = new float[48000];
        for (int i = 0; i < bass.length; i++) {
            bass[i] = (float) (.5 * Math.sin(2 * Math.PI * 80 * i / 48000));
            treble[i] = (float) (.5 * Math.sin(2 * Math.PI * 6000 * i / 48000));
        }
        Levels a = low.analyze(bass, 48000), b = high.analyze(treble, 48000);
        if (a.bass() < b.bass() * 5 || b.treble() < a.treble() * 5) {
            throw new AssertionError("Separação de frequências");
        }
        System.out.println("Graves e agudos verificados com sinais de 80 Hz e 6000 Hz.");
    }

    static void verifyCapture() throws Exception {
        try (AudioSpectrum audio = new AudioSpectrum()) {
            audio.active(true);
            Thread.sleep(1500);
            if (!audio.ready) {
                throw new IllegalStateException(audio.status);
            }
            System.out.println("Captura WASAPI inicializada: " + audio.levels);
        }
    }
}
