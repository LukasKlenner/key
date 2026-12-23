/* This file is part of KeY - https://key-project.org
 * KeY is licensed under the GNU General Public License Version 2, 
 * or (at your option) any later version.
 * SPDX-License-Identifier: GPL-2.0-or-later */
package de.uka.ilkd.key.proof.init;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import de.uka.ilkd.key.java.ast.abstraction.KeYJavaType;
import de.uka.ilkd.key.logic.UserInputValidator;
import de.uka.ilkd.key.nparser.*;
import de.uka.ilkd.key.proof.Proof;
import de.uka.ilkd.key.proof.ProofAggregate;
import de.uka.ilkd.key.proof.io.IProofFileParser;
import de.uka.ilkd.key.proof.io.KeYFile;
import de.uka.ilkd.key.proof.io.consistency.FileRepo;
import de.uka.ilkd.key.proof.retracing.FunctionDatabase;
import de.uka.ilkd.key.proof.retracing.FunctionDatabaseParser;
import de.uka.ilkd.key.proof.retracing.TraceFileParser;
import de.uka.ilkd.key.proof.retracing.RetracingState;
import de.uka.ilkd.key.proof.retracing.TraceElement;
import de.uka.ilkd.key.proof.retracing.TraceTree;
import de.uka.ilkd.key.rule.Taclet;
import de.uka.ilkd.key.rule.retracing.LibraryCodeTaclets;
import de.uka.ilkd.key.rule.retracing.RetracingTaclet;
import de.uka.ilkd.key.settings.Configuration;
import de.uka.ilkd.key.settings.ProofSettings;
import de.uka.ilkd.key.speclang.PositionedString;
import de.uka.ilkd.key.speclang.SLEnvInput;
import de.uka.ilkd.key.util.ProgressMonitor;
import de.uka.ilkd.key.util.parsing.BuildingExceptions;
import de.uka.ilkd.key.util.parsing.BuildingIssue;

import org.key_project.prover.sequent.Sequent;
import org.key_project.util.collection.DefaultImmutableSet;
import org.key_project.util.collection.ImmutableList;
import org.key_project.util.collection.ImmutableSet;

import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.jspecify.annotations.Nullable;


/**
 * Represents an input from a .key user problem file producing an environment as well as a proof
 * obligation.
 */
public final class KeYUserProblemFile extends KeYFile implements ProofOblInput {
    private Sequent problem = null;

    // -------------------------------------------------------------------------
    // constructors
    // -------------------------------------------------------------------------

    /**
     * Creates a new representation of a KeYUserFile with the given name, a rule source representing
     * the physical source of the input, and a graphical representation to call back in order to
     * report the progress while reading.
     *
     * @param name the name of the file
     * @param file the file to read from
     * @param monitor the possibly <tt>null</tt> monitor for progress
     * @param profile the KeY profile under which to load
     */
    public KeYUserProblemFile(String name, Path file, ProgressMonitor monitor, Profile profile) {
        this(name, file, monitor, profile, false);
    }

    /**
     * Instantiates a new user problem file.
     *
     * @param name the name of the file
     * @param file the file to read from
     * @param monitor the possibly <tt>null</tt> monitor for progress
     * @param profile the KeY profile under which to load
     * @param compressed {@code true} iff the file is compressed
     */
    public KeYUserProblemFile(String name, Path file, ProgressMonitor monitor, Profile profile,
            boolean compressed) {
        super(name, file, monitor, profile, compressed);
    }

    /**
     * Instantiates a new user problem file.
     *
     * @param name the name of the file
     * @param file the file tp read from
     * @param fileRepo the fileRepo which will store the file
     * @param monitor the possibly <tt>null</tt> monitor for progress
     * @param profile the KeY profile under which to load
     * @param compressed {@code true} iff the file is compressed
     */
    public KeYUserProblemFile(String name, Path file, FileRepo fileRepo, ProgressMonitor monitor,
            Profile profile, boolean compressed) {
        super(name, file, fileRepo, monitor, profile, compressed);
    }

