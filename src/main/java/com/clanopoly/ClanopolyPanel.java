package com.clanopoly;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JProgressBar;
import javax.swing.Scrollable;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import java.awt.Image;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.hiscore.HiscoreSkill;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.Timer;
import net.runelite.client.ui.PluginPanel;

final class ClanopolyPanel extends PluginPanel {
    private static final Color GOLD = new Color(219, 178, 104);
    private static final Color BACKGROUND = new Color(19, 27, 23);
    private static final Color SURFACE = new Color(31, 44, 36);
    private static final Color BORDER = new Color(70, 86, 71);
    private static final Color PAPER = new Color(243, 232, 206);
    private static final Color MUTED = new Color(182, 198, 177);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
        .withZone(ZoneId.systemDefault());

    private final JTextArea status = textArea();
    private final JTextArea objective = textArea();
    private final JProgressBar progressBar = new JProgressBar();
    private final JTextArea clanUpdate = textArea();
    private final JButton copyUpdate = new JButton("Copy for clan chat");
    private final JPanel updateCard;
    private final JPanel standings = new JPanel();
    private final JLabel objectiveSprite = new JLabel();
    private final SpriteManager sprites;
    private final java.util.Map<String, HiscoreSkill> spriteByName = new java.util.HashMap<>();
    private JsonObject displayedStandings;
    private String displayedObjective;
    private final JPanel drops = new JPanel();
    private JsonArray displayedDrops;
    private final ItemManager items;
    private final JTextArea enrollment = textArea();
    private final JPanel rosterCards = new JPanel();
    private JsonObject displayedRoster;
    private String displayedTeam;
    private String displayedName;
    private final Timer refreshTimer;
    private final JButton connection = new JButton("Connect Discord");
    private final JButton selectEvent = new JButton("Choose event");
    private final JButton board = new JButton("Open board");
    private final Runnable refresh;
    private boolean active;

