package de.uka.ilkd.key.rule.retracing.advanceTrace;

import de.uka.ilkd.key.proof.retracing.RetracingState;

/**
 * Data class that stores information about how the application of a taclet advances the current
 * {@link RetracingState}
 */
public sealed interface AdvanceTraceInformation permits AdvanceCatchTraceInformation, BasicAdvanceTraceInformation, NoAdvanceTraceInformation {

    int getTraceElementsConsumed();
}
