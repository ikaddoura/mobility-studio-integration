/* *********************************************************************** *
 * project: org.matsim.*
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 * copyright       : (C) 2008 by the members listed in the COPYING,        *
 *                   LICENSE and WARRANTY file.                            *
 * email           : info at matsim dot org                                *
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 *   This program is free software; you can redistribute it and/or modify  *
 *   it under the terms of the GNU General Public License as published by  *
 *   the Free Software Foundation; either version 2 of the License, or     *
 *   (at your option) any later version.                                   *
 *   See also COPYING, LICENSE and WARRANTY file                           *
 *                                                                         *
 * *********************************************************************** */

package de.mobilitystudio.gui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Image;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RunnableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import javax.swing.Box;
import javax.swing.GroupLayout;
import javax.swing.GroupLayout.Alignment;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuBar;
import javax.swing.JOptionPane;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.LayoutStyle.ComponentPlacement;
import javax.swing.SwingUtilities;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.contrib.drt.optimizer.constraints.DrtOptimizationConstraintsSetImpl;
import org.matsim.contrib.drt.optimizer.insertion.extensive.ExtensiveInsertionSearchParams;
import org.matsim.contrib.drt.run.DrtConfigGroup;
import org.matsim.contrib.drt.run.DrtConfigGroup.OperationalScheme;
import org.matsim.contrib.drt.run.MultiModeDrtConfigGroup;
import org.matsim.contrib.dvrp.run.DvrpConfigGroup;
import org.matsim.contrib.roadpricing.RoadPricingConfigGroup;
import org.matsim.contrib.signals.SignalSystemsConfigGroup;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.ConfigWriter;
import org.matsim.core.config.groups.QSimConfigGroup.StarttimeInterpretation;
import org.matsim.core.config.groups.ScoringConfigGroup;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.gbl.Gbl;
import org.matsim.core.utils.io.IOUtils;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.formdev.flatlaf.extras.FlatSVGUtils;

import de.mobilitystudio.config.ConfigGroupCatalog;
import de.mobilitystudio.config.EditorDialogConfig;
import de.mobilitystudio.config.PopulationBasedConfigDefaults;
import de.mobilitystudio.config.PopulationBasedConfigDefaults.PopulationScan;

/**
 * A GUI for running MATSim simulations, with an integrated configuration editor.
 * This class enhances the base MATSim GUI by adding the ability to create new
 * configuration files from scratch and edit existing ones using a structured editor dialog.
 *
 * @author mrieser / Senozon AG (Original)
 * @author Gemini (Enhancements)
 * @author ikaddoura (Enhancements)
 */
public class GuiWithConfigEditor extends JFrame {
	
	private static final Logger log = LogManager.getLogger(GuiWithConfigEditor.class);

	private static final long serialVersionUID = 2L;

	private static final JLabel lblFilepaths = new JLabel(
			"Filepaths must either be absolute or relative to the location of the config file.");
	private static final JLabel lblJavaLocation = new JLabel("Java Location:");
	private static final JLabel lblConfigurationFile = new JLabel("Configuration file:");
	private static final JLabel lblOutputDirectory = new JLabel("Output Directory:");
	private static final JLabel lblMemory = new JLabel("Memory:");
	private static final JLabel lblMb = new JLabel("MB");
	private static final JLabel lblAfterRun = new JLabel("After the run:");
	private static final JLabel lblYouAreUsingJavaVersion = new JLabel("You are using Java version:");
	private static final JLabel lblYouAreUsingMATSimVersion = new JLabel("You are using MATSim version:");

	private JTextField txtConfigfilename;
	private JTextField txtMatsimversion;
	private JTextField txtRam;
	private JTextField txtJvmversion;
	private JTextField txtJvmlocation;
	private JTextField txtOutput;

	/** Shown only when MobilityStudio started this GUI. */
	private JComboBox<MobilityStudioMessages.AfterRun> afterRunBox;

	private JButton btnStartMatsim;
	private JProgressBar progressBar;

	private JTextArea textStdOut;
	private JScrollPane scrollPane;
	private JButton btnEdit;

	Map<String, JButton> preprocessButtons = new LinkedHashMap<>();
	Map<String, JButton> postprocessButtons = new LinkedHashMap<>();

	private volatile ExeRunner exeRunner = null;
	/** The run was asked for, but its process has not been started yet. */
	private volatile boolean preparing = false;

	private JMenuBar menuBar;

	private JTextArea textErrOut;
	private final String mainClass;

	private File configFile;
	/** The run ID in the config, {@code null} if it has none. */
	private String runId;
	private File lastUsedDirectory;

	/**
	 * This is the working directory for the simulation. If it is null, the working directory is the directory of the config file.
	 */
	private File workingDirectory = null;

	private GuiWithConfigEditor(final String title, final Class<?> mainClass) {
		setTitle(title);
		this.mainClass = mainClass.getCanonicalName();
		setDefaultCloseOperation(DISPOSE_ON_CLOSE);
	}

