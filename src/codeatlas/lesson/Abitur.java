package codeatlas.lesson;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Die Klassen aus den Materialien zum Zentralabitur NRW (List, Queue, Stack, BinaryTree, BinarySearchTree,
 * ComparableContent, Graph, Vertex, Edge, DatabaseConnector, QueryResult), eigenständig nach der öffentlichen
 * Schnittstellenbeschreibung umgesetzt. Sie liegen als Quelltext im Standardpaket vor und werden nur dann zum
 * Schülerprojekt dazukompiliert, wenn das Programm sie benutzt oder der Schalter „NRW-Abiturklassen
 * bereitstellen" an ist. So bleibt {@code java.util.List} in allen anderen Programmen unberührt.
 */
public final class Abitur {
    private Abitur() {}

    private static final String PREF_KEY = "abiturClasses";
    private static volatile Boolean always;

    /** Schalter aus der Ansicht: immer bereitstellen (true) oder nur bei Bedarf (false, Standard). */
    public static boolean always() {
        if (always == null) {
            boolean stored = false;
            try {
                stored = java.util.prefs.Preferences.userNodeForPackage(Abitur.class).getBoolean(PREF_KEY, false);
            } catch (RuntimeException | Error ignored) {
                // Ohne Einstellungsspeicher gilt der Standard.
            }
            always = stored;
        }
        return always;
    }

    public static void setAlways(boolean value) {
        always = value;
        try {
            java.util.prefs.Preferences.userNodeForPackage(Abitur.class).putBoolean(PREF_KEY, value);
        } catch (RuntimeException | Error ignored) {
            // Der Schalter gilt dann nur bis zum Neustart.
        }
    }

    /** Welche Klassen eine Klasse zusätzlich braucht. */
    private static final Map<String, List<String>> NEEDS = Map.of(
            "Graph", List.of("List", "Vertex", "Edge"),
            "Edge", List.of("Vertex"),
            "BinarySearchTree", List.of("ComparableContent"),
            "DatabaseConnector", List.of("QueryResult"),
            "QueryResult", List.of("DatabaseConnector"));

    /** Klassen, deren Name auch in einem üblichen Import vorkommt (java.util.*, codeatlas.lesson.*). */
    private static final Map<String, Pattern> WILDCARD = Map.of(
            "List", Pattern.compile("(?m)^\\s*import\\s+java\\.util\\.\\*\\s*;"),
            "Queue", Pattern.compile("(?m)^\\s*import\\s+java\\.util\\.\\*\\s*;"),
            "Stack", Pattern.compile("(?m)^\\s*import\\s+java\\.util\\.\\*\\s*;"),
            "Graph", Pattern.compile("(?m)^\\s*import\\s+codeatlas\\.lesson\\.\\*\\s*;"),
            "Edge", Pattern.compile("(?m)^\\s*import\\s+codeatlas\\.lesson\\.Graph\\.\\*\\s*;"));

    /** Methoden, die es nur in den Abiturklassen gibt; sie entscheiden bei Namensgleichheit mit java.util. */
    private static final Map<String, Pattern> TYPICAL = Map.of(
            "List", Pattern.compile("\\.(toFirst|toLast|hasAccess|getContent|setContent|concat)\\s*\\("),
            "Queue", Pattern.compile("\\.(enqueue|dequeue|front)\\s*\\("),
            "Stack", Pattern.compile("\\.top\\s*\\("),
            "Graph", Pattern.compile("\\.(addVertex|getVertex|getVertices|setAllVertexMarks|getNeighbours)\\s*\\("),
            "Edge", Pattern.compile("\\.(getVertices|setMark|isMarked|getWeight)\\s*\\("));

    /** Alle Abiturklassen in Abhängigkeitsreihenfolge. */
    public static List<String> names() {
        return List.copyOf(SOURCES.keySet());
    }

    /** Quelltext der Klasse (Dateiname ohne .java), z. B. source("List"). */
    public static String source(String name) {
        return SOURCES.get(name);
    }

