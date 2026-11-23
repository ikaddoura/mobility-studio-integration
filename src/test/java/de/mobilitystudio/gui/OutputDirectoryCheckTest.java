package de.mobilitystudio.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;

import de.mobilitystudio.gui.OutputDirectoryCheck.Action;

class OutputDirectoryCheckTest {

	@TempDir
	Path dir;
	private Path output;

	@BeforeEach
	void setUp() throws Exception {
		output = Files.createDirectories(dir.resolve("output"));
	}

	@Test
	void onlyADirectoryWithFilesIsAskedAbout() throws Exception {
		assertFalse(OutputDirectoryCheck.holdsFiles(dir.resolve("missing").toFile()));
		assertFalse(OutputDirectoryCheck.holdsFiles(output.toFile()));
		Files.writeString(output.resolve(".DS_Store"), "");
		assertTrue(OutputDirectoryCheck.holdsFiles(output.toFile()), "MATSim stops because of a hidden file as well");
		assertEquals(Action.START, OutputDirectoryCheck.ask(null, dir.resolve("missing").toFile(),
				OverwriteFileSetting.failIfDirectoryExists, List.of(), 0));
	}

	@Test
	void whatTheRunNeedsIsNeverCleared() throws Exception {
		File config = Files.writeString(dir.resolve("config.xml"), "").toFile();
		assertNull(OutputDirectoryCheck.reasonToKeep(output.toFile(), List.of(config, dir.toFile())));
		File plans = Files.writeString(output.resolve("output_plans.xml.gz"), "").toFile();
		assertNotNull(OutputDirectoryCheck.reasonToKeep(output.toFile(), List.of(config, plans)), "plans of the earlier run as input");
		assertNotNull(OutputDirectoryCheck.reasonToKeep(dir.toFile(), List.of(config)), "output directory '.'");
		assertNotNull(OutputDirectoryCheck.reasonToKeep(new File(dir.toFile(), "output/.."), List.of(config)));
		assertNotNull(OutputDirectoryCheck.reasonToKeep(new File(System.getProperty("user.home")), List.of()));
		assertNotNull(OutputDirectoryCheck.reasonToKeep(new File("/"), List.of()));
	}

	@Test
	void theConfigsSettingDecidesWhatIsOffered() {
		assertEquals(List.of(Action.RENAME, Action.DELETE, Action.CANCEL),
				OutputDirectoryCheck.actions(OverwriteFileSetting.failIfDirectoryExists, false, false));
		assertEquals(List.of(Action.RENAME, Action.DELETE, Action.CANCEL),
				OutputDirectoryCheck.actions(OverwriteFileSetting.deleteDirectoryIfExists, false, false));
		assertEquals(List.of(Action.RENAME, Action.DELETE, Action.START, Action.CANCEL),
				OutputDirectoryCheck.actions(OverwriteFileSetting.overwriteExistingFiles, false, false));
		assertEquals(List.of(Action.CANCEL),
				OutputDirectoryCheck.actions(OverwriteFileSetting.deleteDirectoryIfExists, true, true), "it would delete its own input");
		assertEquals(List.of(Action.START, Action.CANCEL),
				OutputDirectoryCheck.actions(OverwriteFileSetting.overwriteExistingFiles, true, false));
		assertEquals(List.of(Action.START, Action.CANCEL),
				OutputDirectoryCheck.actions(OverwriteFileSetting.deleteDirectoryIfExists, false, true));
		assertEquals(List.of(Action.CANCEL),
				OutputDirectoryCheck.actions(OverwriteFileSetting.failIfDirectoryExists, false, true));
	}

	@Test
	void deletingAndRenaming() throws Exception {
		Path outside = Files.writeString(Files.createDirectories(dir.resolve("outside")).resolve("mine.txt"), "x");
		Files.writeString(Files.createDirectories(output.resolve("ITERS/it.0")).resolve("0.events.xml"), "x");
		Files.createSymbolicLink(output.resolve("link"), outside.getParent());
		OutputDirectoryCheck.perform(Action.START, output.toFile());
		assertTrue(Files.exists(output.resolve("ITERS")));

		Path renamed = OutputDirectoryCheck.renamed(output.toFile());
		Files.createDirectories(renamed);
		OutputDirectoryCheck.perform(Action.RENAME, output.toFile());
		assertFalse(Files.exists(output));
		Path second = renamed.resolveSibling(renamed.getFileName() + "_2");
		assertTrue(Files.exists(second.resolve("ITERS/it.0/0.events.xml")), "the name was taken");

		OutputDirectoryCheck.perform(Action.DELETE, second.toFile());
		assertFalse(Files.exists(second));
		assertTrue(Files.exists(outside), "what a link points to stays");
	}
}