	private void createLayout() {
		this.lastUsedDirectory = new File(".");

		txtConfigfilename = new JTextField();
		txtConfigfilename.setText("");
		txtConfigfilename.setColumns(10);

		btnStartMatsim = new JButton("Start MATSim");
		btnStartMatsim.setEnabled(false);

		for (JButton button : preprocessButtons.values()) {
			button.setEnabled(false);
		}
		for (JButton button : postprocessButtons.values()) {
			button.setEnabled(false);
		}

		JButton btnChoose = new JButton("Choose");
		btnChoose.addActionListener(e -> {
			JFileChooser chooser = new JFileChooser();
			chooser.setCurrentDirectory(lastUsedDirectory);
			int result = chooser.showOpenDialog(null);
			if (result == JFileChooser.APPROVE_OPTION) {
				File f = chooser.getSelectedFile();
				lastUsedDirectory = f.getParentFile();
				loadConfigFile(f);
			}
		});

		JButton btnCreateConfig = new JButton("Create Config");
		btnCreateConfig.addActionListener(e -> {
			JFileChooser chooser = new JFileChooser();
			chooser.setCurrentDirectory(lastUsedDirectory);
			chooser.setSelectedFile(new File("config.xml"));
			chooser.setDialogTitle("Save New Config File");
			int result = chooser.showSaveDialog(GuiWithConfigEditor.this);

			if (result == JFileChooser.APPROVE_OPTION) {
				File selectedFile = chooser.getSelectedFile();
				
				// --- Overwrite warning check ---
				if (selectedFile.exists()) {
					int overwriteChoice = JOptionPane.showConfirmDialog(GuiWithConfigEditor.this,
							"The file '" + selectedFile.getName() + "' already exists.\nDo you want to overwrite it?",
							"Confirm Overwrite",
							JOptionPane.YES_NO_OPTION,
							JOptionPane.WARNING_MESSAGE);
					
					if (overwriteChoice != JOptionPane.YES_OPTION) {
						return; // Stop the creation process if the user clicks "No" or closes the dialog
					}
				}
				// --------------------------------------
				
				try {
					Config newConfig = ConfigUtils.createConfig();
					File parentDir = selectedFile.getParentFile();
					
					// === DRT SETUP DETECTION ===
					// Check if the GUI was launched with the RunDRT class
					boolean isDrtMode = mainClass != null && mainClass.endsWith("RunDRT");
					
					if (isDrtMode) {
						log.info("DRT mode detected. Adding DVRP and DRT config groups.");
						
						// required by drt module...
						newConfig.qsim().setStartTime(0.);
						newConfig.qsim().setSimStarttimeInterpretation(StarttimeInterpretation.onlyUseStarttime);
						
						//copy all scoring params from pt
						ScoringConfigGroup.ModeParams ptParams = newConfig.scoring().getModes().get(TransportMode.pt);
						ScoringConfigGroup.ModeParams modeParams = new ScoringConfigGroup.ModeParams("drt");
						modeParams.setConstant(ptParams.getConstant());
						modeParams.setMarginalUtilityOfDistance(ptParams.getMarginalUtilityOfDistance());
						modeParams.setMarginalUtilityOfTraveling(ptParams.getMarginalUtilityOfTraveling());
						modeParams.setDailyUtilityConstant(ptParams.getDailyUtilityConstant());
						
						modeParams.setMonetaryDistanceRate(ptParams.getMonetaryDistanceRate());
						modeParams.setDailyMonetaryConstant(ptParams.getDailyMonetaryConstant());
						
						newConfig.scoring().addModeParams(modeParams);
						
						DvrpConfigGroup dvrpGroup = new DvrpConfigGroup();
						newConfig.addModule(dvrpGroup);
						
						MultiModeDrtConfigGroup multiModeDrtGroup = new MultiModeDrtConfigGroup();
						newConfig.addModule(multiModeDrtGroup);
						
						DrtConfigGroup drtGroup = new DrtConfigGroup();
						drtGroup.setMode("drt"); // Set a default mode
						drtGroup.setStopDuration(60.);
						drtGroup.setDrtInsertionSearchParams(new ExtensiveInsertionSearchParams());
						
						DrtOptimizationConstraintsSetImpl optConstraints = drtGroup.addOrGetDrtOptimizationConstraintsParams().addOrGetDefaultDrtOptimizationConstraintsSet();
						optConstraints.setMaxWaitTime(300.);
						optConstraints.setMaxTravelTimeBeta(120.);
						optConstraints.setMaxTravelTimeAlpha(1.7);
						optConstraints.setMaxWalkDistance(2000.);
						
						if (parentDir != null && parentDir.isDirectory()) {
							
							// stops
							if (new File(parentDir, "drtStops.xml.gz").exists()) {
								log.info("Adding drtStops.xml.gz to DRT config.");
								drtGroup.setTransitStopFile("drtStops.xml.gz");
								drtGroup.setOperationalScheme(OperationalScheme.stopbased);
							}
							
							if (new File(parentDir, "drt_stops.xml.gz").exists()) {
								log.info("Adding drt_stops.xml.gz to DRT config.");
								drtGroup.setTransitStopFile("drt_stops.xml.gz");
								drtGroup.setOperationalScheme(OperationalScheme.stopbased);
							}
							
							if (new File(parentDir, "stops_drt_1.xml.gz").exists()) {
								log.info("Adding stops_drt_1.xml.gz to DRT config.");
								drtGroup.setTransitStopFile("stops_drt_1.xml.gz");
								drtGroup.setOperationalScheme(OperationalScheme.stopbased);
							}
							
							if (new File(parentDir, "stops_drt.xml.gz").exists()) {
								log.info("Adding stops_drt.xml.gz to DRT config.");
								drtGroup.setTransitStopFile("stops_drt.xml.gz");
								drtGroup.setOperationalScheme(OperationalScheme.stopbased);
							}
							
							// area
							if (new File(parentDir, "drt_area.shp").exists()) {
								log.info("Adding drt_area.shp to DRT config.");
								drtGroup.setDrtServiceAreaShapeFile("drt_area.shp");
								drtGroup.setOperationalScheme(OperationalScheme.serviceAreaBased);
							}
							
							// area
							if (new File(parentDir, "drt_area_1.shp").exists()) {
								log.info("Adding drt_area_1.shp to DRT config.");
								drtGroup.setDrtServiceAreaShapeFile("drt_area_1.shp");
								drtGroup.setOperationalScheme(OperationalScheme.serviceAreaBased);
							}
							
							if (new File(parentDir, "drt_area.gpkg").exists()) {
								log.info("Adding drt_area.gpkg to DRT config.");
								drtGroup.setDrtServiceAreaShapeFile("drt_area.gpkg");
								drtGroup.setOperationalScheme(OperationalScheme.serviceAreaBased);
							}
							
							if (new File(parentDir, "drt_area_1.gpkg").exists()) {
								log.info("Adding drt_area_1.gpkg to DRT config.");
								drtGroup.setDrtServiceAreaShapeFile("drt_area_1.gpkg");
								drtGroup.setOperationalScheme(OperationalScheme.serviceAreaBased);
							}
							
							// drt vehicles
							if (new File(parentDir, "drtVehicles.xml.gz").exists()) {
								log.info("Adding drtVehicles.xml.gz to DRT config.");
								drtGroup.setVehiclesFile("drtVehicles.xml.gz");
							}
							if (new File(parentDir, "vehicles_drt_1.xml.gz").exists()) {
								log.info("Adding vehicles_drt_1.xml.gz to DRT config.");
								drtGroup.setVehiclesFile("vehicles_drt_1.xml.gz");
							}
							if (new File(parentDir, "vehicles_drt.xml.gz").exists()) {
								log.info("Adding vehicles_drt.xml.gz to DRT config.");
								drtGroup.setVehiclesFile("vehicles_drt.xml.gz");
							}
							
							if (new File(parentDir, "drt_vehicles.xml.gz").exists()) {
								log.info("Adding drt_vehicles.xml.gz to DRT config.");
								drtGroup.setVehiclesFile("drt_vehicles.xml.gz");
							}
							
							if (new File(parentDir, "drtVehicles_1.xml.gz").exists()) {
								log.info("Adding drtVehicles_1.xml.gz to DRT config.");
								drtGroup.setVehiclesFile("drtVehicles_1.xml.gz");
							}
						}
						
						multiModeDrtGroup.addDrtConfigGroup(drtGroup);
					}

					// === SIGNALS SETUP DETECTION ===
					boolean isSignalsMode = mainClass != null && mainClass.endsWith("RunSignals");

					if (isSignalsMode) {
						log.info("Signals mode detected. Adding signal systems config group.");

						// fast flow capacity update does not support signals
						newConfig.qsim().setUsingFastCapacityUpdate(false);

						SignalSystemsConfigGroup signalsGroup = new SignalSystemsConfigGroup();
						signalsGroup.setUseSignalSystems(true);
						newConfig.addModule(signalsGroup);

						if (parentDir != null && parentDir.isDirectory()) {
							findFirstExistingFile(parentDir, "signalSystems", "signal_systems", "signalSystems_v2.0").ifPresent(fileName -> {
								log.info("Adding " + fileName + " to signal systems config.");
								signalsGroup.setSignalSystemFile(fileName);
							});
							findFirstExistingFile(parentDir, "signalGroups", "signal_groups", "signalGroups_v2.0").ifPresent(fileName -> {
								log.info("Adding " + fileName + " to signal systems config.");
								signalsGroup.setSignalGroupsFile(fileName);
							});
							findFirstExistingFile(parentDir, "signalControl", "signal_control", "signalControl_v2.0").ifPresent(fileName -> {
								log.info("Adding " + fileName + " to signal systems config.");
								signalsGroup.setSignalControlFile(fileName);
							});
							// optional files, only used if switched on
							findFirstExistingFile(parentDir, "amberTimes", "amber_times", "amberTimes_v1.0").ifPresent(fileName -> {
								log.info("Adding " + fileName + " to signal systems config and switching on amber times.");
								signalsGroup.setAmberTimesFile(fileName);
								signalsGroup.setUseAmbertimes(true);
							});
							findFirstExistingFile(parentDir, "intergreenTimes", "intergreen_times", "intergreenTimes_v1.0").ifPresent(fileName -> {
								log.info("Adding " + fileName + " to signal systems config and switching on intergreen times.");
								signalsGroup.setIntergreenTimesFile(fileName);
								signalsGroup.setUseIntergreenTimes(true);
							});
						}
					}

					// === ROAD PRICING SETUP DETECTION ===
					boolean isRoadPricingMode = mainClass != null && mainClass.endsWith("RunRoadPricing");

					if (isRoadPricingMode) {
						log.info("Road pricing mode detected. Adding road pricing config group.");

						RoadPricingConfigGroup roadPricingGroup = new RoadPricingConfigGroup();
						newConfig.addModule(roadPricingGroup);

						if (parentDir != null && parentDir.isDirectory()) {
							findFirstExistingFile(parentDir, "roadpricing", "roadPricing", "road_pricing", "toll", "tolls", "tollLinks").ifPresent(fileName -> {
								log.info("Adding " + fileName + " to road pricing config.");
								roadPricingGroup.setTollLinksFile(fileName);
							});
						}
					}

					// === STANDARD FILES DETECTION ===
					boolean strategiesAdded = false;
					if (parentDir != null && parentDir.isDirectory()) {
						
						// Network
						String networkFileName = "network.xml.gz";
						
						File networkFile = new File(parentDir, networkFileName);

						if (networkFile.exists()) {
							log.info("Adding network.xml.gz to config.");
							newConfig.network().setInputFile(networkFileName);
							
							// Detect CRS (simple approach via file preview...)
							// Let's assume the network crs is also the global one...
						    Optional<String> crs = detectCrsFromNetworkFile(networkFile);
						    if (crs.isPresent()) {
						        String detectedCrs = crs.get();
								log.info("Found CRS: " + detectedCrs + ". It can now be used where needed.");
						        newConfig.global().setCoordinateSystem(detectedCrs); 
						    }
						    
						}
						
						// Transit (Updated names)
						String scheduleFileName = "transitSchedule.xml.gz";
						String transitVehiclesFileName = "transitVehicles.xml.gz";
						if (new File(parentDir, scheduleFileName).exists() && new File(parentDir, transitVehiclesFileName).exists()) {
							log.info("Adding transitSchedule.xml.gz and transitVehicles.xml.gz to transit config group.");
							newConfig.transit().setTransitScheduleFile(scheduleFileName);
							newConfig.transit().setVehiclesFile(transitVehiclesFileName);
							newConfig.transit().setUsingTransitInMobsim(true);
							newConfig.transit().setUseTransit(true);
						}
						
						// Population
						String populationFileName = "population.xml.gz";
						File populationFile = new File(parentDir, populationFileName);
						if (populationFile.exists()) {
							log.info("Adding population.xml.gz to config.");
							newConfig.plans().setInputFile(populationFileName);
							
							// Scan the population to set scoring params and default strategies for the activity types, modes and subpopulations found there
							setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
							try {
								PopulationScan scan = PopulationBasedConfigDefaults.scanPopulation(populationFile, networkFile);
								PopulationBasedConfigDefaults.addScoringParams(newConfig, scan);
								PopulationBasedConfigDefaults.addDefaultStrategies(newConfig, scan.getSubpopulations(), scan.getRoutingModes());
								strategiesAdded = true;
							} catch (Exception scanException) {
								log.warn("Could not scan population file. Scoring params and strategies are not derived from the population.", scanException);
							} finally {
								setCursor(Cursor.getDefaultCursor());
							}
						}
						
						// Facilities
						String facilitiesFileName = "facilities.xml.gz";
						if (new File(parentDir, facilitiesFileName).exists()) {
							log.info("Adding facilities.xml.gz to config.");
							newConfig.facilities().setInputFile(facilitiesFileName);
						}
						
						// Normal Vehicles
						String normalVehiclesFileName = "vehicles.xml.gz";
						if (new File(parentDir, normalVehiclesFileName).exists()) {
							log.info("Adding vehicles.xml.gz to config.");
							newConfig.vehicles().setVehiclesFile(normalVehiclesFileName);
						}
						
						// Counts
						String countsFileName = "counts.xml.gz";
						if (new File(parentDir, countsFileName).exists()) {
							log.info("Adding counts.xml.gz to config.");
							newConfig.counts().setInputFile(countsFileName);
						}
					}
					
					if (!strategiesAdded) {
						PopulationBasedConfigDefaults.addDefaultStrategies(newConfig, Collections.emptySet(), Collections.emptySet());
					}
					
					new ConfigWriter(newConfig).write(selectedFile.getAbsolutePath());
					loadConfigFile(selectedFile);
					lastUsedDirectory = selectedFile.getParentFile();
					
				} catch (Exception ex) {
					JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
							"Could not save the config file.\n\nError: " + ex.getMessage(),
							"Save Error",
							JOptionPane.ERROR_MESSAGE);
				}
			}
		});

