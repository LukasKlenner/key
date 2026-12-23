/* This file is part of KeY - https://key-project.org
 * KeY is licensed under the GNU General Public License Version 2, 
 * or (at your option) any later version.
 * SPDX-License-Identifier: GPL-2.0-or-later */
package de.uka.ilkd.key.scripts;

import java.util.*;

import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.rule.IBuiltInRuleApp;
import de.uka.ilkd.key.scripts.meta.Documentation;
import de.uka.ilkd.key.scripts.meta.Flag;
import de.uka.ilkd.key.scripts.meta.Option;
import de.uka.ilkd.key.settings.DefaultSMTSettings;
import de.uka.ilkd.key.settings.ProofIndependentSettings;
import de.uka.ilkd.key.smt.*;
import de.uka.ilkd.key.smt.SMTSolver.ReasonOfInterruption;
import de.uka.ilkd.key.smt.SMTSolverResult.ThreeValuedTruth;
import de.uka.ilkd.key.smt.solvertypes.SolverType;
import de.uka.ilkd.key.smt.solvertypes.SolverTypes;

import org.key_project.util.collection.ImmutableList;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Command to invoke an SMT solver on the current goal(s).
 *
 * See Parameters for documentation.
 */
public class SMTCommand extends AbstractCommand {
    private static final Logger LOGGER = LoggerFactory.getLogger(SMTCommand.class);

    private static final Map<String, SolverType> SOLVER_MAP = computeSolverMap();

    public SMTCommand() {
        super(SMTCommandArguments.class);
    }

    private static Map<String, SolverType> computeSolverMap() {
        Map<String, SolverType> result = new HashMap<>();

        for (SolverType type : SolverTypes.getSolverTypes()) {
            result.put(type.getName(), type);
        }

        return Collections.unmodifiableMap(result);
    }


    @Override
    public String getName() {
        return "smt";
    }

    @Override
    public void execute(ScriptCommandAst params) throws ScriptException, InterruptedException {
        var args = state.getValueInjector().inject(new SMTCommandArguments(), params);

        SolverTypeCollection su = computeSolvers(args.solver);

        ImmutableList<Goal> goals;
        if (args.all) {
            goals = state.getProof().openGoals();
        } else {
            goals = ImmutableList.<Goal>nil().prepend(state.getFirstOpenAutomaticGoal());
        }

        for (Goal goal : goals) {
            runSMT(args, su, goal);
        }
    }

    /**
     * How the SMT solver run on a goal ended.
     */
    public enum Outcome {
        /** the solver proved the goal */
        VALID,
        /** the solver found a counterexample */
        COUNTEREXAMPLE,
        /** the solver answered that it cannot decide the goal */
        UNKNOWN,
        /** the solver was stopped because of the timeout */
        TIMEOUT,
        /** no answer: solver not installed, translation failed, solver crashed or reported an error */
        ERROR
    }

    /**
     * @param app the applied SMT rule app if the goal was closed, {@code null} otherwise
     * @param outcome how the solver run ended
     */
    public record GoalResult(@Nullable IBuiltInRuleApp app, Outcome outcome) {
    }

    /**
     * Runs the given SMT solver(s) on a single goal and closes it if the result is valid.
     *
     * @param goal the goal
     * @param solver comma-separated solver names, e.g. "Z3"
     * @param timeout solver timeout in ms, or a negative value for the settings' default
     * @return the applied SMT rule app and the outcome
     */
    public static GoalResult tryCloseGoal(Goal goal, String solver, int timeout)
            throws ScriptException {
        SMTCommandArguments args = new SMTCommandArguments();
        args.solver = solver;
        args.timeout = timeout;
        return runSMT(args, computeSolvers(solver), goal);
    }

