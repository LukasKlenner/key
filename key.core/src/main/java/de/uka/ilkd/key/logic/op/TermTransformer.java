/* This file is part of KeY - https://key-project.org
 * KeY is licensed under the GNU General Public License Version 2, 
 * or (at your option) any later version.
 * SPDX-License-Identifier: GPL-2.0-or-later */
package de.uka.ilkd.key.logic.op;

import de.uka.ilkd.key.java.Services;
import de.uka.ilkd.key.logic.JTerm;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.rule.inst.SVInstantiations;

import org.key_project.logic.TerminalSyntaxElement;
import org.key_project.logic.op.Operator;
import org.key_project.logic.op.SortedOperator;

/**
 * TermTransformer perform complex term transformation which cannot be (efficiently or at all)
 * described by taclets.
 */
public interface TermTransformer extends SortedOperator,
        /* TODO: check */ TerminalSyntaxElement, Operator {

    /**
     * initiates term transformation of <tt>term</tt>. Note the top level operator of of parameter
     * <tt>term</tt> has to be <em>this</em> term transformer.
     */
    JTerm transform(JTerm term, SVInstantiations svInst, Services services);

    /**
     * Like {@link #transform(JTerm, SVInstantiations, Services)}, for transformers that also need
     * the goal the taclet is applied to (e.g. its retracing state).
     */
    default JTerm transform(JTerm term, SVInstantiations svInst, Services services, Goal goal) {
        return transform(term, svInst, services);
    }
}
