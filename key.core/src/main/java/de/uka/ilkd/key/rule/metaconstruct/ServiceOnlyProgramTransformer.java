package de.uka.ilkd.key.rule.metaconstruct;

import de.uka.ilkd.key.java.Services;
import de.uka.ilkd.key.java.ast.ProgramElement;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.rule.inst.SVInstantiations;
import org.key_project.logic.Name;

public abstract class ServiceOnlyProgramTransformer extends ProgramTransformer {

    protected ServiceOnlyProgramTransformer(Name name, ProgramElement body) {
        super(name, body);
    }

    protected ServiceOnlyProgramTransformer(String name, ProgramElement body) {
        this(new Name(name), body);
    }

    /**
     * performs the program transformation needed for symbolic program transformation
     *
     * @param pe     the ProgramElement on which the execution is performed
     * @param goal   the current goal.
     * @param svInst the instantiations of the schemavariables
     * @return the transformated program
     */
    public ProgramElement[] transform(ProgramElement pe, Goal goal,
                                      SVInstantiations svInst) {
        return transform(pe, goal.proof().getServices(), svInst);
    }

    /**
     * performs the program transformation needed for symbolic program transformation
     *
     * @param pe       the ProgramElement on which the execution is performed
     * @param services the Services with all necessary information about the java programs
     * @param svInst   the instantiations of the schemavariables
     * @return the transformated program
     */
    public abstract ProgramElement[] transform(ProgramElement pe, Services services, SVInstantiations svInst);
}
