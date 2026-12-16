# CodeAtlas: Kurzanleitung für Schülerinnen und Schüler

## Was ist CodeAtlas?

Du schreibst ein Java-Programm, startest es und kannst danach **Schritt für Schritt** zusehen, was passiert:
welche Zeile gerade dran ist, welche Werte die Variablen haben und wie sich Graph, Queue oder Stack verändern.
Du kannst auch **rückwärts** gehen.

## In fünf Schritten

1. Starte CodeAtlas. Oben links unter **Beispiele** findest du BFS (Breitensuche) und DFS (Tiefensuche).
2. Klicke **Code ausführen**. Das Programm läuft einmal komplett durch und wird dabei aufgezeichnet.
3. Mit **Weiter** und **Zurück** gehst du einen Schritt. Mit dem Regler unten springst du direkt, **Abspielen** läuft automatisch.
4. Schau gleichzeitig auf drei Dinge:
   - die **orange markierte Zeile** im Quellcode (sie wird als Nächstes ausgeführt),
   - den **Graphen** (markierter Knoten, gelesene Kanten),
   - die **Variablen** rechts (zum Beispiel `queue` und `visited`). Im Reiter **Ausgabe** steht, was `System.out.println` schreibt.
5. Verändere den Code und führe ihn neu aus. Die alte Aufzeichnung verschwindet, sobald du etwas änderst.

## Rundgang

Beim ersten Start zeigt dir ein kurzer **Rundgang** die wichtigsten Stellen von CodeAtlas: Editor, „Code ausführen“,
Zeitleiste, Zustand, Fehlerhilfe, SQL, Theoretische Informatik und den Schulmodus. Mit **Weiter** und **Zurück** (oder
den Pfeiltasten und Enter) gehst du durch die Schritte, mit **Überspringen** (oder Esc) beendest du ihn. Du kannst
ihn jederzeit wieder starten über **Hilfe ▾ → Rundgang starten**. Dort findest du auch alle Tastenkürzel.

## Eigenen Graphen testen

Klicke **Testgraph**, trage Knoten, Kanten und den Startknoten ein und wähle gerichtet oder ungerichtet.
Danach noch einmal **Code ausführen**.

Für Bäume stellst du im Testgraph-Editor den Modus **Baum** oder **BST** ein und probierst die Beispiele
„Bäume: …“ (Preorder, Inorder, Postorder, Ebenen, Höhe) mit deinem eigenen Baum aus. Im Programm liefern
`graph.root()`, `graph.children(knoten)` sowie `graph.left(knoten)` und `graph.right(knoten)` (oder `null`) die Struktur.

## Aufgaben zum Ausprobieren

- Was ist der Unterschied zwischen Queue (BFS) und Stack (DFS) in der Besuchsreihenfolge?
- Ersetze in BFS `queue.remove()` durch `((Deque<String>) queue).removeLast()`. Welche Reihenfolge entsteht jetzt, und warum?
- Entferne die Prüfung `visited.add(next)`. Was passiert bei einem Graphen mit Kreis?

## Typische Fehler

| Meldung / Problem | Ursache und Lösung |
| --- | --- |
| Rote Fehlermeldung beim Ausführen mit Zeilennummer | Syntaxfehler, z. B. Semikolon oder Klammer fehlt. Die Zeile ansehen, korrigieren, neu ausführen. |
| Das Programm bricht mit einer Exception ab | Laufzeitfehler, z. B. `NullPointerException`. Mit **Zurück** bis kurz vor die Stelle gehen und die Variablen prüfen. |
| „Schrittlimit erreicht“ / Lauf wird abgebrochen | Wahrscheinlich eine Endlosschleife: Wird die Schleifenbedingung je falsch? Wird `visited` gepflegt? |
| Der Graph bleibt leer oder unmarkiert | Der Graph färbt `node` und `visited` ein. Verwende diese Variablennamen und lies Nachbarn über `graph.neighbors(node)`. |
| Der Regler ist grau | Es gibt noch keine Aufzeichnung (nicht ausgeführt) oder du hast nach dem Ausführen den Code geändert. Neu ausführen. |
| Klasse heißt anders als `Main` | Die öffentliche Klasse muss so heißen wie die Datei, und eine Klasse braucht `public static void main(String[] args)`. Mehrere Dateien gehen über einen Projektordner („Öffnen“ → Ordner wählen). |
| Programm startet nicht (Doppelklick auf Starter) | Das JDK 21 fehlt oder ist nur eine JRE. Die Meldung im Fenster sagt, was zu tun ist; im Zweifel die Lehrkraft fragen. |

## Gut zu wissen

- CodeAtlas führt deinen Code wirklich aus. Lade nur Programme, denen du vertraust.
- Gespeichert wird nur, wenn du **Speichern** klickst.
