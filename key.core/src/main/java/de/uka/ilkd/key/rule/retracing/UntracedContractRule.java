package de.uka.ilkd.key.rule.retracing;

import de.uka.ilkd.key.java.KeYJavaASTFactory;
import de.uka.ilkd.key.java.Services;
import de.uka.ilkd.key.java.ast.StatementBlock;
import de.uka.ilkd.key.java.ast.expression.Expression;
import de.uka.ilkd.key.java.ast.statement.Throw;
import de.uka.ilkd.key.logic.JTerm;
import de.uka.ilkd.key.logic.JavaBlock;
import de.uka.ilkd.key.logic.TermBuilder;
import de.uka.ilkd.key.logic.TermServices;
import de.uka.ilkd.key.logic.op.IProgramMethod;
import de.uka.ilkd.key.logic.op.JModality;
import de.uka.ilkd.key.logic.op.UpdateApplication;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.proof.mgt.ComplexRuleJustificationBySpec;
import de.uka.ilkd.key.proof.mgt.RuleJustificationBySpec;
import de.uka.ilkd.key.rule.BuiltInRule;
import de.uka.ilkd.key.rule.ContractRuleApp;
import de.uka.ilkd.key.rule.DefaultBuiltInRuleApp;
import de.uka.ilkd.key.rule.IBuiltInRuleApp;
import de.uka.ilkd.key.rule.UseOperationContractRule;
import de.uka.ilkd.key.rule.retracing.conditions.IsLibraryCodeCondition;
import de.uka.ilkd.key.java.JavaTools;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.key_project.logic.Name;
import org.key_project.prover.rules.RuleApp;
import org.key_project.prover.sequent.PosInOccurrence;
import org.key_project.prover.sequent.SequentFormula;
import org.key_project.util.collection.ImmutableArray;
import org.key_project.util.collection.ImmutableList;

/**
 * Applies the contract of a static method without a body, e.g. {@code System.arraycopy}, when retracing. Such a method
 * is not traced and cannot be executed symbolically, and the strategy does not use the
 * {@link UseOperationContractRule} because all other methods have to follow the trace.
 * <p>
 * Instance methods are not supported, because the null check of the receiver is part of the trace.
 */
@NullMarked
public final class UntracedContractRule implements BuiltInRule {

    public static final UntracedContractRule INSTANCE = new UntracedContractRule();

    private static final Name NAME = new Name("Use Contract of Untraced Method");

    /** Index of the branch for an exception in the goals created by {@link UseOperationContractRule}. */
    private static final int EXCEPTION_BRANCH = 1;

    private UntracedContractRule() {
    }

    @Override
    public boolean isApplicable(Goal goal, @Nullable PosInOccurrence pio) {
        if (!goal.node().hasRetracingState() || !UseOperationContractRule.INSTANCE.isApplicable(goal, pio)) {
            return false;
        }
        IProgramMethod method = UseOperationContractRule
                .computeInstantiation((JTerm) pio.subTerm(), goal.proof().getServices()).pm();
        return method.isStatic() && !method.isConstructor() && method.getBody() == null;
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
        PosInOccurrence pio = ruleApp.posInOccurrence();
        int formulaIndex = goal.sequent().succedent().indexOf(pio.sequentFormula());
        ContractRuleApp contractApp = UseOperationContractRule.INSTANCE.createApp(pio).forceInstantiate(goal);

        ImmutableList<Goal> goals = UseOperationContractRule.INSTANCE.apply(goal, contractApp);

        markThrowAsChecked(goals.get(EXCEPTION_BRANCH), formulaIndex, contractApp.programTerm().javaBlock());

        // so that the proof management knows that the proof depends on the contract
        var justification = (ComplexRuleJustificationBySpec) goal.proof().getInitConfig().getJustifInfo()
                .getJustification(this);
        justification.add(ruleApp, new RuleJustificationBySpec(contractApp.getInstantiation()));
        return goals;
    }

    /**
     * The exception was thrown by the untraced method, so the trace does not contain a null check for it. This is
     * marked by a passive expression, as for all other exceptions that are not thrown by a traced throw statement.
     */
    private static void markThrowAsChecked(Goal goal, int formulaIndex, JavaBlock methodCall) {
        Services services = goal.proof().getServices();
        if (IsLibraryCodeCondition.isLibraryCode(JavaTools.getInnermostExecutionContext(methodCall, services))) {
            return; // executed by the regular rules, which do not know the mark
        }
        SequentFormula formula = goal.sequent().succedent().get(formulaIndex);
        JTerm term = (JTerm) formula.formula();
        Throw throwStatement = (Throw) JavaTools.getActiveStatement(TermBuilder.goBelowUpdates(term).javaBlock());
        Expression exception = (Expression) throwStatement.getChildAt(0);

        StatementBlock program = UseOperationContractRule.replaceStatement(methodCall,
            new StatementBlock(KeYJavaASTFactory.throwClause(KeYJavaASTFactory.passiveExpression(exception))));
        goal.changeFormula(new SequentFormula(replaceProgram(term, JavaBlock.createJavaBlock(program), services)),
            PosInOccurrence.findInSequent(goal.sequent(), goal.sequent().antecedent().size() + formulaIndex + 1,
                org.key_project.logic.PosInTerm.getTopLevel()));
    }

    /** Replaces the program below the leading updates. */
    private static JTerm replaceProgram(JTerm term, JavaBlock program, Services services) {
        if (term.op() instanceof UpdateApplication) {
            JTerm target = replaceProgram(UpdateApplication.getTarget(term), program, services);
            return services.getTermBuilder().apply(UpdateApplication.getUpdate(term), target, term.getLabels());
        }
        JModality modality = JModality.getModality(((JModality) term.op()).kind(), program);
        return services.getTermFactory().createTerm(modality, new ImmutableArray<>(term.sub(0)), null,
            term.getLabels());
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
