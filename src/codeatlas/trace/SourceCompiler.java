package codeatlas.trace;

import codeatlas.lesson.Lesson;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TaskEvent;
import com.sun.source.util.TaskListener;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

final class SourceCompiler {
    record Compilation(String entryClass, String classPath, String error) {}

    Compilation compile(String source, String fileName, Path temp) throws IOException, URISyntaxException {
        if (!fileName.matches("[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*\\.java")) {
            return new Compilation("", "", "Bitte eine Java-Datei mit gültigem Klassennamen öffnen.");
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return new Compilation("", "", "Zum Kompilieren und Debuggen wird ein vollständiges JDK 21 benötigt.");
        }
        Path input = Files.writeString(temp.resolve(fileName), source, StandardCharsets.UTF_8);
        Path output = Files.createDirectory(temp.resolve("classes"));
        Path lessonApi = Path.of(Lesson.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        var packageName = new AtomicReference<>("");
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.GERMAN, StandardCharsets.UTF_8)) {
            var task = (JavacTask) compiler.getTask(null, files, diagnostics,
                    List.of("-g", "-proc:none", "-d", output.toString(), "-classpath", lessonApi.toString()),
                    null, files.getJavaFileObjects(input));
            task.setTaskListener(new TaskListener() {
                @Override
                public void finished(TaskEvent event) {
                    if (event.getKind() == TaskEvent.Kind.PARSE && event.getCompilationUnit().getPackageName() != null) {
                        packageName.set(event.getCompilationUnit().getPackageName() + ".");
                    }
                }
            });
            if (!task.call()) {
                String errors = String.join("\n\n", diagnostics.getDiagnostics().stream()
                        .filter(item -> item.getKind() == Diagnostic.Kind.ERROR)
                        .map(item -> (item.getLineNumber() > 0 ? "Zeile " + item.getLineNumber() + " · " : "")
                                + item.getMessage(Locale.GERMAN))
                        .toList());
                return new Compilation("", "", errors);
            }
        }
        String entry = packageName.get() + fileName.substring(0, fileName.length() - 5);
        return new Compilation(entry, output + java.io.File.pathSeparator + lessonApi, "");
    }
}