    /**
     * Die Klassen, die zum Projekt dazukompiliert werden. Klassen, die das Projekt selbst definiert oder per
     * Einzelimport einbindet, werden nie ergänzt.
     */
    public static Set<String> needed(Map<String, String> files, boolean always) {
        var defined = new LinkedHashSet<String>();
        var code = new StringBuilder();
        boolean packaged = false;
        for (var entry : files.entrySet()) {
            String path = entry.getKey();
            String name = path.substring(path.lastIndexOf('/') + 1);
            if (name.endsWith(".java")) defined.add(name.substring(0, name.length() - 5));
            String text = strip(entry.getValue());
            var declared = Pattern.compile("\\b(?:class|interface|enum|record)\\s+(\\w+)").matcher(text);
            while (declared.find()) defined.add(declared.group(1));
            if (Pattern.compile("(?m)^\\s*package\\s").matcher(text).find()) packaged = true;
            code.append(text).append('\n');
        }
        String all = code.toString();
        var wanted = new LinkedHashSet<String>();
        for (String name : SOURCES.keySet()) {
            if (defined.contains(name)) continue;
            if (Pattern.compile("(?m)^\\s*import\\s+[\\w.]+\\." + name + "\\s*;").matcher(all).find()) {
                defined.add(name);
                continue;
            }
            if (always) {
                wanted.add(name);
                continue;
            }
            if (packaged || !Pattern.compile("(?<![.\\w])" + name + "\\b").matcher(all).find()) continue;
            Pattern wildcard = WILDCARD.get(name);
            if (wildcard != null && wildcard.matcher(all).find() && !TYPICAL.get(name).matcher(all).find()) continue;
            wanted.add(name);
        }
        boolean grown = true;
        while (grown) {
            grown = false;
            for (String name : List.copyOf(wanted)) {
                for (String need : NEEDS.getOrDefault(name, List.of())) {
                    if (defined.contains(need)) {
                        // Abhängigkeit vom Projekt verdeckt (eigene Klasse oder Import): Klasse nicht ergänzen.
                        if (wanted.remove(name)) grown = true;
                    } else if (wanted.add(need)) {
                        grown = true;
                    }
                }
            }
        }
        var ordered = new LinkedHashSet<String>();
        for (String name : SOURCES.keySet()) if (wanted.contains(name)) ordered.add(name);
        return ordered;
    }

    /** Muster für die Schrittaufzeichnung: Schritte in diesen Klassen werden übersprungen. */
    public static List<String> hiddenPatterns(Set<String> provided) {
        var patterns = new ArrayList<String>();
        for (String name : provided) {
            patterns.add(name);
            patterns.add(name + "$*");
        }
        if (provided.contains("DatabaseConnector")) {
            // Die SQL-Engine dahinter wird nicht schrittweise aufgezeichnet.
            patterns.add("codeatlas.lesson.Abitur*");
            patterns.add("codeatlas.sql.*");
        }
        return patterns;
    }

    private static String strip(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//.*$", "")
                .replaceAll("\"(?:[^\"\\\\\\n]|\\\\.)*\"", "\"\"");
    }

    private static final Map<String, String> SOURCES = new LinkedHashMap<>();

