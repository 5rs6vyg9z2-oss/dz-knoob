package pessoal.spotify;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;

import java.awt.Dialog;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;

/** Restaura somente a janela desta instância, inclusive login minimizado. */
final class WindowPresentation {
    static void show(Window window) {
        if (window instanceof Frame frame) {
            frame.setExtendedState(restoredState(frame.getExtendedState()));
        }
        boolean onScreen = false;
        for (var screen : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle intersection =
                    window.getBounds().intersection(screen.getDefaultConfiguration().getBounds());
            if (intersection.width >= 80 && intersection.height >= 40) {
                onScreen = true;
                break;
            }
        }
        if (!onScreen) {
            window.setLocationRelativeTo(null);
        }
        window.setVisible(true);
        // Uma solicitação vinda de outra instância pode não receber o foco do Windows.
        // O destaque é temporário: o painel não deve permanecer sobre outros aplicativos.
        boolean originallyOnTop = window.isAlwaysOnTop();
        if (!originallyOnTop && window.isAlwaysOnTopSupported()) {
            window.setAlwaysOnTop(true);
            javax.swing.Timer restore =
                    new javax.swing.Timer(
                            400,
                            event -> {
                                if (window.isDisplayable()) {
                                    window.setAlwaysOnTop(false);
                                }
                            });
            restore.setRepeats(false);
            restore.start();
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
        // Uma janela modal pode continuar bloqueando o painel mesmo depois de restaurá-lo.
        for (Window child : window.getOwnedWindows()) {
            if (child instanceof Dialog dialog && dialog.isModal() && child.isVisible()) {
                show(child);
            }
        }
    }

    static int restoredState(int state) {
        return state & ~Frame.ICONIFIED;
    }
}
