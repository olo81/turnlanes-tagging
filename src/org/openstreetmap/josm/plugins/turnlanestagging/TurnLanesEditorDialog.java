// License: GPL. For details, see LICENSE file.
package org.openstreetmap.josm.plugins.turnlanestagging;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.BorderLayout;
import java.awt.Dimension;
import javax.swing.SwingUtilities;
import javax.swing.JTable;
import javax.swing.JScrollPane;
import java.awt.Rectangle;
import java.awt.Container;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JLabel;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;

import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.data.osm.Tag;
import org.openstreetmap.josm.gui.ExtendedDialog;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.Notification;
import org.openstreetmap.josm.gui.util.WindowGeometry;
import org.openstreetmap.josm.gui.tagging.TagEditorModel;
import org.openstreetmap.josm.plugins.turnlanestagging.bean.BLane;
import org.openstreetmap.josm.plugins.turnlanestagging.bean.BLanes;
import org.openstreetmap.josm.plugins.turnlanestagging.bean.BRoad;
import org.openstreetmap.josm.plugins.turnlanestagging.buildturnlanes.BuildTurnLanes;
import org.openstreetmap.josm.plugins.turnlanestagging.editor.TagEditor;
import org.openstreetmap.josm.plugins.turnlanestagging.preset.PresetsData;
import org.openstreetmap.josm.plugins.turnlanestagging.preset.PresetsTableModel;
import org.openstreetmap.josm.plugins.turnlanestagging.util.Util;
import org.openstreetmap.josm.tools.ImageProvider;

public class TurnLanesEditorDialog extends ExtendedDialog {

    // Unique instance
    private static TurnLanesEditorDialog instance = null;
    Map<String, String> tags = new HashMap<>();

    //constructor
    protected TurnLanesEditorDialog() {
        super(MainApplication.getMainFrame(), "", null, false, false);
        build();
    }

    public static TurnLanesEditorDialog getInstance() {
        if (instance == null) {
            instance = new TurnLanesEditorDialog();
        }
        return instance;
    }

    public static final Dimension PREFERRED_SIZE = new Dimension(640, 620);
    public static final Dimension MIN_SIZE = new Dimension(520, 440);
    private TagEditor tagEditor = null;
    private BuildTurnLanes buildTurnLanes = null;
    private JButton jbOk = null;
    private OKAction okAction = null;
    private CancelAction cancelAction = null;

    // Last Editions
    List<BRoad> lastEdits = new ArrayList<>();
    OsmPrimitive saveSelected = null;

