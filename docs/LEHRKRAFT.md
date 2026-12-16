# CodeAtlas im Unterricht: Hinweise für Lehrkräfte

## Zweck

CodeAtlas macht den Ablauf eines Java-Programms sichtbar. Statt nur Ausgaben zu vergleichen, sehen Lernende, welche Zeile
wann läuft, wie sich Datenstrukturen verändern und warum ein Algorithmus eine bestimmte Reihenfolge erzeugt. Die Zeitleiste
erlaubt Rückwärtsgehen und eignet sich für Fehlersuche und Gespräche an der Beamer-Darstellung.

## Vorbereitung

- Auf den Rechnern ein CodeAtlas-Paket installieren (macOS `.dmg`, Windows `.msi`, mit gebündeltem Java) oder ein
  vollständiges JDK 21 und das ZIP mit `CodeAtlas.jar` und Startern verteilen.
- Vor der Stunde einmal starten und **Code ausführen** testen. Die Pakete sind nicht signiert (siehe README: Bestätigung beim ersten Start).
- Es wird nichts ins Netz übertragen, außer Sie nutzen den Schulmodus **Klasse online** (siehe unten). Der Betrieb ist offline möglich.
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

## Bäume selbst bauen: Baum-Modus und binärer Suchbaum

**Bedienung.** Im **Testgraph**-Editor den Modus von **Graph** auf **Baum** oder **Binärer Suchbaum** umschalten. Im Baum-Modus
fügt **Kind hinzufügen** unter dem gewählten Knoten ein neues Kind an; die Reihenfolge der Kinder (links nach rechts)
ist die Reihenfolge, in der die Programme sie sehen. Im Suchbaum-Modus Zahlen ins Eingabefeld schreiben und **Einfügen** drücken; sie werden nach der
Suchbaum-Regel eingefügt (kleiner links, größer rechts). **Suchen**, **Löschen**, **Zufällig**, **Entartet (sortiert
einfügen)** und **Leeren** stehen daneben; **Als Java-Code übernehmen** schreibt ein lauffähiges Programm mit eigener
Klasse `Knoten` in den Editor. Der Startknoten ist die Wurzel. Danach ein Beispiel unter
**Beispiele → Bäume: …** wählen und **Code ausführen**; das Beispiel läuft mit dem selbst gebauten Baum.

Im Programm stehen `graph.root()`, `graph.children(k)` (in Reihenfolge), `graph.left(k)`/`graph.right(k)` (`null`,
wenn das Kind fehlt) und `graph.isTree()` zur Verfügung. In Textdateien steht ein fehlendes linkes Kind als
`kante P -`.

**Unterrichtsidee 1: Vorhersagen, dann prüfen.** Die Lernenden schreiben für einen an der Tafel gezeigten Baum die
Pre-, In- und Postorder sowie die Ebenenreihenfolge auf, bauen den Baum im Editor nach und vergleichen mit der
Ausgabe. Variation: zwei Kinder vertauschen und erneut vorhersagen – welche Reihenfolgen ändern sich, welche nicht?

**Unterrichtsidee 2: Entarteter vs. ausgeglichener BST.** Die Werte 1 bis 7 einmal sortiert (1, 2, …, 7) und einmal
in der Reihenfolge 4, 2, 6, 1, 3, 5, 7 einfügen. Mit **Höhe eines Baums** vergleichen (6 gegen 2) und über die
Suchkosten diskutieren; **Inorder** liefert in beiden Fällen dieselbe sortierte Folge.

## Schulmodus: Klasse online
## NRW-Abiturklassen (Zentralabitur Informatik)

CodeAtlas bringt die Klassen aus den Materialien zum Zentralabitur NRW mit – als eigene Umsetzung nach der
öffentlichen Schnittstellenbeschreibung: `List`, `Queue`, `Stack`, `BinaryTree`, `BinarySearchTree` mit
`ComparableContent`, `Graph`, `Vertex`, `Edge` sowie `DatabaseConnector` und `QueryResult`. Schülerinnen und
Schüler programmieren damit wie in der Klausur, ohne `import`.

