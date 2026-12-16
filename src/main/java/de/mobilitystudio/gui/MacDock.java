package de.mobilitystudio.gui;

import java.awt.Graphics2D;
import java.awt.Taskbar;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.formdev.flatlaf.extras.FlatSVGIcon;

/** Name and icon in the macOS Dock and app switcher, of the GUI and of the simulation runs it starts. */
final class MacDock {

	private static final Logger log = LogManager.getLogger(MacDock.class);

	private static final String GUI_NAME = "MATSim GUI";
	private static final String RUN_NAME = "MATSim run";
	private static final int MAX_NAME_LENGTH = 100;

	/** Size of the Dock icon with its transparent margin. */
	private static final int SIZE = 1024;
	/**
	 * Size the SVG is drawn at in it. Its blue square fills 480 of 512 units, so that it comes out at 825 of 1024
	 * pixels: the 824 of Apple's icon grid, which macOS does not apply to the icons of Java processes.
	 */
	private static final int DRAWN_SIZE = 880;

	private MacDock() {
	}

	static boolean isMac() {
		return System.getProperty("os.name").toLowerCase().contains("mac");
	}

	/** Sets the name of the GUI; has no effect once AWT is loaded, e.g. by setting the look and feel. */
	static void setGuiName() {
		if (isMac()) System.setProperty("apple.awt.application.name", GUI_NAME);
	}

	/** Sets the icon of the GUI. */
	static void setGuiIcon() {
		if (isMac() && Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
			Taskbar.getTaskbar().setIconImage(createIcon());
		}
	}

	/**
	 * What a run is called: "MATSim run" and its run ID, or the name of its output folder if it has none.
	 */
	static String runName(String runId, File outputDirectory) {
		boolean hasId = runId != null && !runId.isBlank() && !runId.equals("null");
		String name = hasId ? runId.trim() : outputDirectory.getName();
		// It becomes the name of a folder, see launcher().
		name = name.replaceAll("[/:\\p{Cntrl}]", "_");
		if (name.length() > MAX_NAME_LENGTH) name = name.substring(0, MAX_NAME_LENGTH);
		return (RUN_NAME + " " + name).trim();
	}

	/**
	 * How to start Java for a run, so that it has its own name and icon in the Dock; just the given Java on other
	 * systems, whose JVMs reject the options for it. To be closed when the run has finished.
	 *
	 * @param java the Java executable
	 */
	static Launcher launcher(String java, String runName) {
		if (!isMac()) return new Launcher(List.of(java), null);
		String name = "-Xdock:name=" + runName;
		Path directory;
		try {
			directory = Files.createTempDirectory("matsim-run");
		} catch (IOException e) {
			log.warn("Could not create the directory for the run's name and icon: " + e.getMessage());
			return new Launcher(List.of(java, name), null);
		}
		List<String> command = new ArrayList<>();
		command.add(java);
		command.add(name);
		try {
			// The JVM reads the icon from a file.
			Path icon = directory.resolve("icon.png");
			ImageIO.write(createIcon(), "png", icon.toFile());
			command.add("-Xdock:icon=" + icon);
		} catch (IOException | RuntimeException e) {
			log.warn("Could not write the Dock icon for the run: " + e.getMessage());
		}
		try {
			command.set(0, createApp(directory, java, runName).toString());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (IOException | RuntimeException e) {
			log.warn("Could not create the application for the run, the Dock may call it 'java': " + e.getMessage());
		}
		return new Launcher(command, directory);
	}

	/**
	 * Wraps Java in an application of the given name. The option for the name is not enough: macOS knows the process
	 * by the path of its executable, which is that of "java".
	 *
	 * @return the Java executable in the application
	 */
	private static Path createApp(Path directory, String java, String name) throws IOException, InterruptedException {
		Path original = Path.of(java).toRealPath();
		Path lib = original.resolveSibling("../lib").normalize();
		if (!Files.isDirectory(lib)) throw new IOException("no Java runtime around " + original);

		Path contents = directory.resolve(name + ".app").resolve("Contents");
		Path executable = contents.resolve("MacOS").resolve("java");
		Files.createDirectories(executable.getParent());
		Files.copy(original, executable, StandardCopyOption.COPY_ATTRIBUTES);
		// Where the executable looks for its runtime; java.home is that of the original.
		Files.createSymbolicLink(contents.resolve("lib"), lib);
		String xmlName = name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		Files.writeString(contents.resolve("Info.plist"), """
				<?xml version="1.0" encoding="UTF-8"?>
				<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
				<plist version="1.0">
				<dict>
					<key>CFBundleName</key><string>%1$s</string>
					<key>CFBundleDisplayName</key><string>%1$s</string>
					<key>CFBundleExecutable</key><string>java</string>
					<key>CFBundleIdentifier</key><string>de.mobilitystudio.matsim.run</string>
					<key>CFBundlePackageType</key><string>APPL</string>
					<key>NSHighResolutionCapable</key><true/>
				</dict>
				</plist>
				""".formatted(xmlName));

		// The signature of the original does not go with the Info.plist: macOS would kill the process.
		execute("/usr/bin/codesign", "--force", "--sign", "-", executable.toString());
		execute(executable.toString(), "-version");
		return executable;
	}

	private static void execute(String... command) throws IOException, InterruptedException {
		Process process = new ProcessBuilder(command)
				.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
		if (!process.waitFor(20, TimeUnit.SECONDS)) {
			process.destroyForcibly();
			throw new IOException(command[0] + " did not finish");
		}
		if (process.exitValue() != 0) throw new IOException(command[0] + " returned " + process.exitValue());
	}

	/**
	 * @param command   the Java executable and the first options for it
	 * @param directory the temporary files it needs, {@code null} if there are none
	 */
	record Launcher(List<String> command, Path directory) implements AutoCloseable {

		/** Deletes the temporary files. */
		@Override
		public void close() {
			if (directory == null) return;
			// Does not follow the link to the Java runtime.
			try (Stream<Path> files = Files.walk(directory)) {
				for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
			} catch (IOException | UncheckedIOException e) {
				log.warn("Could not delete " + directory + ": " + e.getMessage());
			}
		}
	}

	static BufferedImage createIcon() {
		BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		try {
			int margin = (SIZE - DRAWN_SIZE) / 2;
			new FlatSVGIcon("logos/matsim_icon.svg", DRAWN_SIZE, DRAWN_SIZE).paintIcon(null, g, margin, margin);
		} finally {
			g.dispose();
		}
		return image;
	}
}
