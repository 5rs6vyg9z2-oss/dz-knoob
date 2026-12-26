package pessoal.spotify;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.*;
import com.sun.jna.platform.win32.WinDef.*;
import com.sun.jna.platform.win32.WinUser.*;
import com.sun.jna.win32.StdCallLibrary;

import java.util.concurrent.*;

public final class KeyboardHook implements AutoCloseable {
    private final BlockingQueue<Integer> commands;
    private final CountDownLatch ready = new CountDownLatch(1);
    private final KeyRouter router;
    private volatile boolean probe;

    private interface ProbeApi extends StdCallLibrary {
        ProbeApi INSTANCE = Native.load("user32", ProbeApi.class);

        void keybd_event(byte key, byte scan, int flags, BaseTSD.ULONG_PTR info);
    }

    public boolean verifyCallback() throws InterruptedException {
        probe = true;
        try {
            ProbeApi.INSTANCE.keybd_event((byte) 0x87, (byte) 0, 0, new BaseTSD.ULONG_PTR(0));
            ProbeApi.INSTANCE.keybd_event((byte) 0x87, (byte) 0, 2, new BaseTSD.ULONG_PTR(0));
            Integer received = commands.poll(3, TimeUnit.SECONDS);
            return received != null && received == 99;
        } finally {
            probe = false;
            commands.clear();
        }
    }

    boolean verifyBindings() throws Exception {
        KeyBindings previous = router.bindings();
        boolean active = router.enabled();
        try {
            router.bindings(new KeyBindings(0x86, 0x85, 0x84));
            router.enabled(true);
            for (int key : new int[] {0x86, 0x85, 0x84}) {
                ProbeApi.INSTANCE.keybd_event((byte) key, (byte) 0, 0, new BaseTSD.ULONG_PTR(0));
                ProbeApi.INSTANCE.keybd_event((byte) key, (byte) 0, 2, new BaseTSD.ULONG_PTR(0));
            }
            for (int expected : new int[] {1, -1, 0}) {
                Integer event = commands.poll(3, TimeUnit.SECONDS);
                if (event == null || event != expected) {
                    return false;
                }
            }
            router.enabled(false);
            CompletableFuture<Integer> captured = new CompletableFuture<>();
            router.capture(captured::complete);
            ProbeApi.INSTANCE.keybd_event((byte) 0x83, (byte) 0, 0, new BaseTSD.ULONG_PTR(0));
            ProbeApi.INSTANCE.keybd_event((byte) 0x83, (byte) 0, 2, new BaseTSD.ULONG_PTR(0));
            return captured.get(3, TimeUnit.SECONDS) == 0x83 && commands.isEmpty();
        } finally {
            router.cancelCapture();
            router.bindings(previous);
            router.enabled(active);
        }
    }

    boolean verifyMouseBindings() {
        KeyBindings previous = router.bindings();
        boolean active = router.enabled();
        try {
            router.bindings(new KeyBindings(5, 6, 4));
            router.enabled(true);
            MSLLHOOKSTRUCT event = new MSLLHOOKSTRUCT();
            for (int button : new int[] {5, 6, 4}) {
                event.mouseData = button == 5 ? 1 << 16 : button == 6 ? 2 << 16 : 0;
                event.write();
                if (onMouse(0, new WPARAM(button == 4 ? 0x207 : 0x20B), event).longValue() != 1
                        || onMouse(0, new WPARAM(button == 4 ? 0x208 : 0x20C), event).longValue()
                                != 1) {
                    return false;
                }
            }
            return java.util.Arrays.asList(1, -1, 0).equals(new java.util.ArrayList<>(commands));
        } finally {
            router.bindings(previous);
            router.enabled(active);
        }
    }

