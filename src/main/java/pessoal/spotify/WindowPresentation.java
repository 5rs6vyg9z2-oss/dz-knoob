package pessoal.spotify;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;

import java.awt.Frame;
import java.awt.Window;

/** Restaura somente a janela desta instância, inclusive login minimizado. */
final class WindowPresentation {
    static void show(Window window) {
        if (window instanceof Frame frame) {
            frame.setExtendedState(Frame.NORMAL);
        }
        if (window.isDisplayable()) {
            HWND handle = new HWND(Native.getWindowPointer(window));
            User32.INSTANCE.ShowWindow(handle, 9); // SW_RESTORE
            if (window.isAlwaysOnTop()) {
                User32.INSTANCE.SetWindowPos(
                        handle,
                        new HWND(com.sun.jna.Pointer.createConstant(-1)),
                        0,
                        0,
                        0,
                        0,
                        0x0001 | 0x0002);
            } // HWND_TOPMOST, sem mover/redimensionar
            User32.INSTANCE.SetForegroundWindow(handle);
        }
        window.toFront();
        window.requestFocus();
    }
}
