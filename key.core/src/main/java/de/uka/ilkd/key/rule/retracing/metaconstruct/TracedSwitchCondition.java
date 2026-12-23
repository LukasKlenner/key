package de.uka.ilkd.key.rule.retracing.metaconstruct;

import de.uka.ilkd.key.java.Services;
import de.uka.ilkd.key.java.ast.abstraction.PrimitiveType;
import de.uka.ilkd.key.java.ast.reference.ExecutionContext;
import de.uka.ilkd.key.java.ast.statement.Case;
import de.uka.ilkd.key.java.ast.statement.Switch;
import de.uka.ilkd.key.ldt.JavaDLTheory;
import de.uka.ilkd.key.logic.JTerm;
import de.uka.ilkd.key.logic.TermBuilder;
import de.uka.ilkd.key.logic.op.AbstractTermTransformer;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.proof.retracing.RetracingState;
import de.uka.ilkd.key.rule.inst.SVInstantiations;
import org.key_project.logic.Name;
import org.key_project.logic.op.sv.SchemaVariable;

/**
 * The path condition of a traced switch: what the selector has to satisfy so that the switch jumps to the entry
 * recorded in the trace. Fall-through does not matter, because the trace contains the entry that was jumped to.
 */
public final class TracedSwitchCondition extends AbstractTermTransformer {

    public TracedSwitchCondition() {
        super(new Name("#tracedSwitchCondition"), 1, JavaDLTheory.FORMULA);
    }

    @Override
    public JTerm transform(JTerm term, SVInstantiations svInst, Services services) {
        throw new UnsupportedOperationException(name() + " needs the retracing state of the goal");
    }

    @Override
    public JTerm transform(JTerm term, SVInstantiations svInst, Services services, Goal goal) {
        final Switch sw = svInst.getInstantiation((SchemaVariable) term.sub(0).op());
        final ExecutionContext ec = svInst.getExecutionContext();
        final RetracingState state = goal.getRetracingState();
        final TermBuilder tb = services.getTermBuilder();

        final JTerm selector = services.getTypeConverter().convertToLogicElement(sw.getExpression(), ec);
        if (state.isCurrentSwitchSelectorNull()) {
            return tb.equals(selector, tb.NULL());
        }

        if (!(sw.getExpression().getKeYJavaType(services, ec).getJavaType() instanceof PrimitiveType)) {
            // enum constants are not supported, so nothing is assumed about the entry
            return tb.not(tb.equals(selector, tb.NULL()));
        }

        try {
            return entryCondition(sw, state.getCurrentSwitchCaseIndex(), selector, services, ec);
        } catch (IllegalArgumentException e) {
            // composite constants like "case 2 + 3" cannot be converted to a term, assuming nothing is always sound
            return tb.tt();
        }
    }

    private static JTerm entryCondition(Switch sw, int takenIndex, JTerm selector, Services services,
            ExecutionContext ec) {
        final TermBuilder tb = services.getTermBuilder();
        if (takenIndex < sw.getBranchCount() && sw.getBranchAt(takenIndex) instanceof Case taken) {
            return tb.equals(selector, convertConstant(taken, services, ec));
        }

        // default, or no case matches: the selector differs from all case constants
        JTerm result = tb.tt();
        for (int i = 0; i < sw.getBranchCount(); i++) {
            if (sw.getBranchAt(i) instanceof Case c) {
                result = tb.and(result, tb.not(tb.equals(selector, convertConstant(c, services, ec))));
            }
        }
        return result;
    }

    private static JTerm convertConstant(Case c, Services services, ExecutionContext ec) {
        return services.getTypeConverter().convertToLogicElement(c.getExpression(), ec);
    }

}
