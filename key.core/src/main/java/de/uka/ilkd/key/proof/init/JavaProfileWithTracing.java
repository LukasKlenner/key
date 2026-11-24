package de.uka.ilkd.key.proof.init;

import de.uka.ilkd.key.rule.BuiltInRule;
import de.uka.ilkd.key.rule.LoopApplyHeadRule;
import de.uka.ilkd.key.rule.LoopScopeInvariantRule;
import de.uka.ilkd.key.rule.WhileInvariantRule;
import de.uka.ilkd.key.rule.retracing.TraceSplitRule;
import de.uka.ilkd.key.strategy.ModularJavaDLStrategyFactory;
import de.uka.ilkd.key.strategy.RetracingStrategyFactory;
import de.uka.ilkd.key.strategy.StrategyFactory;
import org.jspecify.annotations.Nullable;
import org.key_project.util.collection.DefaultImmutableSet;
import org.key_project.util.collection.ImmutableList;
import org.key_project.util.collection.ImmutableSet;

import java.util.List;

public class JavaProfileWithTracing extends JavaProfile {

    public static final String PROFILE_ID = "Java Profile with Retracing";

    /**
     * The default strategy factory, which adds the {@link de.uka.ilkd.key.strategy.RetracingStrategy} to the default
     * component strategies. Static, as {@link #getStrategyFactories()} is called from the super constructor, and
     * lazily initialized for the same reason as {@link JavaProfile#getDefault()}.
     */
    private static @Nullable StrategyFactory defaultStrategyFactory;

    private static final JavaProfileWithTracing INSTANCE = new JavaProfileWithTracing();

    public static StrategyFactory getDefaultWithTracing() {
        if (defaultStrategyFactory == null) {
            defaultStrategyFactory = new ModularJavaDLStrategyFactory(List.of(new RetracingStrategyFactory()));
        }
        return defaultStrategyFactory;
    }

    public static JavaProfileWithTracing getInstance() {
        return INSTANCE;
    }

    private JavaProfileWithTracing() {
        super();
    }

    @Override
    public String ident() {
        return PROFILE_ID;
    }

    @Override
    public boolean supportsParallelAutomode() {
        return false;
    }

    @Override
    public String displayName() {
        return PROFILE_ID;
    }

    @Override
    public String description() {
        return "Java programs annotated to follow a prerecorded execution path";
    }

    @Override
    protected ImmutableSet<StrategyFactory> getStrategyFactories() {
        return DefaultImmutableSet.<StrategyFactory>nil().add(getDefaultWithTracing());
    }

    @Override
    public StrategyFactory getDefaultStrategyFactory() {
        return getDefaultWithTracing();
    }

    @Override
    protected ImmutableList<BuiltInRule> initBuiltInRules() {
        ImmutableList<BuiltInRule> builtInRules = super.initBuiltInRules();

        // Remove loop-related built-in rules — traced proofs use loopUnwind + trace if-taclets instead
        // TODO muss man das wirklich entfernen?
        builtInRules = builtInRules
                .removeFirst(WhileInvariantRule.INSTANCE)
                .removeFirst(LoopScopeInvariantRule.INSTANCE)
                .removeFirst(LoopApplyHeadRule.INSTANCE)
                .prepend(TraceSplitRule.INSTANCE);

        return builtInRules;
    }

}
