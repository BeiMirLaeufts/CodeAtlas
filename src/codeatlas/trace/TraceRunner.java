package codeatlas.trace;

import codeatlas.model.GraphSpec;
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
        var steps = new ArrayList<Step>();
        var stdout = new Output();
        var stderr = new Output();
        String message;
        Path temp = null;
        VirtualMachine vm = null;
        Thread outThread = null;
        Thread errThread = null;
        try {
            temp = Files.createTempDirectory("codeatlas-");
            var compilation = new SourceCompiler().compile(source, fileName, temp);
            if (stopped) {
                return new Result(List.of(), "", "Lauf angehalten.");
            }
            if (!compilation.error().isEmpty()) {
                return new Result(List.of(), compilation.error(), "Java konnte den Code nicht kompilieren.");
            }
            var connector = Bootstrap.virtualMachineManager().defaultConnector();
            var arguments = connector.defaultArguments();
            arguments.get("main").setValue(compilation.entryClass() + " " + graph.encode());
            arguments.get("options").setValue("-Xmx96m -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp \"" + compilation.classPath() + "\"");
            vm = connector.launch(arguments);
            process = vm.process();
            outThread = Thread.ofVirtual().start(() -> stdout.drain(process.getInputStream()));
            errThread = Thread.ofVirtual().start(() -> stderr.drain(process.getErrorStream()));
            process.getOutputStream().close();
            if (stopped) {
                return new Result(steps, "", "Lauf angehalten.");
            }
            message = collect(vm, compilation.entryClass(), fileName, steps);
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
        return new Result(steps, output, message);
    }

    /**
     * The child JVM announces JAVA_TOOL_OPTIONS and similar variables on stderr.
     * Such lines come from the machine's setup, not from the program being traced.
     */
    static String withoutLauncherNotices(String text) {
        return LAUNCHER_NOTICE.matcher(text).replaceAll("");
    }

    private String collect(VirtualMachine vm, String entryClass, String fileName, List<Step> steps)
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
                        steps.add(reader.capture(first.thread(), vm, fileName));
                    } else if (event instanceof StepEvent next) {
                        if (isSource(next, fileName)) {
                            steps.add(reader.capture(next.thread(), vm, fileName));
                            if (steps.size() >= MAX_STEPS) {
                                return "Schrittlimit erreicht. Die ersten " + MAX_STEPS + " Schritte sind verfügbar.";
                            }
                        }
                    } else if (event instanceof ExceptionEvent failure) {
                        runtimeError = "Java-Ausnahme: " + failure.exception().referenceType().name()
                                + (failure.location().lineNumber() > 0 ? " · Zeile " + failure.location().lineNumber() : "");
                    } else if (event instanceof VMDisconnectEvent) {
                        return finished(steps, mainFound, runtimeError);
                    }
                }
                events.resume();
            }
        } catch (VMDisconnectedException ignored) {
            return stopped ? "Lauf angehalten." : finished(steps, mainFound, runtimeError);
        }
        return stopped ? "Lauf angehalten." : "Zeitlimit von " + TIME_LIMIT.toSeconds() + " Sekunden erreicht.";
    }

    private boolean isSource(StepEvent event, String fileName) {
        try {
            return event.location().lineNumber() > 0 && event.location().sourceName().equals(fileName);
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