- **Automatisch:** Benutzt ein Programm (im Standardpaket, ohne `package`) einen dieser Namen, kompiliert CodeAtlas
  die passenden Klassen dazu. Eigene Klassen gleichen Namens und Einzelimporte wie `import java.util.List;` haben
  Vorrang; bei `import java.util.*;` wird die Abitur-`List` nur genommen, wenn typische Methoden wie `toFirst()` oder
  `hasAccess()` vorkommen.
- **Schalter:** *Ansicht → NRW-Abiturklassen bereitstellen* stellt immer alle Klassen bereit.
- **Aufzeichnung:** Schritte innerhalb der Abiturklassen werden übersprungen; man sieht nur den eigenen Code.
- **Darstellung:** `List`, `Queue` und `Stack` erscheinen im Tab *Strukturen* als Karten, bei der `List` ist das
  aktuelle Element markiert („aktuell“). Bäume erscheinen im Heap als Baum. Ein `Graph` wird automatisch in der
  Graphansicht gezeichnet (markierte Knoten wie besucht, markierte Kanten hervorgehoben, Gewichte an den Kanten),
  solange keine eigenen Graphrollen gesetzt sind. Ein `QueryResult` erscheint als Tabelle.
- **Datenbank:** `DatabaseConnector` arbeitet gegen die eingebaute SQL-Engine. IP, Port, Benutzer und Passwort
  werden ignoriert, der Datenbankname wählt die Beispieldatenbank (`schule`, `bibliothek`, `leer`; sonst `schule`).
- **Beispiele:** Menü *Beispiele → NRW-Abitur* (List, Stack-Klammerprüfung, Queue, Suchbaum, Tiefensuche mit
  Markierungen, Datenbankabfrage).

Maßgeblich für die Klausur bleibt die offizielle Dokumentation; die CodeAtlas-Umsetzung folgt den dort beschriebenen
Methoden und Randfällen (z. B. `null` wird nie eingefügt, `remove()` am Listenende lässt kein aktuelles Element).

## Schulmodus: Klasse online (GitHub)

Gemeinsamer Speicher je Klasse ist wahlweise ein **WebDAV-Ordner** (z. B. Schul-Nextcloud, Logineo NRW; empfohlen),
ein **gemeinsamer Ordner** (Netzlaufwerk, Sync-Ordner) oder ein **privates GitHub-Repository** (US-Anbieter, nur mit
Freigabe). Einen eigenen Server braucht es nicht.
**Datenschutz (bitte vor dem Einsatz lesen):** [DATENSCHUTZ.md](DATENSCHUTZ.md).
Technik und Sicherheitsmodell: [SCHULMODUS-ONLINE.md](SCHULMODUS-ONLINE.md).

0. **Klasse einrichten (Lehrkraft) …** fragt zuerst nach dem **Speicherort**. WebDAV: Adresse des (vorher angelegten)
   Klassenordners, Benutzername, App-Passwort. Ordner: Pfad wählen. Danach Klassenname, Lehrkraft-Passwort,
   **Klasse einrichten**, Klassencode kopieren, Schlüsseldatei sichern, **Fertig**. Für GitHub geht es mit
   **Weiter zu GitHub …** in den Assistenten aus Schritt 1.
1. GitHub: Oben auf **Schule** klicken, **Klasse online** wählen, **Weiter**, dann **Klasse einrichten (Lehrkraft) …**.
   Der Assistent hat vier Schritte: *GitHub-Zugang* (Token erzeugen, **Token prüfen**), Repository (ein öffentliches
   Repository wird abgelehnt), Klassenname und Lehrkraft-Passwort, *Klassencode* (**Klassencode kopieren**,
   **Als Textdatei speichern …**, **Schlüsseldatei sichern …**). Mit **Fertig** geht es zur Anmeldung als `lehrkraft`.