    // -------------------------------------------------------------------------
    // public interface
    // -------------------------------------------------------------------------

    @Override
    public ImmutableSet<PositionedString> read() throws ProofInputException {
        if (initConfig == null) {
            throw new IllegalStateException("InitConfig not set.");
        }
        ProofSettings settings = getPreferences();
        initConfig.setSettings(settings);

        ChoiceInformation ci = getParseContext().getChoices();
        initConfig.computeDefaults(ci);

        ImmutableSet<PositionedString> warnings = DefaultImmutableSet.nil();

        // read key file itself (except contracts)
        warnings = warnings.union(super.readExtendedSignature());

        // read in-code specifications
        SLEnvInput slEnvInput = new SLEnvInput(readJavaPath(), readClassPath(), readBootClassPath(),
            getProfile(), null);
        slEnvInput.setInitConfig(initConfig);
        warnings = warnings.union(slEnvInput.read());

        // read contracts
        warnings = warnings.union(readContracts());

        // read taclets
        warnings = warnings.add(getPositionedStrings(readRules()));

        // load trace files if present
        loadTracingState();

        return warnings;
    }

    private void loadTracingState() throws ProofInputException {
        Path traceFilePath = readTraceFile();
        Path funcDBPath = readTraceFunctionDB();
        if (traceFilePath == null && funcDBPath == null) {
            return;
        }
        if (traceFilePath == null || funcDBPath == null) {
            throw new ProofInputException(
                    "Both \\traceFile and \\traceFunctionDB must be specified together.");
        }
        try {
            var traces = new ArrayList<ImmutableList<TraceElement>>();
            for (Path traceFile : listTraceFiles(traceFilePath)) {
                traces.add(TraceFileParser.parse(traceFile));
            }
            var functionMap = FunctionDatabaseParser.parse(funcDBPath);
            var functionDatabase = new FunctionDatabase(functionMap);
            var tracingState =
                new RetracingState(TraceTree.ofAll(traces), computeRetracingLookahead(), functionDatabase);
            initConfig.setTracingState(tracingState, traceFilePath.toAbsolutePath(), funcDBPath.toAbsolutePath());
            initConfig.addTaclets(LibraryCodeTaclets.create(initConfig));
        } catch (IOException e) {
            throw new ProofInputException("Failed to load trace files", e);
        }
    }

    /**
     * Returns the given trace file, or all regular files directly inside it (sorted by name) if it is a directory.
     */
    private static List<Path> listTraceFiles(Path traceFilePath) throws IOException, ProofInputException {
        if (!Files.isDirectory(traceFilePath)) {
            return List.of(traceFilePath);
        }
        List<Path> traceFiles;
        try (Stream<Path> files = Files.list(traceFilePath)) {
            traceFiles = files.filter(Files::isRegularFile).sorted().toList();
        }
        if (traceFiles.isEmpty()) {
            throw new ProofInputException("Trace directory contains no trace files: " + traceFilePath);
        }
        return traceFiles;
    }

    /**
     * Returns the maximum number of trace elements any retracing taclet inspects or consumes.
     */
    private int computeRetracingLookahead() {
        int lookahead = 0;
        for (Taclet taclet : initConfig.getTaclets()) {
            if (taclet instanceof RetracingTaclet retracingTaclet) {
                lookahead = Math.max(lookahead, retracingTaclet.getTracePattern().getLookahead());
                lookahead = Math.max(lookahead, retracingTaclet.getAdvanceTraceInformation().getTraceElementsConsumed());
            }
        }
        return lookahead;
    }