    static {
        SOURCES.put("List", """
                /**
                 * NRW-Abiturklasse List (CodeAtlas-Umsetzung nach der Schnittstellenbeschreibung).
                 * Lineare Liste mit einem aktuellen Element; null wird nie eingefügt.
                 */
                public class List<ContentType> {
                    private static final class ListNode<T> {
                        private T content;
                        private ListNode<T> next;

                        private ListNode(T content) {
                            this.content = content;
                        }
                    }

                    private ListNode<ContentType> first;
                    private ListNode<ContentType> last;
                    private ListNode<ContentType> current;

                    public List() {
                    }

                    public boolean isEmpty() {
                        return first == null;
                    }

                    public boolean hasAccess() {
                        return current != null;
                    }

                    public void next() {
                        if (current != null) {
                            current = current.next;
                        }
                    }

                    public void toFirst() {
                        current = first;
                    }

                    public void toLast() {
                        current = last;
                    }

                    public ContentType getContent() {
                        return current == null ? null : current.content;
                    }

                    public void setContent(ContentType pContent) {
                        if (pContent != null && current != null) {
                            current.content = pContent;
                        }
                    }

                    public void insert(ContentType pContent) {
                        if (pContent == null) {
                            return;
                        }
                        if (current != null) {
                            ListNode<ContentType> node = new ListNode<>(pContent);
                            node.next = current;
                            if (current == first) {
                                first = node;
                            } else {
                                previous(current).next = node;
                            }
                        } else if (isEmpty()) {
                            append(pContent);
                        }
                    }

                    public void append(ContentType pContent) {
                        if (pContent == null) {
                            return;
                        }
                        ListNode<ContentType> node = new ListNode<>(pContent);
                        if (isEmpty()) {
                            first = node;
                        } else {
                            last.next = node;
                        }
                        last = node;
                    }

                    public void concat(List<ContentType> pList) {
                        if (pList == null || pList == this || pList.isEmpty()) {
                            return;
                        }
                        if (isEmpty()) {
                            first = pList.first;
                        } else {
                            last.next = pList.first;
                        }
                        last = pList.last;
                        pList.first = null;
                        pList.last = null;
                        pList.current = null;
                    }

                    public void remove() {
                        if (current == null) {
                            return;
                        }
                        if (current == first) {
                            first = current.next;
                            if (first == null) {
                                last = null;
                            }
                        } else {
                            ListNode<ContentType> before = previous(current);
                            before.next = current.next;
                            if (current == last) {
                                last = before;
                            }
                        }
                        ListNode<ContentType> following = current.next;
                        current.next = null;
                        current = following;
                    }

                    private ListNode<ContentType> previous(ListNode<ContentType> node) {
                        ListNode<ContentType> walker = first;
                        while (walker != null && walker.next != node) {
                            walker = walker.next;
                        }
                        return walker;
                    }
                }
                """);
        SOURCES.put("Queue", """
                /** NRW-Abiturklasse Queue (Schlange, FIFO). null wird nicht eingefügt. */
                public class Queue<ContentType> {
                    private static final class QueueNode<T> {
                        private final T content;
                        private QueueNode<T> next;

                        private QueueNode(T content) {
                            this.content = content;
                        }
                    }

                    private QueueNode<ContentType> head;
                    private QueueNode<ContentType> tail;

                    public Queue() {
                    }

                    public boolean isEmpty() {
                        return head == null;
                    }

                    public void enqueue(ContentType pContent) {
                        if (pContent == null) {
                            return;
                        }
                        QueueNode<ContentType> node = new QueueNode<>(pContent);
                        if (head == null) {
                            head = node;
                        } else {
                            tail.next = node;
                        }
                        tail = node;
                    }

                    public void dequeue() {
                        if (head != null) {
                            head = head.next;
                            if (head == null) {
                                tail = null;
                            }
                        }
                    }

                    public ContentType front() {
                        return head == null ? null : head.content;
                    }
                }
                """);
        SOURCES.put("Stack", """
                /** NRW-Abiturklasse Stack (Stapel, LIFO). null wird nicht abgelegt. */
                public class Stack<ContentType> {
                    private static final class StackNode<T> {
                        private final T content;
                        private StackNode<T> next;

                        private StackNode(T content) {
                            this.content = content;
                        }
                    }

                    private StackNode<ContentType> head;

                    public Stack() {
                    }

                    public boolean isEmpty() {
                        return head == null;
                    }

                    public void push(ContentType pContent) {
                        if (pContent == null) {
                            return;
                        }
                        StackNode<ContentType> node = new StackNode<>(pContent);
                        node.next = head;
                        head = node;
                    }

                    public void pop() {
                        if (head != null) {
                            head = head.next;
                        }
                    }

                    public ContentType top() {
                        return head == null ? null : head.content;
                    }
                }
                """);
        SOURCES.put("BinaryTree", """
                /**
                 * NRW-Abiturklasse BinaryTree. Ein leerer Baum hat keinen Inhalt und keine Teilbäume; ein nicht
                 * leerer Baum hat immer zwei (evtl. leere) Teilbäume.
                 */
                public class BinaryTree<ContentType> {
                    private ContentType content;
                    private BinaryTree<ContentType> left;
                    private BinaryTree<ContentType> right;

                    public BinaryTree() {
                    }

                    public BinaryTree(ContentType pContent) {
                        if (pContent != null) {
                            content = pContent;
                            left = new BinaryTree<>();
                            right = new BinaryTree<>();
                        }
                    }

                    public BinaryTree(ContentType pContent, BinaryTree<ContentType> pLeftTree,
                                      BinaryTree<ContentType> pRightTree) {
                        if (pContent != null) {
                            content = pContent;
                            left = pLeftTree != null ? pLeftTree : new BinaryTree<>();
                            right = pRightTree != null ? pRightTree : new BinaryTree<>();
                        }
                    }

                    public boolean isEmpty() {
                        return content == null;
                    }

                    public void setContent(ContentType pContent) {
                        if (pContent == null) {
                            return;
                        }
                        if (isEmpty()) {
                            left = new BinaryTree<>();
                            right = new BinaryTree<>();
                        }
                        content = pContent;
                    }

                    public ContentType getContent() {
                        return content;
                    }

                    public void setLeftTree(BinaryTree<ContentType> pTree) {
                        if (!isEmpty() && pTree != null) {
                            left = pTree;
                        }
                    }

                    public void setRightTree(BinaryTree<ContentType> pTree) {
                        if (!isEmpty() && pTree != null) {
                            right = pTree;
                        }
                    }

                    public BinaryTree<ContentType> getLeftTree() {
                        return isEmpty() ? null : left;
                    }

                    public BinaryTree<ContentType> getRightTree() {
                        return isEmpty() ? null : right;
                    }
                }
                """);
        SOURCES.put("ComparableContent", """
                /** NRW-Abiturschnittstelle für Inhalte eines BinarySearchTree. */
                public interface ComparableContent<ContentType> {
                    boolean isGreater(ContentType pContent);

                    boolean isEqual(ContentType pContent);

                    boolean isLess(ContentType pContent);
                }
                """);
        SOURCES.put("BinarySearchTree", """
                /**
                 * NRW-Abiturklasse BinarySearchTree. Links stehen kleinere, rechts größere Inhalte; gleiche
                 * Inhalte werden nicht doppelt eingefügt. Ein leerer Baum hat keinen Inhalt und keine Teilbäume.
                 */
                public class BinarySearchTree<ContentType extends ComparableContent<ContentType>> {
                    private ContentType content;
                    private BinarySearchTree<ContentType> left;
                    private BinarySearchTree<ContentType> right;

                    public BinarySearchTree() {
                    }

                    public boolean isEmpty() {
                        return content == null;
                    }

                    public void insert(ContentType pContent) {
                        if (pContent == null) {
                            return;
                        }
                        if (isEmpty()) {
                            content = pContent;
                            left = new BinarySearchTree<>();
                            right = new BinarySearchTree<>();
                        } else if (pContent.isLess(content)) {
                            left.insert(pContent);
                        } else if (pContent.isGreater(content)) {
                            right.insert(pContent);
                        }
                    }

                    public BinarySearchTree<ContentType> getLeftTree() {
                        return isEmpty() ? null : left;
                    }

                    public BinarySearchTree<ContentType> getRightTree() {
                        return isEmpty() ? null : right;
                    }

                    public ContentType getContent() {
                        return content;
                    }

                    public void remove(ContentType pContent) {
                        if (pContent == null || isEmpty()) {
                            return;
                        }
                        if (pContent.isLess(content)) {
                            left.remove(pContent);
                        } else if (pContent.isGreater(content)) {
                            right.remove(pContent);
                        } else if (left.isEmpty()) {
                            take(right);
                        } else if (right.isEmpty()) {
                            take(left);
                        } else {
                            BinarySearchTree<ContentType> smallest = right;
                            while (!smallest.left.isEmpty()) {
                                smallest = smallest.left;
                            }
                            ContentType replacement = smallest.content;
                            right.remove(replacement);
                            content = replacement;
                        }
                    }

                    private void take(BinarySearchTree<ContentType> other) {
                        content = other.content;
                        left = other.left;
                        right = other.right;
                    }

                    public ContentType search(ContentType pContent) {
                        if (pContent == null || isEmpty()) {
                            return null;
                        }
                        if (pContent.isLess(content)) {
                            return left.search(pContent);
                        }
                        if (pContent.isGreater(content)) {
                            return right.search(pContent);
                        }
                        return content;
                    }
                }
                """);
        SOURCES.put("Vertex", """
                /** NRW-Abiturklasse Vertex: Knoten eines Graph mit Bezeichner und Markierung. */
                public class Vertex {
                    private final String id;
                    private boolean marked;

                    public Vertex(String pID) {
                        id = pID;
                    }

                    public String getID() {
                        return id;
                    }

                    public void setMark(boolean pMark) {
                        marked = pMark;
                    }

                    public boolean isMarked() {
                        return marked;
                    }
                }
                """);
        SOURCES.put("Edge", """
                /** NRW-Abiturklasse Edge: ungerichtete, gewichtete Kante zwischen zwei Knoten mit Markierung. */
                public class Edge {
                    private final Vertex from;
                    private final Vertex to;
                    private double weight;
                    private boolean marked;

                    public Edge(Vertex pVertex, Vertex pAnotherVertex, double pWeight) {
                        from = pVertex;
                        to = pAnotherVertex;
                        weight = pWeight;
                    }

                    public Vertex[] getVertices() {
                        return new Vertex[] {from, to};
                    }

                    public void setWeight(double pWeight) {
                        weight = pWeight;
                    }

                    public double getWeight() {
                        return weight;
                    }

                    public void setMark(boolean pMark) {
                        marked = pMark;
                    }

                    public boolean isMarked() {
                        return marked;
                    }
                }
                """);
        SOURCES.put("Graph", """
                /**
                 * NRW-Abiturklasse Graph: ungerichteter, gewichteter Graph. Die Listen, die die Anfragen liefern,
                 * sind neue Listen; Änderungen an ihnen ändern den Graphen nicht.
                 */
                public class Graph {
                    private final List<Vertex> vertices = new List<>();
                    private final List<Edge> edges = new List<>();

                    public Graph() {
                    }

                    public List<Vertex> getVertices() {
                        return copy(vertices);
                    }

                    public List<Edge> getEdges() {
                        return copy(edges);
                    }

                    public Vertex getVertex(String pID) {
                        vertices.toFirst();
                        while (vertices.hasAccess()) {
                            Vertex vertex = vertices.getContent();
                            if (vertex.getID() != null && vertex.getID().equals(pID)) {
                                return vertex;
                            }
                            vertices.next();
                        }
                        return null;
                    }

                    public void addVertex(Vertex pVertex) {
                        if (pVertex != null && pVertex.getID() != null && getVertex(pVertex.getID()) == null) {
                            vertices.append(pVertex);
                        }
                    }

                    public void addEdge(Edge pEdge) {
                        if (pEdge == null) {
                            return;
                        }
                        Vertex[] ends = pEdge.getVertices();
                        if (ends[0] == null || ends[1] == null || ends[0] == ends[1]
                                || !contains(vertices, ends[0]) || !contains(vertices, ends[1])
                                || getEdge(ends[0], ends[1]) != null) {
                            return;
                        }
                        edges.append(pEdge);
                    }

                    public void removeVertex(Vertex pVertex) {
                        if (pVertex == null) {
                            return;
                        }
                        edges.toFirst();
                        while (edges.hasAccess()) {
                            Vertex[] ends = edges.getContent().getVertices();
                            if (ends[0] == pVertex || ends[1] == pVertex) {
                                edges.remove();
                            } else {
                                edges.next();
                            }
                        }
                        vertices.toFirst();
                        while (vertices.hasAccess()) {
                            if (vertices.getContent() == pVertex) {
                                vertices.remove();
                            } else {
                                vertices.next();
                            }
                        }
                    }

                    public void removeEdge(Edge pEdge) {
                        edges.toFirst();
                        while (edges.hasAccess()) {
                            if (edges.getContent() == pEdge) {
                                edges.remove();
                            } else {
                                edges.next();
                            }
                        }
                    }

                    public void setAllVertexMarks(boolean pMark) {
                        for (vertices.toFirst(); vertices.hasAccess(); vertices.next()) {
                            vertices.getContent().setMark(pMark);
                        }
                    }

                    public void setAllEdgeMarks(boolean pMark) {
                        for (edges.toFirst(); edges.hasAccess(); edges.next()) {
                            edges.getContent().setMark(pMark);
                        }
                    }

                    public boolean allVerticesMarked() {
                        for (vertices.toFirst(); vertices.hasAccess(); vertices.next()) {
                            if (!vertices.getContent().isMarked()) {
                                return false;
                            }
                        }
                        return true;
                    }

                    public boolean allEdgesMarked() {
                        for (edges.toFirst(); edges.hasAccess(); edges.next()) {
                            if (!edges.getContent().isMarked()) {
                                return false;
                            }
                        }
                        return true;
                    }

                    public List<Vertex> getNeighbours(Vertex pVertex) {
                        List<Vertex> result = new List<>();
                        for (edges.toFirst(); edges.hasAccess(); edges.next()) {
                            Vertex[] ends = edges.getContent().getVertices();
                            if (ends[0] == pVertex) {
                                result.append(ends[1]);
                            } else if (ends[1] == pVertex) {
                                result.append(ends[0]);
                            }
                        }
                        return result;
                    }

                    public List<Edge> getEdges(Vertex pVertex) {
                        List<Edge> result = new List<>();
                        for (edges.toFirst(); edges.hasAccess(); edges.next()) {
                            Vertex[] ends = edges.getContent().getVertices();
                            if (ends[0] == pVertex || ends[1] == pVertex) {
                                result.append(edges.getContent());
                            }
                        }
                        return result;
                    }

                    public Edge getEdge(Vertex pVertex, Vertex pAnotherVertex) {
                        for (edges.toFirst(); edges.hasAccess(); edges.next()) {
                            Vertex[] ends = edges.getContent().getVertices();
                            if ((ends[0] == pVertex && ends[1] == pAnotherVertex)
                                    || (ends[0] == pAnotherVertex && ends[1] == pVertex)) {
                                return edges.getContent();
                            }
                        }
                        return null;
                    }

                    public boolean isEmpty() {
                        return vertices.isEmpty();
                    }

                    private static <T> List<T> copy(List<T> source) {
                        List<T> result = new List<>();
                        for (source.toFirst(); source.hasAccess(); source.next()) {
                            result.append(source.getContent());
                        }
                        return result;
                    }

                    private static <T> boolean contains(List<T> list, T item) {
                        for (list.toFirst(); list.hasAccess(); list.next()) {
                            if (list.getContent() == item) {
                                return true;
                            }
                        }
                        return false;
                    }
                }
                """);
        SOURCES.put("QueryResult", """
                /** NRW-Abiturklasse QueryResult: Ergebnis einer SQL-Abfrage als Tabelle von Texten. */
                public class QueryResult {
                    private final String[][] data;
                    private final String[] columnNames;
                    private final String[] columnTypes;

                    QueryResult(String[][] pData, String[] pColumnNames, String[] pColumnTypes) {
                        data = pData;
                        columnNames = pColumnNames;
                        columnTypes = pColumnTypes;
                    }

                    public String[][] getData() {
                        return data;
                    }

                    public String[] getColumnNames() {
                        return columnNames;
                    }

                    public String[] getColumnTypes() {
                        return columnTypes;
                    }

                    public int getRowCount() {
                        return data == null ? 0 : data.length;
                    }

                    public int getColumnCount() {
                        return columnNames == null ? 0 : columnNames.length;
                    }
                }
                """);
        SOURCES.put("DatabaseConnector", """
                /**
                 * NRW-Abiturklasse DatabaseConnector. In CodeAtlas arbeitet sie gegen die eingebaute SQL-Engine:
                 * IP, Port, Benutzer und Passwort werden ignoriert; der Datenbankname wählt eine Beispieldatenbank
                 * ("schule", "bibliothek" oder "leer", sonst die Schul-Datenbank).
                 */
                public class DatabaseConnector {
                    private final codeatlas.lesson.AbiturSql engine;
                    private QueryResult currentQueryResult;
                    private String message;

                    public DatabaseConnector(String pIP, int pPort, String pDatabase, String pUsername, String pPassword) {
                        engine = codeatlas.lesson.AbiturSql.open(pDatabase);
                    }

                    public void executeStatement(String pSQLStatement) {
                        currentQueryResult = null;
                        String[][] table = engine.execute(pSQLStatement);
                        message = engine.error();
                        if (table != null) {
                            String[][] rows = new String[table.length - 2][];
                            for (int i = 2; i < table.length; i++) {
                                rows[i - 2] = table[i];
                            }
                            currentQueryResult = new QueryResult(rows, table[0], table[1]);
                        }
                    }

                    public QueryResult getCurrentQueryResult() {
                        return currentQueryResult;
                    }

                    public String getErrorMessage() {
                        return message;
                    }

                    public void close() {
                    }
                }
                """);
    }
}
