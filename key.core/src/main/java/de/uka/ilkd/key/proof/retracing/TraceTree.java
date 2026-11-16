package de.uka.ilkd.key.proof.retracing;

import org.jspecify.annotations.NullMarked;
import org.key_project.util.collection.ImmutableList;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An immutable prefix tree representing a set of traces that share common prefixes.
 * <p>
 * No trace may be a strict prefix of another one, hence every leaf marks the end of a trace.
 * Children are kept in insertion order, so all operations are deterministic.
 */
@NullMarked
public final class TraceTree {

    /**
     * Only mutated during construction in {@link #ofAll(Iterable)}.
     */
    private final Map<TraceElement, TraceTree> children;

    private TraceTree(Map<TraceElement, TraceTree> children) {
        this.children = children;
    }

    /**
     * Creates a trace tree containing exactly the given traces.
     */
    public static TraceTree ofAll(Iterable<ImmutableList<TraceElement>> traces) {
        TraceTree root = new TraceTree(new LinkedHashMap<>());
        for (ImmutableList<TraceElement> trace : traces) {
            TraceTree current = root;
            for (TraceElement element : trace) {
                current = current.children.computeIfAbsent(element, k -> new TraceTree(new LinkedHashMap<>()));
            }
        }
        return root;
    }

    /**
     * Creates a trace tree containing only the given trace.
     */
    public static TraceTree of(ImmutableList<TraceElement> trace) {
        return ofAll(List.of(trace));
    }

    public boolean isLeaf() {
        return children.isEmpty();
    }

    /**
     * Returns true iff the traces diverge within the first {@code depth} elements, i.e. there
     * is a node with more than one child at a depth smaller than {@code depth}.
     */
    public boolean branchesWithin(int depth) {
        TraceTree current = this;
        for (int i = 0; i < depth; i++) {
            if (current.children.size() > 1) {
                return true;
            }
            if (current.isLeaf()) {
                return false;
            }
            current = current.children.values().iterator().next();
        }
        return false;
    }

    /**
     * Returns the first {@code n} elements shared by all traces, or fewer if the traces end
     * earlier.
     *
     * @throws IllegalStateException if the traces diverge within the first {@code n} elements
     */
    public ImmutableList<TraceElement> take(int n) {
        List<TraceElement> result = new ArrayList<>(n);
        TraceTree current = this;
        for (int i = 0; i < n && !current.isLeaf(); i++) {
            Map.Entry<TraceElement, TraceTree> child = current.singleChild();
            result.add(child.getKey());
            current = child.getValue();
        }
        return ImmutableList.fromList(result);
    }

    /**
     * Returns the subtree after the first {@code n} elements shared by all traces, or an empty
     * tree if the traces end earlier.
     *
     * @throws IllegalStateException if the traces diverge within the first {@code n} elements
     */
    public TraceTree skip(int n) {
        TraceTree current = this;
        for (int i = 0; i < n && !current.isLeaf(); i++) {
            current = current.singleChild().getValue();
        }
        return current;
    }

    /**
     * Partitions this tree into one tree per distinct prefix of length {@code depth} (or shorter,
     * if a trace ends earlier). Each resulting tree consists of that prefix followed by the
     * complete subtree below it. Hence, none of the resulting trees branches within
     * {@code depth}.
     * <p>
     * If this tree does not branch within {@code depth}, the result contains only this tree.
     */
    public ImmutableList<TraceTree> split(int depth) {
        if (!branchesWithin(depth)) {
            return ImmutableList.of(this);
        }
        List<TraceTree> result = new ArrayList<>();
        for (Map.Entry<TraceElement, TraceTree> child : children.entrySet()) {
            for (TraceTree subtree : child.getValue().split(depth - 1)) {
                result.add(new TraceTree(Map.of(child.getKey(), subtree)));
            }
        }
        return ImmutableList.fromList(result);
    }

    private Map.Entry<TraceElement, TraceTree> singleChild() {
        if (children.size() != 1) {
            throw new IllegalStateException(
                    "Expected a single path through the trace tree, but found " + children.size() + " children");
        }
        return children.entrySet().iterator().next();
    }
}
