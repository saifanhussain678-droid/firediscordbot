import java.net.URL;
import java.net.URLClassLoader;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Build-time diagnostic: loads every class in the shaded jar (without running
 * static initializers) to catch VerifyError / NoClassDefFoundError that would
 * make the plugin fail to load on a real server.
 * Usage: java -cp "<jar>:<paper-api>:<slf4j>" JarCheck <plugin.jar>
 */
public class JarCheck {
    public static void main(String[] a) throws Exception {
        URLClassLoader cl = new URLClassLoader(
                new URL[]{ new java.io.File(a[0]).toURI().toURL() },
                JarCheck.class.getClassLoader());
        int ok = 0, fail = 0;
        try (JarFile jf = new JarFile(a[0])) {
            Enumeration<JarEntry> e = jf.entries();
            while (e.hasMoreElements()) {
                JarEntry en = e.nextElement();
                String n = en.getName();
                if (!n.endsWith(".class") || n.contains("module-info")) {
                    continue;
                }
                String name = n.substring(0, n.length() - 6).replace('/', '.');
                try {
                    Class.forName(name, false, cl);
                    ok++;
                } catch (Throwable t) {
                    fail++;
                    System.out.println("FAIL " + name + " : " + t);
                }
            }
        }
        System.out.println("CLASSLOAD RESULT ok=" + ok + " fail=" + fail);
    }
}
