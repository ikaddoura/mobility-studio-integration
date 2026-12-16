package de.mobilitystudio.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

class MacDockTest {

	private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

	@Test
	void aRunIsCalledByItsIdElseByItsOutputFolder() {
		File output = new File("/scenarios/berlin/output_base");
		assertEquals("MATSim run v1.2", MacDock.runName("v1.2", output));
		assertEquals("MATSim run output_base", MacDock.runName(null, output));
		assertEquals("MATSim run output_base", MacDock.runName(" ", output));
		assertEquals("MATSim run a_b_c", MacDock.runName("a/b:c", output));
	}

	@Test
	@EnabledOnOs(OS.MAC)
	void theExecutableOfARunHasItsNameAndUsesTheGivenJava() throws Exception {
		MacDock.Launcher launcher = MacDock.launcher(JAVA, "MATSim run A & B");
		// The Dock goes by the file name of the executable.
		assertEquals("MATSim run A & B", Path.of(launcher.command().get(0)).getFileName().toString());

		List<String> command = new ArrayList<>(launcher.command());
		command.addAll(List.of("-XshowSettings:properties", "-version"));
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		String output = new String(process.getInputStream().readAllBytes());
		assertEquals(0, process.waitFor(), output);
		assertTrue(output.contains("java.home = " + Path.of(System.getProperty("java.home")).toRealPath()), output);

		launcher.close();
		assertFalse(Files.exists(launcher.directory()));
		assertTrue(Files.exists(Path.of(JAVA)), "the Java runtime is only linked");
	}

	@Test
	@EnabledOnOs(OS.MAC)
	void aJavaThatCannotBeCopiedIsStartedAsItIs() {
		MacDock.Launcher launcher = MacDock.launcher("/missing/bin/java", "MATSim run x");
		assertEquals("/missing/bin/java", launcher.command().get(0));
		launcher.close();
	}
}