    @Override
    public void readProblem() throws ProofInputException {
        if (initConfig == null) {
            throw new IllegalStateException("KeYUserProblemFile: InitConfig not set.");
        }

        try {
            problem = getProblemFinder().getProblem();
            if (problem == null) {
                boolean chooseDLContract = chooseContract() != null;
                boolean proofObligation = getProofObligation() != null;
                if (!chooseDLContract && !proofObligation) {
                    throw new ProofInputException(
                        "No \\problem or \\chooseContract or \\proofObligation in the input file!");
                }
            }
        } catch (Exception e) {
            throw new ProofInputException(e);
        }

        // Validate the user-supplied problem (e.g. reject generic sorts that must not occur in a
        // concrete sequent, see issue #3409). The set of checks lives in UserInputValidator.
        List<String> issues = UserInputValidator.validate(problem, "a \\problem");
        if (!issues.isEmpty()) {
            // Bundle into a BuildingExceptions so that ExceptionTools#getMessages (used by both the
            // GUI IssueDialog and the console) reports each rejected sort as its own entry.
            throw new ProofInputException(new BuildingExceptions(issues.stream()
                    .map(msg -> BuildingIssue.createError(msg, (ParserRuleContext) null, null))
                    .toList()));
        }
    }

    @Override
    public String chooseContract() {
        return getProblemFinder().getChooseContract();
    }

    @Override
    public Configuration getProofObligation() {
        return getProblemFinder().getProofObligation();
    }

    @Override
    public ProofAggregate getPO() {
        assert problem != null;
        String name = name();
        ProofSettings settings = getPreferences();
        initConfig.setSettings(settings);
        return ProofAggregate.createProofAggregate(
            new Proof(name, problem, getParseContext().getProblemHeader(), initConfig,
                file.file()),
            name);
    }


    @Override
    public boolean implies(ProofOblInput po) {
        return equals(po);
    }


    /**
     * True iff a {@link ProofScriptEntry} is present
     *
     * @see #readProofScript()
     */
    public boolean hasProofScript() {
        return readProofScript() != null;
    }

    /**
     * Returns the {@link ProofScriptEntry} in this resource
     *
     * @return {@link ProofScriptEntry} if present otherwise null
     */
    public KeyAst.@Nullable ProofScript readProofScript() {
        return getParseContext().findProofScript();
    }

    /**
     * Reads a saved proof of a .key file.
     */
    public void readProof(IProofFileParser prl) throws IOException {
        KeyAst.File ctx = getParseContext();
        Token token = ctx.findProof();
        if (token != null) {
            CharStream stream = file.getCharStream();
            // also pass the file to be able to produce exceptions with locations
            try {
                ProofReplayer.run(token, stream, prl, file.url().toURI());
            } catch (URISyntaxException e) {
                throw new RuntimeException(e);
            }
        }
    }


    @Override
    public boolean equals(Object o) {
        if (o == null || o.getClass() != this.getClass()) {
            return false;
        }
        final KeYUserProblemFile kf = (KeYUserProblemFile) o;
        return kf.file.file().toAbsolutePath().equals(file.file().toAbsolutePath());
    }


    @Override
    public int hashCode() {
        return file.file().toAbsolutePath().hashCode();
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * A {@link Profile} passed at construction time is <em>enforced</em>: the {@code \profile}
     * declaration of the loaded file is not even read then. Pass {@code null} at construction to
     * respect the file's declaration (with {@link #getDefaultProfile()} as fallback).
     * </p>
     */
    @Override
    public Profile getProfile() {
        if (profile != null) {
            return profile; // enforced profile
        }
        try {
            profile = readProfileFromFile();
        } catch (Exception e) {
        }

        if (profile == null) {
            profile = getDefaultProfile();
        }
        return profile;
    }

    /**
     * Tries to read the {@link Profile} from the file to load.
     *
     * @return The {@link Profile} defined by the file to load or {@code null} if no {@link Profile}
     *         is defined by the file.
     */
    private Profile readProfileFromFile() {
        ProblemInformation pi = getProblemInformation();
        String profileName = pi.getProfile();
        if (profileName != null && !profileName.isEmpty()) {
            return ProofInitServiceUtil.getDefaultProfile(profileName);
        } else {
            return null;
        }
    }


    /// returns the user-local definition given in the file.
    public KeyAst.@Nullable Declarations getProblemHeader() {
        return getParseContext().getProblemHeader();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public KeYJavaType getContainerType() {
        return null;
    }
}
