package de.mobilitystudio.config;


import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigReader;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.ConfigWriter;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.config.groups.RoutingConfigGroup.TeleportedModeParams;
import org.matsim.core.config.groups.ScoringConfigGroup.ActivityParams;
import org.matsim.core.config.groups.ScoringConfigGroup.ModeParams;
import org.matsim.core.config.groups.ScoringConfigGroup.ScoringParameterSet;

import com.formdev.flatlaf.FlatClientProperties;

import de.mobilitystudio.gui.Theme;


/**
 * A Swing dialog for viewing and editing a MATSim Config object.
 * This version provides immediate user feedback on invalid parameter values.
 */
public class EditorDialogConfig extends JDialog {
    private static final long serialVersionUID = 23L; // Version with simple error handling
    private final Config configToEdit;
    private final Config backupConfig;
    private boolean applied = false;
    /** The modules at the left; the page of the selected one is shown at the right. */
    private final DefaultListModel<String> moduleNames = new DefaultListModel<>();
    private final JList<String> moduleList = new JList<>(moduleNames);
    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pagePanel = new JPanel(pageLayout);
    private final Map<String, JScrollPane> pages = new HashMap<>();
    /** The text colours of modules in the list that differ from the usual one. */
    private final Map<String, Color> moduleColors = new HashMap<>();
    /** The parameter sets the user has unfolded or folded. */
    private final Map<ConfigGroup, Boolean> expandedSets = new IdentityHashMap<>();
    private Map<ConfigGroup, Map<String, JTextField>> paramGroupFieldsMap;
    private final String configFilePath;
    private JCheckBox showCommentsSwitch;
    private boolean showComments = true; // Comments are visible by default
    private boolean showReducedConfig = false;
    private JCheckBox showReducedConfigSwitch;
    private final Set<String> defaultModuleNames;

