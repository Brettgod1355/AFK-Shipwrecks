/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.LinkBrowser;

/**
 * The sidebar: every salvaging hotspot, filtered and sorted from two dropdowns, each with buttons
 * to show it on the world map, route there with the Shortest Path plugin, pin it as a favorite
 * and mark it for the automatic route when boarding. Above the list, each under a heading that folds
 * it away: the tools (a test alert, forgetting the learned rates, clearing the route), the nearest
 * docks with their own Map and Route, and the session totals. The Sorting tab holds the inventory
 * marks; the Tips tab, "Find a setting" and the tips.
 * <p>
 * Swing only. Anything that touches the game or the settings goes back through {@link Actions} so
 * the plugin can run it on the client thread.
 */
public class SalvagingSpotPanel extends PluginPanel
{
	/** What the buttons and dropdowns do; the plugin provides it. */
	public interface Actions
	{
		void showOnMap(SalvagingSpot spot);

		void routeTo(SalvagingSpot spot);

		void clearRoute();

		void showDockOnMap(Mooring dock);

		void routeToDock(Mooring dock);

		/** The dropdown changed; the key is one of the {@link SpotList} filters or a wreck name. */
		void filterChanged(String filterKey);

		void sortChanged(boolean nearestFirst);

		void favoriteChanged(SalvagingSpot spot, boolean favorite);

		/** The spot marked for the automatic route, or null for none. */
		void autoRouteChanged(SalvagingSpot spot);

		void testAlert();

		void forgetLearnedRates();

		/** Add an item typed by name to one of the sorting lists. */
		void sortItemAdd(String name, SortRule rule);

		/** The × on a row: a mark comes off; a default entry is taken out of the defaults until marked again. */
		void sortItemRemove(int itemId, boolean fromDefaults);

		/** The player agreed to add the suggested drops to their Drop list. */
		void addSuggestedDrops();

		/** A block of the Spots tab was opened or folded away; the key is one of the {@code FOLD_} names. */
		void foldChanged(String fold, boolean open);
	}

	/** The foldable blocks of the Spots tab, by the key their state is remembered under. */
	static final String FOLD_TOOLS = "tools";
	static final String FOLD_DOCKS = "docks";
	static final String FOLD_SESSION = "session";

	/** The sidebar's fixed colors; the sorting list headings follow the settings, see {@link #setSortColors}. */
	private final Color inLevel = Palette.SIDEBAR_IN_LEVEL;
	private final Color belowLevel = Palette.SIDEBAR_BELOW_LEVEL;
	private final Color marked = Palette.SIDEBAR_MARKED;
	private final Color good = Palette.GOOD;
	private final Map<SortRule, Color> sortColors = new EnumMap<>(SortRule.class);
	private Map<SortRule, List<String[]>> lastSortLists = new EnumMap<>(SortRule.class);
	/** Text widths that wrap inside the panel: the top block, and a row with its own padding. */
	private static final int TOP_TEXT_WIDTH = 190;
	static final String DISCORD_URL = "https://discord.gg/c85DK83jWx";
	static final String GITHUB_URL = "https://github.com/Brettgod1355/AFK-Shipwrecks";
	/**
	 * Where the Feedback tab's GitHub button goes: the issues list, which anyone can read without a
	 * GitHub account; "New issue" there asks them to sign in (owner, 2026-10-08: "Point it to the issues
	 * list instead"). The new-issue form itself sends a signed-out visitor straight to GitHub's login.
	 */
	static final String GITHUB_ISSUES_URL = GITHUB_URL + "/issues";
	/** The repository's wiki, linked from the top of the Tips tab (owner, 2026-10-17). */
	static final String WIKI_URL = GITHUB_URL + "/wiki";
	static final String WIKI_LINK_TEXT = "Full guide on the wiki";
	/** The Feedback tab's words (owner's draft, 2026-10-08, lightly reworded). */
	static final String FEEDBACK_TEXT = "Help make AFK Shipwrecks better. Got an idea, or found something that is not "
		+ "working right? Open an issue on GitHub, or tell me about it on Discord.";
	/** The logos on the Feedback tab's two big buttons, larger than the title's. */
	static final int FEEDBACK_ICON_SIZE = 28;
	private static final int FEEDBACK_BUTTON_HEIGHT = 48;
	/** The logos' size beside the title, and the square black buttons they sit in, in pixels. */
	static final int LINK_ICON_SIZE = 16;
	private static final int LINK_BUTTON_SIZE = 24;
	private static final int ROW_TEXT_WIDTH = 172;
	private static final String[][] FILTERS = {
		{SpotList.FILTER_ALL, "All wrecks"},
		{SpotList.FILTER_MY_LEVEL, "Spots I can salvage"},
		{SpotList.FILTER_FAVORITES, "Favorites"},
	};

