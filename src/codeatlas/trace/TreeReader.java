package codeatlas.trace;

import codeatlas.model.Trace.TreeNode;
import codeatlas.model.Trace.TreeState;
import codeatlas.model.TreeSpec;
import com.sun.jdi.AbsentInformationException;
import com.sun.jdi.Field;
import com.sun.jdi.LocalVariable;
import com.sun.jdi.ObjectReference;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.StackFrame;
import com.sun.jdi.Value;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class TreeReader {
    private static final int MAX_NODES = 63;
    private static final int MAX_VISITED = 2_000;

    private record Fields(Field left, Field right, Field label) {}

    private final TreeSpec spec;
    private final Function<Value, String> describe;
    private final Map<ReferenceType, Fields> mappings = new HashMap<>();
    private final Set<Long> visited = new LinkedHashSet<>();

    TreeReader(TreeSpec spec, Function<Value, String> describe) {
        this.spec = spec;
        this.describe = describe;
    }

    TreeState capture(List<StackFrame> frames) {
        for (StackFrame frame : frames.reversed()) {
            var root = local(frame, spec.root());
            if (root == null) continue;
            Value value = frame.getValue(root);
            if (value == null) return snapshot(null, frames);
            if (value instanceof ObjectReference object && fields(object) != null) {
                return snapshot(object, frames);
            }
            return TreeState.EMPTY;
        }
        return TreeState.EMPTY;
    }

    private TreeState snapshot(ObjectReference root, List<StackFrame> frames) {
        Map<Long, TreeNode> nodes = new LinkedHashMap<>();
        Set<Long> scheduled = new LinkedHashSet<>();
        ArrayDeque<ObjectReference> pending = new ArrayDeque<>();
        Long rootId = root == null ? null : enqueue(root, pending, scheduled);
        boolean incomplete = false;
        while (!pending.isEmpty() && nodes.size() < MAX_NODES) {
            ObjectReference object = pending.remove();
            Fields fields = fields(object);
            if (fields == null) {
                incomplete = true;
                continue;
            }
            Map<Field, Value> values = object.getValues(List.of(fields.left(), fields.right(), fields.label()));
            Long left = enqueue(values.get(fields.left()), pending, scheduled);
            Long right = enqueue(values.get(fields.right()), pending, scheduled);
            incomplete |= (left == null && values.get(fields.left()) != null)
                    || (right == null && values.get(fields.right()) != null);
            nodes.put(object.uniqueID(), new TreeNode(describe.apply(values.get(fields.label())), left, right));
        }

        Long active = null;
        boolean nullActive = false;
        List<Long> stackNodes = new ArrayList<>();
        if (!spec.focus().isEmpty()) {
            for (StackFrame frame : frames) {
                var focus = local(frame, spec.focus());
                if (focus == null) continue;
                Value value = frame.getValue(focus);
                if (frame == frames.getFirst()) {
                    nullActive = value == null;
                }
                if (value instanceof ObjectReference object && nodes.containsKey(object.uniqueID())) {
                    stackNodes.add(object.uniqueID());
                    if (frame == frames.getFirst()) {
                        active = object.uniqueID();
                    }
                }
            }
        }
        if (active != null && visited.size() < MAX_VISITED) {
            visited.add(active);
        }
        Set<Long> displayed = new LinkedHashSet<>(nodes.keySet());
        displayed.retainAll(visited);
        return new TreeState(true, rootId, nodes, active, nullActive, stackNodes, displayed,
                incomplete || !pending.isEmpty());
    }

    private Long enqueue(Value value, ArrayDeque<ObjectReference> pending, Set<Long> scheduled) {
        if (value instanceof ObjectReference object) {
            long id = object.uniqueID();
            if (scheduled.add(id)) pending.add(object);
            return id;
        }
        return null;
    }

    private Fields fields(ObjectReference object) {
        return mappings.computeIfAbsent(object.referenceType(), type -> {
            Field left = type.fieldByName(spec.left());
            Field right = type.fieldByName(spec.right());
            Field label = type.fieldByName(spec.label());
            if (left == null || right == null || label == null
                    || left.isStatic() || right.isStatic() || label.isStatic()) {
                return null;
            }
            return new Fields(left, right, label);
        });
    }

    private LocalVariable local(StackFrame frame, String name) {
        try {
            return frame.visibleVariableByName(name);
        } catch (AbsentInformationException ignored) {
            return null;
        }
    }
}
