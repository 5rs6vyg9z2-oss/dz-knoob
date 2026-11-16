import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.*;
import com.sun.jna.ptr.IntByReference;

class VerifyLoginReopen {
    public static void main(String[] args) throws Exception {
        int pid = Integer.parseInt(args[0]);
        HWND[] dialog = {null};
        User32.INSTANCE.EnumWindows(
                (h, d) -> {
                    IntByReference owner = new IntByReference();
                    User32.INSTANCE.GetWindowThreadProcessId(h, owner);
                    char[] name = new char[128];
                    User32.INSTANCE.GetClassName(h, name, name.length);
                    if (owner.getValue() == pid
                            && Native.toString(name).equals("SunAwtDialog")
                            && User32.INSTANCE.IsWindowVisible(h)) {
                        dialog[0] = h;
                        return false;
                    }
                    return true;
                },
                null);
        if (dialog[0] == null) {
            throw new AssertionError("Login não está visível");
        }
        User32.INSTANCE.ShowWindow(dialog[0], 0);
        Process second =
                new ProcessBuilder(
                                System.getProperty("java.home") + "/bin/java.exe", "-jar", args[1])
                        .start();
        if (!second.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)) {
            throw new AssertionError("Launcher preso");
        }
        long end = System.nanoTime() + 5_000_000_000L;
        while (!User32.INSTANCE.IsWindowVisible(dialog[0]) && System.nanoTime() < end) {
            Thread.sleep(100);
        }
        if (second.exitValue() != 0 || !User32.INSTANCE.IsWindowVisible(dialog[0])) {
            throw new AssertionError("Login não reabriu");
        }
        System.out.println(
                "Login real visível e reaberto pela segunda execução, na mesma instância.");
    }
}
