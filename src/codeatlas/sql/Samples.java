package codeatlas.sql;

/** Beispieldatenbanken für den Unterricht als SQL-Skripte. */
public enum Samples {
    SCHULE("Schule (Schüler, Kurse, Noten)", """
            -- Beispieldatenbank Schule
            CREATE TABLE kurse (
              id INTEGER PRIMARY KEY,
              name TEXT NOT NULL,
              lehrer TEXT,
              raum TEXT
            );
            CREATE TABLE schueler (
              id INTEGER PRIMARY KEY,
              name TEXT NOT NULL,
              klasse TEXT,
              geburtsjahr INTEGER
            );
            CREATE TABLE noten (
              id INTEGER PRIMARY KEY,
              schueler_id INTEGER,
              kurs_id INTEGER,
              note INTEGER
            );
            INSERT INTO kurse VALUES (1, 'Informatik', 'Frau Kern', 'R101');
            INSERT INTO kurse VALUES (2, 'Mathematik', 'Herr Berg', 'R204');
            INSERT INTO kurse VALUES (3, 'Deutsch', 'Frau Linde', 'R012');
            INSERT INTO kurse VALUES (4, 'Kunst', 'Herr Falk', 'R300');
            INSERT INTO schueler VALUES (1, 'Anna Becker', '10a', 2009);
            INSERT INTO schueler VALUES (2, 'Ben Schulz', '10a', 2009);
            INSERT INTO schueler VALUES (3, 'Clara Wolf', '10b', 2008);
            INSERT INTO schueler VALUES (4, 'David Roth', '10b', 2009);
            INSERT INTO schueler VALUES (5, 'Emma Voigt', '10a', 2010);
            INSERT INTO schueler VALUES (6, 'Felix Arnold', '10b', 2009);
            INSERT INTO noten VALUES (1, 1, 1, 1);
            INSERT INTO noten VALUES (2, 1, 2, 2);
            INSERT INTO noten VALUES (3, 2, 1, 3);
            INSERT INTO noten VALUES (4, 2, 3, 2);
            INSERT INTO noten VALUES (5, 3, 1, 2);
            INSERT INTO noten VALUES (6, 3, 2, 1);
            INSERT INTO noten VALUES (7, 3, 3, 1);
            INSERT INTO noten VALUES (8, 4, 2, 4);
            INSERT INTO noten VALUES (9, 4, 1, 3);
            INSERT INTO noten VALUES (10, 5, 3, 2);
            -- Felix hat noch keine Note.
            """, """
            SELECT s.name, k.name AS kurs, n.note
            FROM schueler s
            JOIN noten n ON n.schueler_id = s.id
            JOIN kurse k ON k.id = n.kurs_id
            WHERE n.note <= 2
            ORDER BY s.name;"""),
    BIBLIOTHEK("Bibliothek (Bücher, Autoren, Ausleihen)", """
            -- Beispieldatenbank Bibliothek
            CREATE TABLE autoren (
              id INTEGER PRIMARY KEY,
              name TEXT NOT NULL,
              land TEXT
            );
            CREATE TABLE buecher (
              id INTEGER PRIMARY KEY,
              titel TEXT NOT NULL,
              autor_id INTEGER,
              jahr INTEGER,
              seiten INTEGER
            );
            CREATE TABLE leser (
              id INTEGER PRIMARY KEY,
              name TEXT NOT NULL,
              stadt TEXT
            );
            CREATE TABLE ausleihen (
              id INTEGER PRIMARY KEY,
              buch_id INTEGER,
              leser_id INTEGER,
              ausgeliehen TEXT,
              zurueck TEXT
            );
            INSERT INTO autoren VALUES (1, 'Michael Ende', 'Deutschland');
            INSERT INTO autoren VALUES (2, 'Astrid Lindgren', 'Schweden');
            INSERT INTO autoren VALUES (3, 'Erich Kästner', 'Deutschland');
            INSERT INTO autoren VALUES (4, 'Cornelia Funke', 'Deutschland');
            INSERT INTO buecher VALUES (1, 'Momo', 1, 1973, 304);
            INSERT INTO buecher VALUES (2, 'Die unendliche Geschichte', 1, 1979, 496);
            INSERT INTO buecher VALUES (3, 'Pippi Langstrumpf', 2, 1945, 160);
            INSERT INTO buecher VALUES (4, 'Ronja Räubertochter', 2, 1981, 256);
            INSERT INTO buecher VALUES (5, 'Emil und die Detektive', 3, 1929, 200);
            INSERT INTO buecher VALUES (6, 'Das doppelte Lottchen', 3, 1949, 144);
            INSERT INTO buecher VALUES (7, 'Tintenherz', 4, 2003, 560);
            INSERT INTO leser VALUES (1, 'Lena Hoffmann', 'Bonn');
            INSERT INTO leser VALUES (2, 'Max Peters', 'Köln');
            INSERT INTO leser VALUES (3, 'Sofia Brandt', 'Bonn');
            INSERT INTO ausleihen VALUES (1, 1, 1, '2026-01-10', '2026-01-24');
            INSERT INTO ausleihen VALUES (2, 3, 1, '2026-02-02', NULL);
            INSERT INTO ausleihen VALUES (3, 1, 2, '2026-02-05', '2026-02-19');
            INSERT INTO ausleihen VALUES (4, 7, 3, '2026-03-01', NULL);
            INSERT INTO ausleihen VALUES (5, 2, 3, '2026-03-04', '2026-03-18');
            INSERT INTO ausleihen VALUES (6, 5, 2, '2026-03-09', NULL);
            """, """
            SELECT a.name, COUNT(*) AS anzahl, AVG(b.seiten) AS durchschnitt
            FROM autoren a
            JOIN buecher b ON b.autor_id = a.id
            GROUP BY a.name
            HAVING COUNT(*) > 1
            ORDER BY anzahl DESC;"""),
    LEER("Leere Datenbank", "-- Leere Datenbank: Lege mit CREATE TABLE eigene Tabellen an.\n", """
            CREATE TABLE tiere (id INTEGER PRIMARY KEY, name TEXT, art TEXT);
            INSERT INTO tiere (name, art) VALUES ('Bello', 'Hund'), ('Mieze', 'Katze');
            SELECT * FROM tiere;""");

    private final String title;
    private final String setup;
    private final String query;

    Samples(String title, String setup, String query) {
        this.title = title;
        this.setup = setup;
        this.query = query;
    }

    /** Skript, das die Tabellen anlegt und füllt. */
    public String setup() { return setup; }

    /** Eine Beispielabfrage, die zum Ausprobieren im Editor steht. */
    public String query() { return query; }

    public Database load() {
        return Database.fromScript(setup);
    }

    @Override
    public String toString() { return title; }
}
