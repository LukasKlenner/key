/* This file is part of KeY - https://key-project.org
 * KeY is licensed under the GNU General Public License Version 2, 
 * or (at your option) any later version.
 * SPDX-License-Identifier: GPL-2.0-or-later */
package de.uka.ilkd.key.smt.communication;

import java.io.IOException;

import de.uka.ilkd.key.smt.SMTSolverResult;
import de.uka.ilkd.key.smt.SMTSolverResult.ThreeValuedTruth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class Z3SocketTest {

    private static SMTSolverResult resultOf(String... messages) throws IOException {
        SolverCommunication communication = new SolverCommunication();
        Pipe pipe = new Pipe() {
            @Override
            public void sendMessage(String message) {}

            @Override
            public void sendEOF() {}

            @Override
            public String readMessage() {
                return null;
            }

            @Override
            public SolverCommunication getSolverCommunication() {
                return communication;
            }

            @Override
            public void close() {}
        };
        Z3Socket socket = new Z3Socket("Z3", null);
        for (String message : messages) {
            socket.messageIncoming(pipe, message);
        }
        return communication.getFinalResult();
    }

    /** Z3 prints "timeout" when it reaches its own time limit (-T). */
    @Test
    public void testTimeout() throws IOException {
        SMTSolverResult result = resultOf("success", "timeout");
        assertEquals(ThreeValuedTruth.UNKNOWN, result.isValid());
        assertTrue(result.isTimeout());
    }

    /** A time limit reached after the answer (e.g. while printing the model) does not change it. */
    @Test
    public void testTimeoutAfterAnswer() throws IOException {
        assertEquals(ThreeValuedTruth.VALID, resultOf("unsat", "timeout").isValid());
        assertEquals(ThreeValuedTruth.FALSIFIABLE, resultOf("sat", "timeout").isValid());
        assertFalse(resultOf("unknown", "timeout").isTimeout());
    }
}
