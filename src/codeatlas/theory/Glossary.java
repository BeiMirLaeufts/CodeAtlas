package codeatlas.theory;

import java.util.List;

/** Glossar mit Kurzdefinitionen. */
public final class Glossary {
    private Glossary() {}

    public record Term(String term, Modul module, String definition) {}

    public static List<Term> all() {
        return List.of(
                new Term("Alphabet Σ", Modul.AUTOMATEN, "Endliche, nichtleere Menge von Zeichen, z. B. {0,1}."),
                new Term("Wort", Modul.AUTOMATEN, "Endliche Folge von Zeichen eines Alphabets. Das leere Wort heißt ε."),
                new Term("Sprache", Modul.AUTOMATEN, "Menge von Wörtern über einem Alphabet, z. B. alle Wörter mit gerade vielen 0."),
                new Term("Zustand", Modul.AUTOMATEN, "Das »Gedächtnis« eines Automaten: Er kann sich nur merken, in welchem Zustand er gerade ist."),
                new Term("DEA", Modul.AUTOMATEN, "Deterministischer endlicher Automat: In jedem Zustand gibt es für jedes Zeichen genau einen Folgezustand."),
                new Term("NEA", Modul.AUTOMATEN, "Nichtdeterministischer endlicher Automat: Es darf mehrere oder keine Folgezustände geben. Ein Wort wird akzeptiert, wenn mindestens ein Weg zu einem Endzustand führt."),
                new Term("ε-Übergang", Modul.AUTOMATEN, "Übergang, der kein Zeichen liest. Der Automat darf ihn »spontan« nehmen."),
                new Term("Endzustand", Modul.AUTOMATEN, "Akzeptierender Zustand: Endet das Wort dort, wird es akzeptiert."),
                new Term("Potenzmengenkonstruktion", Modul.AUTOMATEN, "Verfahren, einen NEA in einen DEA zu verwandeln: Die Zustände des DEA sind Mengen von NEA-Zuständen."),
                new Term("Minimierung", Modul.AUTOMATEN, "Zusammenlegen von Zuständen, die sich nicht unterscheiden lassen. Ergebnis: der kleinste DEA für dieselbe Sprache."),
                new Term("Reguläre Sprache", Modul.AUTOMATEN, "Sprache, die ein endlicher Automat erkennt – oder gleichwertig ein regulärer Ausdruck beschreibt."),
                new Term("Regulärer Ausdruck", Modul.REGEX, "Kompakte Beschreibung einer Sprache mit Verkettung, Auswahl |, Wiederholung * (beliebig oft), + (mindestens einmal) und ? (optional)."),
                new Term("Thompson-Konstruktion", Modul.REGEX, "Systematische Umwandlung eines regulären Ausdrucks in einen NEA: Jeder Operator baut ein kleines Bauteil mit ε-Übergängen."),
                new Term("Wortproblem", Modul.REGEX, "Frage: Gehört ein gegebenes Wort zur Sprache? Für reguläre und kontextfreie Sprachen ist sie effizient lösbar."),
                new Term("Kontextfreie Grammatik", Modul.GRAMMATIK, "Regelsystem mit Nichtterminalen (Großbuchstaben), Terminalen, Startsymbol und Regeln A → α. Sie erzeugt eine Sprache durch Ableiten."),
                new Term("Ableitung", Modul.GRAMMATIK, "Folge von Regelanwendungen, die vom Startsymbol zu einem Wort führt."),
                new Term("Linksableitung", Modul.GRAMMATIK, "Ableitung, die immer das am weitesten links stehende Nichtterminal ersetzt. Rechtsableitung analog von rechts."),
                new Term("Ableitungsbaum", Modul.GRAMMATIK, "Baum, dessen Wurzel das Startsymbol ist, dessen innere Knoten Nichtterminale sind und dessen Blätter von links nach rechts das Wort ergeben."),
                new Term("Mehrdeutigkeit", Modul.GRAMMATIK, "Eine Grammatik ist mehrdeutig, wenn es für ein Wort mindestens zwei verschiedene Ableitungsbäume gibt (z. B. a+a*a ohne Punkt-vor-Strich-Regel)."),
                new Term("Chomsky-Normalform", Modul.GRAMMATIK, "Grammatik, in der jede Regel A → BC oder A → a lautet. Voraussetzung für den CYK-Algorithmus."),
                new Term("CYK-Algorithmus", Modul.GRAMMATIK, "Dynamische Programmierung: Die Tabelle merkt sich, welche Nichtterminale jedes Teilwort erzeugen. Laufzeit O(n³)."),
                new Term("Parser", Modul.GRAMMATIK, "Programm, das zu einem Wort einen Ableitungsbaum sucht (Compilerbau)."),
                new Term("Kellerautomat", Modul.KELLER, "Endlicher Automat mit zusätzlichem Speicher, dem Keller (Stapel). Ein Übergang liest ein Eingabezeichen (oder ε) und das oberste Kellersymbol und ersetzt dieses durch ein Kellerwort. Kellerautomaten erkennen genau die kontextfreien Sprachen."),
                new Term("Keller (Stapel)", Modul.KELLER, "Speicher nach dem LIFO-Prinzip: Nur das oberste Symbol ist sichtbar. Ein Übergang »a, X / YX« legt Y auf X, »a, X / ε« entfernt X."),
                new Term("Kellerstartsymbol", Modul.KELLER, "Symbol, das zu Beginn allein im Keller liegt (hier meist #). Liegt es wieder oben, ist der Keller »leer bis auf den Boden«."),
                new Term("Konfiguration", Modul.KELLER, "Momentaufnahme eines Kellerautomaten: (Zustand, noch zu lesende Eingabe, Kellerinhalt), z. B. (q0, abb, AA#). Ein Rechenschritt führt von einer Konfiguration zur nächsten."),
                new Term("Akzeptanz durch Endzustand", Modul.KELLER, "Ein Kellerautomat akzeptiert ein Wort, wenn er es vollständig gelesen hat und sich (eventuell nach ε-Übergängen) in einem Endzustand befindet. Der Kellerinhalt ist dabei egal."),
                new Term("Deterministischer Kellerautomat", Modul.KELLER, "Zu jeder Konfiguration gibt es höchstens einen möglichen Übergang. Manche kontextfreien Sprachen (z. B. Palindrome ohne Mittelzeichen) brauchen Nichtdeterminismus."),
                new Term("Turingmaschine", Modul.TURING, "Rechenmodell mit unendlichem Band, Schreib-Lese-Kopf und endlich vielen Zuständen. Jeder Schritt: lesen, schreiben, Kopf bewegen, Zustand wechseln."),
                new Term("Band / Blank", Modul.TURING, "Das Band besteht aus Zellen; unbeschriebene Zellen enthalten das Blank (hier _)."),
                new Term("Übergangsfunktion δ", Modul.TURING, "Tabelle (Zustand, gelesenes Zeichen) → (neuer Zustand, geschriebenes Zeichen, Bewegung L/R/N)."),
                new Term("Church-Turing-These", Modul.TURING, "Alles, was man intuitiv berechnen kann, kann auch eine Turingmaschine berechnen."),
                new Term("Laufzeit / Operationszähler", Modul.KOMPLEXITAET, "Anzahl der Elementarschritte eines Algorithmus in Abhängigkeit von der Eingabegröße n."),
                new Term("Landau-Notation O(…)", Modul.KOMPLEXITAET, "Beschreibt die Wachstumsordnung ohne Konstanten: 3n²+5n ist O(n²)."),
                new Term("Polynomiell / exponentiell", Modul.KOMPLEXITAET, "Polynomiell: höchstens nᵏ. Exponentiell: 2ⁿ und schneller. Exponentielle Algorithmen sind schon für kleine n unbrauchbar."),
                new Term("Entscheidbar", Modul.KOMPLEXITAET, "Ein Problem ist entscheidbar, wenn ein Algorithmus es für jede Eingabe in endlicher Zeit mit Ja oder Nein beantwortet."),
                new Term("Halteproblem", Modul.KOMPLEXITAET, "Frage, ob ein Programm bei einer Eingabe irgendwann hält. Turing bewies: Kein Algorithmus kann das für alle Programme entscheiden."),
                new Term("Diagonalisierung", Modul.KOMPLEXITAET, "Beweisidee: Konstruiere ein Programm, das das Gegenteil dessen tut, was ein angeblicher Halte-Entscheider über es vorhersagt.")
        );
    }
}
