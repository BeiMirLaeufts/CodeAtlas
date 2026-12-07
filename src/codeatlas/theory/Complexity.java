package codeatlas.theory;

import java.util.ArrayList;
import java.util.List;

/** Messbare Operationszähler für Beispielalgorithmen sowie Rechenhilfen zum Halteproblem. */
public final class Complexity {
    private Complexity() {}

    public enum Algo {
        LINEAR("Lineare Suche (Element fehlt)", "O(n)", 100000),
        BINARY("Binäre Suche (Element fehlt)", "O(log n)", 1 << 24),
        MERGE("Mergesort", "O(n log n)", 200000),
        BUBBLE("Bubblesort (umgekehrte Eingabe)", "O(n²)", 3000),
        TRIPLE("Drei verschachtelte Schleifen", "O(n³)", 150),
        SUBSETS("Alle Teilmengen aufzählen", "O(2ⁿ)", 24),
        FIB("Fibonacci rekursiv (ohne Merken)", "O(φⁿ) ≈ O(1,6ⁿ)", 32);

        public final String label;
        public final String landau;
        public final int maxN;

        Algo(String label, String landau, int maxN) {
            this.label = label;
            this.landau = landau;
            this.maxN = maxN;
        }

        @Override
        public String toString() { return label + "  " + landau; }
    }

    private static long counter;

    /** Zählt die Elementaroperationen (Vergleiche bzw. Schleifendurchläufe bzw. Aufrufe) des Algorithmus für Größe n. */
    public static synchronized long count(Algo algo, int n) {
        counter = 0;
        switch (algo) {
            case LINEAR -> {
                int[] a = new int[n];
                for (int i = 0; i < n; i++) {
                    counter++;
                    if (a[i] == -1) break;
                }
            }
            case BINARY -> {
                int lo = 0;
                int hi = n - 1;
                while (lo <= hi) {
                    counter++;
                    int mid = (lo + hi) >>> 1;
                    // gesuchtes Element ist größer als alle: immer nach rechts
                    lo = mid + 1;
                }
            }
            case MERGE -> {
                int[] a = new int[n];
                for (int i = 0; i < n; i++) a[i] = (int) ((i * 2654435761L) % 1000003);
                mergeSort(a, new int[n], 0, n);
            }
            case BUBBLE -> {
                int[] a = new int[n];
                for (int i = 0; i < n; i++) a[i] = n - i;
                for (int i = 0; i < n - 1; i++) {
                    for (int j = 0; j < n - 1 - i; j++) {
                        counter++;
                        if (a[j] > a[j + 1]) {
                            int t = a[j];
                            a[j] = a[j + 1];
                            a[j + 1] = t;
                        }
                    }
                }
            }
            case TRIPLE -> {
                for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) for (int k = 0; k < n; k++) counter++;
            }
            case SUBSETS -> {
                for (long mask = 0; mask < (1L << n); mask++) counter++;
            }
            case FIB -> fib(n);
        }
        return counter;
    }

    private static void mergeSort(int[] a, int[] tmp, int from, int to) {
        if (to - from < 2) return;
        int mid = (from + to) >>> 1;
        mergeSort(a, tmp, from, mid);
        mergeSort(a, tmp, mid, to);
        int i = from;
        int j = mid;
        int k = from;
        while (i < mid && j < to) {
            counter++;
            tmp[k++] = a[i] <= a[j] ? a[i++] : a[j++];
        }
        while (i < mid) tmp[k++] = a[i++];
        while (j < to) tmp[k++] = a[j++];
        System.arraycopy(tmp, from, a, from, to - from);
    }

    private static long fib(int n) {
        counter++;
        return n < 2 ? n : fib(n - 1) + fib(n - 2);
    }

    /** Idealkurven zum Vergleich. */
    public static double reference(String name, double n) {
        return switch (name) {
            case "n" -> n;
            case "log n" -> Math.log(Math.max(n, 1)) / Math.log(2);
            case "n log n" -> n * Math.log(Math.max(n, 1)) / Math.log(2);
            case "n²" -> n * n;
            case "n³" -> n * n * n;
            case "2ⁿ" -> Math.pow(2, n);
            default -> throw new IllegalArgumentException(name);
        };
    }

    /** Wachstumsfaktor beim Verdoppeln von n: ≈2 linear, ≈4 quadratisch, ≈8 kubisch, riesig bei exponentiell. */
    public static double doublingFactor(Algo algo, int n) {
        return (double) count(algo, 2 * n) / Math.max(1, count(algo, n));
    }

    /** Messreihe n, n·2, n·4 ... (begrenzt auf die Grenze des Algorithmus). */
    public static List<long[]> series(Algo algo, int firstN, int rows) {
        var out = new ArrayList<long[]>();
        long n = firstN;
        for (int i = 0; i < rows && n <= algo.maxN; i++) {
            out.add(new long[]{n, count(algo, (int) n)});
            n = algo == Algo.SUBSETS || algo == Algo.FIB ? n + 2 : n * 2;
        }
        return out;
    }

    /** Schätzt nur aus dem Verdopplungsfaktor die Wachstumsklasse (als Text für Schüler). */
    public static String describeFactor(double factor) {
        if (factor < 1.3) return "fast konstant bzw. logarithmisch";
        if (factor < 2.6) return "linear bzw. n·log n";
        if (factor < 5) return "quadratisch";
        if (factor < 10) return "kubisch";
        return "exponentiell (Faktor wächst mit n)";
    }

    /** Zeit in lesbarer Form bei einer Milliarde Operationen pro Sekunde. */
    public static String humanTime(double operations) {
        double seconds = operations / 1e9;
        if (seconds < 1e-6) return "< 1 µs";
        if (seconds < 1e-3) return String.format("%.1f µs", seconds * 1e6);
        if (seconds < 1) return String.format("%.1f ms", seconds * 1e3);
        if (seconds < 120) return String.format("%.1f s", seconds);
        if (seconds < 7200) return String.format("%.0f min", seconds / 60);
        if (seconds < 172800) return String.format("%.0f h", seconds / 3600);
        double years = seconds / (365.25 * 86400);
        if (years < 1e3) return String.format("%.0f Jahre", Math.max(years, 1));
        if (years < 1.38e10) return String.format("%.1e Jahre", years);
        return String.format("%.1e Jahre (länger als das Alter des Universums)", years);
    }

    // ---------- Halteproblem ----------
    /** Anzahl der Schritte der Collatz-Folge bis 1, -1 beim Überschreiten des Limits. */
    public static long collatzSteps(long n, long limit) {
        long steps = 0;
        while (n != 1) {
            if (steps >= limit) return -1;
            n = n % 2 == 0 ? n / 2 : 3 * n + 1;
            steps++;
        }
        return steps;
    }
}
