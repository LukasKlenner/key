package de.uka.ilkd.key.strategy;

import de.uka.ilkd.key.proof.Proof;
import de.uka.ilkd.key.strategy.definition.StrategySettingsDefinition;

import org.key_project.logic.Name;

/// Creates [RetracingStrategy].
public class RetracingStrategyFactory implements StrategyFactory {
    @Override
    public RetracingStrategy create(Proof proof, StrategyProperties strategyProperties) {
        return new RetracingStrategy(proof, strategyProperties);
    }

    @Override
    public StrategySettingsDefinition getSettingsDefinition() {
        return new StrategySettingsDefinition("Retracing Options");
    }

    @Override
    public Name name() {
        return RetracingStrategy.NAME;
    }
}