2. Reiter **Klasse**: **Konto anlegen …** oder **Liste importieren …** (eine Zeile je Person:
   `Name;Benutzername;Startpasswort`, nur der Name ist Pflicht). Als Benutzername ein **Pseudonym** verwenden (leer
   lassen ergibt `s01`, `s02`, …); der Name wird nur verschlüsselt gespeichert. Die Startpasswörter erscheinen **nur einmal** auf den
   Zugangsblättern (kopieren, speichern, drucken). Außerdem **Passwort zurücksetzen**, **Sperren / Entsperren**, **Löschen …**.
3. Reiter **Aufgaben**: **Neue Aufgabe …** legt einen Entwurf an, **Veröffentlichen …** gibt ihn für alle oder ausgewählte
   Schülerinnen und Schüler frei (mit Frist), **Zurückziehen** nimmt ihn zurück. **Probelauf (Editor)** testet die Aufgabe
   mit dem Code im Editor.
4. Reiter **Abgaben**: Aufgabe wählen, **Alle auswerten** (inklusive versteckter Tests), Note und Kommentar eintragen und
   **Rückmeldung senden**, oder **Noten vorschlagen** für alle ausgewerteten Abgaben ohne Note. **Code ansehen** lädt eine
   Abgabe in den Editor. Ein Warnsymbol in der Statusspalte zeigt eine Abgabe mit ungültiger Signatur oder unlesbarem Inhalt.
5. Zweiter Rechner: dort beim Anmelden **Schlüsseldatei der Lehrkraft importieren …** wählen.
6. Schuljahresende: Reiter **Klasse** → **Klasse archivieren und löschen …** speichert Klassenliste, Abgaben und Noten
   als ZIP auf Ihrem Rechner und löscht danach alle Daten der Klasse im gemeinsamen Speicher.

Wichtig: Der Klassencode enthält den Schreibzugang zum Speicher (Token bzw. App-Passwort). Er gehört nur an die Klasse.

## Grenzen (Version 0.1)

- Nur Hauptthread, eine Datei, Aufzeichnung auf Zeilenebene, Schrittlimit gegen Endlosschleifen.
- Sammlungen werden als begrenzte Vorschau angezeigt.
- Offene Punkte (GitHub-Anbindung des Schulmodus, Notarisierung der Pakete u. a.) stehen in PROJEKTSTATUS.txt.

## Rückmeldung

Fehler und Wünsche bitte als Issue im GitHub-Repository melden, möglichst mit dem verwendeten Quelltext.

## Export, Präsentation, Vorhersagen

- **Exportieren ▾** (Java-Tab, Zeitleiste): Graph, Strukturen, Aufrufbaum, Quellcode mit markierter Zeile oder Variablentabelle als PNG (doppelte Auflösung) oder PDF. Exportiert wird immer im hellen Design – druckfreundlich, auch wenn die Oberfläche dunkel ist.
- **Ablauf als PDF (Bildserie)**: Von/Bis/jeder n-te Schritt; je Schritt eine Seite mit Schrittnummer, Code-Ausschnitt (markierte Zeile) und Visualisierung – direkt für Arbeitsblätter.
- **SQL** und **Automaten**: Knopf „Als Bild speichern“ (Stufentabelle bzw. Automat).
- **Präsentationsmodus** (F12, Strg+Umschalt+P oder Ansicht ▾): Werkzeugleiste und Zustandsspalte verschwinden, Schrift wird groß. Weiter mit →, ↓, Leertaste, Bild↓ (Presenter-Fernbedienung), zurück mit ←, ↑, Bild↑; Pos1/Ende; Esc beendet. (F11 bleibt „Schritt weiter“.)
- **Vorhersagen ▸**: Vor ausgewählten Schritten fragt CodeAtlas z. B. „Welchen Wert hat summe nach Zeile 7?“ oder „Welcher Knoten wird als Nächstes besucht?“. Antwort eingeben, dann Auflösung mit Trefferquote. Abstand einstellbar (1/3/5/10 Schritte), abschaltbar. Funktioniert mit allen Beispielen.
