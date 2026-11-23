package de.mobilitystudio.gui;

import java.awt.Component;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JOptionPane;

import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;

/**
 * Asks before a run what to do with an output directory that holds files already: depending on the
 * config the run would stop right away (the default, and the most common reason for a run that does
 * not start), delete them, or write its own among them.
 */
final class OutputDirectoryCheck {

	/** A file changed less than this before the start may belong to a run still going on. */
	static final long IN_USE_MILLIS = 60_000;

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

	enum Action {
		/** Start the run, the output directory stays as it is. */
		START,
		RENAME, DELETE, CANCEL
	}

	private OutputDirectoryCheck() {
	}

	/** Whether the directory exists and is not empty; the run does not mind an empty one. */
	static boolean holdsFiles(File outputDirectory) {
		String[] names = outputDirectory.list();
		return names != null && names.length > 0;
	}

	/**
	 * Why the directory must not be deleted or renamed, {@code null} if nothing speaks against it: the
	 * config, another input or the working directory of the run lies in it.
	 */
	static String reasonToKeep(File outputDirectory, List<File> needed) {
		try {
			Path output = outputDirectory.toPath().toRealPath();
			if (output.getParent() == null || output.equals(Path.of(System.getProperty("user.home")).toRealPath())) {
				return "It is a root or home directory.";
			}
			for (File f : needed) {
				if (f.exists() && f.toPath().toRealPath().startsWith(output)) return "It contains " + f.getName() + ", which the run needs.";
			}
			return null;
		} catch (IOException e) {
			return "It cannot be read: " + e.getMessage();
		}
	}

	/** The newest change of a file directly in the directory. */
	static long lastChange(File outputDirectory) {
		long newest = 0;
		File[] files = outputDirectory.listFiles();
		if (files != null) for (File f : files) newest = Math.max(newest, f.lastModified());
		return newest;
	}

	/**
	 * What can be done, the first one is suggested.
	 *
	 * @param keep something speaks against clearing the directory
	 * @param link it is a link to a directory, which is left to the run
	 */
	static List<Action> actions(OverwriteFileSetting setting, boolean keep, boolean link) {
		List<Action> actions = new ArrayList<>();
		if (keep) {
			// Only a run that puts up with the files can start; one that deletes them would delete what
			// it needs.
			if (setting == OverwriteFileSetting.overwriteExistingFiles) actions.add(Action.START);
		} else if (link) {
			if (setting != OverwriteFileSetting.failIfDirectoryExists) actions.add(Action.START);
		} else {
			actions.add(Action.RENAME);
			actions.add(Action.DELETE);
			if (setting == OverwriteFileSetting.overwriteExistingFiles) actions.add(Action.START);
		}
		actions.add(Action.CANCEL);
		return actions;
	}

	/** Asks; on the event dispatch thread. */
	static Action ask(Component parent, File outputDirectory, OverwriteFileSetting setting, List<File> needed, long now) {
		if (!holdsFiles(outputDirectory)) return Action.START;
		String keep = reasonToKeep(outputDirectory, needed);
		boolean link = Files.isSymbolicLink(outputDirectory.toPath());
		List<Action> actions = actions(setting, keep != null, link);

		StringBuilder text = new StringBuilder("<html><body style='width: 430px'>The output directory already exists and is not empty:<br><b>")
				.append(html(outputDirectory.getPath())).append("</b><br>Last change: ")
				.append(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
						.format(Instant.ofEpochMilli(lastChange(outputDirectory)))).append("<br><br>");
		text.append(switch (setting) {
			case failIfDirectoryExists -> "The run would stop right away (setting <i>overwriteFiles = failIfDirectoryExists</i>).";
			case deleteDirectoryIfExists -> "The run would delete its content (setting <i>overwriteFiles = deleteDirectoryIfExists</i>).";
			case overwriteExistingFiles -> "The run would write its files among the existing ones (setting <i>overwriteFiles ="
					+ " overwriteExistingFiles</i>); those it does not write again would remain from the earlier run.";
		});
		if (now - lastChange(outputDirectory) < IN_USE_MILLIS) {
			text.append("<br><br><b>A file in it was changed less than a minute ago. Another run may be writing there.</b>");
		}
		if (keep != null) {
			text.append("<br><br>It can be neither deleted nor renamed here. ").append(html(keep))
					.append(" Please choose another output directory in the config.");
		} else if (link) {
			text.append("<br><br>It is a link to another directory and can be neither deleted nor renamed here.");
		}
		text.append("</body></html>");

		Object[] labels = actions.stream().map(a -> switch (a) {
			case START -> link && setting == OverwriteFileSetting.deleteDirectoryIfExists ? "Start" : "Keep and Start";
			case RENAME -> "Rename and Start";
			case DELETE -> "Delete and Start";
			case CANCEL -> "Cancel";
		}).toArray();
		int choice = JOptionPane.showOptionDialog(parent, text.toString(), "Output Directory Exists", JOptionPane.DEFAULT_OPTION,
				JOptionPane.WARNING_MESSAGE, null, labels, labels[0]);
		return choice < 0 ? Action.CANCEL : actions.get(choice);
	}

	/** Does what was chosen; not on the event dispatch thread, a large directory takes its time. */
	static void perform(Action action, File outputDirectory) throws IOException {
		if (action == Action.DELETE) delete(outputDirectory.toPath());
		else if (action == Action.RENAME) Files.move(outputDirectory.toPath(), renamed(outputDirectory));
	}

	/** A free name next to the directory, with the time its content was last changed. */
	static Path renamed(File outputDirectory) {
		Path path = outputDirectory.getAbsoluteFile().toPath().normalize();
		String name = path.getFileName() + "_" + TIME.withZone(ZoneId.systemDefault())
				.format(Instant.ofEpochMilli(lastChange(outputDirectory)));
		Path free = path.resolveSibling(name);
		for (int i = 2; Files.exists(free, LinkOption.NOFOLLOW_LINKS); i++) free = path.resolveSibling(name + "_" + i);
		return free;
	}

	/** Deletes a directory; a link in it is removed, not what it points to. */
	private static void delete(Path directory) throws IOException {
		Files.walkFileTree(directory, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
				Files.delete(file);
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException {
				if (e != null) throw e;
				Files.delete(dir);
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private static String html(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
