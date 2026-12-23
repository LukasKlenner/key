package de.uka.ilkd.key.rule.retracing.conditions;

import de.uka.ilkd.key.java.Services;
import de.uka.ilkd.key.java.ast.ProgramElement;
import de.uka.ilkd.key.java.ast.abstraction.KeYJavaType;
import de.uka.ilkd.key.java.ast.expression.Expression;
import de.uka.ilkd.key.java.ast.reference.ExecutionContext;
import de.uka.ilkd.key.java.ast.reference.MethodName;
import de.uka.ilkd.key.java.ast.reference.MethodReference;
import de.uka.ilkd.key.java.ast.reference.ReferencePrefix;
import de.uka.ilkd.key.logic.op.IProgramMethod;
import de.uka.ilkd.key.logic.op.ProgramMethod;
import de.uka.ilkd.key.rule.VariableConditionAdapter;
import de.uka.ilkd.key.rule.inst.SVInstantiations;
import de.uka.ilkd.key.util.KeYTypeUtil;

import org.key_project.logic.SyntaxElement;
import org.key_project.logic.op.sv.SchemaVariable;
import org.key_project.util.collection.ImmutableArray;

public class IsUntracedMethodCondition extends VariableConditionAdapter {

    private final boolean negation;
    private final SchemaVariable receiver;
    private final SchemaVariable methodBody;
    private final SchemaVariable args;
    private final SchemaVariable executionContext;

    public IsUntracedMethodCondition(SchemaVariable receiver, SchemaVariable methodBody,
                                     SchemaVariable args, SchemaVariable executionContext, boolean negation) {
        this.negation = negation;
        this.receiver = receiver;
        this.methodBody = methodBody;
        this.args = args;
        this.executionContext = executionContext;
    }

    public IsUntracedMethodCondition(SchemaVariable receiver, SchemaVariable methodBody,
                                     SchemaVariable args, boolean negation) {
        this(receiver, methodBody, args, null, negation);
    }

    public IsUntracedMethodCondition(SchemaVariable methodBody, SchemaVariable args,
                                     boolean negation) {
        this(null, methodBody, args, null, negation);
    }

    public IsUntracedMethodCondition(SchemaVariable executionContext, boolean negation) {
        this(null, null, null, executionContext, negation);
    }

    private static ImmutableArray<Expression> toExpArray(
            ImmutableArray<? extends ProgramElement> a) {
        Expression[] result = new Expression[a.size()];
        for (int i = 0; i < a.size(); i++) {
            result[i] = (Expression) a.get(i);
        }
        return new ImmutableArray<>(result);
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean check(SchemaVariable var, SyntaxElement subst, SVInstantiations svInst,
                         Services services) {

        if (executionContext != null) {
            // if an explicit execution context is given, check if its method context is an internal method
            // This is used for return statements, that are also traced in static and private methods
            ExecutionContext ec = svInst.getInstantiation(executionContext);
            return negation ^ holdsForContext(ec);
        }

        ExecutionContext ec = svInst.getContextInstantiation().activeStatementContext();
        ReferencePrefix rp = null;
        if (receiver != null) {
            rp = svInst.getInstantiation(receiver);
        }

        MethodName mn = svInst.getInstantiation(methodBody);

        ImmutableArray<Expression> ar =
                toExpArray(svInst.getInstantiation(args));
        if (var == args) {
            ar = toExpArray((ImmutableArray<? extends ProgramElement>) subst);
        }

        if (mn == null) {
            return false;
        }

        MethodReference mr = new MethodReference(ar, mn, rp);
        KeYJavaType prefixType;
        if (rp == null && ec != null) {
            prefixType = ec.getTypeReference().getKeYJavaType();
        } else {
            prefixType = services.getTypeConverter().getKeYJavaType((Expression) rp, ec);
        }

        IProgramMethod method;
        if (ec != null) {
            method = mr.method(services, prefixType, ec);
        } else {
            method = mr.method(services, prefixType, mr.getMethodSignature(services, ec),
                    prefixType);
        }

        if (method == null) {
            return false;
        }
        return negation ^ holdsForCall(method, services);
    }

    @Override
    public String toString() {
        if (executionContext != null) {
            return (negation ? "\\not " : "") + conditionName() + "(" + executionContext + ")";
        }
        return (negation ? "\\not " : "") + conditionName() + "(" +
                (receiver != null ? receiver + ", " : "") + methodBody + ", " + args + ")";
    }

    protected String conditionName() {
        return "\\isUntracedMethod";
    }

    /** Whether the return from the method of the given context is not recorded. */
    protected boolean holdsForContext(ExecutionContext context) {
        return isInternalMethod(context.getMethodContext()) || IsLibraryCodeCondition.isLibraryCode(context);
    }

    /** Whether nothing is recorded for a call of the given method. */
    protected boolean holdsForCall(IProgramMethod method, Services services) {
        return isInternalMethod(method) || method.isStatic() || method.isPrivate()
                // with a receiver, its null check is recorded: see \isLibraryMethod
                || receiver == null && callsLibraryMethod(method, services);
    }

    /** Whether the method is a library method that is not overridden in the traced program. */
    static boolean callsLibraryMethod(IProgramMethod method, Services services) {
        if (!IsLibraryCodeCondition.isLibraryMethod(method)) {
            return false;
        }
        for (KeYJavaType type : services.getJavaInfo().getAllSubtypes(method.getContainerType())) {
            if (KeYTypeUtil.isLibraryClass(type)) {
                continue;
            }
            for (ProgramMethod other : services.getJavaInfo().getAllProgramMethodsLocallyDeclared(type)) {
                if (other.getName().equals(method.getName())
                        && other.getParameterDeclarationCount() == method.getParameterDeclarationCount()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isInternalMethod(IProgramMethod method) {
        return method.getName().startsWith("$");
    }
}
