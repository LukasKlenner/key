package de.uka.ilkd.key.rule.retracing;

import de.uka.ilkd.key.logic.JTerm;
import de.uka.ilkd.key.logic.TermServices;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.proof.retracing.RetracingState;
import de.uka.ilkd.key.rule.BuiltInRule;
import de.uka.ilkd.key.rule.DefaultBuiltInRuleApp;
import de.uka.ilkd.key.rule.IBuiltInRuleApp;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.key_project.logic.Name;
import org.key_project.prover.rules.RuleApp;
import org.key_project.prover.sequent.PosInOccurrence;
import org.key_project.util.collection.ImmutableList;

/**
 * Splits a goal whose traces diverge within the lookahead of its {@link RetracingState} into one goal per diverging
 * trace prefix. The sequent is left unchanged.
 * <p>
 * The rule is anchored at the top-level formulas containing a program, which are rescanned after every retracing
 * rule application. The strategy has to apply it before any other retracing rule, as these require a single trace.
 */
@NullMarked
public final class TraceSplitRule implements BuiltInRule {

    public static final TraceSplitRule INSTANCE = new TraceSplitRule();

    private static final Name NAME = new Name("Split Traces");

    private TraceSplitRule() {
    }

    @Override
    public boolean isApplicable(Goal goal, @Nullable PosInOccurrence pio) {
        return pio != null && pio.isTopLevel()
                && goal.node().hasRetracingState() && goal.getRetracingState().needsTraceSplit()
                && ((JTerm) pio.subTerm()).containsJavaBlockRecursive();
    }

    @Override
    public boolean isApplicableOnSubTerms() {
        return false;
    }

    @Override
    public IBuiltInRuleApp createApp(@Nullable PosInOccurrence pos, TermServices services) {
        return new DefaultBuiltInRuleApp<>(this, pos);
    }

    @Override
    public ImmutableList<Goal> apply(Goal goal, RuleApp ruleApp) {
        ImmutableList<RetracingState> states = goal.getRetracingState().splitTraces();
        ImmutableList<Goal> goals = goal.split(states.size());
        int i = 0;
        for (Goal newGoal : goals) {
            newGoal.node().setRetracingState(states.get(i));
            newGoal.setBranchLabel("Trace " + (i + 1));
            i++;
        }
        return goals;
    }

    @Override
    public Name name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return NAME.toString();
    }

    @Override
    public String toString() {
        return NAME.toString();
    }
}
