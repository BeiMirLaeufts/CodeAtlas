package codeatlas.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Binärer Heap im Array (Max- oder Min-Heap): Kinder von Index i stehen bei 2i+1 und 2i+2.
 * Alle Operationen liefern ihre Zwischenschritte, damit die Oberfläche sie einzeln zeigen kann.
 */
public final class BinaryHeap {
    /** Höchstens so viele Elemente (Darstellung als Baum bleibt lesbar). */
    public static final int MAX = 31;

    /**
     * Zwischenstand: Array-Inhalt, Grenze des sortierten Bereichs (ab diesem Index fertig sortiert; sonst array.length),
     * Länge des Heap-Bereichs, die beiden gerade verglichenen bzw. getauschten Indizes (−1 = keiner) und eine Erklärung.
     */
    public record Step(int[] array, int heapSize, int a, int b, boolean swapped, String text) {}

    private final List<Integer> data = new ArrayList<>();
    private boolean max;

    public BinaryHeap(boolean max) {
        this.max = max;
    }

    public boolean isMax() {
        return max;
    }

    /** Wechselt zwischen Max- und Min-Heap und stellt die Heap-Eigenschaft neu her (Schritte). */
    public List<Step> setMax(boolean value) {
        if (value == max) return List.of();
        max = value;
        int[] a = array();
        var steps = new ArrayList<Step>();
        buildHeap(a, a.length, steps);
        data.clear();
        for (int v : a) data.add(v);
        return steps;
    }

    public int size() {
        return data.size();
    }

    public boolean isEmpty() {
        return data.isEmpty();
    }

    public int[] array() {
        return data.stream().mapToInt(Integer::intValue).toArray();
    }

    public void clear() {
        data.clear();
    }

    public String kind() {
        return max ? "Max-Heap" : "Min-Heap";
    }

    private String top() {
        return max ? "Maximum" : "Minimum";
    }

    /** true, wenn a vor b stehen muss (beim Max-Heap: a größer). */
    private boolean before(int a, int b) {
        return max ? a > b : a < b;
    }

    public boolean isHeap() {
        return isHeap(array(), data.size(), max);
    }

    public static boolean isHeap(int[] a, int size, boolean max) {
        for (int i = 1; i < size; i++) {
            int p = (i - 1) / 2;
            if (max ? a[p] < a[i] : a[p] > a[i]) return false;
        }
        return true;
    }

    /** Einfügen: hinten anhängen, dann hochsickern (Schritte). */
    public List<Step> insert(int value) {
        if (data.size() >= MAX) throw new IllegalArgumentException("Höchstens " + MAX + " Elemente.");
        var steps = new ArrayList<Step>();
        data.add(value);
        int[] a = array();
        int i = a.length - 1;
        steps.add(new Step(a.clone(), a.length, i, -1, false, value + " wird hinten angehängt (Index " + i + ")."));
        while (i > 0) {
            int p = (i - 1) / 2;
            if (before(a[i], a[p])) {
                swap(a, i, p);
                steps.add(new Step(a.clone(), a.length, p, i, true, "Hochsickern: " + a[p] + (max ? " > " : " < ") + a[i]
                        + " (Elternknoten, Index " + p + ") – tauschen."));
                i = p;
            } else {
                steps.add(new Step(a.clone(), a.length, i, p, false, "Hochsickern beendet: " + a[i] + (max ? " ≤ " : " ≥ ") + a[p]
                        + " (Elternknoten). Heap-Eigenschaft gilt."));
                break;
            }
        }
        if (i == 0 && steps.getLast().swapped()) {
            steps.add(new Step(a.clone(), a.length, 0, -1, false, a[0] + " ist an der Wurzel angekommen: neues " + top() + "."));
        } else if (i == 0) {
            steps.add(new Step(a.clone(), a.length, 0, -1, false, a[0] + " ist die Wurzel."));
        }
        set(a);
        return steps;
    }

    /** Entfernt die Wurzel (Max bzw. Min): letztes Element nach oben, dann versickern (Schritte). */
    public List<Step> removeTop() {
        if (data.isEmpty()) throw new IllegalArgumentException("Der Heap ist leer.");
        var steps = new ArrayList<Step>();
        int[] a = array();
        int topValue = a[0];
        int n = a.length - 1;
        steps.add(new Step(a.clone(), a.length, 0, n, false, top() + " " + topValue + " wird entnommen; das letzte Element "
                + a[n] + " kommt an die Wurzel."));
        a[0] = a[n];
        a = Arrays.copyOf(a, n);
        if (n > 0) {
            steps.add(new Step(a.clone(), n, 0, -1, false, "Jetzt ist die Heap-Eigenschaft an der Wurzel eventuell verletzt."));
            siftDown(a, 0, n, steps);
        } else {
            steps.add(new Step(a.clone(), 0, -1, -1, false, "Der Heap ist jetzt leer."));
        }
        set(a);
        return steps;
    }

