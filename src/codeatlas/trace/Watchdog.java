package codeatlas.trace;

/**
 * Java-Agent der Ziel-JVM: beendet sie, sobald CodeAtlas selbst nicht mehr läuft (zum Beispiel nach kill -9).
 * Der Agent läuft in einem eigenen Daemon-Thread und taucht in der Schrittaufzeichnung nicht auf.
 */
public final class Watchdog {
    private Watchdog() {}

    public static void premain(String parentPid) {
        long parent;
        try {
            parent = Long.parseLong(parentPid.strip());
        } catch (RuntimeException invalid) {
            return;
        }
        Thread thread = new Thread(() -> {
            while (true) {
                boolean alive = ProcessHandle.of(parent).map(ProcessHandle::isAlive).orElse(false);
                if (!alive) {
                    Runtime.getRuntime().halt(137);
                }
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ignored) {
                    return;
                }
            }
        }, "codeatlas-watchdog");
        thread.setDaemon(true);
        thread.start();
    }
}
