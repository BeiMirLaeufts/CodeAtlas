package codeatlas.trace;

import codeatlas.model.GraphSpec;
import codeatlas.model.Problem;
import codeatlas.model.Trace.Result;
import codeatlas.model.Trace.Step;
import com.sun.jdi.AbsentInformationException;
import com.sun.jdi.Bootstrap;
import com.sun.jdi.Method;
import com.sun.jdi.IncompatibleThreadStateException;
import com.sun.jdi.VMDisconnectedException;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.event.BreakpointEvent;
import com.sun.jdi.event.ClassPrepareEvent;
import com.sun.jdi.event.ExceptionEvent;
import com.sun.jdi.event.StepEvent;
import com.sun.jdi.event.VMDisconnectEvent;
import com.sun.jdi.request.EventRequest;
import com.sun.jdi.request.StepRequest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public final class TraceRunner {
    private static final int MAX_STEPS = 600;
    private static final int MAX_OUTPUT = 16_384;
    private static final Duration TIME_LIMIT = Duration.ofSeconds(15);
    private static final Pattern LAUNCHER_NOTICE = Pattern.compile(
            "(?m)^Picked up (?:JAVA_TOOL_OPTIONS|_JAVA_OPTIONS|JDK_JAVA_OPTIONS):.*(?:\\R|$)");
    // Only the lesson API itself is skipped, so a student's own package is never hidden by accident.
    private static final List<String> HIDDEN_CLASSES = List.of("java.*", "javax.*", "jdk.*", "sun.*", "com.sun.*",
            "codeatlas.lesson.Graph", "codeatlas.lesson.Graph$*", "codeatlas.lesson.Lesson");

    private volatile boolean stopped;
    private volatile Process process;

    public void stop() {
        stopped = true;
        Process current = process;
        if (current != null) {
            current.destroyForcibly();
        }
    }

    public Result run(String source, String fileName, GraphSpec graph) {
        return run(RunRequest.single(source, fileName, graph));
    }

    public Result run(RunRequest request) {
        var graph = request.graph();
        var steps = new ArrayList<Step>();
        var stdout = new Output();
        var stderr = new Output();
        String message;
        Path temp = null;
        VirtualMachine vm = null;
        Thread outThread = null;
        Thread errThread = null;
        var findings = new Findings();
        try {
            temp = Files.createTempDirectory("codeatlas-");
            var compilation = new SourceCompiler().compile(request.files(), request.mainFile(), temp);
            if (stopped) {
                return new Result(List.of(), "", "Lauf angehalten.");
            }
            if (!compilation.error().isEmpty()) {
                return new Result(List.of(), compilation.error(), "Java konnte den Code nicht kompilieren.",
                        compilation.problems());
            }
            var connector = Bootstrap.virtualMachineManager().defaultConnector();
            var arguments = connector.defaultArguments();
            arguments.get("main").setValue(compilation.entryClass() + " " + graph.encode());
            arguments.get("options").setValue("-Xmx96m -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp \"" + compilation.classPath() + "\"");
            vm = connector.launch(arguments);
            process = vm.process();
            outThread = Thread.ofVirtual().start(() -> stdout.drain(process.getInputStream()));
            errThread = Thread.ofVirtual().start(() -> stderr.drain(process.getErrorStream()));
            feedInput(process, request.input());
            if (stopped) {
                return new Result(steps, "", "Lauf angehalten.");
            }
            message = collect(vm, compilation.entryClass(), request.files().keySet(), steps, findings);
        } catch (Exception exception) {
            message = stopped ? "Lauf angehalten." : "Lauf fehlgeschlagen: " + exception.getMessage();
        } finally {
            Process current = process;
            if (current != null && current.isAlive()) {
                try {
                    if (!current.waitFor(200, TimeUnit.MILLISECONDS)) {
                        current.destroyForcibly();
                        current.waitFor(300, TimeUnit.MILLISECONDS);
                    }
                } catch (InterruptedException exception) {
                    current.destroyForcibly();
                    Thread.currentThread().interrupt();
                }
            }
            if (vm != null) {
                try {
                    vm.dispose();
                } catch (VMDisconnectedException ignored) {
                    // A normal exit closes the debugger connection.
                }
            }
            join(outThread);
            join(errThread);
            deleteTemp(temp);
        }
        if (message.endsWith("Schritte aufgezeichnet.") && process != null
                && !process.isAlive() && process.exitValue() != 0) {
            message = "Java-Prozess mit Exit-Code " + process.exitValue() + " beendet.";
        }
        String output = stdout.text();
        String errors = withoutLauncherNotices(stderr.text());
        if (!errors.isBlank()) {
            output += (output.isBlank() ? "" : "\n") + errors;
        }
        return new Result(steps, output, message, problems(findings, stderr.text(), steps));
    }

    /** Schreibt die Eingabe für System.in und schließt den Strom, damit Scanner ein Ende der Eingabe sieht. */
    private static void feedInput(Process child, String input) {
        try (var stream = child.getOutputStream()) {
            if (!input.isEmpty()) {
                stream.write((input.endsWith("\n") ? input : input + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {
            // The program may end without reading its input.
        }
    }

    private static final class Findings {
        String exceptionType = "";
        String file = "";
        int line;
        boolean timeLimit;
        boolean stepLimit;
    }

    private List<Problem> problems(Findings findings, String stderr, List<Step> steps) {
        var found = new ArrayList<Problem>();
        if (!findings.exceptionType.isEmpty()) {
            var parsed = ErrorExplainer.parseStackTrace(stderr);
            String detail = parsed.type().equals(findings.exceptionType) ? parsed.detail() : "";
            found.add(ErrorExplainer.runtime(findings.exceptionType, detail, findings.file, findings.line));
        } else if (findings.stepLimit || findings.timeLimit) {
            Step last = steps.isEmpty() ? null : steps.getLast();
            found.add(ErrorExplainer.limit(findings.timeLimit, last == null ? 0 : last.callStack().size(),
                    last == null ? "" : last.file(), last == null ? 0 : last.line()));
        }
        return found;
    }

    /**
     * The child JVM announces JAVA_TOOL_OPTIONS and similar variables on stderr.
     * Such lines come from the machine's setup, not from the program being traced.
     */
    static String withoutLauncherNotices(String text) {
        return LAUNCHER_NOTICE.matcher(text).replaceAll("");
    }

    private String collect(VirtualMachine vm, String entryClass, Set<String> paths, List<Step> steps,
                           Findings findings)
            throws InterruptedException, AbsentInformationException, IncompatibleThreadStateException {
        var requests = vm.eventRequestManager();
        var prepare = requests.createClassPrepareRequest();
        prepare.addClassFilter(entryClass);
        prepare.setSuspendPolicy(EventRequest.SUSPEND_ALL);
        prepare.enable();
        var exceptionRequest = requests.createExceptionRequest(null, false, true);
        exceptionRequest.setSuspendPolicy(EventRequest.SUSPEND_ALL);
        exceptionRequest.enable();
        var reader = new SnapshotReader();
        var names = new java.util.HashSet<String>();
        for (String path : paths) {
            names.add(path.substring(path.lastIndexOf('/') + 1));
        }
        boolean multi = paths.size() > 1;
        String runtimeError = null;
        boolean mainFound = false;
        long deadline = System.nanoTime() + TIME_LIMIT.toNanos();

        try {
            while (!stopped && System.nanoTime() < deadline) {
                var events = vm.eventQueue().remove(120);
                if (events == null) {
                    continue;
                }
                for (var event : events) {
                    if (event instanceof ClassPrepareEvent ready) {
                        Method main = ready.referenceType().methodsByName("main", "([Ljava/lang/String;)V")
                                .stream().filter(method -> method.isStatic() && method.isPublic()).findFirst().orElse(null);
                        if (main == null || main.location() == null) {
                            return "Einstieg fehlt. Erwarte public static void main(String[] args) in " + entryClass + ".";
                        }
                        var breakpoint = requests.createBreakpointRequest(main.location());
                        breakpoint.setSuspendPolicy(EventRequest.SUSPEND_ALL);
                        breakpoint.enable();
                        mainFound = true;
                    } else if (event instanceof BreakpointEvent first) {
                        first.request().disable();
                        var step = requests.createStepRequest(first.thread(), StepRequest.STEP_LINE, StepRequest.STEP_INTO);
                        for (String pattern : HIDDEN_CLASSES) {
                            step.addClassExclusionFilter(pattern);
                        }
                        step.setSuspendPolicy(EventRequest.SUSPEND_ALL);
                        step.enable();
                        steps.add(reader.capture(first.thread(), vm, names).withFile(
                                fileOf(first.location(), paths)));
                    } else if (event instanceof StepEvent next) {
                        if (isSource(next, names)) {
                            steps.add(reader.capture(next.thread(), vm, names).withFile(
                                    fileOf(next.location(), paths)));
                            if (steps.size() >= MAX_STEPS) {
                                findings.stepLimit = true;
                                return "Schrittlimit erreicht. Die ersten " + MAX_STEPS + " Schritte sind verfügbar.";
                            }
                        }
                    } else if (event instanceof ExceptionEvent failure) {
                        findings.exceptionType = failure.exception().referenceType().name();
                        locateFailure(failure, names, paths, findings);
                        runtimeError = "Java-Ausnahme: " + findings.exceptionType
                                + (findings.line > 0 ? " · " + (multi ? findings.file + " · " : "")
                                + "Zeile " + findings.line : "");
                    } else if (event instanceof VMDisconnectEvent) {
                        return finished(steps, mainFound, runtimeError);
                    }
                }
                events.resume();
            }
        } catch (VMDisconnectedException ignored) {
            return stopped ? "Lauf angehalten." : finished(steps, mainFound, runtimeError);
        }
        findings.timeLimit = !stopped;
        return stopped ? "Lauf angehalten." : "Zeitlimit von " + TIME_LIMIT.toSeconds() + " Sekunden erreicht.";
    }

    /** Sucht den obersten Stapelrahmen im Projektcode: Dort steht die Zeile, die der Schüler sehen soll. */
    private void locateFailure(ExceptionEvent failure, Set<String> names, Set<String> paths, Findings findings) {
        try {
            var frames = failure.thread().frames(0, Math.min(failure.thread().frameCount(), 200));
            for (var frame : frames) {
                var location = frame.location();
                if (location.lineNumber() > 0 && names.contains(location.sourceName())) {
                    findings.file = fileOf(location, paths);
                    findings.line = location.lineNumber();
                    return;
                }
            }
        } catch (AbsentInformationException | IncompatibleThreadStateException | RuntimeException ignored) {
            // Without an own frame the error is still reported, just without a line.
        }
    }

    /** Pfad der Projektdatei zu einer Position: erst über den Klassennamen, sonst über den Dateinamen. */
    private static String fileOf(com.sun.jdi.Location location, Set<String> paths) {
        String type = location.declaringType().name();
        int inner = type.indexOf('$');
        String byClass = (inner >= 0 ? type.substring(0, inner) : type).replace('.', '/') + ".java";
        if (paths.contains(byClass)) {
            return byClass;
        }
        try {
            String name = location.sourceName();
            for (String path : paths) {
                if (path.equals(name) || path.endsWith("/" + name)) {
                    return path;
                }
            }
        } catch (AbsentInformationException ignored) {
            // Fall through to an unknown file.
        }
        return "";
    }

    private boolean isSource(StepEvent event, Set<String> names) {
        try {
            return event.location().lineNumber() > 0 && names.contains(event.location().sourceName());
        } catch (AbsentInformationException ignored) {
            return false;
        }
    }

    private String finished(List<Step> steps, boolean mainFound, String runtimeError) {
        if (runtimeError != null) {
            return runtimeError;
        }
        if (!mainFound || steps.isEmpty()) {
            return "Kein Java-Schritt aufgezeichnet. Prüfe Dateiname, Klasse und main-Methode.";
        }
        return steps.size() + " Schritte aufgezeichnet.";
    }

    private void join(Thread thread) {
        if (thread != null) {
            try {
                thread.join(400);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void deleteTemp(Path temp) {
        if (temp == null) {
            return;
        }
        try (var paths = Files.walk(temp)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // A file can briefly remain open while the child VM terminates.
        }
    }

    private static final class Output {
        private final java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
        private boolean truncated;

        void drain(InputStream stream) {
            try (stream) {
                byte[] buffer = new byte[2048];
                int read;
                while ((read = stream.read(buffer)) != -1) {
                    append(buffer, read);
                }
            } catch (IOException ignored) {
                // Stopping the child closes its streams.
            }
        }

        private synchronized void append(byte[] buffer, int read) {
            int remaining = MAX_OUTPUT - data.size();
            data.write(buffer, 0, Math.min(remaining, read));
            truncated |= read > remaining;
        }

        synchronized String text() {
            return data.toString(StandardCharsets.UTF_8) + (truncated ? "\n… Ausgabe gekürzt." : "");
        }
    }
}
