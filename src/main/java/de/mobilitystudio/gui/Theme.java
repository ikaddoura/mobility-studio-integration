package de.mobilitystudio.gui;

import java.awt.Color;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

/** The light or dark look of the GUI: that of the MobilityStudio application that started it, else light. */
public final class Theme {

	/** "dark" or "light", set by MobilityStudio. */
	static final String ENVIRONMENT_VARIABLE = "MOBILITYSTUDIO_THEME";

	private Theme() {
	}

	/**
	 * Sets the look and feel; to be called before any window is made.
	 *
	 * @param themeClassName class of the look and feel from the command line, {@code null} if none was given
	 */
	static void setup(String themeClassName) {
		String wanted = System.getenv(ENVIRONMENT_VARIABLE);
		boolean dark = isDark(themeClassName, wanted);
		// The title bar on macOS: as the application's, else as the system's.
		System.setProperty("apple.awt.application.appearance",
				wanted == null ? "system" : dark ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua");
		if (dark) FlatDarkLaf.setup();
		else FlatLightLaf.setup();
	}

	static boolean isDark(String themeClassName, String wanted) {
		if (themeClassName != null) return FlatDarkLaf.class.getName().equalsIgnoreCase(themeClassName);
		return "dark".equalsIgnoreCase(wanted);
	}

	/** The colour for the look the GUI has. */
	public static Color color(int light, int dark) {
		return new Color(FlatLaf.isLafDark() ? dark : light);
	}
}
