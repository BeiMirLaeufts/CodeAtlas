# CodeAtlas im Unterricht: Hinweise für Lehrkräfte

## Zweck

CodeAtlas macht den Ablauf eines Java-Programms sichtbar. Statt nur Ausgaben zu vergleichen, sehen Lernende, welche Zeile
wann läuft, wie sich Datenstrukturen verändern und warum ein Algorithmus eine bestimmte Reihenfolge erzeugt. Die Zeitleiste
erlaubt Rückwärtsgehen und eignet sich für Fehlersuche und Gespräche an der Beamer-Darstellung.

## Vorbereitung

- Auf den Rechnern ein CodeAtlas-Paket installieren (macOS `.dmg`, Windows `.msi`, mit gebündeltem Java) oder ein
  vollständiges JDK 21 und das ZIP mit `CodeAtlas.jar` und Startern verteilen.
- Vor der Stunde einmal starten und **Code ausführen** testen. Die Pakete sind nicht signiert (siehe README: Bestätigung beim ersten Start).
- Es wird nichts ins Netz übertragen. Der Betrieb ist offline möglich.
- Sicherheit: Schülercode läuft mit den Rechten der angemeldeten Person. Für den Unterricht mit eigenem Code ist das üblich;
  fremde Dateien nicht ungeprüft öffnen.

## Bedienung in Kürze

Beispiele laden, **Code ausführen**, mit **Weiter/Zurück**/Regler durch die Aufzeichnung gehen. Reiter *Graph*, *Strukturen*,
*Aufrufe*; rechts *Variablen* und *Ausgabe*. Vollständig in [SCHUELER.md](SCHUELER.md).

Wichtig für die Aufgabenstellung (Version 0.1): Es wird **eine** Java-Datei mit `main` ausgeführt. Der Graph wird über die
Lehr-API `codeatlas.lesson.Graph` (`graph.neighbors(node)`, `Lesson.graph(args)`) bereitgestellt und über die Variablen
`node` und `visited` eingefärbt. Sortierbeispiele mit Arrays und Rekursion laufen ebenfalls, werden aber vorerst nur über
die Variablen-/Strukturansicht dargestellt (Baum- und Rekursionsansicht sind geplant).

## Beispielstunde 1: Breitensuche (BFS), 45 Minuten

1. **Einstieg (5 min):** Graph mit 5 Knoten an die Tafel. Frage: In welcher Reihenfolge besucht man die Knoten ab A?
   Vermutungen sammeln.
2. **Ausführen (10 min):** BFS-Beispiel laden und ausführen. Gemeinsam bis zur Schleife (Zeile `while`) gehen. Beobachten:
   `queue` und `visited` im Reiter *Variablen* und *Strukturen*.
3. **Beobachtungsauftrag (10 min):** Partnerarbeit. Notiere nach jedem Schleifendurchlauf den Inhalt von `queue`. Wann wird ein
   Knoten eingefügt, wann entnommen?
4. **Experiment (10 min):** `queue.remove()` durch `((Deque<String>) queue).removeLast()` ersetzen. Neue Reihenfolge erklären
   (das ist jetzt ein Stack, also DFS-artig).
5. **Sicherung (10 min):** Eigenen Graphen über *Testgraph* eingeben, Vorhersage vor dem Ausführen aufschreiben, prüfen.

Differenzierung: Schnelle Gruppen testen einen **gerichteten** Graphen und erklären, warum manche Knoten nicht erreicht werden.

## Beispielstunde 2: Tiefensuche (DFS) im Vergleich

1. BFS und DFS mit demselben Testgraphen nacheinander ausführen und die `Besuche …`-Ausgaben vergleichen.
2. Fragen: Welche Datenstruktur steckt dahinter (Queue vs. Stack)? Wann ist das Ergebnis gleich, wann verschieden?
3. Transfer: Warum wird in DFS beim Entnehmen und nicht beim Einfügen als besucht markiert (oder umgekehrt)? Im Code ändern und
   die Wirkung an `visited` beobachten.

## Beispielstunde 3: Sortieren (Arrays)

Das Werkzeug lädt beliebigen Java-Code. Beispiel (Bubble Sort) in den Editor einfügen:

```java
public class Main {
    public static void main(String[] args) {
        int[] a = {5, 2, 9, 1, 7};
        for (int i = 0; i < a.length - 1; i++) {
            for (int j = 0; j < a.length - 1 - i; j++) {
                if (a[j] > a[j + 1]) {
                    int t = a[j]; a[j] = a[j + 1]; a[j + 1] = t;
                }
            }
        }
        System.out.println(java.util.Arrays.toString(a));
    }
}
```

Ablauf: Vorhersage des Zustands nach dem ersten Außendurchlauf, dann mit der Zeitleiste prüfen (Reiter *Strukturen* zeigt das
Array). Anschluss: Selection Sort schreiben lassen, Vertauschungen zählen und vergleichen.

## Beispielstunde 4: Rekursion

```java
public class Main {
    static int fakultaet(int n) {
        if (n <= 1) return 1;
        return n * fakultaet(n - 1);
    }
    public static void main(String[] args) {
        System.out.println(fakultaet(4));
    }
}
```

Ablauf: Im Reiter *Aufrufe* wächst der Aufrufstapel mit jedem Aufruf und schrumpft beim Zurückkehren. Mit **Zurück** die
Rückgabewerte nachvollziehen. Impuls: Basisfall entfernen, was passiert (Stapelüberlauf bzw. Schrittlimit)? Fibonacci rekursiv
als Folgeaufgabe: Wie oft wird `fib(2)` aufgerufen?

## Grenzen (Version 0.1)

- Nur Hauptthread, eine Datei, Aufzeichnung auf Zeilenebene, Schrittlimit gegen Endlosschleifen.
- Sammlungen werden als begrenzte Vorschau angezeigt.
- Baumvisualisierung, Maps, mehrdimensionale Arrays, SQL und Schulmodus sind noch offen (siehe PROJEKTSTATUS.txt).

## Rückmeldung

Fehler und Wünsche bitte als Issue im GitHub-Repository melden, möglichst mit dem verwendeten Quelltext.
