package de.uka.ilkd.key.proof.retracing;

import de.uka.ilkd.key.java.ast.expression.literal.IntLiteral;
import de.uka.ilkd.key.rule.TacletApp;
import de.uka.ilkd.key.rule.retracing.RetracingTaclet;
import de.uka.ilkd.key.rule.retracing.advanceTrace.AdvanceCatchTraceInformation;
import de.uka.ilkd.key.rule.retracing.advanceTrace.AdvanceTraceInformation;
import org.jspecify.annotations.NullMarked;
import org.key_project.logic.op.sv.SchemaVariable;
import org.key_project.prover.rules.RuleApp;
import org.key_project.util.collection.ImmutableList;

@NullMarked
public class RetracingState {

    /**
     * The remaining traces. Invariant (established by splitting the proof, see {@link #splitTraces()}): the traces do
     * not diverge within the next {@link #lookahead} elements.
     */
    private final TraceTree traces;

    /**
     * The maximum number of trace elements any retracing rule inspects or consumes.
     */
    private final int lookahead;

    private final FunctionDatabase functionDatabase;

    /**
     * The number of catch blocks that have been encountered so far.
     */
    private final long currentCatchCount;

    /**
     * The index the last catch trace element that was consumed during any rule application.
     * Initially -1 to indicate that no catch trace element has been consumed yet.
     */
    private final long lastConsumedCatchIndex;

    /**
     * Indicates whether the previous trace element were array dimension trace elements, which means that the current
     * rule application is also checking array dimensions.
     */
    private final boolean checkingArrayDimensions;

    /**
     * A list of the previously encountered array dimensions.
     */
    private final ImmutableList<Integer> currentDimensions;

    /**
     * The trace element that have been consumed during the current rule application.
     */
    private final ImmutableList<TraceElement> traceElementsForCurrentRuleApp;

    public RetracingState(
            TraceTree traces,
            int lookahead,
            FunctionDatabase functionDatabase,
            long currentCatchCount,
            long lastConsumedCatchIndex,
            ImmutableList<Integer> currentDimensions,
            boolean checkingArrayDimensions,
            ImmutableList<TraceElement> traceElementsForCurrentRuleApp
    ) {
        this.traces = traces;
        this.lookahead = lookahead;
        this.functionDatabase = functionDatabase;
        this.currentCatchCount = currentCatchCount;
        this.lastConsumedCatchIndex = lastConsumedCatchIndex;
        this.currentDimensions = currentDimensions;
        this.checkingArrayDimensions = checkingArrayDimensions;
        this.traceElementsForCurrentRuleApp = traceElementsForCurrentRuleApp;
    }

    /**
     * Creates a new initial RetracingState with the given traces, lookahead and function database.
     */
    public RetracingState(TraceTree traces, int lookahead, FunctionDatabase functionDatabase) {
        this(traces, lookahead, functionDatabase, 0, -1, ImmutableList.of(), false, ImmutableList.of());
    }

    /**
     * Finds a consumed trace element of the specified type in the current rule application.
     *
     * @param type the type of the trace element to find
     * @return the found trace element
     * @throws IllegalStateException if no such trace element is found
     */
    public <T extends TraceElement> T findConsumedTraceElement(Class<T> type) {
        for (TraceElement elem : traceElementsForCurrentRuleApp) {
            if (type.isInstance(elem)) {
                return type.cast(elem);
            }
        }
        throw new IllegalStateException(
                "No " + type.getSimpleName() + " found in consumed trace elements: "
                        + traceElementsForCurrentRuleApp);
    }

    /**
     * Returns whether the selector of the switch was null, based on the trace elements of the current rule application.
     */
    public boolean isCurrentSwitchSelectorNull() {
        return traceElementsForCurrentRuleApp.head() instanceof TraceElement.If;
    }

    /**
     * Returns the index of the switch case that was taken, based on the trace elements of the current rule application.
     * It skips the first trace element which represents the NPE check. The number of cases as index means that no case
     * matched and the switch has no default.
     */
    public int getCurrentSwitchCaseIndex() {
        ImmutableList<TraceElement> switchBits = traceElementsForCurrentRuleApp.tail();
        int caseIndex = 0;
        for (int i = 0; i < TraceElement.SWITCH_ELEMENT_COUNT; i++) {
            TraceElement bit = switchBits.get(i);
            if (bit instanceof TraceElement.If) {
                caseIndex |= (1 << (TraceElement.SWITCH_ELEMENT_COUNT - 1 - i));
            }
        }
        return caseIndex;
    }