    boolean verifyHoldBindings() throws Exception {
        KeyBindings previous = router.bindings();
        boolean active = router.enabled();
        int playback = 0x84;
        try {
            router.bindings(new KeyBindings(0x86, 0x85, playback));
            router.enabled(true);
            ProbeApi.INSTANCE.keybd_event((byte) playback, (byte) 0, 0, new BaseTSD.ULONG_PTR(0));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            int stage = 0;
            while (System.nanoTime() < deadline && stage < 2) {
                router.checkHold();
                Integer command = commands.poll(25, TimeUnit.MILLISECONDS);
                if (command == null) {
                    continue;
                }
                if (command != (stage == 0 ? 2 : 3)) {
                    return false;
                }
                stage++;
                if (stage == 1) {
                    router.bindings(new KeyBindings(0x86, 0x85, 0x83));
                }
            }
            ProbeApi.INSTANCE.keybd_event((byte) playback, (byte) 0, 2, new BaseTSD.ULONG_PTR(0));
            Thread.sleep(100);
            return stage == 2 && commands.isEmpty();
        } finally {
            ProbeApi.INSTANCE.keybd_event((byte) playback, (byte) 0, 2, new BaseTSD.ULONG_PTR(0));
            router.enabled(false);
            router.bindings(previous);
            router.enabled(active);
        }
    }