    public EditorDialogConfig(JFrame parent, Config originalConfig, String configFilePath) {
        super(parent, true);
        this.configToEdit = originalConfig;
        this.configFilePath = configFilePath;
        
        this.defaultModuleNames = ConfigUtils.createConfig().getModules().keySet();
        
        this.backupConfig = cloneConfig(originalConfig);
        this.paramGroupFieldsMap = new HashMap<>();
        initComponents();
        populateConfigData();
        setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { onCancel(); }});
        pack();
        setSize(1100, 800);
    }
    
    private void saveConfigToFile() {
        if (this.configFilePath == null || this.configFilePath.trim().isEmpty()) {
            // No file path was provided, so we cannot save.
            return;
        }
        try {
            new ConfigWriter(this.configToEdit).write(this.configFilePath);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this,
                "Could not save the configuration to the file:\n" + this.configFilePath + "\n\n" +
                "Reason: " + e.getMessage(),
                "File Save Error",
                JOptionPane.ERROR_MESSAGE);
        }
    }
    
    private boolean applyUiChanges() {
        for (ConfigGroup group : new ArrayList<>(paramGroupFieldsMap.keySet())) {
            Map<String, JTextField> paramFields = paramGroupFieldsMap.get(group);
            if (paramFields == null) continue;

            for (String paramName : new ArrayList<>(paramFields.keySet())) {
                JTextField field = paramFields.get(paramName);
                if (field == null) continue;

                String newValue = field.getText();
                String currentValue = group.getParams().get(paramName);

                // Only try to set the parameter if the value has actually changed
                // to avoid unnecessary processing and potential errors.
                if (currentValue == null || !currentValue.equals(newValue)) {
                    try {
                        group.addParam(paramName, newValue);
                    } catch (Exception e) {
                        // This is the direct feedback to the user.
                        JOptionPane.showMessageDialog(this,
                            "Could not apply change for parameter '" + paramName + "' in module '" + group.getName() + "'.\n" +
                            "Value: '" + newValue + "'\n\n" +
                            "Reason: " + e.getMessage(),
                            "Invalid Parameter",
                            JOptionPane.ERROR_MESSAGE);
                        
                        // Highlight the problematic field for the user
                        reveal(field);
                        
                        return false; // Abort the save operation
                    }
                }
            }
        }
        return true; // All changes were successful
    }
    
    /**
     * Called when the user clicks the "Apply" button.
     */
    private void onApply() {
    	if (applyUiChanges()) {
    	saveConfigToFile(); // Save the config to its file
    	JOptionPane.showMessageDialog(this, "Changes have been applied and saved.", "Apply", JOptionPane.INFORMATION_MESSAGE);
    	}
    }
    
    /**
     * Called when the user clicks the "OK" button.
     */
    private void onOK() {
    	// Try to apply changes. If it fails, the dialog stays open for the user to fix the error.
    	if (applyUiChanges()) {
    	
    		saveConfigToFile(); // Save the config to its file
    		this.applied = true;
    		dispose();
    	}
    }

    /**
     * A helper method to save any pending text edits before the UI is rebuilt.
     * If saving fails, the UI is NOT rebuilt, allowing the user to fix the error.
     */
    private void saveAndRefresh() {
        if (applyUiChanges()) {
            populateConfigData();
        }
    }

    private void initComponents() {
        setLayout(new BorderLayout(10, 10));
        ((JPanel) getContentPane()).setBorder(new EmptyBorder(10, 10, 10, 10));
                        
        moduleList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        moduleList.setCellRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                setBorder(new EmptyBorder(5, 10, 5, 10));
                Color color = moduleColors.get(value);
                if (color != null && !selected) setForeground(color);
                return this;
            }
        });
        moduleList.addListSelectionListener(e -> {
            String selected = moduleList.getSelectedValue();
            if (selected != null) pageLayout.show(pagePanel, selected);
        });

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(moduleList,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER), pagePanel);
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        splitPane.setDividerLocation(230);
        splitPane.setResizeWeight(0);
        add(splitPane, BorderLayout.CENTER);

        JButton okButton = new JButton("OK");
        JButton applyButton = new JButton("Apply");
        JButton cancelButton = new JButton("Cancel");
        JButton addCustomModuleButton = new JButton("Add MATSim Module...");
        JButton addModuleButton = new JButton("Add New Module...");
        JButton xmlViewButton = new JButton("View/Edit XML...");
        
        showCommentsSwitch = new JCheckBox("Show Comments", this.showComments);
        showCommentsSwitch.addActionListener(e -> {
            this.showComments = showCommentsSwitch.isSelected();

            if (this.showComments) {
                // If the user is turning comments ON, call our new method
                // to fetch the comments and then refresh the view.
                reloadCommentsAndRefresh();
            } else {
                // If the user is turning comments OFF, we just need to refresh
                // the view to hide them. saveAndRefresh also applies pending
                // edits, which is a good safety measure.
                saveAndRefresh();
            }
        });
        
        showReducedConfigSwitch = new JCheckBox("Show reduced config", this.showReducedConfig);
        showReducedConfigSwitch.addActionListener(e -> {
            this.showReducedConfig = showReducedConfigSwitch.isSelected();
            saveAndRefresh();
        });
                
        okButton.addActionListener(e -> onOK());
        applyButton.addActionListener(e -> onApply());
        cancelButton.addActionListener(e -> onCancel());
        addCustomModuleButton.addActionListener(e -> onAddCustomModule());
        addModuleButton.addActionListener(e -> onAddModule());
        xmlViewButton.addActionListener(e -> onViewXml());

        // The main container for the entire bottom section.
        // A vertical BoxLayout will stack our two rows cleanly.
        JPanel southPanel = new JPanel();
        southPanel.setLayout(new BoxLayout(southPanel, BoxLayout.Y_AXIS));

        // --- Row 0: Checkboxes ---
        // This panel holds the user options.
        JPanel optionsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        optionsPanel.add(showCommentsSwitch);
        optionsPanel.add(showReducedConfigSwitch);
        // Ensure this panel aligns to the left boundary of the BoxLayout.
        optionsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // --- Row 1: Action Buttons ---
        JPanel buttonBar = new JPanel(new GridBagLayout());
        buttonBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints gbc = new GridBagConstraints();

        // The left-side buttons are in their own FlowLayout panel.
        JPanel leftButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftButtons.add(addCustomModuleButton);
        leftButtons.add(addModuleButton);
        leftButtons.add(xmlViewButton);

        // The right-side buttons are also in their own FlowLayout panel.
        JPanel rightButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        rightButtons.add(applyButton);
        rightButtons.add(okButton);
        rightButtons.add(cancelButton);

        // Configure constraints for the left button panel
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1.0; // This is crucial! It allows this cell to grow and shrink.
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        buttonBar.add(leftButtons, gbc);

        // Configure constraints for the right button panel
        gbc.gridx = 1;
        gbc.gridy = 0;
        gbc.weightx = 0; // This cell does not grow, pinning it to the right.
        gbc.anchor = GridBagConstraints.EAST;
        gbc.fill = GridBagConstraints.NONE; // Only take up its preferred size.
        buttonBar.add(rightButtons, gbc);

        // Add the two main rows to the south panel.
        southPanel.add(optionsPanel);
        southPanel.add(Box.createVerticalStrut(5)); // A small gap between the rows
        southPanel.add(buttonBar);

        // Add the final panel to the dialog.
        add(southPanel, BorderLayout.SOUTH);
        
    }
    
    private void onAddCustomModule() {
        // 1. Define sets for core and contrib modules
        Map<String, Class<? extends ConfigGroup>> availableCoreModules = new TreeMap<>();
        Map<String, Class<? extends ConfigGroup>> availableContribModules = new TreeMap<>();
        Map<String, Class<? extends ConfigGroup>> allDiscoverableModules = new TreeMap<>();

        // 2. Get the names of all standard modules that come with a default config.
        Set<String> defaultModuleNames = ConfigUtils.createConfig().getModules().keySet();

        // 3. All modules on the classpath; not the parameter sets of other modules (as drt or prebooking),
        //    which are added inside their module.
        allDiscoverableModules.putAll(ConfigGroupCatalog.modulesByName());

        // 4. Filter out modules that are already present in the current config.
        allDiscoverableModules.keySet().removeAll(configToEdit.getModules().keySet());

        if (allDiscoverableModules.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No new modules are available to add.", "Add Custom Module", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        // 5. Partition the remaining modules into the two groups.
        for (Map.Entry<String, Class<? extends ConfigGroup>> entry : allDiscoverableModules.entrySet()) {
            if (defaultModuleNames.contains(entry.getKey())) {
                availableCoreModules.put(entry.getKey(), entry.getValue());
            } else {
                availableContribModules.put(entry.getKey(), entry.getValue());
            }
        }

        // --- REVISED UI CODE STARTS HERE ---

        // 6. Build the UI using GridBagLayout for better space distribution.
        JPanel mainDialogPanel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        
        List<JCheckBox> allCheckBoxes = new ArrayList<>();
        int gridY = 0;

        // --- Instructions Label ---
        gbc.gridx = 0;
        gbc.gridy = gridY++;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(0, 0, 10, 0);
        mainDialogPanel.add(new JLabel("Select one or more modules to add:"), gbc);

        // --- GBC for ScrollPanes ---
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weightx = 1.0; // Allow horizontal expansion
        gbc.weighty = 1.0; // Distribute vertical space equally
        gbc.insets = new Insets(0, 0, 0, 0);

        // --- Core Modules Panel ---
        if (!availableCoreModules.isEmpty()) {
            JPanel coreCheckPanel = new JPanel();
            coreCheckPanel.setLayout(new BoxLayout(coreCheckPanel, BoxLayout.Y_AXIS));
            for (String moduleName : availableCoreModules.keySet()) {
                JCheckBox checkBox = new JCheckBox(moduleName);
                allCheckBoxes.add(checkBox);
                coreCheckPanel.add(checkBox);
            }
            JScrollPane coreScrollPane = new JScrollPane(coreCheckPanel);
            coreScrollPane.setBorder(BorderFactory.createTitledBorder("Core Modules"));
            gbc.gridy = gridY++;
            mainDialogPanel.add(coreScrollPane, gbc);
        }

        // --- Contrib/Extension Modules Panel ---
        if (!availableContribModules.isEmpty()) {
            JPanel contribCheckPanel = new JPanel();
            contribCheckPanel.setLayout(new BoxLayout(contribCheckPanel, BoxLayout.Y_AXIS));
            for (String moduleName : availableContribModules.keySet()) {
                JCheckBox checkBox = new JCheckBox(moduleName);
                allCheckBoxes.add(checkBox);
                contribCheckPanel.add(checkBox);
            }
            JScrollPane contribScrollPane = new JScrollPane(contribCheckPanel);
            contribScrollPane.setBorder(BorderFactory.createTitledBorder("Contrib / Extension Modules"));
            gbc.gridy = gridY++;
            // Add spacing between the two panels if both exist
            if (gridY > 2) { 
                 gbc.insets = new Insets(10, 0, 0, 0);
            }
            mainDialogPanel.add(contribScrollPane, gbc);
        }
        
        // Set a reasonable overall size for the dialog content
        mainDialogPanel.setPreferredSize(new java.awt.Dimension(400, 450));
        
        // --- REVISED UI CODE ENDS HERE ---

        // 7. Show the custom dialog to the user.
        int result = JOptionPane.showConfirmDialog(this, mainDialogPanel, "Add Custom Modules", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        // 8. Add all the selected modules to the config.
        if (result == JOptionPane.OK_OPTION) {
            String addedModule = null;
            for (JCheckBox checkBox : allCheckBoxes) {
                if (checkBox.isSelected()) {
                    String selectedName = checkBox.getText();
                    Class<? extends ConfigGroup> selectedClass = allDiscoverableModules.get(selectedName);
                    if (selectedClass != null) {
                        try {
                            ConfigGroup newGroup = selectedClass.getDeclaredConstructor().newInstance();
                            if (!configToEdit.getModules().containsKey(newGroup.getName())) {
                                configToEdit.addModule(newGroup);
                                if (addedModule == null) addedModule = newGroup.getName();
                            }
                        } catch (Exception e) {
                            JOptionPane.showMessageDialog(this, "Failed to create and add module '" + selectedName + "'.\n\nError: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                        }
                    }
                }
            }
            
            // 9. Refresh the UI once after all modules have been added.
            if (addedModule != null) {
                saveAndRefresh();
                moduleList.setSelectedValue(addedModule, true);
            }
        }
    }
    
    private void onAddModule() {
        String moduleName = JOptionPane.showInputDialog(this, "Enter the name for the new module (e.g., 'myCustomModule'):", "Add New Module", JOptionPane.PLAIN_MESSAGE);
        if (moduleName != null && !moduleName.trim().isEmpty()) {
            moduleName = moduleName.trim();
            if (configToEdit.getModules().containsKey(moduleName)) {
                JOptionPane.showMessageDialog(this, "A module with the name '" + moduleName + "' already exists.", "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            ConfigGroup newGroup = new ConfigGroup(moduleName);
            configToEdit.addModule(newGroup);
            saveAndRefresh();
            moduleList.setSelectedValue(moduleName, true);
        }
    }
    
    private void onAddParameter(ConfigGroup group) {
        String paramName = JOptionPane.showInputDialog(this, "Enter parameter name (key):", "Add Parameter", JOptionPane.PLAIN_MESSAGE);
        if (paramName != null && !paramName.trim().isEmpty()) {
            paramName = paramName.trim();
            if (group.getParams().containsKey(paramName)) {
                JOptionPane.showMessageDialog(this, "A parameter with this name already exists in this group.", "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            String paramValue = JOptionPane.showInputDialog(this, "Enter parameter value:", "Add Parameter", JOptionPane.PLAIN_MESSAGE);
            
            if (paramValue != null) {
                try {
                    // The addParam call itself can throw an exception if the group doesn't allow unknown parameters.
                    // We must wrap this specific call.
                    group.addParam(paramName, paramValue);

                    // If successful, then we save and refresh the UI.
                    saveAndRefresh();

                } catch (Exception e) {
                    // If it fails, we catch the exception and show the user a helpful error message.
                    JOptionPane.showMessageDialog(this,
                        "Could not add the parameter '" + paramName + "' to module '" + group.getName() + "'.\n\n" +
                        "Reason: " + e.getMessage(),
                        "Invalid Parameter",
                        JOptionPane.ERROR_MESSAGE);
                    // We DO NOT refresh the UI, as the change was not successful.
                }
            }
        }
    }
    
    private void onRemoveParameter(ConfigGroup group) {
        Set<String> paramKeySet = group.getParams().keySet();
        String[] paramKeys = paramKeySet.toArray(new String[0]);
        if (paramKeys.length == 0) return;
        
        JComboBox<String> comboBox = new JComboBox<>(paramKeys);
        int result = JOptionPane.showConfirmDialog(this, comboBox, "Select parameter to remove", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        if (result == JOptionPane.OK_OPTION) {
            String selectedKey = (String) comboBox.getSelectedItem();
            if (selectedKey != null) {
                group.getParams().remove(selectedKey);
                if (paramGroupFieldsMap.containsKey(group)) {
                    paramGroupFieldsMap.get(group).remove(selectedKey);
                }
                saveAndRefresh();
            }
        }
    }

    /** The button for the parameter sets of a module; {@code null} for a set that knows none, which has only its menu. */
    private JPanel createAddButtonsPanel(final ConfigGroup group, int level) {
        boolean untypedModule = level == 0 && group.getClass().equals(ConfigGroup.class);
        if (level > 0 && !ConfigGroupCatalog.knowsParameterSets(group)) return null;

        JPanel addButtonsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        addButtonsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        addButtonsPanel.setBorder(new EmptyBorder(8, 0, 4, 0));

        JButton addSetButton = new JButton("Add Parameter Set...");
        addSetButton.setToolTipText("Add one of the parameter sets that '" + group.getName() + "' knows, or one of your own");
        addSetButton.addActionListener(e -> onChooseParameterSet(group));
        addButtonsPanel.add(addSetButton);

        if (untypedModule) {
            addButtonsPanel.add(Box.createHorizontalStrut(8));
            JButton addParamButton = new JButton("Add Parameter...");
            addParamButton.addActionListener(e -> onAddParameter(group));
            addButtonsPanel.add(addParamButton);
            
            if (!group.getParams().isEmpty()) {
                addButtonsPanel.add(Box.createHorizontalStrut(8));
                JButton removeParamButton = new JButton("Remove Parameter...");
                removeParamButton.addActionListener(e -> onRemoveParameter(group));
                addButtonsPanel.add(removeParamButton);
            }
        }
        return addButtonsPanel;
    }

    /** The button in the header of a parameter set with what can be added to or removed from it. */
    private JButton createSetMenuButton(ConfigGroup set) {
        JPopupMenu menu = new JPopupMenu();
        menu.add("Add Parameter...").addActionListener(e -> onAddParameter(set));
        JMenuItem removeItem = menu.add("Remove Parameter...");
        removeItem.setEnabled(!set.getParams().isEmpty());
        removeItem.addActionListener(e -> onRemoveParameter(set));
        menu.addSeparator();
        menu.add("Add Parameter Set...").addActionListener(e -> onChooseParameterSet(set));

        JButton button = createHeaderButton("\u22EF", "Add or remove parameters");
        button.addActionListener(e -> menu.show(button, 0, button.getHeight()));
        return button;
    }
    
    private static final String CUSTOM_SET = "Custom parameter set...";

    /** Lets the user choose one of the sets that the group knows, or name a set of their own. */
    private void onChooseParameterSet(ConfigGroup group) {
        List<String> choices = new ArrayList<>();
        boolean oneSetPerType = ConfigGroupCatalog.oneSetPerType(group);
        for (String type : ConfigGroupCatalog.parameterSetTypes(group)) {
            // A set that the module takes only once and that is there already: nothing to add.
            if (oneSetPerType && !group.getParameterSets(type).isEmpty()) continue;
            choices.add(type);
        }
        choices.add(CUSTOM_SET);

        String message = choices.size() > 1
                ? "Parameter sets of '" + group.getName() + "':"
                : "'" + group.getName() + "' knows no (further) parameter sets.\nYou can add one of your own:";
        Object choice = JOptionPane.showInputDialog(this, message, "Add Parameter Set", JOptionPane.PLAIN_MESSAGE,
                null, choices.toArray(), choices.get(0));
        if (choice == null) return;
        if (!CUSTOM_SET.equals(choice)) {
            onAddParameterSet(group, choice.toString(), false);
            return;
        }
        String type = JOptionPane.showInputDialog(this,
                "Enter the type of your parameter set (as in <parameterset type=\"...\">);\nits parameters you add afterwards with 'Add Parameter...':",
                "Add Custom Parameter Set", JOptionPane.PLAIN_MESSAGE);
        if (type == null || type.trim().isEmpty()) return;
        onAddParameterSet(group, type.trim(), true);
    }

    /**
     * @param custom a set of the user's own: one that the group does not know is made as an empty set
     */
    private void onAddParameterSet(ConfigGroup parentGroup, String setType, boolean custom) {
        try {
            ConfigGroup newSet;
            try {
                newSet = parentGroup.createParameterSet(setType);
            } catch (RuntimeException e) {
                if (!custom) throw e;
                newSet = new ConfigGroup(setType);
            }
            // Sets with a name or mode (mode params, activity params, drt, ...) get one; others, as prebooking,
            // are added with their defaults right away.
            if (hasIdentifier(newSet)) {
                String current = identifierOf(newSet);
                Object input = JOptionPane.showInputDialog(this, "Enter identifier for new '" + setType + "':",
                        "Add Parameter Set", JOptionPane.PLAIN_MESSAGE, null, null, current == null ? "" : current);
                if (input == null || input.toString().trim().isEmpty()) return;
                setIdentifierForNewSet(newSet, input.toString().trim());
            }

            if (newSet instanceof ScoringParameterSet) {
                ScoringParameterSet newScoringSet = (ScoringParameterSet) newSet;
                for (String act : new String[]{"home", "work", "education", "shop", "other"}) newScoringSet.addActivityParams(new ActivityParams(act));
                for (String mode : new String[]{"car", "pt", "walk", "bike"}) newScoringSet.addModeParams(new ModeParams(mode));
            }
            try {
                parentGroup.addParameterSet(newSet);
            } catch (RuntimeException e) {
                if (!custom) throw e;
                // Typed modules, as drt, check the types of their sets.
                JOptionPane.showMessageDialog(this, "'" + parentGroup.getName() + "' (" + parentGroup.getClass().getSimpleName()
                        + ") accepts only the parameter sets it knows, not '" + setType + "'.", "Add Custom Parameter Set",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            expandedSets.put(newSet, true);
            expandedSets.put(parentGroup, true);
            saveAndRefresh();
        } catch (IllegalStateException e) {
            // e.g. DRT takes only one insertion search: the other one has to go first.
            JOptionPane.showMessageDialog(this, "Could not add '" + setType + "':\n" + e.getMessage(), "Add Parameter Set", JOptionPane.WARNING_MESSAGE);
        } catch (Exception e) {
            e.printStackTrace();
            JOptionPane.showMessageDialog(this, "Failed to add parameter set of type '" + setType + "'.\nError: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** The content of a module's page: its parameters, then its parameter sets. */
    private JPanel createModulePanel(ConfigGroup module, ConfigGroup defaultGroup) {
        JLabel nameLabel = new JLabel(module.getName());
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 18f));
        JLabel classLabel = new JLabel(module.getClass().getSimpleName());
        classLabel.setForeground(CollapsibleCard.mutedColor());
        classLabel.setBorder(new EmptyBorder(0, 10, 0, 0));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        if (module.getParameterSets().values().stream().anyMatch(sets -> !sets.isEmpty())) {
            JButton expandButton = createHeaderButton("Expand all", "Show the parameters of all parameter sets");
            expandButton.addActionListener(e -> setAllExpanded(pages.get(module.getName()), true));
            actions.add(expandButton);
            JButton collapseButton = createHeaderButton("Collapse all", "Hide the parameters of all parameter sets");
            collapseButton.addActionListener(e -> setAllExpanded(pages.get(module.getName()), false));
            actions.add(collapseButton);
        }
        if (!this.defaultModuleNames.contains(module.getName())) {
            JButton removeModuleButton = createHeaderButton("Remove module", "Remove this entire module");
            removeModuleButton.setForeground(Theme.color(0xC62828, 0xFF7070));
            removeModuleButton.addActionListener(e -> {
                if (JOptionPane.showConfirmDialog(this, "Permanently remove module '" + module.getName() + "' and all its settings?", "Confirm", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION) {
                    configToEdit.removeModule(module.getName());
                    saveAndRefresh();
                }
            });
            actions.add(removeModuleButton);
        }

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        headerPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.color(0xD0D5DC, 0x55595C)), new EmptyBorder(0, 0, 8, 0)));
        headerPanel.add(nameLabel, BorderLayout.WEST);
        headerPanel.add(classLabel, BorderLayout.CENTER);
        headerPanel.add(actions, BorderLayout.EAST);

        JPanel modulePanel = new JPanel();
        modulePanel.setLayout(new BoxLayout(modulePanel, BoxLayout.Y_AXIS));
        modulePanel.add(headerPanel);
        modulePanel.add(Box.createVerticalStrut(10));
        addGroupContent(modulePanel, module, defaultGroup, 0);
        return modulePanel;
    }

    /** Adds the parameters of the module or parameter set, then its (nested) parameter sets. */
    private void addGroupContent(JPanel container, ConfigGroup group, ConfigGroup defaultGroup, int level) {
        JPanel simpleParamsPanel = createSimpleParamsPanel(group, defaultGroup, level);
        simpleParamsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (simpleParamsPanel.getComponentCount() > 0) container.add(simpleParamsPanel);
        JPanel addButtonsPanel = createAddButtonsPanel(group, level);
        if (addButtonsPanel != null) container.add(addButtonsPanel);
        addParameterSets(container, group, defaultGroup, level);
    }

    private CollapsibleCard createSetCard(ConfigGroup set, ConfigGroup parentGroup, ConfigGroup defaultGroup, boolean expanded, int level) {
        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        addGroupContent(content, set, defaultGroup, level);

        JButton removeSetButton = createHeaderButton("\u2715", "Remove this parameter set");
        removeSetButton.addActionListener(e -> {
            if (JOptionPane.showConfirmDialog(this, "Remove set '" + getSetTitle(set) + "'?", "Confirm", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                parentGroup.removeParameterSet(set);
                saveAndRefresh();
            }
        });
        return new CollapsibleCard(getSetTitle(set), () -> getSetSummary(set), content,
                expandedSets.getOrDefault(set, expanded), nowExpanded -> expandedSets.put(set, nowExpanded),
                createSetMenuButton(set), removeSetButton);
    }

    private static void setAllExpanded(Container container, boolean expanded) {
        for (Component c : container.getComponents()) {
            if (c instanceof CollapsibleCard card) card.setExpanded(expanded);
            if (c instanceof Container inner) setAllExpanded(inner, expanded);
        }
    }

    /** Brings the field into view, on whatever page and in whatever folded parameter set it is, and selects its text. */
    private void reveal(JTextField field) {
        for (Container c = field.getParent(); c != null; c = c.getParent()) {
            if (c instanceof CollapsibleCard card) card.setExpanded(true);
            for (Map.Entry<String, JScrollPane> page : pages.entrySet()) {
                if (page.getValue() == c) moduleList.setSelectedValue(page.getKey(), true);
            }
        }
        // After the error message and what else is waiting.
        SwingUtilities.invokeLater(() -> {
            validate();
            // Asked of the panel: a text field scrolls only its own text.
            ((JComponent) field.getParent()).scrollRectToVisible(field.getBounds());
            field.requestFocusInWindow();
            field.selectAll();
        });
    }
    
    private Config cloneConfig(Config original) {
        try {
            StringWriter stringWriter = new StringWriter();
            new ConfigWriter(original).writeStream(stringWriter);
            String configAsString = stringWriter.toString();
            // Typed as the original, so that Cancel restores the modules with their classes.
            return ConfigGroupCatalog.readTyped(Config::new, c -> new ConfigReader(c).parse(
                    new ByteArrayInputStream(configAsString.getBytes(StandardCharsets.UTF_8))));
        } catch (Exception e) { throw new RuntimeException("Could not clone MATSim config object.", e); }
    }
    
    private void onViewXml() {
        if (!applyUiChanges()) {
            JOptionPane.showMessageDialog(this, "Please fix the invalid parameters before viewing the XML.", "Action Blocked", JOptionPane.WARNING_MESSAGE);
            return;
        }

        EditorDialogConfigXml xmlDialog = new EditorDialogConfigXml(this, this.configToEdit);
        xmlDialog.setVisible(true);
        String updatedXml = xmlDialog.getUpdatedXmlText();

        if (updatedXml != null) {
            try {
                
                // Typed, as when the editor was opened.
                Config newConfig = ConfigGroupCatalog.readTyped(ConfigUtils::createConfig, c -> new ConfigReader(c).parse(
                        new ByteArrayInputStream(updatedXml.getBytes(StandardCharsets.UTF_8))));

                // Rebuild the main config object. It now contains the user's values
                // AND all the original comments.
                configToEdit.getModules().clear();
                for (Map.Entry<String, ConfigGroup> entry : newConfig.getModules().entrySet()) {
                    configToEdit.addModule(entry.getValue());
                }

                // With the comments preserved, ensure the UI reflects the current
                // state of the "Show Comments" switch.
                this.showComments = this.showCommentsSwitch.isSelected();
                
                // Refresh the UI. The comments will now be present and will be
                // displayed or hidden correctly based on the switch state.
                populateConfigData();

            } catch (Exception e) {
                JOptionPane.showMessageDialog(this, "Could not parse XML source. The changes from the XML editor were NOT applied.\n\nError: " + e.getMessage(), "XML Parsing Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }
    
    /**
     * Fetches default comments from a fresh Config instance and applies them
     * to the currently loaded configuration. Then, it refreshes the UI.
     * This is used to "reload" comments on demand.
     */
    private void reloadCommentsAndRefresh() {
        // It's crucial to apply any pending text field edits before we proceed.
        if (!applyUiChanges()) {
            // If applying changes fails, the user has an error. Abort the operation
            // and revert the checkbox state, as we could not fulfill the request.
            this.showComments = false;
            this.showCommentsSwitch.setSelected(false);
            return;
        }

        // 1. Create a comprehensive map of all known default modules with their comments.
        Map<String, ConfigGroup> defaultConfigGroups = new HashMap<>();

        // 2. First, populate it with the standard modules.
        for (ConfigGroup group : ConfigUtils.createConfig().getModules().values()) {
            defaultConfigGroups.put(group.getName(), group);
        }

        // 3. Next, discover all other available modules (contribs, extensions)
        //    using the same reflection mechanism as the "Add Custom Module" feature.
        for (Class<? extends ConfigGroup> moduleClass : ConfigGroupCatalog.groupsByName().values()) {
            try {
                ConfigGroup instance = moduleClass.getDeclaredConstructor().newInstance();
                defaultConfigGroups.putIfAbsent(instance.getName(), instance);
            } catch (Exception e) {
                // Silently ignore modules that cannot be instantiated.
            }
        }

        // 4. Iterate through the modules in our *current* config and restore comments.
        for (ConfigGroup currentGroup : configToEdit.getModules().values()) {
            // Find the corresponding module in our comprehensive map of default configs.
            ConfigGroup defaultGroup = defaultConfigGroups.get(currentGroup.getName());

            if (defaultGroup != null) {
                // Copy the comments from the default module into our current module.
                currentGroup.getComments().clear();
                currentGroup.getComments().putAll(defaultGroup.getComments());
            }
        }

        // 5. Refresh the entire UI to display the newly added comments.
        populateConfigData();
    }

    private void populateConfigData() {
        String selectedModule = moduleList.getSelectedValue();
        Map<String, Point> scrollPositions = new HashMap<>();
        pages.forEach((name, page) -> scrollPositions.put(name, page.getViewport().getViewPosition()));

        moduleNames.clear();
        moduleColors.clear();
        pages.clear();
        pagePanel.removeAll();
        paramGroupFieldsMap.clear();
        List<String> names = new ArrayList<>(configToEdit.getModules().keySet());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        for (String moduleName : names) {
            ConfigGroup group = configToEdit.getModules().get(moduleName);
            if (group == null) continue;
            JScrollPane page;
            try {
                page = createModulePage(group);
                if (this.showReducedConfig) {
                    // Modules with changes stand out, those with only default values are grayed out.
                    moduleColors.put(moduleName, hasChanges(group) ? Theme.color(0x0000FF, 0x7AA6FF) : Theme.color(0xA0A0A0, 0x777777));
                }
            } catch (Exception ex) {
                page = createErrorPage(moduleName, ex);
                moduleColors.put(moduleName, Theme.color(0xB20000, 0xFF8080));
            }
            pages.put(moduleName, page);
            pagePanel.add(page, moduleName);
            moduleNames.addElement(moduleName);
        }

        if (selectedModule != null && pages.containsKey(selectedModule)) moduleList.setSelectedValue(selectedModule, true);
        else if (!moduleNames.isEmpty()) moduleList.setSelectedIndex(0);
        revalidate();
        repaint();
        // Where the user was before. Hidden pages have no layout, and start at the top.
        validate();
        Point position = scrollPositions.get(moduleList.getSelectedValue());
        if (position != null) pages.get(moduleList.getSelectedValue()).getViewport().setViewPosition(position);
    }

    /** A small button without a frame, for headers. */
    private static JButton createHeaderButton(String text, String tooltip) {
        JButton button = new JButton(text);
        button.setToolTipText(tooltip);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.setForeground(CollapsibleCard.mutedColor());
        button.setFocusable(false);
        return button;
    }

    private void onCancel() {
        configToEdit.getModules().clear();
        for (Map.Entry<String, ConfigGroup> entry : backupConfig.getModules().entrySet()) configToEdit.addModule(entry.getValue());
        this.applied = false;
        dispose();
    }
    
    private void addParameterSets(JPanel container, ConfigGroup group, ConfigGroup defaultParent, int level) {
        // For comparison, create a map of the default children for easy lookup.
        // This is only needed in reduced config mode.
        Map<String, ConfigGroup> defaultChildrenById = new HashMap<>();
        if (this.showReducedConfig && defaultParent != null) {
            for (Collection<? extends ConfigGroup> setCollection : defaultParent.getParameterSets().values()) {
                for (ConfigGroup g : setCollection) {
                    defaultChildrenById.put(getSetIdentifier(g), g);
                }
            }
        }

        Map<String, List<ConfigGroup>> setsByType = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        int numberOfSets = 0;
        for (Map.Entry<String, ? extends Collection<? extends ConfigGroup>> entry : group.getParameterSets().entrySet()) {
            for (ConfigGroup paramSet : entry.getValue()) {
                ConfigGroup defaultChild = defaultChildrenById.get(getSetIdentifier(paramSet));
                // A set has changes if it's new (no default child) or if it's different from the default.
                if (this.showReducedConfig && defaultChild != null && !areDifferent(paramSet, defaultChild)) continue;
                setsByType.computeIfAbsent(entry.getKey(), type -> new ArrayList<>()).add(paramSet);
                numberOfSets++;
            }
        }

        // Several sets are folded, for an overview; a few in the reduced config are not.
        boolean expanded = numberOfSets <= (this.showReducedConfig ? 5 : 1);
        List<Map.Entry<String, List<ConfigGroup>>> types = new ArrayList<>(setsByType.entrySet());
        // Long lists last: scoring may have hundreds of activityParams, which would hide the few modeParams.
        types.sort(Comparator.comparing(entry -> entry.getValue().size() > 30));
        for (Map.Entry<String, List<ConfigGroup>> entry : types) {
            List<ConfigGroup> sets = entry.getValue();
            sets.sort(Comparator.comparing(this::getSetTitle));

            // Not for a single set that is called as its type, e.g. prebooking.
            if (sets.size() > 1 || !getSetTitle(sets.get(0)).equals(entry.getKey())) {
                JLabel typeLabel = new JLabel(sets.size() > 1 ? entry.getKey() + " (" + sets.size() + ")" : entry.getKey());
                typeLabel.setForeground(CollapsibleCard.mutedColor());
                typeLabel.setBorder(new EmptyBorder(10, 2, 0, 0));
                typeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
                container.add(typeLabel);
            }
            for (ConfigGroup paramSet : sets) {
                container.add(Box.createVerticalStrut(6));
                // Note the recursion: the card gets the found default child, for its own sets.
                container.add(createSetCard(paramSet, group, defaultChildrenById.get(getSetIdentifier(paramSet)), expanded, level + 1));
            }
        }
    }

    /** A panel as wide as the window part it is shown in, however wide its content would like to be. */
    private static class PagePanel extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;

        PagePanel(JComponent content) {
            super(new BorderLayout());
            setBorder(new EmptyBorder(6, 16, 16, 16));
            add(content, BorderLayout.NORTH);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return visible.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private JScrollPane createModulePage(ConfigGroup group) {
        ConfigGroup defaultGroup = null;
        // We only need to create the default group if we are in reduced config mode.
        if (this.showReducedConfig) {
            try {
                // This is safe here, as top-level modules have a no-arg constructor.
                defaultGroup = group.getClass().getDeclaredConstructor().newInstance();
            } catch (Exception e) {
                System.err.println("Could not create default instance for module " + group.getName() +
                                   ". Reduced config view may not be accurate for this module. Error: " + e.getMessage());
            }
        }

        // Pass the newly created defaultGroup into the main panel builder.
        JScrollPane scrollPane = new JScrollPane(new PagePanel(createModulePanel(group, defaultGroup)),
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        return scrollPane;
    }

    private JPanel createSimpleParamsPanel(ConfigGroup group, final ConfigGroup defaultConfig, int level) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        if (group.getParams().isEmpty()) return panel;

        // This method now uses the passed-in 'defaultConfig' for comparison.

        Map<String, String> comments = group.getComments();
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(2, 4, 2, 4);
        gbc.anchor = GridBagConstraints.WEST;
        int gridY = 0;
        Map<String, JTextField> fieldsForThisGroup = new HashMap<>();
        Map<String, String> sortedParams = new TreeMap<>(group.getParams());

        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            String paramName = entry.getKey();
            String paramValue = entry.getValue();

            if (this.showReducedConfig && defaultConfig != null) {
                String defaultValue = defaultConfig.getParams().get(paramName);
                // If a default value exists for this parameter AND it's the same as the current value, skip rendering it.
                if (defaultValue != null && defaultValue.equals(paramValue)) {
                    continue; // Go to the next parameter in the loop
                }
            }

            gbc.gridy = gridY;
            gbc.gridwidth = 1;
            JLabel paramNameLabel = new JLabel(paramName);
            // The fields start at the same place in all parameter sets of a level.
            Dimension labelSize = paramNameLabel.getPreferredSize();
            paramNameLabel.setPreferredSize(new Dimension(Math.max(labelSize.width, 250), labelSize.height));
            gbc.gridx = 0;
            gbc.fill = GridBagConstraints.NONE;
            gbc.weightx = 0;
            panel.add(paramNameLabel, gbc);
            JTextField valueField = new JTextField(paramValue != null ? paramValue : "", 20);
            gbc.gridx = 1;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            gbc.weightx = 1;
            panel.add(valueField, gbc);
            paramNameLabel.setLabelFor(valueField);
            fieldsForThisGroup.put(paramName, valueField);

            gridY++; 

            String comment = comments.get(paramName);
            if (this.showComments && comment != null && !comment.trim().isEmpty()) {
                gbc.gridy = gridY;
                gbc.gridx = 0;
                gbc.gridwidth = 2;
                gbc.insets = new Insets(0, 4, 8, 4);
                String formattedComment = "<html><p style=\"width:" + (480 - 30 * level) + "px;\"><i>" + comment.replace("\n", "<br>") + "</i></p></html>";
                JLabel commentLabel = new JLabel(formattedComment);
                commentLabel.setForeground(Theme.color(0x808080, 0xA0A0A0));
                panel.add(commentLabel, gbc);
                gridY++;
            }

            gbc.insets = new Insets(2, 4, 2, 4);
            gbc.gridwidth = 1;
        }
        paramGroupFieldsMap.put(group, fieldsForThisGroup);

        if (gridY == 0 && this.showReducedConfig) {
            JLabel noChangesLabel = new JLabel("No parameters have been changed from their default values.");
            noChangesLabel.setForeground(CollapsibleCard.mutedColor());
            gbc.gridx = 0;
            gbc.gridy = 0;
            gbc.weightx = 1;
            panel.add(noChangesLabel, gbc);
        }

        return panel;
    }
    
    private String getSetIdentifier(ConfigGroup set) {
        if (set instanceof ActivityParams) return ((ActivityParams) set).getActivityType();
        if (set instanceof ModeParams) return ((ModeParams) set).getMode();
        if (set instanceof StrategySettings) return ((StrategySettings) set).getStrategyName();
        if (set instanceof TeleportedModeParams) return ((TeleportedModeParams) set).getMode();
        if (set instanceof ScoringParameterSet) return ((ScoringParameterSet) set).getSubpopulation();
        // e.g. "drt: drt_feeder", so that several drt modes can be told apart
        String mode = set.getParams().get("mode");
        if (mode != null && !mode.isEmpty() && !mode.equals(set.getName())) return set.getName() + ": " + mode;
        return set.getName();
    }
    
    /** What a parameter set is called in the editor. */
    private String getSetTitle(ConfigGroup set) {
        String identifier = getSetIdentifier(set);
        if (identifier != null && !identifier.isBlank()) return identifier;
        return set instanceof ScoringParameterSet ? "default subpopulation" : "(unnamed)";
    }

    /** The parameters, if a set has them, that tell it from others of its type. */
    private static final String[] SUMMARY_PARAMS = { "name", "subpopulation", "weight", "typicalDuration", "constant",
            "marginalUtilityOfTraveling_util_hr", "teleportedModeSpeed", "teleportedModeFreespeedFactor" };

    private String getSetSummary(ConfigGroup set) {
        Map<String, JTextField> fields = paramGroupFieldsMap.getOrDefault(set, Map.of());
        Map<String, String> params = set.getParams();
        List<String> parts = new ArrayList<>();
        for (String name : SUMMARY_PARAMS) {
            // As edited, not only as applied.
            String value = fields.containsKey(name) ? fields.get(name).getText() : params.get(name);
            if (value == null || value.isBlank() || value.equals("null") || value.equals("undefined")) continue;
            parts.add(name.replace("_util_hr", "") + " " + value);
        }
        return String.join("  \u00B7  ", parts);
    }
    
    private static boolean hasIdentifier(ConfigGroup set) {
        return set instanceof ModeParams || set instanceof ActivityParams || set instanceof StrategySettings
                || set instanceof TeleportedModeParams || set instanceof ScoringParameterSet
                || set.getParams().containsKey("name") || set.getParams().containsKey("mode");
    }

    /** The set's current name or mode, the default for a new one; {@code null} if it has none. */
    private static String identifierOf(ConfigGroup set) {
        if (set instanceof ModeParams) return ((ModeParams) set).getMode();
        if (set instanceof ActivityParams) return ((ActivityParams) set).getActivityType();
        if (set instanceof StrategySettings) return ((StrategySettings) set).getStrategyName();
        if (set instanceof TeleportedModeParams) return ((TeleportedModeParams) set).getMode();
        if (set instanceof ScoringParameterSet) return ((ScoringParameterSet) set).getSubpopulation();
        if (set.getParams().containsKey("name")) return set.getParams().get("name");
        return set.getParams().get("mode");
    }

    private boolean setIdentifierForNewSet(ConfigGroup set, String identifier) {
        if (set instanceof ModeParams) { ((ModeParams) set).setMode(identifier); return true; }
        if (set instanceof ActivityParams) { ((ActivityParams) set).setActivityType(identifier); return true; }
        if (set instanceof StrategySettings) { ((StrategySettings) set).setStrategyName(identifier); return true; }
        if (set instanceof TeleportedModeParams) { ((TeleportedModeParams) set).setMode(identifier); return true; }
        if (set instanceof ScoringParameterSet) { ((ScoringParameterSet) set).setSubpopulation(identifier); return true; }
        if (set.getParams().containsKey("name")) { set.addParam("name", identifier); return true; }
        if (set.getParams().containsKey("mode")) { set.addParam("mode", identifier); return true; }
        return false;
    }
    
    /**
     * Checks if a ConfigGroup has any parameters or parameter sets that differ
     * from a freshly created default instance of itself. This is the entry point
     * for the recursive check.
     *
     * @param group The ConfigGroup to check.
     * @return true if there are any changes, false otherwise.
     */
    private boolean hasChanges(ConfigGroup group) {
        if (group == null) return false;
        try {
            // Create the corresponding default config to compare against.
            ConfigGroup defaultConfig = group.getClass().getDeclaredConstructor().newInstance();
            // Call the recursive helper to perform the detailed comparison.
            return areDifferent(group, defaultConfig);
        } catch (Exception e) {
            System.err.println("Could not create default instance for " + group.getClass().getName() + ". Assuming it has changes. Error: " + e.getMessage());
            return true; // Fail safe: if we can't create a default, assume it's changed.
        }
    }
    
    /**
     * Recursively compares two ConfigGroup objects (a current one and a default one)
     * to see if there are any differences in their parameters or child parameter sets.
     *
     * @param current The current ConfigGroup with user values.
     * @param defaultGroup The default ConfigGroup to compare against.
     * @return true if any differences are found, false otherwise.
     */
    private boolean areDifferent(ConfigGroup current, ConfigGroup defaultGroup) {
        // 1. Compare simple parameters using Map.equals(), which is robust.
        if (!current.getParams().equals(defaultGroup.getParams())) {
            return true;
        }

        // 2. Compare the structure of the nested parameter sets.
        Map<String, ? extends Collection<? extends ConfigGroup>> currentSetsMap = current.getParameterSets();
        Map<String, ? extends Collection<? extends ConfigGroup>> defaultSetsMap = defaultGroup.getParameterSets();

        // Check if the types of available sets are different (e.g., one has 'activityParams' and the other doesn't).
        if (!currentSetsMap.keySet().equals(defaultSetsMap.keySet())) {
            return true;
        }

        // 3. For each type of parameter set (e.g., "strategySettings"), compare the individual sets.
        for (String setType : currentSetsMap.keySet()) {
            Collection<? extends ConfigGroup> currentSets = currentSetsMap.get(setType);
            Collection<? extends ConfigGroup> defaultSets = defaultSetsMap.get(setType);

            // Check if the number of sets is different (e.g., user added a new strategy).
            if (currentSets.size() != defaultSets.size()) {
                return true;
            }

            // Map sets by their unique identifier for direct comparison.
            Map<String, ConfigGroup> currentChildrenById = new HashMap<>();
            for (ConfigGroup g : currentSets) {
                currentChildrenById.put(getSetIdentifier(g), g);
            }
            
            Map<String, ConfigGroup> defaultChildrenById = new HashMap<>();
            for (ConfigGroup g : defaultSets) {
                defaultChildrenById.put(getSetIdentifier(g), g);
            }

            // Check if the set of identifiers has changed (e.g., default has mode 'car', current has 'truck').
            if (!currentChildrenById.keySet().equals(defaultChildrenById.keySet())) {
                return true;
            }

            // 4. If structures match, recursively check each corresponding child pair for changes.
            for (String id : currentChildrenById.keySet()) {
                ConfigGroup currentChild = currentChildrenById.get(id);
                ConfigGroup defaultChild = defaultChildrenById.get(id); // This will exist due to the keySet check above.

                if (areDifferent(currentChild, defaultChild)) { // The recursive call
                    return true;
                }
            }
        }
        
        // If we've gotten this far, no differences were found at this level or any level below it.
        return false;
    }
    
    private JScrollPane createErrorPage(String moduleName, Exception ex) {
        JTextArea errorArea = new JTextArea("Warning: The configuration module '" + moduleName + "' could not be processed correctly.\n\nDetails: " + ex.toString());
        errorArea.setEditable(false);
        errorArea.setLineWrap(true);
        errorArea.setWrapStyleWord(true);
        errorArea.setForeground(Theme.color(0xB20000, 0xFF8080));
        errorArea.setBackground(getBackground());
        errorArea.setBorder(new EmptyBorder(15, 15, 15, 15));
        return new JScrollPane(errorArea);
    }
    
    public boolean isApplied() { return applied; }
    public Config getUpdatedConfig() { return configToEdit; }
}