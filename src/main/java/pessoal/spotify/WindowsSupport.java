package pessoal.spotify;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.WinNT.OSVERSIONINFOEX;
import com.sun.jna.win32.StdCallLibrary;

/** Usa a versão nativa, sem depender da versão informada pelo manifesto Java. */
final class WindowsSupport {
    static final int MINIMUM_BUILD = 19041;

    private interface VersionApi extends StdCallLibrary {
        VersionApi INSTANCE = Native.load("ntdll", VersionApi.class);

        int RtlGetVersion(OSVERSIONINFOEX info);
    }

    static boolean supported(int major, int build, int pointerSize) {
        return major == 10 && build >= MINIMUM_BUILD && pointerSize == 8;
    }

    static int currentBuild() {
        OSVERSIONINFOEX info = new OSVERSIONINFOEX();
        if (VersionApi.INSTANCE.RtlGetVersion(info) != 0) {
            throw new IllegalStateException("Não foi possível verificar a versão do Windows.");
        }
        return info.getMajor() == 10 ? info.getBuildNumber() : 0;
    }

    static void require() {
        if (!supported(10, currentBuild(), Native.POINTER_SIZE)) {
            throw new IllegalStateException(
                    "DZ KnooB requer Windows 10 versão 2004 ou posterior, ou Windows 11, de 64 bits.");
        }
        try {
            WindowsNetwork.prepare();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(
                    "Não foi possível preparar a comunicação local do KnooB.", ex);
        }
    }

    static void verify() {
        for (int build : new int[] {19041, 19044, 19045, 22000, 26100}) {
            if (!supported(10, build, 8)) {
                throw new AssertionError("Windows compatível recusado");
            }
        }
        for (int build : new int[] {0, 7601, 9600, 17763, 18363, 19040}) {
            if (supported(10, build, 8)) {
                throw new AssertionError("Windows antigo aceito");
            }
        }
        if (supported(10, 19045, 4) || supported(6, 19045, 8)) {
            throw new AssertionError("Arquitetura/versão incompatível aceita");
        }
        require();
        System.out.println(
                "Compatibilidade: limites Windows 10/11 x64 verificados; build nativo="
                        + currentBuild());
    }
}
