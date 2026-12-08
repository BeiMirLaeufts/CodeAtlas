package codeatlas.school.online;

/** Einstellbare Sicherheitsparameter (Standardwerte für den Betrieb; {@link #forTests()} macht Tests schnell). */
public final class Security {
    /** PBKDF2-Iterationen für neue Konten. */
    public static volatile int iterations = 310_000;
    /** Konten mit weniger Iterationen werden beim Login abgelehnt (Schutz vor abgesenkter Härte). */
    public static volatile int minIterations = 100_000;
    /** Basiswartezeit nach einem Fehlversuch (verdoppelt sich je Fehlversuch, höchstens 8 s). */
    public static volatile long failDelayMs = 400;
    /** Fehlversuche bis zur lokalen Sperre. */
    public static volatile int maxFailures = 5;
    /** Dauer der lokalen Sperre. */
    public static volatile long lockMillis = 10 * 60_000L;
    /** Mindestlänge neuer Passwörter. */
    public static final int MIN_PASSWORD = 8;

    private Security() {}

    public static void forTests() {
        iterations = 1000;
        minIterations = 1;
        failDelayMs = 0;
    }
}