	private final Actions actions;
	private final JComboBox<String> filter = new JComboBox<>();
	private final JComboBox<String> sort = new JComboBox<>();
	private final JPanel list = new JPanel();
	private final JLabel levelNote = new JLabel();
	private final JLabel status = new JLabel();
	/** Two boxes (owner, 2026-10-03: "separate these into their own boxes"): the port, and the mooring. */
	private final JPanel portBlock = new JPanel(new BorderLayout(0, 4));
	private final JLabel portLabel = new JLabel();
	private final JPanel mooringBlock = new JPanel(new BorderLayout(0, 4));
	private final JLabel mooringLabel = new JLabel();
	private final JLabel statsLabel = new JLabel();
	private final JPanel sortLists = new JPanel();
	private final JTextField sortName = new JTextField();
	private final JComboBox<String> sortRule = new JComboBox<>();
	private final List<String> filterKeys = new ArrayList<>();
	private final Set<SalvagingSpot> favorites = EnumSet.noneOf(SalvagingSpot.class);
	/** The distance label of each listed row, updated in place as the player moves. */
	private final List<SalvagingSpot> shown = new ArrayList<>();
	private final List<JLabel> shownDistance = new ArrayList<>();
	private int sailingLevel;
	private SalvagingSpot picked;
	private SalvagingSpot autoRoute;
	/**
	 * The nearest port the player can use (where the crew bank the hold), the nearest mooring of
	 * any kind they can use, and the nearest of all when that is yet another (owner, 2026-10-03).
	 */
	private Mooring port;
	private Mooring mooring;
	private Mooring nearestDock;
	/** The port's and the mooring's Map and Route buttons; a row is hidden when it has no dock to act on. */
	private JPanel portButtons;
	private JPanel mooringButtons;
	private WorldPoint position;
	/** Sailing distances from the player to each spot and dock; empty when the sea is out of reach. */
	private Map<SalvagingSpot, Integer> seaToSpots = Collections.emptyMap();
	private Map<Mooring, Integer> seaToDocks = Collections.emptyMap();
	/** Whether the player is on the water, when the way to a dock is sailed rather than walked. */
	private boolean atSea;
	private boolean dockShownSetting = true;
	/** Set while the dropdowns are being put to a stored value, so that does not count as a choice. */
	private boolean loading;
	/** The Spots tab's foldable blocks (owner, 2026-10-07: "de clutter"), by their {@code FOLD_} key. */
	private final Map<String, Fold> folds = new LinkedHashMap<>();
	private final JPanel docksContent = new JPanel();
	/** Every setting, for "Find a setting" in the Tips tab; given by the plugin. */
	private List<SettingsSearch.Entry> settings = Collections.emptyList();
	private final JTextField settingsQuery = new JTextField();
	private final JPanel settingsFound = new JPanel();

