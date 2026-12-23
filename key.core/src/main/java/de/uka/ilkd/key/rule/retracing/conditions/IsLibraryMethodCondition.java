package de.uka.ilkd.key.rule.retracing.conditions;

import de.uka.ilkd.key.java.Services;
import de.uka.ilkd.key.java.ast.reference.ExecutionContext;
import de.uka.ilkd.key.logic.op.IProgramMethod;

import org.key_project.logic.op.sv.SchemaVariable;

/**
 * Checks whether a method call always executes a library method, or whether the method of the given execution context
 * is library code (see {@link IsLibraryCodeCondition}).
 */
public final class IsLibraryMethodCondition extends IsUntracedMethodCondition {

    public IsLibraryMethodCondition(SchemaVariable receiver, SchemaVariable methodName,
                                    SchemaVariable args, boolean negation) {
        super(receiver, methodName, args, negation);
    }

    public IsLibraryMethodCondition(SchemaVariable executionContext, boolean negation) {
        super(executionContext, negation);
    }

    @Override
    protected boolean holdsForContext(ExecutionContext context) {
        return IsLibraryCodeCondition.isLibraryCode(context);
    }

    @Override
    protected boolean holdsForCall(IProgramMethod method, Services services) {
        return callsLibraryMethod(method, services);
    }

    @Override
    protected String conditionName() {
        return "\\isLibraryMethod";
    }
}