    ClanopolyPanel(Runnable refresh, Runnable openBoard, Runnable connect, Runnable chooseEvent, SpriteManager sprites, ItemManager items) {
        this.refresh = refresh;
        this.sprites = sprites;
        this.items = items;
        for (HiscoreSkill skill : HiscoreSkill.values()) {
            if (skill.getSpriteId() > 0) spriteByName.put(spriteKey(skill.getName()), skill);
        }
        setLayout(new BorderLayout());
        setBackground(BACKGROUND);
        JPanel content = sidebar();
        JTabbedPane tabs = new JTabbedPane();
        tabs.setBackground(BACKGROUND);
        tabs.setForeground(PAPER);

        JPanel header = card();
        JLabel title = heading("Clanopoly");
        title.setFont(new Font(Font.SERIF, Font.BOLD, 23));
        header.add(title);
        status.setForeground(MUTED);
        status.setText("Set up event tracking to begin.");
        header.add(status);
        header.add(Box.createVerticalStrut(9));
        JButton button = new JButton("Refresh event");
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.setBackground(new Color(58, 79, 64));
        button.setForeground(PAPER);
        button.addActionListener(event -> refresh.run());
        board.setEnabled(false);
        board.addActionListener(event -> openBoard.run());
        JPanel controls = new JPanel(new java.awt.GridLayout(1, 2, 4, 0));
        controls.setAlignmentX(LEFT_ALIGNMENT);
        controls.setOpaque(false);
        controls.add(board);
        button.setText("Refresh");
        controls.add(button);
        controls.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        header.add(controls);
        JButton guide = new JButton("How to play");
        guide.setAlignmentX(LEFT_ALIGNMENT);
        guide.addActionListener(event -> net.runelite.client.util.LinkBrowser.browse(
            "https://clanopoly-api.onrender.com/guide#tiles"));
        header.add(Box.createVerticalStrut(5));
        header.add(guide);
        connection.setAlignmentX(LEFT_ALIGNMENT);
        connection.addActionListener(event -> connect.run());
        selectEvent.setAlignmentX(LEFT_ALIGNMENT);
        selectEvent.setVisible(false);
        selectEvent.addActionListener(event -> chooseEvent.run());
        header.add(Box.createVerticalStrut(5));
        header.add(connection);
        header.add(selectEvent);
        JPanel headerArea = new JPanel(new BorderLayout());
        headerArea.setBackground(BACKGROUND);
        headerArea.setBorder(BorderFactory.createEmptyBorder(10, 5, 6, 5));
        headerArea.add(header);
        add(headerArea, BorderLayout.NORTH);
        JPanel objectiveCard = addSection(content, "Your team", objective);
        progressBar.setAlignmentX(LEFT_ALIGNMENT);
        progressBar.setForeground(GOLD);
        progressBar.setStringPainted(true);
        progressBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
        progressBar.setVisible(false);
        objectiveCard.add(Box.createVerticalStrut(5));
        objectiveCard.add(progressBar);
        objectiveSprite.setAlignmentX(LEFT_ALIGNMENT);
        objectiveSprite.setVisible(false);
        objectiveCard.add(objectiveSprite, 1);
        standings.setOpaque(false);
        standings.setLayout(new BoxLayout(standings, BoxLayout.Y_AXIS));
        standings.setAlignmentX(LEFT_ALIGNMENT);
        JLabel standingsHeading = heading("Standings");
        content.add(Box.createVerticalStrut(10));
        content.add(standingsHeading);
        content.add(standings);
        updateCard = addSection(content, "Clan update", clanUpdate);
        copyUpdate.setAlignmentX(LEFT_ALIGNMENT);
        copyUpdate.addActionListener(event -> {
            try {
                String message = clanUpdate.getText().replaceAll("[\\r\\n]+", " ");
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(message), null);
                copyUpdate.setText("Copied");
            } catch (IllegalStateException | java.awt.HeadlessException ex) {
                copyUpdate.setText("Clipboard unavailable");
            }
        });
        updateCard.add(Box.createVerticalStrut(5));
        updateCard.add(copyUpdate);
        updateCard.setVisible(false);
        JPanel dropCard = card();
        dropCard.add(heading("Recent drops"));
        drops.setOpaque(false);
        drops.setAlignmentX(LEFT_ALIGNMENT);
        drops.setLayout(new BoxLayout(drops, BoxLayout.Y_AXIS));
        dropCard.add(drops);
        content.add(Box.createVerticalStrut(8));
        content.add(dropCard);
        tabs.addTab("Overview", scrollable(content));