    protected void build() {
        //Parameters for Dialog
        getContentPane().setLayout(new BorderLayout());
        setModal(false);
        setTitle(tr("Turn Lanes Editor"));
        setRememberWindowGeometry(getClass().getName() + ".geometry",
                WindowGeometry.centerInWindow(MainApplication.getMainFrame(), PREFERRED_SIZE));
        // Preset Panel
        JPanel pnlPresetGrid = buildPresetGridPanel();
        pnlPresetGrid.setBorder(BorderFactory.createEmptyBorder(0, 0, 5, 0));
        // Tag Panel
        JPanel pnlTagGrid = buildTagGridPanel();
        setMinimumSize(MIN_SIZE);
        getContentPane().add(pnlPresetGrid, BorderLayout.CENTER);

        // one-line preview, collapsible tag table and buttons
        JLabel preview = new JLabel(" ");
        preview.setMinimumSize(new Dimension(0, 0));
        JToggleButton showTags = new JToggleButton("\u25B8 " + tr("Tags"));
        showTags.addActionListener(e -> {
            pnlTagGrid.setVisible(showTags.isSelected());
            showTags.setText((showTags.isSelected() ? "\u25BE " : "\u25B8 ") + tr("Tags"));
            getContentPane().revalidate();
        });
        getModel().addTableModelListener(e -> {
            String text = getModel().getTags().entrySet().stream()
                    .filter(t -> t.getKey().startsWith("turn:lanes") || t.getKey().startsWith("maxspeed:lanes"))
                    .map(t -> t.getKey() + "=" + t.getValue())
                    .sorted()
                    .collect(Collectors.joining("   "));
            preview.setText(text.isEmpty() ? " " : text);
            preview.setToolTipText(text.isEmpty() ? null : text);
        });
        pnlTagGrid.setPreferredSize(new Dimension(0, 160));
        pnlTagGrid.setVisible(false);

        JPanel previewRow = new JPanel(new BorderLayout(5, 0));
        previewRow.add(preview, BorderLayout.CENTER);
        previewRow.add(showTags, BorderLayout.LINE_END);
        JPanel south = new JPanel(new BorderLayout());
        south.add(previewRow, BorderLayout.NORTH);
        south.add(pnlTagGrid, BorderLayout.CENTER);
        south.add(buildButtonRowPanel(), BorderLayout.SOUTH);
        getContentPane().add(south, BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(cancelAction, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        this.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "clickButton");
        this.getRootPane().getActionMap().put("clickButton", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent ae) {
                jbOk.doClick();
            }
        });
    }

    //Build Buttons
    protected JPanel buildButtonRowPanel() {
        JPanel pnl = new JPanel(new FlowLayout(FlowLayout.CENTER));
        jbOk = new JButton(okAction = new OKAction());
        pnl.add(jbOk);
        getModel().addPropertyChangeListener(okAction);
        pnl.add(new JButton(cancelAction = new CancelAction()));
        return pnl;
    }

    // Build tag grid
    protected JPanel buildTagGridPanel() {
        tagEditor = new TagEditor();
        return tagEditor;
    }

    public TagEditorModel getModel() {
        return tagEditor.getModel();
    }

    // Build preset grid
    protected JPanel buildPresetGridPanel() {
        buildTurnLanes = new BuildTurnLanes();
        buildTurnLanes.addPropertyChangeListener(new PropertyChangeListener() {
            @Override
            public void propertyChange(PropertyChangeEvent evt) {

                if (evt.getPropertyName().equals(BuildTurnLanes.ROADCHANGED)) {
                    addTagOnRoad((BRoad) evt.getNewValue());
                    jbOk.requestFocus();
                    jbOk.setSelected(true);
                    SwingUtilities.invokeLater(() -> fitWidthToLanes());
                }
            }
        });
        return buildTurnLanes;
    }

    public PresetsTableModel getPressetTableModel() {
        return buildTurnLanes.getModel();
    }

    public void startEditSession() {
        if (waySelected() != null) {
            tags = waySelected().getKeys();
        }
        tagEditor.getModel().clearAppliedPresets();
        tagEditor.getModel().initFromJOSMSelection();
        getModel().ensureOneTag();
        setRoadProperties();
        // wait until the dialog is shown and laid out
        SwingUtilities.invokeLater(() -> fitWidthToLanes());
    }

    /**
     * Makes the dialog as wide as the lanes need, between the minimum width
     * and the width of the screen. The height is left to the user.
     */
    private void fitWidthToLanes() {
        if (!isShowing()) {
            return;
        }
        validate();
        JScrollPane lanes = findLanesPane(buildTurnLanes);
        if (lanes == null) {
            return;
        }
        int missing = lanes.getViewport().getView().getPreferredSize().width - lanes.getViewport().getWidth();
        Rectangle screen = getGraphicsConfiguration().getBounds();
        int width = Math.min(screen.width, Math.max(MIN_SIZE.width, getWidth() + missing));
        if (width != getWidth()) {
            int x = Math.max(screen.x, Math.min(getX(), screen.x + screen.width - width));
            setBounds(x, getY(), width, getHeight());
            validate();
        }
    }

    // the scroll pane with the lanes, as opposed to the ones with preset tables
    private static JScrollPane findLanesPane(Container parent) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JScrollPane && !(((JScrollPane) child).getViewport().getView() instanceof JTable)) {
                return (JScrollPane) child;
            }
            if (child instanceof Container) {
                JScrollPane found = findLanesPane((Container) child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    //Buton Actions
    class CancelAction extends AbstractAction {

        CancelAction() {
            putValue(NAME, tr("Cancel"));
            putValue(SMALL_ICON, ImageProvider.get("cancel"));
            putValue(ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0));
            putValue(SHORT_DESCRIPTION, tr("Abort tag editing and close dialog"));
        }

        @Override
        public void actionPerformed(ActionEvent arg0) {
            if (waySelected() != null) {
                waySelected().setKeys(tags);
                waySelected().setModified(false);
            }
            setVisible(false);
        }
    }

    class OKAction extends AbstractAction implements PropertyChangeListener {

        OKAction() {
            putValue(NAME, tr("OK"));
            putValue(SMALL_ICON, ImageProvider.get("ok"));
            putValue(SHORT_DESCRIPTION, tr("Apply edited tags and close dialog"));
            putValue(ACCELERATOR_KEY, KeyStroke.getKeyStroke("ctrl ENTER"));
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            run();
            // Add on table
            buildTurnLanes.addLastEditInTable();
            buildTurnLanes.clearSelection();
        }

        public void run() {
            tagEditor.stopEditing();
            setVisible(false);
            waySelected().setKeys(tags);
            tagEditor.getModel().updateJOSMSelection();
            MainApplication.getMainFrame().repaint(); // repaint all
            saveSelected = null;
        }

        @Override
        public void propertyChange(PropertyChangeEvent evt) {
            if (!evt.getPropertyName().equals(TagEditorModel.PROP_DIRTY)) {
                return;
            }
            if (!evt.getNewValue().getClass().equals(Boolean.class)) {
                return;
            }
            setEnabled(true);
        }
    }

    /**
     * Whether the way is one-way: an explicit {@code oneway} value, a
     * roundabout, or a motorway without {@code oneway=no}.
     */
    private boolean isOneway(OsmPrimitive element) {
        String oneway = element.get("oneway");
        if ("yes".equals(oneway) || "1".equals(oneway) || "true".equals(oneway) || "-1".equals(oneway)) {
            return true;
        }
        if ("roundabout".equals(element.get("junction")) || "circular".equals(element.get("junction"))) {
            return true;
        }
        return "motorway".equals(element.get("highway")) && !"no".equals(oneway);
    }

    public boolean addOneway() {
        //Collection<OsmPrimitive> selection = Main.getLayerManager().getEditDataSet().getSelected();
        // for (OsmPrimitive element : selection) {
        if (waySelected().hasDirectionKeys()) {
            return true;
        }
        //  }
        return false;
    }

    public void setRoadProperties() {
        //Set the selection Roads
        PresetsData presetsData = new PresetsData();
        BRoad bRoad = new BRoad();
        //set as unidirectional as first

        OsmPrimitive element = waySelected();
        if (isOneway(element)) {
            bRoad.setName("Unidirectional");
        } else {
            bRoad.setName("Bidirectional");
        }

        for (String key : element.keySet()) {
            if (key.equals("turn:lanes")) {
                bRoad.getLanesUnid().setStringLanes("unid", element.get(key));
                bRoad.setName("Unidirectional");
                if (element.hasKey("lanes") && Util.isInt(element.get("lanes"))
                        && Integer.valueOf(element.get("lanes")) != bRoad.getLanesUnid().getLanes().size()) {
                    new Notification(tr(" The number of lanes has fixed according number of turns")).show();
                }
            } else if (key.equals("lanes") && Util.isInt(element.get(key)) && !element.hasKey("turn:lanes")
                    && !(element.hasKey("turn:lanes:forward") || element.hasKey("turn:lanes:both_ways") ||
                         element.hasKey("turn:lanes:backward") || element.hasKey("lanes:forward") ||
                         element.hasKey("lanes:both_ways") || element.hasKey("lanes:backward"))) {
                int total = Integer.valueOf(element.get(key));
                if (isOneway(element)) {
                    bRoad = presetsData.defaultRoadUnidirectional(total);
                    bRoad.setName("Unidirectional");
                } else {
                    // The direction is not known: split the lanes between the
                    // two directions of travel, the extra lane goes forward.
                    int forward = (total + 1) / 2;
                    int backward = total - forward;
                    bRoad = Util.isRightHandTraffic()
                            ? presetsData.defaultRoadBidirectional("backward", backward, "forward", forward)
                            : presetsData.defaultRoadBidirectional("forward", forward, "backward", backward);
                    bRoad.setName("Bidirectional");
                }
            } else if (key.equals("turn:lanes:forward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesC().setStringLanes("forward", element.get(key));
                    bRoad.getLanesC().setType("forward");
                    bRoad.setName("Bidirectional");
                    if (element.hasKey("lanes:forward") && Util.isInt(element.get("lanes:forward"))
                            && Integer.valueOf(element.get("lanes:forward")) != bRoad.getLanesC().getLanes().size()) {
                        new Notification(tr(" The number of lanes:forward has fixed according number of turns")).show();
                    }
                } else {
                    bRoad.getLanesA().setStringLanes("forward", element.get(key));
                    bRoad.getLanesA().setType("forward");
                    bRoad.setName("Bidirectional");
                    if (element.hasKey("lanes:forward") && Util.isInt(element.get("lanes:forward"))
                            && Integer.valueOf(element.get("lanes:forward")) != bRoad.getLanesA().getLanes().size()) {
                        new Notification(tr(" The number of lanes:forward has fixed according number of turns")).show();
                    }
                }
            } else if (key.equals("turn:lanes:both_ways")) {
                bRoad.getLanesB().setStringLanes("both_ways", element.get(key));
                bRoad.getLanesB().setType("both_ways");
                bRoad.setName("Bidirectional");
                if (element.hasKey("lanes:both_ways") && Util.isInt(element.get("lanes:both_ways"))
                        && Integer.valueOf(element.get("lanes:both_ways")) != bRoad.getLanesB().getLanes().size()) {
                    new Notification(tr(" The number of lanes:both_ways has fixed according number of turns")).show();
                }
            } else if (key.equals("turn:lanes:backward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesA().setStringLanes("backward", element.get(key));
                    bRoad.getLanesA().setType("backward");
                    bRoad.setName("Bidirectional");
                    if (element.hasKey("lanes:backward") && Util.isInt(element.get("lanes:backward"))
                            && Integer.valueOf(element.get("lanes:backward")) != bRoad.getLanesA().getLanes().size()) {
                        new Notification(tr(" The number of lanes:backward has fixed according number of turns")).show();
                    }
                } else {
                    bRoad.getLanesC().setStringLanes("backward", element.get(key));
                    bRoad.getLanesC().setType("backward");
                    bRoad.setName("Bidirectional");
                    if (element.hasKey("lanes:backward") && Util.isInt(element.get("lanes:backward"))
                            && Integer.valueOf(element.get("lanes:backward")) != bRoad.getLanesC().getLanes().size()) {
                        new Notification(tr(" The number of lanes:backward has fixed according number of turns")).show();
                    }
                }
            } else if (key.equals("lanes:forward") && Util.isInt(element.get(key)) && !element.hasKey("turn:lanes:forward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.setLanesC(presetsData.defaultLanes("forward", Integer.valueOf(element.get(key))));
                    bRoad.getLanesC().setType("forward");
                    bRoad.setName("Bidirectional");
                } else {
                    bRoad.setLanesA(presetsData.defaultLanes("forward", Integer.valueOf(element.get(key))));
                    bRoad.getLanesA().setType("forward");
                    bRoad.setName("Bidirectional");
                }
            } else if (key.equals("lanes:both_ways") && Util.isInt(element.get(key)) && !element.hasKey("turn:lanes:both_ways")) {
                bRoad.setLanesB(presetsData.defaultLanes("both_ways", Integer.valueOf(element.get(key))));
                bRoad.getLanesB().setType("both_ways");
                bRoad.setName("Bidirectional");
            } else if (key.equals("lanes:backward") && Util.isInt(element.get(key)) && !element.hasKey("turn:lanes:backward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.setLanesA(presetsData.defaultLanes("backward", Integer.valueOf(element.get(key))));
                    bRoad.getLanesA().setType("backward");
                    bRoad.setName("Bidirectional");
                } else {
                    bRoad.setLanesC(presetsData.defaultLanes("backward", Integer.valueOf(element.get(key))));
                    bRoad.getLanesC().setType("backward");
                    bRoad.setName("Bidirectional");
                }
            }

            //Notifications
            if (key.equals("oneway") && element.get(key).equals("-1")) {
                new Notification(tr("check the right direction of the way")).show();
            }
        }

        // Second pass: lane change restrictions and road divider/markings are merged
        // after turns and lane counts so existing turn information is preserved
        // regardless of tag iteration order.
        // per-lane speed limits; forward is block C with right-hand traffic
        boolean right = Util.isRightHandTraffic();
        readMaxspeed(bRoad.getLanesUnid(), element.get("maxspeed:lanes"));
        readMaxspeed(right ? bRoad.getLanesC() : bRoad.getLanesA(), element.get("maxspeed:lanes:forward"));
        readMaxspeed(bRoad.getLanesB(), element.get("maxspeed:lanes:both_ways"));
        readMaxspeed(right ? bRoad.getLanesA() : bRoad.getLanesC(), element.get("maxspeed:lanes:backward"));

        for (String key : element.keySet()) {
            if (key.equals("change:lanes")) {
                bRoad.getLanesUnid().setStringChanges("unid", element.get(key));
                bRoad.setName("Unidirectional");
            } else if (key.equals("change:lanes:forward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesC().setStringChanges("forward", element.get(key));
                    bRoad.getLanesC().setType("forward");
                } else {
                    bRoad.getLanesA().setStringChanges("forward", element.get(key));
                    bRoad.getLanesA().setType("forward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("change:lanes:both_ways")) {
                bRoad.getLanesB().setStringChanges("both_ways", element.get(key));
                bRoad.getLanesB().setType("both_ways");
                bRoad.setName("Bidirectional");
            } else if (key.equals("change:lanes:backward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesA().setStringChanges("backward", element.get(key));
                    bRoad.getLanesA().setType("backward");
                } else {
                    bRoad.getLanesC().setStringChanges("backward", element.get(key));
                    bRoad.getLanesC().setType("backward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("divider")) {
                bRoad.setDivider(element.get(key));
            } else if (key.equals("lane_markings")) {
                bRoad.setLaneMarkings(element.get(key));
            } else if (key.equals("cycleway:left")) {
                bRoad.setCyclewayLeft(element.get(key));
            } else if (key.equals("cycleway:right")) {
                bRoad.setCyclewayRight(element.get(key));
            } else if (key.equals("cycleway:both")) {
                bRoad.setCyclewayLeft(element.get(key));
                bRoad.setCyclewayRight(element.get(key));
            } else if (key.equals("cycleway")) {
                bRoad.setCyclewayLeft(element.get(key));
                bRoad.setCyclewayRight(element.get(key));
            } else if (key.equals("bicycle:lanes")) {
                bRoad.getLanesUnid().setStringBicycle("unid", element.get(key));
                bRoad.setName("Unidirectional");
            } else if (key.equals("bicycle:lanes:forward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesC().setStringBicycle("forward", element.get(key));
                    bRoad.getLanesC().setType("forward");
                } else {
                    bRoad.getLanesA().setStringBicycle("forward", element.get(key));
                    bRoad.getLanesA().setType("forward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("bicycle:lanes:both_ways")) {
                bRoad.getLanesB().setStringBicycle("both_ways", element.get(key));
                bRoad.getLanesB().setType("both_ways");
                bRoad.setName("Bidirectional");
            } else if (key.equals("bicycle:lanes:backward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesA().setStringBicycle("backward", element.get(key));
                    bRoad.getLanesA().setType("backward");
                } else {
                    bRoad.getLanesC().setStringBicycle("backward", element.get(key));
                    bRoad.getLanesC().setType("backward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("vehicle:lanes")) {
                bRoad.getLanesUnid().setStringVehicle("unid", element.get(key));
                bRoad.setName("Unidirectional");
            } else if (key.equals("vehicle:lanes:forward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesC().setStringVehicle("forward", element.get(key));
                    bRoad.getLanesC().setType("forward");
                } else {
                    bRoad.getLanesA().setStringVehicle("forward", element.get(key));
                    bRoad.getLanesA().setType("forward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("vehicle:lanes:both_ways")) {
                bRoad.getLanesB().setStringVehicle("both_ways", element.get(key));
                bRoad.getLanesB().setType("both_ways");
                bRoad.setName("Bidirectional");
            } else if (key.equals("vehicle:lanes:backward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesA().setStringVehicle("backward", element.get(key));
                    bRoad.getLanesA().setType("backward");
                } else {
                    bRoad.getLanesC().setStringVehicle("backward", element.get(key));
                    bRoad.getLanesC().setType("backward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("cycleway:lanes")) {
                bRoad.getLanesUnid().setStringCycleway("unid", element.get(key));
                bRoad.setName("Unidirectional");
            } else if (key.equals("cycleway:lanes:forward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesC().setStringCycleway("forward", element.get(key));
                    bRoad.getLanesC().setType("forward");
                } else {
                    bRoad.getLanesA().setStringCycleway("forward", element.get(key));
                    bRoad.getLanesA().setType("forward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("cycleway:lanes:both_ways")) {
                bRoad.getLanesB().setStringCycleway("both_ways", element.get(key));
                bRoad.getLanesB().setType("both_ways");
                bRoad.setName("Bidirectional");
            } else if (key.equals("cycleway:lanes:backward")) {
                if (Util.isRightHandTraffic()) {
                    bRoad.getLanesA().setStringCycleway("backward", element.get(key));
                    bRoad.getLanesA().setType("backward");
                } else {
                    bRoad.getLanesC().setStringCycleway("backward", element.get(key));
                    bRoad.getLanesC().setType("backward");
                }
                bRoad.setName("Bidirectional");
            } else if (key.equals("cycleway:lane") || key.equals("cycleway:left:lane") || key.equals("cycleway:right:lane")) {
                bRoad.setBikeBoundary("advisory".equals(element.get(key)) ? "dashed" : "solid");
            }
        }

        lastEdits = buildTurnLanes.getListLastEditsRoads();
        if (bRoad.getName().equals("Unidirectional")) {
            if (bRoad.getLanesUnid().getLanes().size() > 0) {
                buildTurnLanes.setLanesByRoadUnidirectional(bRoad);
            } else if (!lastEdits.isEmpty() && lastEdits.get(0).getName().equals("Unidirectional")) {
                buildTurnLanes.setLastEdit();
            } else {
                // No lane information: open empty, do not invent lanes.
                buildTurnLanes.setLanesByRoadUnidirectional(presetsData.defaultRoadUnidirectional(0));
            }
        } else if (bRoad.getLanesA().getLanes().size() > 0 ||
                   bRoad.getLanesB().getLanes().size() > 0 ||
                   bRoad.getLanesC().getLanes().size() > 0) {
            if (bRoad.getLanesA().getLanes().isEmpty()) {
                bRoad.setLanesA(presetsData.defaultLanes("forward", 1));
            }
            if (bRoad.getLanesC().getLanes().isEmpty()) {
                bRoad.setLanesC(presetsData.defaultLanes("backward", 1));
            }
            buildTurnLanes.setLanesByRoadBidirectional(bRoad);
        } else if (!lastEdits.isEmpty() && lastEdits.get(0).getName().equals("Bidirectional")) {
            buildTurnLanes.setLastEdit();
        } else {
            // No lane information: open empty, do not invent lanes.
            buildTurnLanes.setLanesByRoadBidirectional(
                    presetsData.defaultRoadBidirectional("backward", 0, "forward", 0));
        }
    }

    public void addTagOnRoad(BRoad bRoad) {
        //Clear
        tagEditor.getModel().delete("turn:lanes");
        tagEditor.getModel().delete("lanes");
        tagEditor.getModel().delete("turn:lanes:forward");
        tagEditor.getModel().delete("lanes:forward");
        tagEditor.getModel().delete("turn:lanes:both_ways");
        tagEditor.getModel().delete("lanes:both_ways");
        tagEditor.getModel().delete("turn:lanes:backward");
        tagEditor.getModel().delete("lanes:backward");
        tagEditor.getModel().delete("change:lanes");
        tagEditor.getModel().delete("change:lanes:forward");
        tagEditor.getModel().delete("change:lanes:both_ways");
        tagEditor.getModel().delete("change:lanes:backward");
        for (String suffix : new String[] {"", ":forward", ":both_ways", ":backward"}) {
            tagEditor.getModel().delete("maxspeed:lanes" + suffix);
        }
        tagEditor.getModel().delete("bicycle:lanes");
        tagEditor.getModel().delete("bicycle:lanes:forward");
        tagEditor.getModel().delete("bicycle:lanes:both_ways");
        tagEditor.getModel().delete("bicycle:lanes:backward");
        tagEditor.getModel().delete("vehicle:lanes");
        tagEditor.getModel().delete("vehicle:lanes:forward");
        tagEditor.getModel().delete("vehicle:lanes:both_ways");
        tagEditor.getModel().delete("vehicle:lanes:backward");
        tagEditor.getModel().delete("cycleway:lanes");
        tagEditor.getModel().delete("cycleway:lanes:forward");
        tagEditor.getModel().delete("cycleway:lanes:both_ways");
        tagEditor.getModel().delete("cycleway:lanes:backward");
        tagEditor.getModel().delete("divider");
        tagEditor.getModel().delete("lane_markings");
        tagEditor.getModel().delete("cycleway");
        tagEditor.getModel().delete("cycleway:left");
        tagEditor.getModel().delete("cycleway:right");
        tagEditor.getModel().delete("cycleway:both");
        tagEditor.getModel().delete("cycleway:lane");
        tagEditor.getModel().delete("cycleway:left:lane");
        tagEditor.getModel().delete("cycleway:right:lane");
        tagEditor.getModel().delete("edge_lines");

        if (bRoad.getName().equals("Unidirectional")) {
            if (!bRoad.getLanesUnid().getLanes().isEmpty()) {
                if (Util.isEmptyturnlane(bRoad.getLanesUnid().getTagturns())) {
                    if (bRoad.isNone()) {
                        tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes",
                                Util.setNoneOnEmpty(bRoad.getLanesUnid().getTagturns())));
                    } else {
                        tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes",
                                bRoad.getLanesUnid().getTagturns()));
                    }
                }
                tagEditor.getModel().applyKeyValuePair(new Tag("lanes",
                        String.valueOf(bRoad.getLanesUnid().getLanes().size())));
                if (Util.isEmptychangelane(bRoad.getLanesUnid().getTagchanges())) {
                    tagEditor.getModel().applyKeyValuePair(new Tag("change:lanes",
                            bRoad.getLanesUnid().getTagchanges()));
                }
                writeLaneAccessTags(bRoad.getLanesUnid(), "");
                writeMaxspeed(bRoad.getLanesUnid(), "");
            }
        } else {
            if (bRoad.getNumLanesBidirectional() > 0) {
            if (!bRoad.getLanesA().getLanes().isEmpty()) {
                if (bRoad.getLanesA().getType().equals("forward")) {
                    if (Util.isEmptyturnlane(bRoad.getLanesA().getTagturns())) {
                        if (bRoad.isNone()) {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:forward",
                                    Util.setNoneOnEmpty(bRoad.getLanesA().getTagturns())));
                        } else {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:forward",
                                    bRoad.getLanesA().getTagturns()));
                        }
                    }
                    tagEditor.getModel().applyKeyValuePair(new Tag("lanes:forward",
                            String.valueOf(bRoad.getLanesA().getLanes().size())));
                    if (Util.isEmptychangelane(bRoad.getLanesA().getTagchanges())) {
                        tagEditor.getModel().applyKeyValuePair(new Tag("change:lanes:forward",
                                bRoad.getLanesA().getTagchanges()));
                    }
                } else {
                    if (Util.isEmptyturnlane(bRoad.getLanesA().getTagturns())) {
                        if (bRoad.isNone()) {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:backward",
                                    Util.setNoneOnEmpty(bRoad.getLanesA().getTagturns())));
                        } else {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:backward",
                                    bRoad.getLanesA().getTagturns()));
                        }
                    }
                    tagEditor.getModel().applyKeyValuePair(new Tag("lanes:backward",
                            String.valueOf(bRoad.getLanesA().getLanes().size())));
                    if (Util.isEmptychangelane(bRoad.getLanesA().getTagchanges())) {
                        tagEditor.getModel().applyKeyValuePair(new Tag("change:lanes:backward",
                                bRoad.getLanesA().getTagchanges()));
                    }
                }
            }
            if (!bRoad.getLanesB().getLanes().isEmpty()) {
                if (Util.isEmptyturnlane(bRoad.getLanesB().getTagturns())) {
                    if (bRoad.isNone()) {
                        tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:both_ways",
                                Util.setNoneOnEmpty(bRoad.getLanesB().getTagturns())));
                    } else {
                        tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:both_ways",
                                bRoad.getLanesB().getTagturns()));
                    }
                }
                tagEditor.getModel().applyKeyValuePair(new Tag("lanes:both_ways",
                        String.valueOf(bRoad.getLanesB().getLanes().size())));
                if (Util.isEmptychangelane(bRoad.getLanesB().getTagchanges())) {
                    tagEditor.getModel().applyKeyValuePair(new Tag("change:lanes:both_ways",
                            bRoad.getLanesB().getTagchanges()));
                }
            }
            if (!bRoad.getLanesC().getLanes().isEmpty()) {
                if (bRoad.getLanesC().getType().equals("backward")) {
                    if (Util.isEmptyturnlane(bRoad.getLanesC().getTagturns())) {
                        if (bRoad.isNone()) {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:backward",
                                    Util.setNoneOnEmpty(bRoad.getLanesC().getTagturns())));
                        } else {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:backward",
                                    bRoad.getLanesC().getTagturns()));
                        }
                    }
                    tagEditor.getModel().applyKeyValuePair(new Tag("lanes:backward",
                            String.valueOf(bRoad.getLanesC().getLanes().size())));
                    if (Util.isEmptychangelane(bRoad.getLanesC().getTagchanges())) {
                        tagEditor.getModel().applyKeyValuePair(new Tag("change:lanes:backward",
                                bRoad.getLanesC().getTagchanges()));
                    }
                } else {
                    if (Util.isEmptyturnlane(bRoad.getLanesC().getTagturns())) {
                        if (bRoad.isNone()) {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:forward",
                                    Util.setNoneOnEmpty(bRoad.getLanesC().getTagturns())));
                        } else {
                            tagEditor.getModel().applyKeyValuePair(new Tag("turn:lanes:forward",
                                    bRoad.getLanesC().getTagturns()));
                        }
                    }
                    tagEditor.getModel().applyKeyValuePair(new Tag("lanes:forward",
                            String.valueOf(bRoad.getLanesC().getLanes().size())));
                    if (Util.isEmptychangelane(bRoad.getLanesC().getTagchanges())) {
                        tagEditor.getModel().applyKeyValuePair(new Tag("change:lanes:forward",
                                bRoad.getLanesC().getTagchanges()));
                    }
                }
            }
            tagEditor.getModel().applyKeyValuePair(new Tag("lanes",
                    String.valueOf(bRoad.getNumLanesBidirectional())));
            writeLaneAccessTags(bRoad.getLanesA(), ":" + bRoad.getLanesA().getType());
            writeLaneAccessTags(bRoad.getLanesB(), ":both_ways");
            writeLaneAccessTags(bRoad.getLanesC(), ":" + bRoad.getLanesC().getType());
            writeMaxspeed(bRoad.getLanesA(), ":" + bRoad.getLanesA().getType());
            writeMaxspeed(bRoad.getLanesB(), ":both_ways");
            writeMaxspeed(bRoad.getLanesC(), ":" + bRoad.getLanesC().getType());
            }
        }
        if (bRoad.getDivider() != null && !bRoad.getDivider().isEmpty()) {
            tagEditor.getModel().applyKeyValuePair(new Tag("divider", bRoad.getDivider()));
        }
        if (bRoad.getLaneMarkings() != null && !bRoad.getLaneMarkings().isEmpty()) {
            tagEditor.getModel().applyKeyValuePair(new Tag("lane_markings", bRoad.getLaneMarkings()));
        }
        if (bRoad.getCyclewayLeft() != null && !bRoad.getCyclewayLeft().isEmpty()) {
            tagEditor.getModel().applyKeyValuePair(new Tag("cycleway:left", bRoad.getCyclewayLeft()));
        }
        if (bRoad.getCyclewayRight() != null && !bRoad.getCyclewayRight().isEmpty()) {
            tagEditor.getModel().applyKeyValuePair(new Tag("cycleway:right", bRoad.getCyclewayRight()));
        }
        boolean bikeLaneLeft = "lane".equals(bRoad.getCyclewayLeft());
        boolean bikeLaneRight = "lane".equals(bRoad.getCyclewayRight());
        if (bikeLaneLeft || bikeLaneRight) {
            String value = "dashed".equals(bRoad.getBikeBoundary()) ? "advisory" : "exclusive";
            if (bikeLaneLeft && bikeLaneRight) {
                tagEditor.getModel().applyKeyValuePair(new Tag("cycleway:lane", value));
            } else if (bikeLaneLeft) {
                tagEditor.getModel().applyKeyValuePair(new Tag("cycleway:left:lane", value));
            } else {
                tagEditor.getModel().applyKeyValuePair(new Tag("cycleway:right:lane", value));
            }
        }
        // The edge line visualisation is derived from the outermost lanes'
        // change values, so it is always reflected in the written tags.
        boolean edgeLine = false;
        if ("Unidirectional".equals(bRoad.getName())) {
            List<BLane> lanes = bRoad.getLanesUnid().getLanes();
            edgeLine = !lanes.isEmpty()
                    && (Util.hasChangeValue(lanes.get(0)) || Util.hasChangeValue(lanes.get(lanes.size() - 1)));
        } else {
            BLane left = firstScreenLane(bRoad.getLanesA());
            BLane right = lastScreenLane(bRoad.getLanesC());
            edgeLine = (left != null && Util.hasChangeValue(left)) || (right != null && Util.hasChangeValue(right));
        }
        if (edgeLine) {
            tagEditor.getModel().applyKeyValuePair(new Tag("edge_lines", "yes"));
        }
        tagEditor.repaint();

        setPreview(waySelected());
    }

    /**
     * Returns the leftmost lane of a block in screen order.
     */
    private BLane firstScreenLane(BLanes block) {
        List<BLane> lanes = block.getLanes();
        if (lanes.isEmpty()) {
            return null;
        }
        return "backward".equals(block.getType()) ? lanes.get(lanes.size() - 1) : lanes.get(0);
    }

    /**
     * Returns the rightmost lane of a block in screen order.
     */
    private BLane lastScreenLane(BLanes block) {
        List<BLane> lanes = block.getLanes();
        if (lanes.isEmpty()) {
            return null;
        }
        return "backward".equals(block.getType()) ? lanes.get(0) : lanes.get(lanes.size() - 1);
    }

    /**
     * Writes the per-lane access tags of one block: {@code bicycle:lanes},
     * {@code cycleway:lanes} (when a bicycle lane is present) and
     * {@code vehicle:lanes} (when some lane forbids motor vehicles).
     *
     * @param block the lane block
     * @param suffix the tag suffix, e.g. {@code ""}, {@code ":forward"},
     * {@code ":backward"} or {@code ":both_ways"}
     */
    private void writeLaneAccessTags(BLanes block, String suffix) {
        if (block == null || block.getLanes().isEmpty()) {
            return;
        }
        if (block.hasBike()) {
            tagEditor.getModel().applyKeyValuePair(new Tag("bicycle:lanes" + suffix, block.getTagbicycle()));
            tagEditor.getModel().applyKeyValuePair(new Tag("cycleway:lanes" + suffix, block.getTagcycleway()));
        }
        if (block.hasVehicleNo()) {
            tagEditor.getModel().applyKeyValuePair(new Tag("vehicle:lanes" + suffix, block.getTagvehicle()));
        }
    }

    private void readMaxspeed(BLanes block, String value) {
        if (value == null) {
            return;
        }
        block.setStringMaxspeed(value);
        if (value.split("\\|", -1).length != block.getLanes().size()) {
            new Notification(tr("maxspeed:lanes does not match the number of lanes")).show();
        }
    }

    private void writeMaxspeed(BLanes block, String suffix) {
        if (block.getLanes().stream().anyMatch(lane -> !lane.getMaxspeed().isEmpty())) {
            tagEditor.getModel().applyKeyValuePair(new Tag("maxspeed:lanes" + suffix, block.getTagmaxspeed()));
        }
    }

    public void setPreview(OsmPrimitive osmps) {
        if (osmps != null) {
            osmps.setKeys(tagEditor.getModel().getTags());
        }
    }

    public void resetPreview(OsmPrimitive osmprs) {
        if (osmprs != null) {
            osmprs.setKeys(tags);
            osmprs.setModified(false);
            saveSelected = null;
        }
    }

    public OsmPrimitive waySelected() {
        if (saveSelected != null && !MainApplication.getLayerManager().getEditDataSet().getSelected().contains(saveSelected)) {
            resetPreview(saveSelected);
        }

        Collection<OsmPrimitive> selection = MainApplication.getLayerManager().getEditDataSet().getSelected();
        for (OsmPrimitive element : selection) {
            saveSelected = element;
            return element;
        }
        return null;
    }

    public void setEnableOK(boolean active) {
        jbOk.setEnabled(active);
    }
}