    private void set(int[] a) {
        data.clear();
        for (int v : a) data.add(v);
    }

    /** Versickern ab Index i im Bereich [0, size). */
    private void siftDown(int[] a, int i, int size, List<Step> steps) {
        while (true) {
            int l = 2 * i + 1;
            int r = l + 1;
            if (l >= size) {
                steps.add(new Step(a.clone(), size, i, -1, false, "Versickern beendet: " + a[i] + " hat keine Kinder mehr."));
                return;
            }
            int c = r < size && before(a[r], a[l]) ? r : l;
            if (before(a[c], a[i])) {
                swap(a, i, c);
                steps.add(new Step(a.clone(), size, i, c, true, "Versickern: " + (max ? "größeres" : "kleineres") + " Kind " + a[i]
                        + " ist " + (max ? "größer" : "kleiner") + " als " + a[c] + " – tauschen (Index " + i + " ↔ " + c + ")."));
                i = c;
            } else {
                steps.add(new Step(a.clone(), size, i, c, false, "Versickern beendet: " + a[i] + (max ? " ≥ " : " ≤ ")
                        + "beide Kinder. Heap-Eigenschaft gilt."));
                return;
            }
        }
    }

    private void buildHeap(int[] a, int size, List<Step> steps) {
        for (int i = size / 2 - 1; i >= 0; i--) {
            steps.add(new Step(a.clone(), size, i, -1, false, "Heap aufbauen: versickere Index " + i + " (Wert " + a[i] + ")."));
            siftDown(a, i, size, steps);
        }
    }

    /**
     * Heapsort Schritt für Schritt auf einer Kopie: Heap aufbauen, dann wiederholt die Wurzel mit dem letzten
     * Heap-Element tauschen und versickern. Mit Max-Heap entsteht aufsteigende, mit Min-Heap absteigende Ordnung.
     */
    public static List<Step> heapsort(int[] input, boolean max) {
        var helper = new BinaryHeap(max);
        int[] a = input.clone();
        var steps = new ArrayList<Step>();
        steps.add(new Step(a.clone(), a.length, -1, -1, false, "Heapsort mit " + helper.kind() + ": Zuerst wird aus dem Array ein Heap."));
        helper.buildHeap(a, a.length, steps);
        for (int end = a.length - 1; end > 0; end--) {
            swap(a, 0, end);
            steps.add(new Step(a.clone(), end, 0, end, true, helper.top() + " " + a[end] + " tauscht mit dem letzten Heap-Element (Index "
                    + end + ") und gehört jetzt zum sortierten Bereich."));
            helper.siftDown(a, 0, end, steps);
        }
        steps.add(new Step(a.clone(), 0, -1, -1, false, "Fertig: " + Arrays.toString(a)
                + (max ? " ist aufsteigend sortiert." : " ist absteigend sortiert.")));
        return steps;
    }

    private static void swap(int[] a, int i, int j) {
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
    }

    /** Beispielprogramm Heapsort (Max-Heap, aufsteigend) mit den gegebenen Werten. */
    public static String javaCode(int[] values) {
        var list = String.join(", ", Arrays.stream(values).mapToObj(String::valueOf).toList());
        return """
                // Heapsort, im Heap-Werkzeug erzeugt.
                // Das Array wird als Binärbaum gelesen: Die Kinder von Index i stehen bei 2*i+1 und 2*i+2.
                // Tipp: Schritt für Schritt ausführen und in der Strukturansicht das Array beobachten.

                public class Main {
                    static void tausche(int[] a, int i, int j) {
                        int t = a[i];
                        a[i] = a[j];
                        a[j] = t;
                    }

                    // Lässt a[i] im Bereich a[0..groesse-1] nach unten sinken, bis die Max-Heap-Eigenschaft gilt.
                    static void versickern(int[] a, int i, int groesse) {
                        while (2 * i + 1 < groesse) {
                            int kind = 2 * i + 1;                      // linkes Kind
                            if (kind + 1 < groesse && a[kind + 1] > a[kind]) {
                                kind = kind + 1;                       // rechtes Kind ist größer
                            }
                            if (a[i] >= a[kind]) {
                                return;                                // Heap-Eigenschaft gilt
                            }
                            tausche(a, i, kind);
                            i = kind;
                        }
                    }

                    static void heapsort(int[] a) {
                        for (int i = a.length / 2 - 1; i >= 0; i--) {  // 1. Heap aufbauen
                            versickern(a, i, a.length);
                        }
                        for (int ende = a.length - 1; ende > 0; ende--) {
                            tausche(a, 0, ende);                       // 2. Maximum ans Ende
                            versickern(a, 0, ende);                    //    Rest wieder zum Heap machen
                        }
                    }

                    public static void main(String[] args) {
                        int[] werte = {%s};
                        heapsort(werte);
                        for (int wert : werte) {
                            System.out.print(wert + " ");
                        }
                        System.out.println();
                    }
                }
                """.formatted(list);
    }
}