    private static GoalResult runSMT(SMTCommandArguments args,
            SolverTypeCollection su, Goal goal) {
        DefaultSMTSettings settings =
            new DefaultSMTSettings(goal.proof().getSettings().getSMTSettings(),
                ProofIndependentSettings.DEFAULT_INSTANCE.getSMTSettings(),
                goal.proof().getSettings().getNewSMTSettings(), goal.proof());

        if (args.timeout >= 0) {
            settings = new SMTSettingsTimeoutWrapper(settings, args.timeout);
        }

        SolverLauncher launcher = new SolverLauncher(settings);
        Collection<SMTProblem> probList = new LinkedList<>();
        probList.add(new SMTProblem(goal));
        TimerListener timerListener = new TimerListener();
        launcher.addListener(timerListener);
        LOGGER.info("Starting {} on goal {}, timeout {}ms", args.solver, goal.node().serialNr(),
            args.timeout >= 0 ? args.timeout : settings.getTimeout());
        launcher.launch(su.getTypes(), probList, goal.proof().getServices());

        IBuiltInRuleApp applied = null;
        Outcome outcome = Outcome.ERROR;
        for (SMTProblem problem : probList) {
            SMTSolverResult finalResult = problem.getFinalResult();
            if (finalResult.isValid() == ThreeValuedTruth.VALID) {
                IBuiltInRuleApp app = SMTRule.INSTANCE.createApp(args.solver);
                app = app.tryToInstantiate(problem.getGoal());
                problem.getGoal().apply(app);
                applied = app;
            }
            outcome = outcomeOf(problem);
            LOGGER.info("Finished run on goal " + goal.node().serialNr() + " in "
                + timerListener.getRuntime() + "ms, result is " + finalResult
                + (finalResult.isValid() == ThreeValuedTruth.UNKNOWN ? " (" + outcome + ")" : ""));
        }
        return new GoalResult(applied, outcome);
    }

    private static Outcome outcomeOf(SMTProblem problem) {
        SMTSolverResult result = problem.getFinalResult();
        return switch (result.isValid()) {
            case VALID -> Outcome.VALID;
            case FALSIFIABLE -> Outcome.COUNTEREXAMPLE;
            case UNKNOWN -> {
                if (result.isTimeout() || problem.getSolvers().stream()
                        .anyMatch(s -> s.getReasonOfInterruption() == ReasonOfInterruption.Timeout)) {
                    yield Outcome.TIMEOUT;
                }
                // NO_IDEA is the initial value, i.e. the solver ended without an answer
                yield result == SMTSolverResult.NO_IDEA ? Outcome.ERROR : Outcome.UNKNOWN;
            }
        };
    }

    private static SolverTypeCollection computeSolvers(String value) throws ScriptException {
        String[] parts = value.split(" *, *");
        List<SolverType> types = new ArrayList<>();
        for (String name : parts) {
            SolverType type = SOLVER_MAP.get(name);
            if (type == null) {
                throw new ScriptException("Unknown SMT solver: " + name);
            }
            types.add(type);
        }
        return new SolverTypeCollection(value, 1, types);
    }

    @Documentation(category = "Fundamental", value = """
            The smt command invokes an SMT solver on the current goal(s).
            By default, it uses the Z3 solver on the first open automatic goal.
            If the option 'all' is given, it runs on all open goals.
            If the option 'solver' is given, it uses the specified solver(s) instead of Z3.
            Multiple solvers can be specified by separating their names with commas.
            The available solvers depend on your system: KeY supports at least z3, cvc5.
            """)
    public static class SMTCommandArguments {
        @Option("solver")
        public String solver = "Z3";

        @Deprecated
        @Flag(value = "all")
        @Documentation("*Deprecated!* Apply the command on all open goals instead of only the first open automatic goal.")
        public boolean all = false;

        @Option(value = "timeout")
        public @Nullable int timeout = -1;
    }

    private static class TimerListener implements SolverLauncherListener {
        private long start;
        private long stop;

        @Override
        public void launcherStarted(Collection<SMTProblem> problems,
                Collection<SolverType> solverTypes, SolverLauncher launcher) {
            this.start = System.currentTimeMillis();
        }

        @Override
        public void launcherStopped(SolverLauncher launcher,
                Collection<SMTSolver> finishedSolvers) {
            this.stop = System.currentTimeMillis();
        }

        public long getRuntime() {
            return stop - start;
        }
    }

    private static class SMTSettingsTimeoutWrapper extends DefaultSMTSettings {
        private final int timeout;

        public SMTSettingsTimeoutWrapper(DefaultSMTSettings settings, int timeout) {
            super(settings.getPdSettings(), settings.getPiSettings(),
                settings.getNewTranslationSettings(), settings.getProof());
            this.timeout = timeout;
        }

        @Override
        public long getTimeout() {
            return timeout;
        }

        // SolverLauncher uses the per-solver variant, which would otherwise prefer the
        // solver-specific timeout from the proof-independent settings
        @Override
        public long getTimeout(SolverType type) {
            return timeout;
        }
    }
}