    /**
     * Given the application of a rule, this method creates and returns a new TracingState, that reflects the updated
     * state after the rule has been applied.
     */
    public RetracingState updateTraceForApplication(RuleApp ruleApp) {
        if (!(ruleApp instanceof TacletApp tacletApp) || !(tacletApp.taclet() instanceof RetracingTaclet retracingTaclet)) {
            return this;
        }
        AdvanceTraceInformation advanceTraceInformation = retracingTaclet.getAdvanceTraceInformation();

        ImmutableList<Integer> newDimensions = currentDimensions;
        // cleanup only after the next rule application, because we still need the currentDimensions for the current array initialization
        if (!checkingArrayDimensions) {
            newDimensions = ImmutableList.of();
        }

        int traceElementsCount = advanceTraceInformation.getTraceElementsConsumed();

        ImmutableList<TraceElement> consumedTraceElements = traces.take(traceElementsCount);
        TraceTree remainingTraces = traces.skip(traceElementsCount);

        long newCatchCount = currentCatchCount;
        if (advanceTraceInformation instanceof AdvanceCatchTraceInformation(
                SchemaVariable catchCountVar, AdvanceTraceInformation additionalAdvanceTraceInformation
        )) {
            IntLiteral catchCount = tacletApp.matchConditions().getInstantiations().getInstantiation(catchCountVar);
            newCatchCount += catchCount.getValue();
        }

        long updatedLastConsumedCatchIndex = this.lastConsumedCatchIndex;
        boolean updatedCheckingArrayDimensions = this.checkingArrayDimensions;
        for (TraceElement elem : consumedTraceElements) {
            switch (elem) {
                case TraceElement.Catch(long catchIndex) -> updatedLastConsumedCatchIndex = catchIndex;

                // Reset the array dimension checking flag when encountering an if or else statement
                // as they mark the check of the last dimension
                // we do not yet clear the currentDimensions list, because we still need to access the dimensions for the current array initialization
                case TraceElement.If() -> updatedCheckingArrayDimensions = false;
                case TraceElement.Else() -> updatedCheckingArrayDimensions = false;

                case TraceElement.Dim(int dimensions) -> {
                    updatedCheckingArrayDimensions = true;
                    newDimensions = currentDimensions.append(dimensions);
                }
                default -> {
                }
            }
        }

        return new RetracingState(
                remainingTraces,
                lookahead,
                functionDatabase,
                newCatchCount,
                updatedLastConsumedCatchIndex,
                newDimensions,
                updatedCheckingArrayDimensions,
                consumedTraceElements
        );
    }

    /**
     * Returns true iff the traces diverge within the lookahead, i.e. the proof has to be split before the next
     * retracing rule can be applied.
     */
    public boolean needsTraceSplit() {
        return traces.branchesWithin(lookahead);
    }

    /**
     * Splits this state into one state per distinct trace prefix of length {@link #lookahead}. None of the resulting
     * states needs a further split. Returns a list containing only this state if no split is needed.
     */
    public ImmutableList<RetracingState> splitTraces() {
        ImmutableList<TraceTree> splitTraces = traces.split(lookahead);
        if (splitTraces.size() == 1) {
            return ImmutableList.of(this);
        }
        ImmutableList<RetracingState> result = ImmutableList.nil();
        for (TraceTree tree : splitTraces) {
            result = result.prepend(new RetracingState(
                    tree,
                    lookahead,
                    functionDatabase,
                    currentCatchCount,
                    lastConsumedCatchIndex,
                    currentDimensions,
                    checkingArrayDimensions,
                    traceElementsForCurrentRuleApp
            ));
        }
        return result.reverse();
    }

    public long getCurrentCatchCount() {
        return currentCatchCount;
    }

    public long getLastConsumedCatchIndex() {
        return lastConsumedCatchIndex;
    }

    /**
     * Returns the next {@link #lookahead} trace elements (or fewer if the traces end earlier), which are shared by all
     * remaining traces.
     */
    public ImmutableList<TraceElement> getTraceElements() {
        return traces.take(lookahead);
    }

    public FunctionDatabase getFunctionDatabase() {
        return functionDatabase;
    }

    public int getCurrentDimension(int dimensionCount) {
        return currentDimensions.get(currentDimensions.size() + 1 - dimensionCount);
    }

}
