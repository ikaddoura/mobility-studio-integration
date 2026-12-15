package de.mobilitystudio.gui;

import java.awt.Graphics2D;
import java.awt.Taskbar;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.formdev.flatlaf.extras.FlatSVGIcon;

/** Name and icon in the macOS Dock and app switcher, of the GUI and of the simulation runs it starts. */
final class MacDock {

	private static final Logger log = LogManager.getLogger(MacDock.class);

	private static final String GUI_NAME = "MATSim GUI";
	private static final String RUN_NAME = "MATSim Run";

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

	/** The JVM options that give a run its name and icon; none on other systems, whose JVMs reject them. */
	static List<String> runOptions() {
		if (!isMac()) return List.of();
		String name = "-Xdock:name=" + RUN_NAME;
		try {
			// The JVM reads the icon from a file.
			File file = File.createTempFile("matsim-run-icon", ".png");
			file.deleteOnExit();
			ImageIO.write(createIcon(), "png", file);
			return List.of(name, "-Xdock:icon=" + file.getAbsolutePath());
		} catch (IOException | RuntimeException e) {
			log.warn("Could not write the Dock icon for the run: " + e.getMessage());
			return List.of(name);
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
