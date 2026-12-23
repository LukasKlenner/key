/* This file is part of KeY - https://key-project.org
 * KeY is licensed under the GNU General Public License Version 2, 
 * or (at your option) any later version.
 * SPDX-License-Identifier: GPL-2.0-or-later */
package de.uka.ilkd.key.smt.communication;

import java.io.IOException;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class ExternalProcessLauncherTest {

    /** A timeout during the translation stops the launcher before the solver is started. */
    @Test
    public void testNoProcessAfterStop() {
        var launcher =
            new ExternalProcessLauncher(new SolverCommunication(), new String[] { "\n" });
        launcher.stop();
        assertThrows(IOException.class, () -> launcher.launch(new String[] { "java", "-version" }));
        assertNull(launcher.getPipe());
    }
}
