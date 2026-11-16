package pessoal.spotify;

import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.IntByReference;

import java.nio.file.Path;

final class ForegroundApp {
    private static final long CACHE_NANOS = 2_000_000_000L;
    private static ForegroundImage cached;

    private record ForegroundImage(
            WinDef.HWND window, int pid, String executable, long readAt) {}

    static String executable() {
        return executable(false);
    }

    static synchronized String forProfilePolling() {
        return executable(true);
    }

    private static String executable(boolean reuseImage) {
        var window = User32.INSTANCE.GetForegroundWindow();
        if (window == null) {
            if (reuseImage) {
                cached = null;
            }
            return "";
        }
        IntByReference pid = new IntByReference();
        User32.INSTANCE.GetWindowThreadProcessId(window, pid);
        int processId = pid.getValue();
        long now = System.nanoTime();
        if (reuseImage && cached != null && cached.window().equals(window)
                && cached.pid() == processId && now - cached.readAt() < CACHE_NANOS) {
            return cached.executable();
        }
        String image = processImage(processId);
        if (reuseImage) {
            cached = image.isEmpty() ? null : new ForegroundImage(window, processId, image, now);
        }
        return image;
    }

    private static String processImage(int pid) {
        var process = Kernel32.INSTANCE.OpenProcess(0x1000, false, pid);
        if (process == null) {
            return "";
        }
        try {
            char[] path = new char[32768];
            IntByReference length = new IntByReference(path.length);
            if (!Kernel32.INSTANCE.QueryFullProcessImageName(process, 0, path, length)) {
                return "";
            }
            return Path.of(new String(path, 0, length.getValue())).getFileName().toString();
        } finally {
            Kernel32.INSTANCE.CloseHandle(process);
        }
    }
}
