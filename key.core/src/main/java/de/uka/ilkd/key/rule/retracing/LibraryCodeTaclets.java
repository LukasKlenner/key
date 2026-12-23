package de.uka.ilkd.key.rule.retracing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.uka.ilkd.key.logic.JTerm;
import de.uka.ilkd.key.proof.init.InitConfig;
import de.uka.ilkd.key.rule.FindTaclet;
import de.uka.ilkd.key.rule.Taclet;
import de.uka.ilkd.key.rule.retracing.conditions.IsLibraryCodeCondition;
import de.uka.ilkd.key.rule.tacletbuilder.TacletBuilder;

import org.key_project.logic.Choice;
import org.key_project.logic.ChoiceExpr;
import org.key_project.logic.Name;

/**
 * The execution of library code is not recorded in the trace, so it has to be executed with the regular rules, which
 * consider all branches. The option {@code retracing:on} deactivates these rules. This class provides a copy of each of
 * them that can only be applied in library code. The retracing rules in turn cannot be applied there, see
 * {@link IsLibraryCodeCondition}.
 */
public final class LibraryCodeTaclets {

    private static final String NAME_SUFFIX = "_library";

    private static final Choice RETRACING_ON = new Choice("on", "retracing");
    private static final Choice RETRACING_OFF = new Choice("off", "retracing");

    private LibraryCodeTaclets() {
    }

    /** Returns the copies of all program rules that are only active without retracing. */
    public static List<Taclet> create(InitConfig initConfig) {
        Set<Choice> choices = initConfig.getActivatedChoices().toSet();
        if (!choices.contains(RETRACING_ON)) {
            return List.of();
        }
        Set<Choice> regularChoices = new HashSet<>(choices);
        regularChoices.remove(RETRACING_ON);
        regularChoices.add(RETRACING_OFF);

        List<Taclet> result = new ArrayList<>();
        for (Taclet taclet : initConfig.getTaclets()) {
            if (!taclet.getChoices().eval(regularChoices) || taclet.getChoices().eval(choices)
                    || !(taclet instanceof FindTaclet findTaclet)
                    || !((JTerm) findTaclet.find()).containsJavaBlockRecursive()) {
                continue;
            }
            TacletBuilder<? extends Taclet> builder = initConfig.getTaclet2Builder().get(taclet).copy();
            builder.setName(new Name(taclet.name() + NAME_SUFFIX));
            builder.setChoices(ChoiceExpr.variable("retracing", "on"));
            builder.addVariableCondition(new IsLibraryCodeCondition(false));
            Taclet copy = builder.getTacletWithoutInactiveGoalTemplates(regularChoices);
            if (copy != null) {
                result.add(copy);
            }
        }
        return result;
    }
}