        JPanel teams = sidebar();
        JPanel confirmation = card();
        confirmation.add(heading("Your registration"));
        enrollment.setText("Link your event to see the team roster.");
        confirmation.add(enrollment);
        teams.add(confirmation);
        rosterCards.setOpaque(false);
        rosterCards.setAlignmentX(LEFT_ALIGNMENT);
        rosterCards.setLayout(new BoxLayout(rosterCards, BoxLayout.Y_AXIS));
        teams.add(rosterCards);
        tabs.addTab("Teams", scrollable(teams));
        add(tabs, BorderLayout.CENTER);
        refreshTimer = new Timer(2000, event -> refresh.run());
    }

    @Override
    public void onActivate() {
        active = true;
        refresh.run();
        refreshTimer.start();
    }

    @Override
    public void onDeactivate() {
        active = false;
        refreshTimer.stop();
    }

    void refreshIfActive() {
        if (active) {
            refresh.run();
        }
    }

    void connectionControls(boolean connected, boolean pending, boolean multiple) {
        connection.setText(connected ? "Disconnect Discord" : pending ? "Restart connection" : "Connect Discord");
        selectEvent.setVisible(multiple);
    }

    void unavailable(String message) {
        board.setEnabled(false);
        status.setText(message);
        objective.setText("");
        progressBar.setVisible(false);
        standings.removeAll();
        standings.revalidate();
        standings.repaint();
        displayedStandings = null;
        displayedObjective = null;
        objectiveSprite.setVisible(false);
        displayedDrops = null;
        drops.removeAll();
        drops.revalidate();
        drops.repaint();
        updateCard.setVisible(false);
        enrollment.setText(message);
        clearRoster();
    }

    void showEvent(JsonObject event, String signedInName) {
        board.setEnabled(true);
        JsonElement update = event.get("clan_update");
        String message = update != null && !update.isJsonNull() ? update.getAsString() : "";
        if (!message.equals(clanUpdate.getText())) copyUpdate.setText("Copy for clan chat");
        clanUpdate.setText(message);
        updateCard.setVisible(!message.isEmpty());
        String phase = event.get("status").getAsString();
        status.setText("finished".equals(phase) && event.has("winner") && !event.get("winner").isJsonNull()
            ? event.get("winner").getAsString() + " wins"
            : "Connected · " + phase);
        progressBar.setVisible(false);
        showRoster(event, signedInName, phase);
        StringBuilder current = new StringBuilder(event.get("event").getAsString())
            .append("\n").append(event.get("team").getAsString())
            .append(" · ").append(event.get("tile").getAsString());
        if (event.get("jailed").getAsBoolean()) {
            current.append("\nIn Jail");
        }
        if (!"live".equals(phase)) {
            current.append("\n").append("finished".equals(phase) ? "Event finished" : "Waiting for host");
        } else if (event.get("can_roll").getAsBoolean() && !event.get("jailed").getAsBoolean()) {
            current.append("\nReady to roll");
            if (event.has("optional_upgrades") && event.get("optional_upgrades").getAsBoolean()) {
                current.append(" · Upgrades optional");
            }
        } else if (event.has("objective") && event.get("objective").isJsonObject()) {
            JsonObject rule = event.getAsJsonObject("objective");
            current.append("\n").append(rule.get("source").getAsString());
            JsonArray items = rule.getAsJsonArray("items");
            if (items != null && items.size() > 0) {
                current.append("\n");
                for (int i = 0; i < items.size(); i++) {
                    if (i > 0) {
                        current.append(" / ");
                    }
                    current.append(items.get(i).getAsString());
                }
            }
            int progress = event.get("progress").getAsInt();
            int target = rule.get("target").getAsInt();
            progressBar.setMaximum(target);
            progressBar.setValue(progress);
            progressBar.setString(String.format("%,d / %,d", progress, target));
            progressBar.setVisible(true);
        }
        objective.setText(current.toString());

        showStandings(event);
        JsonObject sources = event.getAsJsonObject("team_tile_sources");
        String teamName = event.get("team").getAsString();
        String tile = event.get("tile").getAsString();
        String source = sources == null ? tile : string(sources, teamName, tile);
        if (!source.equals(displayedObjective)) {
            displayedObjective = source;
            showSprite(objectiveSprite, source, () -> source.equals(displayedObjective));
        }

        showDrops(event.getAsJsonArray("drops"));
    }

    private void showDrops(JsonArray recent) {
        if (recent.equals(displayedDrops)) return;
        displayedDrops = recent;
        drops.removeAll();
        if (recent.size() == 0) {
            JTextArea empty = textArea();
            empty.setText("No drops recorded yet.");
            drops.add(empty);
        }
        for (JsonElement row : recent) {
            JsonObject drop = row.getAsJsonObject();
            String item = string(drop, "item", "Loot");
            JTextArea text = textArea();
            text.setText(drop.get("amount").getAsInt() + " × " + item + "\n"
                + drop.get("player").getAsString() + " · " + drop.get("source").getAsString() + " · "
                + TIME.format(Instant.ofEpochSecond(drop.get("occurred_at").getAsLong())));
            JPanel entry = new JPanel(new BorderLayout(5, 0));
            entry.setOpaque(false);
            entry.setAlignmentX(LEFT_ALIGNMENT);
            JsonElement itemId = drop.get("item_id");
            if (items != null && itemId != null && !itemId.isJsonNull()) {
                var image = items.getImage(itemId.getAsInt());
                if (image != null) {
                    JLabel icon = new JLabel();
                    SwingUtilities.invokeLater(() -> image.addTo(icon));
                    entry.add(icon, BorderLayout.WEST);
                }
            }
            entry.add(text, BorderLayout.CENTER);
            drops.add(entry);
            drops.add(Box.createVerticalStrut(5));
        }
        drops.revalidate();
        drops.repaint();
    }

    private static String string(JsonObject data, String key, String fallback) {
        JsonElement value = data.get(key);
        return value == null || value.isJsonNull() ? fallback : value.getAsString();
    }

    private static String spriteKey(String source) {
        return source.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private void showSprite(JLabel label, String source, java.util.function.BooleanSupplier current) {
        label.setVisible(false);
        label.setIcon(null);
        HiscoreSkill skill = spriteByName.get(spriteKey(source));
        if (sprites == null || skill == null) return;
        label.setToolTipText(skill.getName());
        sprites.getSpriteAsync(skill.getSpriteId(), 0, image -> SwingUtilities.invokeLater(() -> {
            if (image == null || !current.getAsBoolean()) return;
            double scale = Math.min(1.0, 28.0 / Math.max(image.getWidth(), image.getHeight()));
            Image icon = scale == 1.0 ? image : image.getScaledInstance(
                Math.max(1, (int) (image.getWidth() * scale)),
                Math.max(1, (int) (image.getHeight() * scale)), Image.SCALE_AREA_AVERAGING);
            label.setIcon(new ImageIcon(icon));
            label.setVisible(true);
        }));
    }

    private void showStandings(JsonObject event) {
        JsonArray ranked = event.getAsJsonArray("teams");
        JsonObject roster = event.getAsJsonObject("roster");
        JsonObject sources = event.getAsJsonObject("team_tile_sources");
        JsonObject snapshot = new JsonObject();
        snapshot.add("teams", ranked);
        snapshot.add("roster", roster);
        snapshot.add("sources", sources);
        snapshot.add("current", event.get("team"));
        if (snapshot.equals(displayedStandings)) return;
        displayedStandings = snapshot;
        standings.removeAll();
        for (JsonElement row : ranked) {
            JsonObject team = row.getAsJsonObject();
            String name = team.get("name").getAsString();
            String tile = team.get("tile").getAsString();
            JPanel card = card();
            JPanel title = new JPanel(new BorderLayout(6, 0));
            title.setOpaque(false);
            title.setAlignmentX(LEFT_ALIGNMENT);
            String teamName = name.equals(event.get("team").getAsString()) ? name + " (your team)" : name;
            JTextArea titleText = textArea();
            titleText.setFont(titleText.getFont().deriveFont(Font.BOLD));
            titleText.setText(teamName);
            title.add(titleText, BorderLayout.CENTER);
            JLabel score = heading(String.format("%,d pts", team.get("score").getAsInt()));
            title.add(score, BorderLayout.EAST);
            card.add(title);

            JsonArray members = roster == null ? null : roster.getAsJsonArray(name);
            String memberList = members == null ? team.get("players").getAsInt() + " registered"
                : members.size() == 0 ? "None registered"
                : StreamSupport.stream(members.spliterator(), false).map(JsonElement::getAsString)
                    .collect(Collectors.joining(", "));
            JTextArea players = textArea();
            players.setForeground(MUTED);
            players.setText("Players: " + memberList);
            card.add(players);

            JPanel location = new JPanel(new BorderLayout(5, 0));
            location.setOpaque(false);
            location.setAlignmentX(LEFT_ALIGNMENT);
            JLabel icon = new JLabel();
            location.add(icon, BorderLayout.WEST);
            JTextArea currentTile = textArea();
            currentTile.setText("Current tile: " + tile);
            location.add(currentTile, BorderLayout.CENTER);
            card.add(Box.createVerticalStrut(5));
            card.add(location);
            String source = sources == null ? tile : string(sources, name, tile);
            showSprite(icon, source, () -> displayedStandings == snapshot);
            standings.add(card);
            standings.add(Box.createVerticalStrut(5));
        }
        standings.revalidate();
        standings.repaint();
    }

    private void showRoster(JsonObject event, String signedInName, String phase) {
        JsonElement rosterElement = event.get("roster");
        JsonElement registered = event.get("registered_name");
        if (rosterElement == null || !rosterElement.isJsonObject() || registered == null || registered.isJsonNull()) {
            enrollment.setText("The event server hasn’t shared its roster yet.");
            clearRoster();
            return;
        }
        String name = registered.getAsString();
        String team = event.get("team").getAsString();
        String tracking;
        if (signedInName == null) {
            tracking = "Log in to RuneScape to check this account.";
        } else if (!ClanopolyPlugin.normalize(signedInName).equals(ClanopolyPlugin.normalize(name))) {
            tracking = "Signed in as " + signedInName + ". Switch to " + name + " to track for this team.";
        } else if ("live".equals(phase)) {
            tracking = "Account matched. Eligible drops count for this team during an active tile visit.";
        } else {
            tracking = "Account matched. " + ("finished".equals(phase) ? "This event has ended." : "Tracking begins when the event goes live.");
        }
        enrollment.setText(name + " · " + team + "\n" + tracking);

        JsonObject roster = rosterElement.getAsJsonObject();
        if (roster.equals(displayedRoster) && team.equals(displayedTeam) && name.equals(displayedName)) {
            return;
        }
        displayedRoster = roster;
        displayedTeam = team;
        displayedName = name;
        rosterCards.removeAll();
        for (var entry : roster.entrySet()) {
            boolean ownTeam = team.equals(entry.getKey());
            JsonArray members = entry.getValue().getAsJsonArray();
            StringBuilder list = new StringBuilder();
            for (JsonElement member : members) {
                String memberName = member.getAsString();
                if (list.length() > 0) list.append('\n');
                list.append(memberName);
                if (ownTeam && name.equals(memberName)) list.append(" (you)");
            }
            JPanel section = card();
            section.add(heading(entry.getKey()));
            JTextArea count = textArea();
            count.setForeground(MUTED);
            count.setText((ownTeam ? "Your team · " : "") + members.size() + " registered");
            section.add(count);
            section.add(Box.createVerticalStrut(5));
            JTextArea names = textArea();
            names.setText(list.length() == 0 ? "No players assigned yet." : list.toString());
            section.add(names);
            rosterCards.add(Box.createVerticalStrut(8));
            rosterCards.add(section);
        }
        rosterCards.revalidate();
        rosterCards.repaint();
    }

    private void clearRoster() {
        if (displayedRoster == null) return;
        displayedRoster = null;
        rosterCards.removeAll();
        rosterCards.revalidate();
        rosterCards.repaint();
    }

    private static JPanel sidebar() {
        JPanel content = new SidebarContent();
        content.setBackground(BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(6, 5, 12, 5));
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        return content;
    }

    private static JScrollPane scrollable(JPanel content) {
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(14);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        return scroll;
    }

    private static JLabel heading(String title) {
        JLabel label = new JLabel(title);
        label.setAlignmentX(LEFT_ALIGNMENT);
        label.setForeground(GOLD);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 14f));
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 5, 0));
        return label;
    }

    private static JTextArea textArea() {
        JTextArea area = new JTextArea();
        area.setAlignmentX(LEFT_ALIGNMENT);
        area.setEditable(false);
        area.setOpaque(false);
        area.setForeground(PAPER);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }

    private static JPanel addSection(JPanel parent, String title, JTextArea area) {
        JPanel section = card();
        section.add(heading(title));
        section.add(area);
        parent.add(Box.createVerticalStrut(8));
        parent.add(section);
        return section;
    }

    private static JPanel card() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setBackground(SURFACE);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER),
            BorderFactory.createEmptyBorder(9, 9, 9, 9)));
        return panel;
    }
    private static final class SidebarContent extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return new Dimension(190, 420); }
        @Override public int getScrollableUnitIncrement(Rectangle bounds, int axis, int direction) { return 14; }
        @Override public int getScrollableBlockIncrement(Rectangle bounds, int axis, int direction) {
            return Math.max(14, bounds.height - 14);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

}