		this.btnEdit = new JButton("Edit…");
		this.btnEdit.setEnabled(false);
		this.btnEdit.addActionListener(e -> {
			if (configFile == null || !configFile.exists()) {
				JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
						"Please load a configuration file first.",
						"No File Loaded",
						JOptionPane.WARNING_MESSAGE);
				return;
			}
			try {
				// Typed, so that e.g. multiModeDrt's drt offers its parameter sets (prebooking, ...).
				Config config = ConfigGroupCatalog.loadTyped(configFile.getAbsolutePath());
				EditorDialogConfig dialog = new EditorDialogConfig(GuiWithConfigEditor.this, config, configFile.getAbsolutePath());
				dialog.setTitle("Editing: " + configFile.getName());
				dialog.setLocationRelativeTo(GuiWithConfigEditor.this);
				dialog.setVisible(true);

				if (dialog.isApplied()) {
		            Config updatedConfig = dialog.getUpdatedConfig();
		            new ConfigWriter(updatedConfig).write(configFile.getAbsolutePath());
		            // Update the GUI directly from the 'updatedConfig' object
		            // to avoid file system cache/latency issues.
		            
		            updateGuiWithConfig(updatedConfig, configFile);
		        }
				
			} catch (Exception ex) {
				JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
						"Could not load or process the configuration file.\n\nError: " + ex.getMessage(),
						"Editor Error",
						JOptionPane.ERROR_MESSAGE);
			}
		});

		txtMatsimversion = new JTextField();
		txtMatsimversion.setEditable(false);
		txtMatsimversion.setText(Gbl.getBuildInfoString());
		txtMatsimversion.setColumns(10);

		txtRam = new JTextField();
		txtRam.setText("1024");
		txtRam.setColumns(10);

		String javaVersion = System.getProperty("java.version")
				+ "; "
				+ System.getProperty("java.vm.vendor")
				+ "; "
				+ System.getProperty("java.vm.info")
				+ "; "
				+ System.getProperty("sun.arch.data.model")
				+ "-bit";

		txtJvmversion = new JTextField();
		txtJvmversion.setEditable(false);
		txtJvmversion.setText(javaVersion);
		txtJvmversion.setColumns(10);

		String jvmLocation;
		if (System.getProperty("os.name").startsWith("Win")) {
			jvmLocation = System.getProperties().getProperty("java.home")
					+ File.separator
					+ "bin"
					+ File.separator
					+ "java.exe";
		} else {
			jvmLocation = System.getProperties().getProperty("java.home")
					+ File.separator
					+ "bin"
					+ File.separator
					+ "java";
		}

		txtJvmlocation = new JTextField();
		txtJvmlocation.setEditable(false);
		txtJvmlocation.setText(jvmLocation);
		txtJvmlocation.setColumns(10);

		txtOutput = new JTextField();
		txtOutput.setEditable(false);
		txtOutput.setText("");
		txtOutput.setColumns(10);

		afterRunBox = new JComboBox<>(MobilityStudioMessages.AfterRun.values());
		afterRunBox.setToolTipText("What MobilityStudio does with the results when a run has finished");
		afterRunBox.setVisible(MobilityStudioMessages.isWanted());
		lblAfterRun.setVisible(MobilityStudioMessages.isWanted());

		progressBar = new JProgressBar();
		progressBar.setEnabled(false);
		progressBar.setIndeterminate(true);
		progressBar.setVisible(false);

		btnStartMatsim.addActionListener(e -> {
			if (exeRunner == null) {
				startMATSim();
			} else {
				stopMATSim();
			}
		});

		JButton btnOpen = new JButton("Open");
		btnOpen.addActionListener(e -> {
			if (!txtOutput.getText().isEmpty()) {
				File f = new File(txtOutput.getText());
				if (f.exists() && f.isDirectory()) {
					try {
						Desktop.getDesktop().open(f);
					} catch (IOException ex) {
						JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
								"Could not open the directory.\n\nError: " + ex.getMessage(),
								"Open Error",
								JOptionPane.ERROR_MESSAGE);
						ex.printStackTrace();
					}
				} else {
					JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
							"The output directory does not (yet) exist.",
							"Directory Not Found",
							JOptionPane.WARNING_MESSAGE);
				}
			}
		});

		JButton btnDelete = new JButton("Delete");
		btnDelete.addActionListener(e -> {
			if (!txtOutput.getText().isEmpty()) {
				File f = new File(txtOutput.getText());
				if (f.exists() && f.isDirectory()) {
					int i = JOptionPane.showOptionDialog(GuiWithConfigEditor.this,
							"Do you really want to delete the output directory? This action cannot be undone.",
							"Delete Output Directory", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
							new String[] { "Cancel", "Delete" }, "Cancel");
					if (i == 1) { // User selected "Delete"
						try {
							IOUtils.deleteDirectoryRecursively(f.toPath());
						} catch (Exception ex) {
							JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
									"Could not delete the directory.\n\nError: " + ex.getMessage(),
									"Delete Error",
									JOptionPane.ERROR_MESSAGE);
							ex.printStackTrace();
						}
					}
				} else {
					JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
							"The output directory does not exist.",
							"Directory Not Found",
							JOptionPane.WARNING_MESSAGE);
				}
			}
		});
		
		JTabbedPane tabbedPane = new JTabbedPane(JTabbedPane.TOP);

		JLabel logoLabel = new JLabel();
		try {
			FlatSVGIcon logoIcon = new FlatSVGIcon("logos/matsim_logo.svg").derive(0.1f);
			if (FlatLaf.isLafDark()) {
				// The logo's dark blue is hard to see on a dark background: lighter blues there.
				logoIcon.setColorFilter(new FlatSVGIcon.ColorFilter()
						.add(new Color(0x3264af), new Color(0x6F9FE6))
						.add(new Color(0x3263ae), new Color(0x6F9FE6))
						.add(new Color(0x659cc5), new Color(0x8CC0EA)));
			}
			logoLabel.setIcon(logoIcon);
			logoLabel.setToolTipText("MATSim - Multi-Agent Transport Simulation");
		} catch (Exception ex) {
			log.warn("Could not load MATSim logo: " + ex.getMessage());
		}

		GroupLayout groupLayout = new GroupLayout(getContentPane());

		final GroupLayout.SequentialGroup prebuttonsSequentialGroup = groupLayout.createSequentialGroup();
		final GroupLayout.ParallelGroup prebuttonsParallelGroup = groupLayout.createParallelGroup();
		for (JButton button : preprocessButtons.values()) {
			prebuttonsSequentialGroup.addComponent(button);
			prebuttonsParallelGroup.addComponent(button);
		}

		final GroupLayout.SequentialGroup postbuttonsSequentialGroup = groupLayout.createSequentialGroup();
		final GroupLayout.ParallelGroup postbuttonsParallelGroup = groupLayout.createParallelGroup();
		for (JButton button : postprocessButtons.values()) {
			postbuttonsSequentialGroup.addComponent(button);
			postbuttonsParallelGroup.addComponent(button);
		}

		groupLayout.setHorizontalGroup(groupLayout.createParallelGroup(Alignment.TRAILING)
				.addGroup(Alignment.LEADING, groupLayout.createSequentialGroup()
						.addContainerGap()
						.addGroup(groupLayout.createParallelGroup(Alignment.LEADING)
								.addComponent(logoLabel)
								.addComponent(tabbedPane, GroupLayout.DEFAULT_SIZE, 729, Short.MAX_VALUE)
								.addComponent(lblFilepaths)
								.addGroup(prebuttonsSequentialGroup)
								.addGroup(postbuttonsSequentialGroup)
								.addGroup(groupLayout.createSequentialGroup()
										.addGroup(groupLayout.createParallelGroup(Alignment.LEADING)
												.addComponent(lblYouAreUsingMATSimVersion)
												.addComponent(lblYouAreUsingJavaVersion)
												.addComponent(lblJavaLocation)
												.addComponent(lblConfigurationFile)
												.addComponent(lblOutputDirectory)
												.addComponent(lblMemory)
												.addComponent(lblAfterRun)
												.addComponent(btnStartMatsim))
										.addPreferredGap(ComponentPlacement.RELATED)
										.addGroup(groupLayout.createParallelGroup(Alignment.LEADING)
												.addGroup(groupLayout.createSequentialGroup()
														.addComponent(txtRam, GroupLayout.PREFERRED_SIZE, 69,
																GroupLayout.PREFERRED_SIZE)
														.addPreferredGap(ComponentPlacement.RELATED)
														.addComponent(lblMb))
												.addComponent(afterRunBox, GroupLayout.PREFERRED_SIZE,
														GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE)
												.addComponent(txtMatsimversion, GroupLayout.DEFAULT_SIZE, 285,
														Short.MAX_VALUE)
												.addComponent(txtJvmversion, GroupLayout.DEFAULT_SIZE, 285,
														Short.MAX_VALUE)
												.addComponent(txtJvmlocation, GroupLayout.DEFAULT_SIZE, 285,
														Short.MAX_VALUE)
												// --- LAYOUT MODIFICATION ---
												.addGroup(groupLayout.createSequentialGroup()
														.addComponent(txtConfigfilename, GroupLayout.DEFAULT_SIZE, 188, Short.MAX_VALUE)
														.addPreferredGap(ComponentPlacement.RELATED)
														.addComponent(btnChoose)
														.addPreferredGap(ComponentPlacement.RELATED)
														.addComponent(btnCreateConfig) // Added Button
														.addPreferredGap(ComponentPlacement.RELATED)
														.addComponent(btnEdit))
												.addComponent(progressBar, GroupLayout.DEFAULT_SIZE, 285,
														Short.MAX_VALUE)
												.addGroup(groupLayout.createSequentialGroup()
														.addComponent(txtOutput, GroupLayout.DEFAULT_SIZE, 112,
																Short.MAX_VALUE)
														.addPreferredGap(ComponentPlacement.RELATED)
														.addComponent(btnOpen)
														.addPreferredGap(ComponentPlacement.RELATED)
														.addComponent(btnDelete)))))
						.addContainerGap()));
		groupLayout.setVerticalGroup(groupLayout.createParallelGroup(Alignment.LEADING)
				.addGroup(groupLayout.createSequentialGroup()
						.addContainerGap()
						.addComponent(logoLabel)
						.addPreferredGap(ComponentPlacement.UNRELATED)
						.addGroup(groupLayout.createParallelGroup(Alignment.BASELINE)
								.addComponent(lblYouAreUsingMATSimVersion)
								.addComponent(txtMatsimversion, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE))
						.addPreferredGap(ComponentPlacement.RELATED)
						.addGroup(groupLayout.createParallelGroup(Alignment.BASELINE)
								.addComponent(lblYouAreUsingJavaVersion)
								.addComponent(txtJvmversion, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE))
						.addPreferredGap(ComponentPlacement.RELATED)
						.addGroup(groupLayout.createParallelGroup(Alignment.BASELINE)
								.addComponent(lblJavaLocation)
								.addComponent(txtJvmlocation, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE))
						.addPreferredGap(ComponentPlacement.RELATED)
						// --- LAYOUT MODIFICATION ---
						.addGroup(groupLayout.createParallelGroup(Alignment.BASELINE)
								.addComponent(lblConfigurationFile)
								.addComponent(txtConfigfilename, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE)
								.addComponent(btnChoose)
								.addComponent(btnCreateConfig) // Added Button
								.addComponent(btnEdit))
						.addPreferredGap(ComponentPlacement.RELATED)
						.addComponent(lblFilepaths)
						.addPreferredGap(ComponentPlacement.RELATED)
						.addGroup(groupLayout.createParallelGroup(Alignment.BASELINE)
								.addComponent(lblOutputDirectory)
								.addComponent(txtOutput, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE)
								.addComponent(btnDelete)
								.addComponent(btnOpen))
						.addPreferredGap(ComponentPlacement.RELATED)
						.addGroup(groupLayout.createParallelGroup(Alignment.BASELINE)
								.addComponent(lblMemory)
								.addComponent(txtRam, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE)
								.addComponent(lblMb))
						.addPreferredGap(ComponentPlacement.RELATED)
						.addGroup(groupLayout.createParallelGroup(Alignment.BASELINE)
								.addComponent(lblAfterRun)
								.addComponent(afterRunBox, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE))
						.addPreferredGap(ComponentPlacement.UNRELATED)
						.addGroup(prebuttonsParallelGroup)
						.addPreferredGap(ComponentPlacement.UNRELATED)
						.addGroup(groupLayout.createParallelGroup(Alignment.LEADING)
								.addComponent(btnStartMatsim)
								.addComponent(progressBar, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE))
						.addPreferredGap(ComponentPlacement.UNRELATED)
						.addGroup(postbuttonsParallelGroup)
						.addPreferredGap(ComponentPlacement.RELATED)
						.addComponent(tabbedPane, GroupLayout.DEFAULT_SIZE, 180, Short.MAX_VALUE)
						.addContainerGap()));

		textStdOut = new JTextArea();
		textStdOut.setWrapStyleWord(true);
		textStdOut.setTabSize(4);
		textStdOut.setEditable(false);
		scrollPane = new JScrollPane(textStdOut);
		tabbedPane.addTab("Output", null, scrollPane, null);

		JScrollPane scrollPane_1 = new JScrollPane();
		tabbedPane.addTab("Warnings & Errors", null, scrollPane_1, null);

		textErrOut = new JTextArea();
		textErrOut.setWrapStyleWord(true);
		textErrOut.setTabSize(4);
		textErrOut.setEditable(false);
		scrollPane_1.setViewportView(textErrOut);

		// MATSim Copilot tab – AI assistant that can read the current log/error output
		MatsimCopilotPanel copilotPanel = new MatsimCopilotPanel(textStdOut, textErrOut);
		copilotPanel.setConfigFileSupplier(() -> this.configFile);
		copilotPanel.setRunController(createRunController());
		tabbedPane.addTab("\uD83E\uDD16 MATSim Copilot", null, copilotPanel, "Chat with an AI assistant that reads your MATSim log");

		getContentPane().setLayout(groupLayout);

		menuBar = new JMenuBar();
		setJMenuBar(menuBar);

		setMatsimIcon(this);
	}

	/**
	 * Sets the MATSim icon for the window (Windows, Linux) and for the Dock (macOS), in place of
	 * Java's.
	 */
	static void setMatsimIcon(java.awt.Window window) {
		try {
			List<Image> images = FlatSVGUtils.createWindowIconImages("/logos/matsim_icon.svg");
			window.setIconImages(images);
			MacDock.setGuiIcon();
		} catch (Exception ex) {
			log.warn("Could not set the MATSim window icon: " + ex.getMessage());
		}
	}

	/**
	 * The MATSim config files directly in the given directory: the .xml and .xml.gz files whose root element is
	 * {@code <config>}.
	 */
	static List<File> findConfigFiles(File dir) {
		List<File> configs = new ArrayList<>();
		File[] files = dir == null ? null : dir.listFiles();
		if (files == null) return configs;
		Arrays.sort(files);
		for (File f : files) {
			String name = f.getName().toLowerCase(Locale.ROOT);
			if (!f.isFile() || !(name.endsWith(".xml") || name.endsWith(".xml.gz"))) continue;
			if (isConfigFile(f)) configs.add(f);
		}
		return configs;
	}

	private static boolean isConfigFile(File f) {
		try (BufferedReader reader = IOUtils.getBufferedReader(f.toURI().toURL())) {
			// The root element comes after the XML declaration, the DOCTYPE and comments: look at the start only.
			char[] buffer = new char[4096];
			int n = reader.read(buffer);
			if (n <= 0) return false;
			String head = new String(buffer, 0, n);
			return head.contains("<!DOCTYPE config") || head.matches("(?s).*<config[\\s>].*");
		} catch (Exception ex) {
			return false;
		}
	}
	
	/**
	 * Returns the name of the first file in the given directory that matches one of the
	 * base names with the extension .xml.gz or .xml.
	 */
	private static Optional<String> findFirstExistingFile(File dir, String... baseNames) {
		for (String baseName : baseNames) {
			for (String extension : new String[] { ".xml.gz", ".xml" }) {
				String fileName = baseName + extension;
				if (new File(dir, fileName).exists()) {
					return Optional.of(fileName);
				}
			}
		}
		return Optional.empty();
	}

	/**
	 * Tries to detect the Coordinate Reference System (CRS) by scanning the first few
	 * lines of a MATSim network file without parsing the whole XML.
	 *
	 * @param networkFile The gzipped network.xml.gz file.
	 * @return An Optional containing the CRS string if found, otherwise an empty Optional.
	 */
	private Optional<String> detectCrsFromNetworkFile(File networkFile) {
	    // We will only scan the first few lines for efficiency.
	    final int LINES_TO_SCAN = 50;

	    // A regex pattern to find the CRS attribute and capture its value.
	    // It looks for: <attribute name="coordinateReferenceSystem" ...>VALUE</attribute>
	    final Pattern crsPattern = Pattern.compile(
	        "<attribute\\s+name=\"coordinateReferenceSystem\"[^>]*>([^<]+)</attribute>"
	    );

	    // Use try-with-resources to ensure streams are closed automatically
	    try (FileInputStream fis = new FileInputStream(networkFile);
	         GZIPInputStream gzis = new GZIPInputStream(fis);
	         BufferedReader reader = new BufferedReader(new InputStreamReader(gzis))) {

	        String line;
	        for (int i = 0; i < LINES_TO_SCAN && (line = reader.readLine()) != null; i++) {
	            Matcher matcher = crsPattern.matcher(line.trim());
	            if (matcher.find()) {
	                // Group 1 contains the text captured by the parentheses in the pattern
	                String crsValue = matcher.group(1);
	                log.info("Detected Coordinate Reference System '" + crsValue + "' from network file header.");
	                return Optional.of(crsValue);
	            }
	        }

	    } catch (IOException e) {
	        log.warn("Could not read network file header to detect CRS: " + networkFile.getAbsolutePath(), e);
	    }

	    log.info("CRS attribute not found in the first " + LINES_TO_SCAN + " lines of the network file.");
	    return Optional.empty();
	}
	
	private void updateGuiWithConfig(Config config, File configFile) {
		
	    txtConfigfilename.setText(configFile.getAbsolutePath());
	    runId = config.controller().getRunId();

	    File par = configFile.getParentFile();
	    // Use the provided config object to get the output directory
	    File outputDir = new File(config.controller().getOutputDirectory());
	    if (!outputDir.isAbsolute()) {
	        outputDir = new File(par, config.controller().getOutputDirectory());
	    }
	    try {
	        txtOutput.setText(outputDir.getCanonicalPath());
	    } catch (IOException e1) {
	        txtOutput.setText(outputDir.getAbsolutePath());
	    }

	    btnStartMatsim.setEnabled(true);
	    btnEdit.setEnabled(true);
	    for (JButton button : preprocessButtons.values()) {
	        button.setEnabled(true);
	    }
	    for (JButton button : postprocessButtons.values()) {
	        button.setEnabled(true);
	    }
	}

	/** What the run does with an output directory that holds files. */
	private OverwriteFileSetting overwriteSetting(Config config) {
		// this run class does not go by the config
		if (mainClass != null && mainClass.endsWith("RunRailsim")) return OverwriteFileSetting.deleteDirectoryIfExists;
		return config.controller().getOverwriteFileSetting();
	}

	/** The input files of a run and its working directory: what must not be deleted with the output. */
	private static List<File> neededBy(Config config, File configFile, String cwd) {
		List<File> needed = new ArrayList<>();
		needed.add(configFile);
		needed.add(new File(cwd));
		// Any parameter that names an existing file, also in modules this GUI does not know.
		for (ConfigGroup module : config.getModules().values()) collectFiles(module, configFile.getParentFile(), needed);
		return needed;
	}

	private static void collectFiles(ConfigGroup group, File base, List<File> files) {
		for (String value : group.getParams().values()) {
			if (value == null || value.isBlank()) continue;
			File f = new File(value);
			if (!f.isAbsolute()) f = new File(base, value);
			if (f.isFile()) files.add(f);
		}
		for (Collection<? extends ConfigGroup> sets : group.getParameterSets().values()) {
			for (ConfigGroup set : sets) collectFiles(set, base, files);
		}
	}

	/**
	 * Starts the run, after asking what to do with an output directory that holds files already.
	 */
	private void startMATSim() {
		File currentConfig = new File(txtConfigfilename.getText()).getAbsoluteFile();
		String runDirectory = workingDirectory == null ? currentConfig.getParent() : workingDirectory.getAbsolutePath();
		OutputDirectoryCheck.Action action = OutputDirectoryCheck.Action.START;
		try {
			// Read again: the file may have been changed outside this GUI since it was opened.
			Config config = ConfigUtils.createConfig();
			ConfigUtils.loadConfig(config, currentConfig.getPath());
			updateGuiWithConfig(config, currentConfig);
			action = OutputDirectoryCheck.ask(this, new File(txtOutput.getText()), overwriteSetting(config),
					neededBy(config, currentConfig, runDirectory), System.currentTimeMillis());
		} catch (Exception e) {
			// The run reports what is wrong with its config.
			log.warn("Could not check the output directory before the run.", e);
		}
		if (action != OutputDirectoryCheck.Action.CANCEL) startMATSim(action);
	}

	private void startMATSim(OutputDirectoryCheck.Action action) {
		preparing = true;
		progressBar.setVisible(true);
		progressBar.setEnabled(true);
		this.btnStartMatsim.setEnabled(false);

		textStdOut.setText("");
		textErrOut.setText("");

		// of this run, whatever config is chosen while it runs
		String outputDirectory = txtOutput.getText();
		String runName = MacDock.runName(runId, new File(outputDirectory));

		String cwd = workingDirectory == null ? new File(txtConfigfilename.getText()).getParent() : workingDirectory.getAbsolutePath();

		new Thread(() -> {
			try {
				OutputDirectoryCheck.perform(action, new File(outputDirectory));
			} catch (IOException e) {
				log.error("Could not clear the output directory.", e);
				preparing = false;
				SwingUtilities.invokeLater(() -> {
					progressBar.setVisible(false);
					btnStartMatsim.setEnabled(true);
					JOptionPane.showMessageDialog(GuiWithConfigEditor.this,
							"The output directory could not be " + (action == OutputDirectoryCheck.Action.DELETE ? "deleted" : "renamed")
									+ "; the run was not started.\n\nError: " + e,
							"Output Directory", JOptionPane.ERROR_MESSAGE);
				});
				return;
			}
			MobilityStudioMessages.sendRunStarted(outputDirectory);
			String classpath = System.getProperty("java.class.path");
			String[] cpParts = classpath.split(File.pathSeparator);
			StringBuilder absoluteClasspath = new StringBuilder();
			for (String cpPart : cpParts) {
				if (absoluteClasspath.length() > 0) {
					absoluteClasspath.append(File.pathSeparatorChar);
				}
				absoluteClasspath.append(new File(cpPart).getAbsolutePath());
			}
			MacDock.Launcher launcher = MacDock.launcher(txtJvmlocation.getText(), runName);
			List<String> cmdArgs = new ArrayList<>(launcher.command());
			cmdArgs.addAll(List.of(
					"-cp", absoluteClasspath.toString(),
					"-Xmx" + txtRam.getText() + "m",
					"--add-exports", "java.base/java.lang=ALL-UNNAMED",
					"--add-exports", "java.desktop/sun.awt=ALL-UNNAMED",
					"--add-exports", "java.desktop/sun.java2d=ALL-UNNAMED",
					mainClass, txtConfigfilename.getText()));

			ExeRunner runner = ExeRunner.run(cmdArgs.toArray(new String[0]), textStdOut, textErrOut, cwd);
			exeRunner = runner;
			preparing = false;
			SwingUtilities.invokeLater(() -> {
				btnStartMatsim.setText("Stop MATSim");
				btnStartMatsim.setEnabled(true);
			});
			int exitcode = runner.waitForFinish();
			launcher.close();
			exeRunner = null;

			SwingUtilities.invokeLater(() -> {
				MobilityStudioMessages.sendRunFinished(exitcode,
						(MobilityStudioMessages.AfterRun) afterRunBox.getSelectedItem(), outputDirectory);
				progressBar.setVisible(false);
				btnStartMatsim.setText("Start MATSim");
				btnStartMatsim.setEnabled(true);
				if (exitcode != 0) {
					textStdOut.append("\n");
					textStdOut.append("The simulation did not run properly. Error/Exit code: " + exitcode);
					textStdOut.setCaretPosition(textStdOut.getDocument().getLength());
					textErrOut.append("\n");
					textErrOut.append("The simulation did not run properly. Error/Exit code: " + exitcode);
					textErrOut.setCaretPosition(textErrOut.getDocument().getLength());
				}
			});

			if (exitcode != 0) {
				throw new RuntimeException("There was a problem running MATSim. exit code: " + exitcode);
			}

		}).start();
	}

	public void loadConfigFile(final File configFile) {
	    this.configFile = configFile;
	    String configFilename = configFile.getAbsolutePath();

	    Config config = ConfigUtils.createConfig();
	    try {
	        ConfigUtils.loadConfig(config, configFilename);
	    } catch (Exception e) {
	        textStdOut.setText("");
	        textStdOut.append("The configuration file could not be loaded. Error message:\n");
	        textStdOut.append(e.getMessage());
	        textErrOut.setText("");
	        textErrOut.append("The configuration file could not be loaded. Error message:\n");
	        textErrOut.append(e.getMessage());
	        return;
	    }
	    // Call the new method to update the GUI from the loaded config
	    updateGuiWithConfig(config, this.configFile);
	}

	/**
	 * Build a {@link MatsimAgentTools.RunController} that lets the MATSim Copilot's agent
	 * mode start/stop the same MATSim child process as the "Start MATSim" button.
	 *
	 * <p>{@link MatsimAgentTools.RunController#waitForFinish(long)} polls the
	 * {@link #exeRunner} field so the agent loop can block its tool call until the
	 * simulation has completed (or the timeout was hit).</p>
	 */
	private MatsimAgentTools.RunController createRunController() {
		return new MatsimAgentTools.RunController() {

			@Override public boolean isRunning() {
				return exeRunner != null;
			}

			@Override public boolean start() {
				if (exeRunner != null) return false;
				if (!btnStartMatsim.isEnabled()) return false;
				try {
					SwingUtilities.invokeAndWait(() -> {
						// Without the question: the agent works on its own, and goes by the config's setting.
						if (exeRunner == null) startMATSim(OutputDirectoryCheck.Action.START);
					});
				} catch (Exception ex) {
					log.warn("Could not start MATSim from agent: " + ex.getMessage(), ex);
					return false;
				}
				// Give startMATSim's thread a moment to assign exeRunner.
				long deadline = System.currentTimeMillis() + 5_000;
				while (exeRunner == null && (preparing || System.currentTimeMillis() < deadline)) {
					try { Thread.sleep(50); } catch (InterruptedException ie) {
						Thread.currentThread().interrupt(); break;
					}
				}
				return exeRunner != null;
			}

			@Override public void stop() {
				try {
					SwingUtilities.invokeAndWait(() -> stopMATSim());
				} catch (Exception ex) {
					log.warn("Could not stop MATSim from agent: " + ex.getMessage(), ex);
				}
			}

			@Override public int waitForFinish(long timeoutMs) throws InterruptedException {
				if (exeRunner == null) return -1;
				long deadline = System.currentTimeMillis() + timeoutMs;
				while (exeRunner != null && System.currentTimeMillis() < deadline) {
					Thread.sleep(250);
				}
				if (exeRunner != null) return Integer.MIN_VALUE; // timeout
				// We don't track the actual exit code here; return 0 to mean "completed".
				// The agent reads stdout/stderr tails via the tool result.
				return 0;
			}
		};
	}

	private void stopMATSim() {
		ExeRunner runner = this.exeRunner;
		if (runner != null) {
			runner.killProcess();
			exeRunner = null;
			progressBar.setVisible(false);
			btnStartMatsim.setText("Start MATSim");
			btnStartMatsim.setEnabled(true);
			textStdOut.append("\n");
			textStdOut.append("The simulation was stopped forcefully.");
			textStdOut.setCaretPosition(textStdOut.getDocument().getLength());
			textErrOut.append("\n");
			textErrOut.append("The simulation was stopped forcefully.");
			textErrOut.setCaretPosition(textErrOut.getDocument().getLength());
		}
	}

	public static Future<GuiWithConfigEditor> show(final String title, final Class<?> mainClass) {
		return show(title, mainClass, null);
	}

	public static Future<GuiWithConfigEditor> show(final String title, final Class<?> mainClass, File configFile) {
		System.setProperty("apple.laf.useScreenMenuBar", "true");
		RunnableFuture<GuiWithConfigEditor> rf = new FutureTask<>(() -> {
			GuiWithConfigEditor gui = new GuiWithConfigEditor(title, mainClass);
			gui.createLayout();
			gui.pack();
			gui.setLocationByPlatform(true);
			gui.setVisible(true);
			MobilityStudioMessages.sendHello();
			if (configFile != null && configFile.exists()) {
				gui.loadConfigFile(configFile);
			} else {
				// Only one config in the directory the GUI was started in: that one.
				List<File> configs = findConfigFiles(new File(System.getProperty("user.dir")));
				if (configs.size() == 1) {
					log.info("Selecting the only config file in the working directory: " + configs.get(0));
					gui.lastUsedDirectory = configs.get(0).getParentFile();
					gui.loadConfigFile(configs.get(0));
				}
			}
			return gui;
		});
		SwingUtilities.invokeLater(rf);
		return rf;
	}

	public void setWorkingDirectory(File cwd) {
		this.workingDirectory = cwd;
	}

}