	public SalvagingSpotPanel(Actions actions)
	{
		super();
		this.actions = actions;
		setLayout(new BorderLayout(0, 8));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

		JPanel top = new JPanel();
		top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
		top.setBackground(ColorScheme.DARK_GRAY_COLOR);

		JLabel title = new JLabel("AFK Shipwrecks");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		// The community and the code, one click from the title (owner, 2026-10-04).
		JPanel links = new JPanel(new GridLayout(1, 2, 4, 0));
		links.setOpaque(false);
		links.add(link("discord_white.png", "discord_blurple.png", "AFK Shipwrecks on Discord: ask a question, make a suggestion or report a bug", DISCORD_URL));
		links.add(link("github_white.png", "github_green.png", "AFK Shipwrecks on GitHub: code, bug reports and requests", GITHUB_URL));
		JPanel titleRow = new JPanel(new BorderLayout());
		titleRow.setOpaque(false);
		titleRow.add(title, BorderLayout.WEST);
		titleRow.add(links, BorderLayout.EAST);
		titleRow.setAlignmentX(LEFT_ALIGNMENT);
		titleRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, LINK_BUTTON_SIZE));
		top.add(titleRow);
		top.add(Box.createVerticalStrut(6));
		// The tools sit at the top so they are not buried under the spot list (owner, 2026-10-02), in a
		// block that can be folded away (owner, 2026-10-07).
		top.add(fold(FOLD_TOOLS, "Tools", toolsBlock(), false));
		top.add(Box.createVerticalStrut(8));

		for (String[] choice : FILTERS)
		{
			filterKeys.add(choice[0]);
			filter.addItem(choice[1]);
		}
		for (ShipwreckType type : ShipwreckType.values())
		{
			filterKeys.add(type.name());
			filter.addItem(SalvagingSpot.salvageName(type) + "  (level " + type.getSailingLevel() + ")");
		}
		dropdown(filter, "Which spots to list.");
		filter.addActionListener(e ->
		{
			rebuild();
			if (!loading)
			{
				actions.filterChanged(filterKey());
			}
		});
		top.add(filter);
		top.add(Box.createVerticalStrut(4));

		sort.addItem("Sort: by wreck");
		sort.addItem("Sort: nearest first");
		dropdown(sort, "Nearest first orders the list by the distance from where you are.");
		sort.addActionListener(e ->
		{
			rebuild();
			if (!loading)
			{
				actions.sortChanged(nearestFirst());
			}
		});
		top.add(sort);
		top.add(Box.createVerticalStrut(6));

		small(levelNote);
		top.add(levelNote);
		top.add(Box.createVerticalStrut(4));

		// What Map and Route do is in the Tips tab (moved there 2026-10-07 to shorten this tab).
		small(status);
		top.add(status);
		top.add(Box.createVerticalStrut(6));

		// The dock you can use comes first; the banking dock, usually further, under it (owner, 2026-10-03).
		JButton mooringMap = button("Map", "Show the nearest dock you can use on the world map.");
		mooringMap.addActionListener(e -> withDock(mooring, actions::showDockOnMap));
		JButton mooringRoute = button("Route", "Ask the Shortest Path plugin to draw a route to the nearest dock you can use.");
		mooringRoute.addActionListener(e -> withDock(mooring, actions::routeToDock));
		mooringButtons = buttons(mooringMap, mooringRoute);
		dockBox(mooringBlock, mooringLabel, mooringButtons);
		docksContent.setLayout(new BoxLayout(docksContent, BoxLayout.Y_AXIS));
		docksContent.setOpaque(false);
		docksContent.add(mooringBlock);
		docksContent.add(Box.createVerticalStrut(4));
		JButton portMap = button("Map", "Show the nearest dock where your crew bank the hold on the world map.");
		portMap.addActionListener(e -> withDock(port, actions::showDockOnMap));
		JButton portRoute = button("Route", "Ask the Shortest Path plugin to draw a route to the nearest dock where your crew bank the hold.");
		portRoute.addActionListener(e -> withDock(port, actions::routeToDock));
		portButtons = buttons(portMap, portRoute);
		dockBox(portBlock, portLabel, portButtons);
		docksContent.add(portBlock);
		top.add(fold(FOLD_DOCKS, "Docks", docksContent, true));
		top.add(Box.createVerticalStrut(6));

		small(statsLabel);
		top.add(fold(FOLD_SESSION, "Session", statsLabel, true));
		// Until there is a dock to name or a session to sum up, their headings stay hidden.
		folds.get(FOLD_DOCKS).setVisible(false);
		folds.get(FOLD_SESSION).setVisible(false);

		list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
		list.setBackground(ColorScheme.DARK_GRAY_COLOR);

		// Three tabs: the spots and tools, inventory sorting, and the tips.
		JPanel spotsTab = new JPanel(new BorderLayout(0, 8));
		spotsTab.setBackground(ColorScheme.DARK_GRAY_COLOR);
		spotsTab.add(top, BorderLayout.NORTH);
		spotsTab.add(list, BorderLayout.CENTER);

		JPanel display = new JPanel(new BorderLayout());
		display.setBackground(ColorScheme.DARK_GRAY_COLOR);
		MaterialTabGroup tabs = new MaterialTabGroup(display);
		tabs.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
		// Four tabs side by side with the spare width shared between them: the group's own flow layout
		// spaces three widely and wraps a fourth onto a hidden second line (found rendering the panel,
		// 2026-10-08).
		tabs.setLayout(new BoxLayout(tabs, BoxLayout.X_AXIS));
		MaterialTab spots = new CompactTab("Spots", tabs, spotsTab);
		MaterialTab[] all = {spots, new CompactTab("Sorting", tabs, sortBlock()), new CompactTab("Tips", tabs, tipsBlock()),
			new CompactTab("Feedback", tabs, feedbackBlock())};
		for (int i = 0; i < all.length; i++)
		{
			if (i > 0)
			{
				tabs.add(Box.createHorizontalGlue());
			}
			tabs.addTab(all[i]);
		}
		tabs.select(spots);
		add(tabs, BorderLayout.NORTH);
		add(display, BorderLayout.CENTER);

		rebuild();
	}

	/**
	 * The Feedback tab: a line asking for ideas and bug reports, and two big buttons that open a new
	 * GitHub issue or the Discord invite in the browser. Nothing is sent from the plugin itself, so the
	 * plugin needs no third-party data warning (owner, 2026-10-08: "I don't want an IP warning on this
	 * plugin").
	 */
	private JPanel feedbackBlock()
	{
		JPanel block = new JPanel();
		block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
		block.setBackground(ColorScheme.DARK_GRAY_COLOR);

		JLabel heading = new JLabel("Feedback");
		heading.setFont(FontManager.getRunescapeBoldFont());
		heading.setForeground(Color.WHITE);
		heading.setAlignmentX(LEFT_ALIGNMENT);
		block.add(heading);
		block.add(Box.createVerticalStrut(4));
		JLabel words = new JLabel(html(FEEDBACK_TEXT, TOP_TEXT_WIDTH));
		small(words);
		block.add(words);
		block.add(Box.createVerticalStrut(10));
		block.add(bigLink("github_white.png", "github_green.png", "Tell me on GitHub",
			"Opens the AFK Shipwrecks issues on GitHub in your browser", GITHUB_ISSUES_URL));
		block.add(Box.createVerticalStrut(8));
		block.add(bigLink("discord_white.png", "discord_blurple.png", "Tell me on Discord",
			"Opens the AFK Shipwrecks Discord in your browser", DISCORD_URL));
		return block;
	}

	/**
	 * A full-width black button with a brand logo and a few words, the larger kin of the title's link
	 * buttons: the logo turns to its brand color while the mouse is over it.
	 */
	private static JPanel bigLink(String restingFile, String hoverFile, String text, String tooltip, String url)
	{
		BufferedImage restingLogo = logo(restingFile, FEEDBACK_ICON_SIZE);
		ImageIcon resting = new ImageIcon(restingLogo);
		ImageIcon hovered = new ImageIcon(logoLike(hoverFile, restingLogo));
		JLabel label = new JLabel(text, resting, JLabel.LEFT);
		label.setIconTextGap(10);
		label.setFont(FontManager.getRunescapeBoldFont());
		label.setForeground(Color.WHITE);

		JPanel button = new JPanel(new BorderLayout());
		button.setBackground(Color.BLACK);
		button.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
		button.add(label, BorderLayout.CENTER);
		button.setAlignmentX(LEFT_ALIGNMENT);
		button.setPreferredSize(new Dimension(0, FEEDBACK_BUTTON_HEIGHT));
		button.setMaximumSize(new Dimension(Integer.MAX_VALUE, FEEDBACK_BUTTON_HEIGHT));
		button.setToolTipText(tooltip);
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		button.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				LinkBrowser.browse(url);
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				label.setIcon(hovered);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				label.setIcon(resting);
			}
		});
		return button;
	}

	/** The wiki link at the top of the Tips tab: opens the wiki in the browser, like the Feedback tab's buttons. */
	static JLabel wikiLink()
	{
		JLabel link = new JLabel("<html><u>" + WIKI_LINK_TEXT + "</u></html>");
		// The regular font, the size of the headings, so it stands out (owner, 2026-10-17: "larger text").
		link.setFont(FontManager.getRunescapeFont());
		link.setForeground(Palette.SIDEBAR_LINK);
		link.setAlignmentX(LEFT_ALIGNMENT);
		link.setToolTipText("Opens the AFK Shipwrecks wiki on GitHub in your browser: every feature and setting explained");
		link.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		link.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				LinkBrowser.browse(WIKI_URL);
			}
		});
		return link;
	}

	/** The wiki link, "Find a setting" and the tips, in their own tab. */
	private JPanel tipsBlock()
	{
		JPanel block = new JPanel();
		block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
		block.setBackground(ColorScheme.DARK_GRAY_COLOR);

		block.add(wikiLink());
		block.add(Box.createVerticalStrut(10));

		JLabel heading = new JLabel("Find a setting");
		heading.setFont(FontManager.getRunescapeBoldFont());
		heading.setForeground(Color.WHITE);
		heading.setAlignmentX(LEFT_ALIGNMENT);
		block.add(heading);
		block.add(Box.createVerticalStrut(4));
		settingsQuery.setFont(FontManager.getRunescapeSmallFont());
		settingsQuery.setToolTipText("Type a word or two, such as banner, sound or color.");
		settingsQuery.setAlignmentX(LEFT_ALIGNMENT);
		settingsQuery.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		settingsQuery.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				showSettingsFound();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				showSettingsFound();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				showSettingsFound();
			}
		});
		block.add(settingsQuery);
		block.add(Box.createVerticalStrut(4));
		settingsFound.setLayout(new BoxLayout(settingsFound, BoxLayout.Y_AXIS));
		settingsFound.setOpaque(false);
		settingsFound.setAlignmentX(LEFT_ALIGNMENT);
		block.add(settingsFound);
		block.add(Box.createVerticalStrut(10));

		JLabel tipsHeading = new JLabel("Tips");
		tipsHeading.setFont(FontManager.getRunescapeBoldFont());
		tipsHeading.setForeground(Color.WHITE);
		tipsHeading.setAlignmentX(LEFT_ALIGNMENT);
		block.add(tipsHeading);
		block.add(Box.createVerticalStrut(4));
		JLabel body = new JLabel(SalvagingTips.html(TOP_TEXT_WIDTH));
		small(body);
		body.setAlignmentX(LEFT_ALIGNMENT);
		block.add(body);
		return block;
	}

	/** Test alert, Forget rates and Clear route, at the top of the Spots tab. */
	private JPanel toolsBlock()
	{
		JButton test = button("Test alert", "Send the full-hold notification now, with the banner, so you can check "
			+ "the sound and popup you set up.");
		test.addActionListener(e -> actions.testAlert());
		JButton forget = button("Forget rates", "Throw away what the timer has learned about how fast your "
			+ "crew salvage each wreck. It starts again from the published tables.");
		forget.addActionListener(e -> actions.forgetLearnedRates());
		JPanel pair = buttons(test, forget);
		pair.setAlignmentX(LEFT_ALIGNMENT);
		pair.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		JButton clear = button("Clear route", "Take down the Shortest Path route.");
		clear.addActionListener(e -> actions.clearRoute());
		clear.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		JPanel tools = new JPanel();
		tools.setLayout(new BoxLayout(tools, BoxLayout.Y_AXIS));
		tools.setOpaque(false);
		tools.add(pair);
		tools.add(Box.createVerticalStrut(4));
		tools.add(clear);
		return tools;
	}

	/** The four sorting lists with a remove button per item, and a row to add one by name. */
	private JPanel sortBlock()
	{
		JPanel block = new JPanel();
		block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
		block.setBackground(ColorScheme.DARK_GRAY_COLOR);
		block.setAlignmentX(LEFT_ALIGNMENT);

		JLabel title = new JLabel("Inventory sorting");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		title.setAlignmentX(LEFT_ALIGNMENT);
		block.add(title);
		JLabel note = new JLabel(html("Boxes round inventory items on your boat at a salvaging spot: keep, deposit, alch or "
			+ "drop. Unmarked items sort themselves by the rules in Tips; mark one by "
			+ "shift-right-clicking it, or type its name here.", TOP_TEXT_WIDTH));
		small(note);
		block.add(note);
		block.add(Box.createVerticalStrut(4));

		for (SortRule rule : SortRule.values())
		{
			sortRule.addItem(rule.getLabel());
		}
		dropdown(sortRule, "Which list the typed item goes in.");
		sortName.setFont(FontManager.getRunescapeSmallFont());
		sortName.setToolTipText("An item's name, as the game spells it.");
		sortName.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		sortName.setAlignmentX(LEFT_ALIGNMENT);
		JButton add = button("Add", "Add the named item to the chosen list.");
		add.addActionListener(e ->
		{
			actions.sortItemAdd(sortName.getText(), SortRule.values()[Math.max(0, sortRule.getSelectedIndex())]);
			sortName.setText("");
		});
		sortName.addActionListener(add.getActionListeners()[0]);
		block.add(sortName);
		block.add(Box.createVerticalStrut(4));
		JPanel addRow = new JPanel(new BorderLayout(6, 0));
		addRow.setOpaque(false);
		addRow.add(sortRule, BorderLayout.CENTER);
		addRow.add(add, BorderLayout.EAST);
		addRow.setAlignmentX(LEFT_ALIGNMENT);
		addRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		block.add(addRow);
		block.add(Box.createVerticalStrut(4));
		JButton suggested = button("Add suggested drops", "Add " + SuggestedDrops.ITEMS.size() + " items most players drop "
			+ "to your Drop list. Asks first; items you have already put in a list are left alone.");
		suggested.addActionListener(e -> confirmSuggestedDrops(suggested));
		suggested.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		block.add(suggested);
		block.add(Box.createVerticalStrut(8));

		sortLists.setLayout(new BoxLayout(sortLists, BoxLayout.Y_AXIS));
		sortLists.setBackground(ColorScheme.DARK_GRAY_COLOR);
		sortLists.setAlignmentX(LEFT_ALIGNMENT);
		block.add(sortLists);
		return block;
	}

	/**
	 * The sorting lists: the player's marks with item names (each row {id, name}) and the default
	 * deposits (a third element says so), listed alike (owner, 2026-10-03). Safe to call from any thread.
	 */
	public void setSortLists(Map<SortRule, List<String[]>> lists)
	{
		SwingUtilities.invokeLater(() ->
		{
			lastSortLists = lists;
			sortLists.removeAll();
			Map<SortRule, Color> colors = sortColors;
			for (SortRule rule : SortRule.values())
			{
				List<String[]> rows = lists.get(rule);
				int count = rows == null ? 0 : rows.size();
				JLabel heading = new JLabel(rule.getLabel() + (count == 0 ? ": nothing marked" : ": " + count + " marked"));
				heading.setFont(FontManager.getRunescapeBoldFont());
				heading.setForeground(colors.getOrDefault(rule, Color.WHITE));
				heading.setAlignmentX(LEFT_ALIGNMENT);
				sortLists.add(heading);
				if (rows != null)
				{
					for (String[] row : rows)
					{
						JPanel line = new JPanel(new BorderLayout(4, 0));
						line.setOpaque(false);
						line.setAlignmentX(LEFT_ALIGNMENT);
						line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));
						// A third element marks a default entry: listed like a mark, taken off like one.
						boolean isDefault = row.length > 2;
						JLabel name = new JLabel(row[1]);
						small(name);
						name.setForeground(Color.WHITE);
						JButton remove = button("×", isDefault ? "Take " + row[1] + " out of the defaults; marking it again brings it back."
							: "Take " + row[1] + " off the list.");
						remove.setMargin(new Insets(0, 4, 0, 4));
						int id = Integer.parseInt(row[0]);
						remove.addActionListener(e -> actions.sortItemRemove(id, isDefault));
						line.add(name, BorderLayout.CENTER);
						line.add(remove, BorderLayout.EAST);
						sortLists.add(line);
					}
				}
				sortLists.add(Box.createVerticalStrut(8));
			}
			sortLists.revalidate();
			sortLists.repaint();
		});
	}

	// ---- What the plugin tells the panel; all safe to call from any thread ----

	/** The four sorting colors from the settings, for the list headings. Transparency is dropped; the sidebar is opaque. */
	public void setSortColors(Map<SortRule, Color> sorting)
	{
		SwingUtilities.invokeLater(() ->
		{
			sortColors.clear();
			for (Map.Entry<SortRule, Color> entry : sorting.entrySet())
			{
				sortColors.put(entry.getKey(), opaque(entry.getValue()));
			}
			setSortLists(lastSortLists);
		});
	}

	private static Color opaque(Color color)
	{
		return new Color(color.getRed(), color.getGreen(), color.getBlue());
	}

	/** Recolors the levels for the player's Sailing level. */
	public void setSailingLevel(int level)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (level != sailingLevel)
			{
				sailingLevel = level;
				rebuild();
			}
		});
	}

	/**
	 * Shows what happened after a button press, or why it could not: in red for a problem such as
	 * Shortest Path not being installed. Null clears it.
	 */
	public void setStatus(String text, boolean problem)
	{
		SwingUtilities.invokeLater(() ->
		{
			status.setText(text == null ? "" : html(text, TOP_TEXT_WIDTH));
			status.setForeground(problem ? belowLevel : good);
		});
	}

	/** Highlights the spot last sent to the map or routed to. */
	public void setPicked(SalvagingSpot spot)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (spot != picked)
			{
				picked = spot;
				rebuild();
			}
		});
	}

	/** Puts the dropdowns to the remembered choices without reporting them back as new choices. */
	public void setChoices(String filterKey, boolean nearestFirst)
	{
		SwingUtilities.invokeLater(() ->
		{
			loading = true;
			try
			{
				int index = filterKeys.indexOf(SpotList.validFilter(filterKey));
				filter.setSelectedIndex(Math.max(0, index));
				sort.setSelectedIndex(nearestFirst ? 1 : 0);
			}
			finally
			{
				loading = false;
			}
		});
	}

	public void setFavorites(Set<SalvagingSpot> spots)
	{
		SwingUtilities.invokeLater(() ->
		{
			favorites.clear();
			favorites.addAll(spots);
			rebuild();
		});
	}

	/** The spot marked for the automatic route, or null. */
	public void setAutoRoute(SalvagingSpot spot)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (spot != autoRoute)
			{
				autoRoute = spot;
				rebuild();
			}
		});
	}

	/**
	 * Where the player is in the top-level world, or null when unknown. Distances are updated in
	 * place; the list is only rebuilt when the order changes.
	 */
	public void setPosition(WorldPoint point)
	{
		SwingUtilities.invokeLater(() ->
		{
			position = point;
			refreshDock();
			if (nearestFirst() && !arranged().equals(shown))
			{
				rebuild();
			}
			else
			{
				refreshDistances();
			}
		});
	}

	/**
	 * The nearest port the player can disembark at (null when none), the nearest mooring of any
	 * kind they can disembark at (null when none), and the nearest dock of all, which is named
	 * with what it needs when it is yet another. Safe to call from any thread.
	 */
	public void setDocks(Mooring nearestPort, Mooring nearestMooring, Mooring nearest)
	{
		SwingUtilities.invokeLater(() ->
		{
			port = nearestPort;
			mooring = nearestMooring;
			nearestDock = nearest;
			refreshDock();
		});
	}

	/**
	 * Sailing distances from where the player is, in tiles, {@link SeaMap#UNREACHABLE} where no sea
	 * joins them; empty maps when the player is too far from the water for any. Safe to call from
	 * any thread.
	 */
	public void setSeaDistances(Map<SalvagingSpot, Integer> spots, Map<Mooring, Integer> docks, boolean onTheWater)
	{
		SwingUtilities.invokeLater(() ->
		{
			seaToSpots = spots;
			seaToDocks = docks;
			atSea = onTheWater;
			refreshDock();
			if (nearestFirst() && !arranged().equals(shown))
			{
				rebuild();
			}
			else
			{
				refreshDistances();
			}
		});
	}

	/** Whether the nearest dock block is shown at all (a setting). */
	public void setDockShown(boolean shown)
	{
		SwingUtilities.invokeLater(() ->
		{
			dockShownSetting = shown;
			showDockBoxes(shown);
			revalidate();
		});
	}

	/** The session line, already worded; empty hides it. */
	public void setStats(String text)
	{
		SwingUtilities.invokeLater(() ->
		{
			boolean any = text != null && !text.isEmpty();
			statsLabel.setText(any ? html(text, TOP_TEXT_WIDTH) : "");
			// No session yet: no Session heading over an empty block.
			folds.get(FOLD_SESSION).setVisible(any);
		});
	}

	/**
	 * Opens or folds the Spots tab's blocks as the character logged in left them. A block with no
	 * stored choice keeps its default.
	 */
	public void setFolds(Map<String, Boolean> open)
	{
		SwingUtilities.invokeLater(() ->
		{
			for (Map.Entry<String, Fold> fold : folds.entrySet())
			{
				Boolean stored = open.get(fold.getKey());
				fold.getValue().setOpen(stored == null ? fold.getValue().openByDefault : stored);
			}
			revalidate();
		});
	}

	/** Every setting the player can see, for "Find a setting". */
	public void setSettings(List<SettingsSearch.Entry> entries)
	{
		SwingUtilities.invokeLater(() ->
		{
			settings = entries;
			showSettingsFound();
		});
	}

	// ---- Internals ----

	private String filterKey()
	{
		int index = filter.getSelectedIndex();
		return index < 0 ? SpotList.FILTER_ALL : filterKeys.get(index);
	}

	private boolean nearestFirst()
	{
		return sort.getSelectedIndex() == 1;
	}

	private List<SalvagingSpot> arranged()
	{
		if (nearestFirst() && !seaToSpots.isEmpty())
		{
			return SpotList.arrange(filterKey(), sailingLevel, favorites, true, this::seaOrder);
		}
		// Off the water the sea distances are unknown, so the order falls back to the straight line.
		return SpotList.arrange(filterKey(), sailingLevel, favorites, nearestFirst(), position);
	}

	/** Sailing distance for ordering: spots the sea does not reach go last. */
	private int seaOrder(SalvagingSpot spot)
	{
		Integer bySea = seaToSpots.get(spot);
		return bySea == null || bySea < 0 ? Integer.MAX_VALUE : bySea;
	}

	private static void withDock(Mooring dock, Consumer<Mooring> action)
	{
		if (dock != null)
		{
			action.accept(dock);
		}
	}

	/** Dresses one dock box: the text in the middle, Map and Route under it. */
	private static void dockBox(JPanel block, JLabel label, JPanel buttons)
	{
		block.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		block.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
		block.setAlignmentX(LEFT_ALIGNMENT);
		block.setMaximumSize(new Dimension(Integer.MAX_VALUE, 140));
		small(label);
		label.setForeground(Color.WHITE);
		block.add(label, BorderLayout.CENTER);
		block.add(buttons, BorderLayout.SOUTH);
		block.setVisible(false);
	}

	/** Shows or hides the two dock boxes as the setting and what is known allow. */
	private void showDockBoxes(boolean shown)
	{
		boolean known = position != null && (port != null || mooring != null || nearestDock != null);
		mooringBlock.setVisible(shown && known);
		// The banking box is left out when the dock you can use is itself one where the crew bank the hold.
		portBlock.setVisible(shown && known && (port == null || port != mooring));
		// No heading over nothing: the Docks block shows only with a dock to name.
		folds.get(FOLD_DOCKS).setVisible(shown && known);
		revalidate();
	}

	private void refreshDock()
	{
		if (position == null || (port == null && mooring == null && nearestDock == null))
		{
			portLabel.setText("");
			mooringLabel.setText("");
			showDockBoxes(dockShownSetting);
			return;
		}
		StringBuilder mooringText = new StringBuilder();
		if (mooring != null)
		{
			mooringText.append("<b>Nearest dock you can use:</b> ").append(mooring.getDisplayName())
				.append("<br>").append(dockDistance(mooring));
			if (mooring == port)
			{
				mooringText.append(" · your crew bank the hold here");
			}
		}
		else
		{
			mooringText.append("<b>No dock you can use yet.</b>");
		}
		if (nearestDock != null && nearestDock != port && nearestDock != mooring)
		{
			mooringText.append("<br><i>Nearer but not yet: ").append(nearestDock.getDisplayName()).append(", ")
				.append(dockDistance(nearestDock)).append(": needs ").append(nearestDock.requirementText()).append(".</i>");
		}
		StringBuilder portText = new StringBuilder();
		if (port != null)
		{
			portText.append("<b>Nearest dock where your crew bank the hold:</b> ").append(port.getDisplayName())
				.append("<br>").append(dockDistance(port));
		}
		else
		{
			portText.append("<b>No dock where your crew could bank the hold yet.</b>");
		}
		portButtons.setVisible(port != null);
		mooringButtons.setVisible(mooring != null);
		portLabel.setText(html(portText.toString(), ROW_TEXT_WIDTH));
		mooringLabel.setText(html(mooringText.toString(), ROW_TEXT_WIDTH));
		showDockBoxes(dockShownSetting);
	}

	private void refreshDistances()
	{
		for (int i = 0; i < shown.size(); i++)
		{
			shownDistance.get(i).setText(distanceText(shown.get(i)));
		}
	}

	/** The sailing distance to a spot, or nothing when the player is too far from the sea to have one. */
	private String distanceText(SalvagingSpot spot)
	{
		Integer bySea = seaToSpots.get(spot);
		return bySea == null || bySea < 0 ? "" : tiles(bySea) + " by sea";
	}

	/** On the water a dock is so many tiles' sailing away; on land it is walked to, so a straight line has to do. */
	private String dockDistance(Mooring dock)
	{
		Integer bySea = atSea ? seaToDocks.get(dock) : null;
		return bySea != null && bySea >= 0 ? tiles(bySea) + " by sea" : tiles(dock.tilesFrom(position)) + " in a straight line";
	}

	private static String tiles(int tiles)
	{
		return tiles == 1 ? "1 tile" : String.format("%,d tiles", tiles);
	}

	private void rebuild()
	{
		list.removeAll();
		shown.clear();
		shownDistance.clear();
		levelNote.setText(html(sailingLevel > 0 ? "Your Sailing level: " + sailingLevel
			: "Log in to see which spots you can salvage.", TOP_TEXT_WIDTH));
		for (SalvagingSpot spot : arranged())
		{
			list.add(row(spot));
			list.add(Box.createVerticalStrut(6));
			shown.add(spot);
		}
		if (shown.isEmpty())
		{
			String why;
			if (SpotList.FILTER_FAVORITES.equals(filterKey()))
			{
				why = "No favorites yet. Press the star on a spot to pin it here and to the top of every list.";
			}
			else if (sailingLevel > 0)
			{
				why = "No spot is within your level yet. Small salvage opens at level 15.";
			}
			else
			{
				why = "Log in, and the spots within your level are listed here.";
			}
			JLabel none = new JLabel(html(why, TOP_TEXT_WIDTH));
			small(none);
			list.add(none);
		}
		list.revalidate();
		list.repaint();
	}

	/**
	 * Wraps text to a fixed width in pixels: a Swing label only wraps HTML when the body has a
	 * width. Swing's stylesheet scales a CSS "px" by 1.3 and a "pt" by 1, so the width is given in
	 * points to come out as pixels.
	 */
	static String html(String text, int width)
	{
		return "<html><body style='width:" + width + "pt'>" + text + "</body></html>";
	}

	private JPanel row(SalvagingSpot spot)
	{
		boolean canSalvage = sailingLevel >= spot.getSailingLevel();
		boolean favorite = favorites.contains(spot);
		JPanel row = new JPanel(new BorderLayout(0, 4));
		row.setBackground(spot == picked ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));

		JLabel name = new JLabel(spot.getSalvageName());
		name.setIcon(favorite ? new StarIcon(true) : null);
		name.setFont(FontManager.getRunescapeBoldFont());
		name.setForeground(Color.WHITE);

		JLabel level = new JLabel("Level " + spot.getSailingLevel());
		level.setFont(FontManager.getRunescapeSmallFont());
		level.setForeground(sailingLevel > 0 ? (canSalvage ? inLevel : belowLevel) : ColorScheme.LIGHT_GRAY_COLOR);

		JPanel heading = new JPanel(new BorderLayout());
		heading.setOpaque(false);
		heading.setAlignmentX(LEFT_ALIGNMENT);
		heading.add(name, BorderLayout.WEST);
		heading.add(level, BorderLayout.EAST);

		JLabel where = new JLabel(html(spot.getWhere(), ROW_TEXT_WIDTH));
		small(where);

		JLabel distance = new JLabel(distanceText(spot));
		small(distance);
		shownDistance.add(distance);

		JPanel text = new JPanel();
		text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
		text.setOpaque(false);
		text.add(heading);
		text.add(where);
		text.add(distance);
		if (spot == autoRoute)
		{
			JLabel auto = new JLabel("Auto route when you board");
			small(auto);
			auto.setForeground(marked);
			text.add(auto);
		}

		JButton map = button("Map", "Show this spot on the world map.");
		map.addActionListener(e -> actions.showOnMap(spot));
		JButton route = button("Route", "Ask the Shortest Path plugin to draw a route here.");
		route.addActionListener(e -> actions.routeTo(spot));
		JButton star = button("", favorite ? "Unpin this spot." : "Pin this spot to the top of every list.");
		star.setIcon(new StarIcon(favorite));
		if (favorite)
		{
			star.setForeground(marked);
		}
		star.addActionListener(e ->
		{
			boolean now = !favorites.contains(spot);
			if (now)
			{
				favorites.add(spot);
			}
			else
			{
				favorites.remove(spot);
			}
			rebuild();
			actions.favoriteChanged(spot, now);
		});
		JButton auto = button("Auto", spot == autoRoute ? "Stop routing here automatically when you board."
			: "Route here automatically whenever you board your boat from a dock. Only one spot can be marked.");
		if (spot == autoRoute)
		{
			auto.setForeground(marked);
		}
		auto.addActionListener(e ->
		{
			autoRoute = spot == autoRoute ? null : spot;
			rebuild();
			actions.autoRouteChanged(autoRoute);
		});

		JPanel buttons = new JPanel(new GridLayout(1, 4, 4, 0));
		buttons.setOpaque(false);
		buttons.add(map);
		buttons.add(route);
		buttons.add(star);
		buttons.add(auto);

		row.add(text, BorderLayout.CENTER);
		row.add(buttons, BorderLayout.SOUTH);
		return row;
	}

	/**
	 * Asks before adding the suggested drops: dropping cannot be undone, so nothing is marked Drop
	 * without the player saying so (owner, 2026-10-04: "some people might not want everything to be
	 * on by default that i think is junk"). Swing thread.
	 */
	private void confirmSuggestedDrops(JButton from)
	{
		int answer = JOptionPane.showConfirmDialog(SwingUtilities.getWindowAncestor(from),
			"Add " + SuggestedDrops.ITEMS.size() + " items most players drop to your Drop list?\n\n"
				+ "Logs, planks, nails, bars, ore, air and water runes, raw fish, fishing gear, seeds, uncut gems, "
				+ "seaweed, rings, caskets and the like. None alchs for 1,000 gp or more.\n"
				+ "Anything you have already put in a list stays as it is, and each new one gets an × "
				+ "to take it off again.",
			"Add suggested drops", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
		if (answer == JOptionPane.OK_OPTION)
		{
			actions.addSuggestedDrops();
		}
	}

	/**
	 * A square black button that opens a web page in the browser, showing the brand's white logo and,
	 * while the mouse is over it, the brand's colored logo on the same black (owner, 2026-10-04).
	 * Both are the brands' own files, only scaled: neither Discord nor GitHub allows recoloring
	 * their logos, so the plugin swaps between their versions instead (see THIRD_PARTY_NOTICES).
	 */
	private static JLabel link(String restingFile, String hoverFile, String tooltip, String url)
	{
		BufferedImage restingLogo = logo(restingFile);
		ImageIcon resting = new ImageIcon(restingLogo);
		ImageIcon hovered = new ImageIcon(logoLike(hoverFile, restingLogo));
		JLabel label = new JLabel(resting);
		label.setOpaque(true);
		label.setBackground(Color.BLACK);
		label.setHorizontalAlignment(JLabel.CENTER);
		Dimension size = new Dimension(LINK_BUTTON_SIZE, LINK_BUTTON_SIZE);
		label.setPreferredSize(size);
		label.setMinimumSize(size);
		label.setMaximumSize(size);
		label.setToolTipText(tooltip);
		label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		label.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				LinkBrowser.browse(url);
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				label.setIcon(hovered);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				label.setIcon(resting);
			}
		});
		return label;
	}

	/** The other version of a logo at exactly the size of the first, so hovering never shifts it by a pixel. */
	static BufferedImage logoLike(String file, BufferedImage like)
	{
		return ImageUtil.resizeImage(ImageUtil.loadImageResource(SalvagingSpotPanel.class, file), like.getWidth(), like.getHeight());
	}

	/** A brand logo scaled to fit {@link #LINK_ICON_SIZE} square, keeping its proportions (the brands forbid distorting them). */
	static BufferedImage logo(String file)
	{
		return logo(file, LINK_ICON_SIZE);
	}

	/** A brand logo scaled to fit {@code size} square, keeping its proportions. */
	static BufferedImage logo(String file, int size)
	{
		BufferedImage image = ImageUtil.loadImageResource(SalvagingSpotPanel.class, file);
		double scale = Math.min((double) size / image.getWidth(), (double) size / image.getHeight());
		return ImageUtil.resizeImage(image, Math.max(1, (int) Math.round(image.getWidth() * scale)),
			Math.max(1, (int) Math.round(image.getHeight() * scale)));
	}

	/** The matches for what is typed in "Find a setting", each with where it sits and what it does. */
	private void showSettingsFound()
	{
		settingsFound.removeAll();
		String query = settingsQuery.getText();
		List<SettingsSearch.Entry> found = SettingsSearch.find(settings, query);
		if (query != null && !query.trim().isEmpty() && found.isEmpty())
		{
			JLabel none = new JLabel(html("No setting matches that.", TOP_TEXT_WIDTH));
			small(none);
			settingsFound.add(none);
		}
		for (SettingsSearch.Entry entry : found)
		{
			JPanel row = new JPanel();
			row.setLayout(new BoxLayout(row, BoxLayout.Y_AXIS));
			row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			row.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 7));
			row.setAlignmentX(LEFT_ALIGNMENT);
			JLabel name = new JLabel(html(entry.getName(), ROW_TEXT_WIDTH));
			name.setFont(FontManager.getRunescapeSmallFont());
			name.setForeground(Color.WHITE);
			name.setAlignmentX(LEFT_ALIGNMENT);
			row.add(name);
			JLabel where = new JLabel(html(entry.where(), ROW_TEXT_WIDTH));
			small(where);
			where.setForeground(marked);
			row.add(where);
			if (!entry.getDescription().isEmpty())
			{
				JLabel what = new JLabel(html(entry.getDescription(), ROW_TEXT_WIDTH));
				small(what);
				row.add(what);
			}
			settingsFound.add(row);
			settingsFound.add(Box.createVerticalStrut(4));
		}
		settingsFound.revalidate();
		settingsFound.repaint();
	}

	/**
	 * A tab with half the usual side padding (5 px rather than RuneLite's 10), so four names fit the
	 * panel's width. RuneLite swaps a tab's border when it is selected or not; this keeps that look
	 * (the orange line under the selected tab) with the narrower padding.
	 */
	static final class CompactTab extends MaterialTab
	{
		static final int SIDE = 5;

		CompactTab(String text, MaterialTabGroup group, JComponent content)
		{
			super(text, group, content);
		}

		/**
		 * When the four tabs do not fit, each gives up its side padding before anything else: Linux fonts
		 * draw the names a little wider than Windows, and the row ran past the sidebar's edge there (CI,
		 * 2026-10-11). The name itself is never squeezed.
		 */
		@Override
		public Dimension getMinimumSize()
		{
			Dimension preferred = getPreferredSize();
			Insets insets = getInsets();
			return new Dimension(preferred.width - insets.left - insets.right + 2, preferred.height);
		}

		@Override
		public void setBorder(Border border)
		{
			if (border instanceof CompoundBorder)
			{
				// Selected: the group's orange line under the name.
				super.setBorder(new CompoundBorder(((CompoundBorder) border).getOutsideBorder(),
					BorderFactory.createEmptyBorder(5, SIDE, 4, SIDE)));
			}
			else if (border != null)
			{
				super.setBorder(BorderFactory.createEmptyBorder(5, SIDE, 5, SIDE));
			}
			else
			{
				super.setBorder(null);
			}
		}
	}

	/** A block of the Spots tab under a heading that opens and folds it. */
	private Fold fold(String key, String title, JComponent content, boolean openByDefault)
	{
		Fold fold = new Fold(key, title, content, openByDefault);
		folds.put(key, fold);
		return fold;
	}

	/**
	 * A heading with "+" or "-" that shows or folds away the block under it. Plain text marks, since
	 * the RuneScape font has no arrows. The choice is remembered per character through {@link Actions}.
	 */
	private final class Fold extends JPanel
	{
		private final String key;
		private final String title;
		private final JComponent content;
		private final boolean openByDefault;
		private final JLabel heading = new JLabel();

		Fold(String key, String title, JComponent content, boolean openByDefault)
		{
			this.key = key;
			this.title = title;
			this.content = content;
			this.openByDefault = openByDefault;
			setLayout(new BorderLayout(0, 4));
			setOpaque(false);
			setAlignmentX(LEFT_ALIGNMENT);
			heading.setFont(FontManager.getRunescapeBoldFont());
			heading.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			heading.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			heading.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mouseClicked(MouseEvent e)
				{
					setOpen(!content.isVisible());
					actions.foldChanged(Fold.this.key, content.isVisible());
				}

				@Override
				public void mouseEntered(MouseEvent e)
				{
					heading.setForeground(Color.WHITE);
				}

				@Override
				public void mouseExited(MouseEvent e)
				{
					heading.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
				}
			});
			add(heading, BorderLayout.NORTH);
			add(content, BorderLayout.CENTER);
			setOpen(openByDefault);
		}

		void setOpen(boolean open)
		{
			content.setVisible(open);
			heading.setText((open ? "- " : "+ ") + title);
			heading.setToolTipText(open ? "Fold " + title + " away" : "Show " + title);
			revalidate();
		}

		@Override
		public Dimension getMaximumSize()
		{
			// Full width, no taller than its contents: BoxLayout would otherwise stretch it.
			return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
		}
	}

	private static JPanel buttons(JButton left, JButton right)
	{
		JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 0));
		buttons.setOpaque(false);
		buttons.add(left);
		buttons.add(right);
		return buttons;
	}

	private static JButton button(String text, String tooltip)
	{
		JButton button = new JButton(text);
		button.setFont(FontManager.getRunescapeSmallFont());
		// The look and feel pads buttons for a wide panel; four across a row need less.
		button.setMargin(new Insets(2, 4, 2, 4));
		button.setToolTipText(tooltip);
		button.setAlignmentX(LEFT_ALIGNMENT);
		return button;
	}

	private static void small(JLabel label)
	{
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		label.setAlignmentX(LEFT_ALIGNMENT);
	}

	private static void dropdown(JComboBox<String> box, String tooltip)
	{
		box.setFont(FontManager.getRunescapeSmallFont());
		box.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		box.setAlignmentX(LEFT_ALIGNMENT);
		box.setToolTipText(tooltip);
	}
}
