package de.mobilitystudio.gui;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Tells the MobilityStudio application that started this GUI about its runs, one line each on
 * the standard output. Sent only when the application asked for it through the environment variable
 * {@link #ENVIRONMENT_VARIABLE}; started any other way, the GUI prints nothing.
 *
 * <pre>
 * ##mobilitystudio## hello
 * ##mobilitystudio## run-started output=%2Fdata%2Foutput
 * ##mobilitystudio## run-finished exit=0 then=default output=%2Fdata%2Foutput
 * </pre>
 *
 * The output directory is URL-encoded (UTF-8): it may contain spaces, and the two processes may use
 * different charsets.
 */
final class MobilityStudioMessages {

	static final String ENVIRONMENT_VARIABLE = "MOBILITYSTUDIO_RUN_MESSAGES";

	private static final String PREFIX = "##mobilitystudio## ";

	/** What MobilityStudio is asked to do with the results of a finished run. */
	enum AfterRun {
		DEFAULT("default", "As set in MobilityStudio"),
		ASK("ask", "Ask"),
		EVENTS("events", "Load the events file into MobilityStudio"),
		RESULTS("results", "Load the simulation results into MobilityStudio"),
		OUTPUT("output", "Load the whole output into MobilityStudio"),
		NOTHING("nothing", "Do nothing");

		private final String id;
		private final String label;

		AfterRun(String id, String label) {
			this.id = id;
			this.label = label;
		}

		@Override
		public String toString() {
			return label;
		}
	}

	private MobilityStudioMessages() {
	}

	/** Whether MobilityStudio started this GUI and listens. */
	static boolean isWanted() {
		return System.getenv(ENVIRONMENT_VARIABLE) != null;
	}

	static void sendHello() {
		send("hello");
	}

	static void sendRunStarted(String outputDirectory) {
		send("run-started output=" + URLEncoder.encode(outputDirectory, StandardCharsets.UTF_8));
	}

	static void sendRunFinished(int exitCode, AfterRun afterRun, String outputDirectory) {
		send("run-finished exit=" + exitCode + " then=" + afterRun.id + " output="
				+ URLEncoder.encode(outputDirectory, StandardCharsets.UTF_8));
	}

	private static void send(String message) {
		if (!isWanted()) return;
		// One call for the whole line, so that no other thread's output gets into it.
		System.out.print(PREFIX + message + System.lineSeparator());
		System.out.flush();
	}
}
