package pessoal.spotify;
import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.IntByReference;
import java.nio.file.Path;
final class ForegroundApp {
    static String executable(){var window=User32.INSTANCE.GetForegroundWindow();if(window==null)return "";IntByReference pid=new IntByReference();User32.INSTANCE.GetWindowThreadProcessId(window,pid);var process=Kernel32.INSTANCE.OpenProcess(0x1000,false,pid.getValue());if(process==null)return "";try{char[] path=new char[32768];IntByReference length=new IntByReference(path.length);if(!Kernel32.INSTANCE.QueryFullProcessImageName(process,0,path,length))return "";return Path.of(new String(path,0,length.getValue())).getFileName().toString();}finally{Kernel32.INSTANCE.CloseHandle(process);}}
}
