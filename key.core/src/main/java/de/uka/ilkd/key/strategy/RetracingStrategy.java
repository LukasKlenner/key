package de.uka.ilkd.key.strategy;

import java.util.HashSet;
import java.util.Set;

import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.proof.Proof;
import de.uka.ilkd.key.rule.BuiltInRule;
import de.uka.ilkd.key.rule.retracing.TraceSplitRule;
import de.uka.ilkd.key.rule.retracing.UntracedContractRule;
import de.uka.ilkd.key.strategy.feature.RuleSetDispatchFeature;

import org.key_project.logic.Name;
import org.key_project.prover.proof.ProofGoal;
import org.key_project.prover.rules.RuleApp;
import org.key_project.prover.rules.RuleSet;
import org.key_project.prover.sequent.PosInOccurrence;
import org.key_project.prover.strategy.costbased.MutableState;
import org.key_project.prover.strategy.costbased.RuleAppCost;
import org.key_project.prover.strategy.costbased.feature.Feature;

import org.jspecify.annotations.NonNull;

/// Component strategy for retracing proofs. It applies the [TraceSplitRule] before any other rule, as retracing
/// rules can only be applied to a single trace. It also applies the [UntracedContractRule].
public class RetracingStrategy extends AbstractFeatureStrategy implements ComponentStrategy {
    public static final Name NAME = new Name("Retracing Strategy");

    /**
     * Split the proof when the traces diverge. MUST be more eager than every retracing rule.
     */
    private static final long TRACE_SPLIT = Long.MIN_VALUE;

    /** Use the contract of a method without a body before the (useless) attempt to expand it. */
    private static final long UNTRACED_CONTRACT = 0;

    /// Empty, as this strategy is not responsible for any rule set. Required by [ModularJavaDLStrategy].
    private final RuleSetDispatchFeature costComputationDispatcher = new RuleSetDispatchFeature();

    private final Feature traceSplitF = longConst(TRACE_SPLIT);

    private final Feature untracedContractF = longConst(UNTRACED_CONTRACT);

    private final boolean stopAtFirstNonCloseableGoal;

    public RetracingStrategy(Proof proof, StrategyProperties strategyProperties) {
        super(proof);
        stopAtFirstNonCloseableGoal =
            strategyProperties.getProperty(StrategyProperties.STOPMODE_OPTIONS_KEY)
                    .equals(StrategyProperties.STOPMODE_NONCLOSE);
    }

    @Override
    public boolean isResponsibleFor(RuleSet rs) {
        return false;
    }

    @Override
    public boolean isResponsibleFor(BuiltInRule rule) {
        return rule instanceof TraceSplitRule || rule instanceof UntracedContractRule;
    }

    @Override
    public boolean isStopAtFirstNonCloseableGoal() {
        return stopAtFirstNonCloseableGoal;
    }

    /// Re-checks the applicability of the rules, as [BuiltInRuleAppContainer] only checks that the
    /// formula still exists. Otherwise, the goals created by a [TraceSplitRule] would inherit the app and split once more.
    @Override
    public boolean isApprovedApp(RuleApp app, PosInOccurrence pio, Goal goal) {
        return ((BuiltInRule) app.rule()).isApplicable(goal, pio);
    }

    @Override
    public RuleAppCost instantiateApp(RuleApp app, PosInOccurrence pio, Goal goal,
            MutableState mState) {
        return longConst(0).computeCost(app, pio, goal, mState);
    }

    @Override
    public Name name() {
        return NAME;
    }

    @Override
    public <Goal extends ProofGoal<@NonNull Goal>> RuleAppCost computeCost(RuleApp app,
            PosInOccurrence pos, Goal goal, MutableState mState) {
        Feature cost = app.rule() instanceof UntracedContractRule ? untracedContractF : traceSplitF;
        return cost.computeCost(app, pos, goal, mState);
    }

    @Override
    public Set<RuleSet> getResponsibilities(StrategyAspect aspect) {
        return new HashSet<>();
    }

    @Override
    public RuleSetDispatchFeature getDispatcher(StrategyAspect aspect) {
        return switch (aspect) {
            case StrategyAspect.Cost -> costComputationDispatcher;
            default -> null;
        };
    }
}