    private volatile int threadId;
    private volatile RuntimeException failure;
    private HHOOK hook;
    private HHOOK mouseHook;
    private final LowLevelMouseProc mouseCallback = this::onMouse;
    private final LowLevelKeyboardProc callback = this::onKey;
    private final Thread thread = new Thread(this::run, "windows-keyboard-hook");
    private static final int REARM = 0x8000 + 91;
    private final ScheduledExecutorService recovery =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "keyboard-hook-recovery");
                t.setDaemon(true);
                return t;
            });
    private volatile long installations;

    public KeyboardHook(BlockingQueue<Integer> commands) throws InterruptedException {
        this(commands, true);
    }

    public KeyboardHook(BlockingQueue<Integer> commands, boolean enabled)
            throws InterruptedException {
        router = new KeyRouter(commands, KnobSettings.bindings(), enabled);
        this.commands = commands;
        thread.start();
        ready.await();
        if (failure != null) {
            throw failure;
        }
        // O Windows pode remover um hook lento sem avisar. Renova na própria thread,
        // sem sintetizar teclas nem tocar nos comandos ou no estado de pressão.
        recovery.scheduleWithFixedDelay(
                () -> User32.INSTANCE.PostThreadMessage(
                        threadId, REARM, new WPARAM(0), new LPARAM(0)),
                5, 5, TimeUnit.SECONDS);
    }

    public void setEnabled(boolean value) {
        router.enabled(value);
    }

    public boolean isEnabled() {
        return router.enabled();
    }

    KeyBindings bindings() {
        return router.bindings();
    }

    void bindings(KeyBindings value) {
        router.bindings(value);
    }

    void capture(java.util.function.IntConsumer result) {
        router.capture(result);
    }

    void cancelCapture() {
        router.cancelCapture();
    }

    boolean isCapturing() {
        return router.capturing();
    }

    void checkHold() {
        router.checkHold();
    }

    private LRESULT onKey(int code, WPARAM message, KBDLLHOOKSTRUCT key) {
        if (code >= 0 && probe && key.vkCode == 0x87) {
            if (message.intValue() == 0x100) {
                commands.offer(99);
            }
            return new LRESULT(1);
        }
        if (code >= 0
                && (key.flags & 0x10) != 0
                && key.dwExtraInfo.longValue() == LocalControl.INPUT_TAG) {
            return User32.INSTANCE.CallNextHookEx(
                    hook, code, message, new LPARAM(Pointer.nativeValue(key.getPointer())));
        }
        int msg = message.intValue();
        if (code >= 0
                && (msg == 0x100 || msg == 0x104 || msg == 0x101 || msg == 0x105)
                && router.event(key.vkCode, msg == 0x100 || msg == 0x104)) {
            return new LRESULT(1);
        }
        return User32.INSTANCE.CallNextHookEx(
                hook, code, message, new LPARAM(Pointer.nativeValue(key.getPointer())));
    }

    private LRESULT onMouse(int code, WPARAM message, MSLLHOOKSTRUCT event) {
        int msg = message.intValue();
        int button = mouseButton(msg, event.mouseData);
        if (code >= 0 && button != 0 && router.event(button, msg == 0x207 || msg == 0x20B)) {
            return new LRESULT(1);
        }
        return User32.INSTANCE.CallNextHookEx(
                mouseHook, code, message, new LPARAM(Pointer.nativeValue(event.getPointer())));
    }

    static int mouseButton(int message, int data) {
        if (message == 0x207 || message == 0x208) {
            return 4;
        }
        if (message == 0x20B || message == 0x20C) {
            int x = (data >>> 16) & 0xffff;
            return x == 1 ? 5 : x == 2 ? 6 : 0;
        }
        return 0;
    }

    private void run() {
        threadId = Kernel32.INSTANCE.GetCurrentThreadId();
        try {
            // Cria a fila antes de permitir que close() envie WM_QUIT.
            MSG msg = new MSG();
            User32.INSTANCE.PeekMessage(msg, null, 0, 0, 0);
            installHooks();
            ready.countDown();
            int result;
            while ((result = User32.INSTANCE.GetMessage(msg, null, 0, 0)) > 0) {
                if (msg.message == REARM) {
                    try {
                        installHooks();
                    } catch (RuntimeException ex) {
                        System.err.println("Recuperação do teclado: " + ex.getMessage());
                    }
                    continue;
                }
                User32.INSTANCE.TranslateMessage(msg);
                User32.INSTANCE.DispatchMessage(msg);
            }
            if (result == -1) {
                System.err.println("Falha no loop do teclado.");
            }
        } catch (RuntimeException ex) {
            failure = ex;
        } finally {
            recovery.shutdownNow();
            ready.countDown();
            if (hook != null) {
                User32.INSTANCE.UnhookWindowsHookEx(hook);
            }
            if (mouseHook != null) {
                User32.INSTANCE.UnhookWindowsHookEx(mouseHook);
            }
        }
    }

    private void installHooks() {
        HHOOK nextKeyboard = User32.INSTANCE.SetWindowsHookEx(
                13, callback, Kernel32.INSTANCE.GetModuleHandle(null), 0);
        if (nextKeyboard == null) {
            throw new IllegalStateException("Falha ao capturar teclado: " + Kernel32.INSTANCE.GetLastError());
        }
        HHOOK nextMouse = User32.INSTANCE.SetWindowsHookEx(
                14, mouseCallback, Kernel32.INSTANCE.GetModuleHandle(null), 0);
        if (nextMouse == null) {
            User32.INSTANCE.UnhookWindowsHookEx(nextKeyboard);
            throw new IllegalStateException("Falha ao capturar mouse: " + Kernel32.INSTANCE.GetLastError());
        }
        HHOOK previousKeyboard = hook, previousMouse = mouseHook;
        hook = nextKeyboard;
        mouseHook = nextMouse;
        if (previousKeyboard != null) {
            User32.INSTANCE.UnhookWindowsHookEx(previousKeyboard);
        }
        if (previousMouse != null) {
            User32.INSTANCE.UnhookWindowsHookEx(previousMouse);
        }
        installations++;
    }

    static void verifyRecovery() throws Exception {
        var queue = new ArrayBlockingQueue<Integer>(20);
        try (KeyboardHook hook = new KeyboardHook(queue, false)) {
            if (!hook.verifyCallback()) {
                throw new AssertionError("Callback inicial indisponível");
            }
            long before = hook.installations;
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (hook.installations == before && System.nanoTime() < until) {
                Thread.sleep(50);
            }
            if (hook.installations == before || !hook.verifyCallback()) {
                throw new AssertionError("Hook não foi renovado");
            }
        }
        System.out.println("HOOK_RECOVERY_OK: renovação e callback confirmados.");
    }

    public void close() {
        recovery.shutdownNow();
        router.cancelCapture();
        router.enabled(false);
        commands.clear();
        User32.INSTANCE.PostThreadMessage(threadId, 0x12, new WPARAM(0), new LPARAM(0));
        try {
            thread.join(3000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
