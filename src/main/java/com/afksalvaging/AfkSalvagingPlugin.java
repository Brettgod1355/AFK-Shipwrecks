/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import com.google.inject.Provides;
import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MessageNode;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Scene;
import net.runelite.api.Skill;
import net.runelite.api.Tile;
import net.runelite.api.WidgetNode;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.OverheadTextChanged;
import net.runelite.api.events.ResizeableChanged;
import net.runelite.api.events.ScriptCallbackEvent;
import net.runelite.api.events.SoundEffectPlayed;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.events.WorldEntityDespawned;
import net.runelite.api.events.WorldEntitySpawned;
import net.runelite.api.events.WorldViewLoaded;
import net.runelite.api.events.WorldViewUnloaded;
import net.runelite.api.gameval.DBTableID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetModalMode;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Notification;
import net.runelite.client.config.NotificationSound;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.config.RuneScapeProfile;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.events.WorldsFetch;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import net.runelite.http.api.item.ItemPrice;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A countdown to a full cargo hold while your crew salvage a shipwreck, plus the alerts that make
 * salvaging AFK-able: the hold is full, a hook is standing empty, the crew have stopped.
 * <p>
 * This class only turns client events into calls on {@link AfkSession} and shows what the session
 * decides. The hold count itself comes from the hold's item container while the hold interface is
 * open and is kept current in between from crew speech, Sailing XP drops and the player's own
 * deposits and withdrawals; the capacity from the cargo hold object built on the boat.
 */
@PluginDescriptor(
	name = "AFK Shipwrecks",
	// 1.0 was CargoFullPlugin: keep its on/off switch, so a player who turned it off stays off (review, 2026-10-04).
	configName = "CargoFullPlugin",
	description = "All-in-one salvaging plugin, AFK or active: alerts, timers, overlays, highlights, crew reminders and more, designed to make salvaging simple",
	tags = {
		"sailing", "sail", "sailor", "boat", "ship", "raft", "skiff", "sloop", "sea", "ocean", "voyage",
		"cargo", "cargo hold", "hold", "capacity", "full", "salvage", "salvaging", "shipwreck", "wreck",
		"crew", "crewmate", "deckhand", "hook", "salvaging hook", "timer", "eta", "countdown", "estimate",
		"alert", "notification", "notify", "reminder", "warning", "sound", "overlay", "counter", "banner",
		"afk", "idle",
		"shipwrecks", "port", "dock", "mooring", "double spot", "spots", "map", "route", "shortest path", "distance",
		"sidebar", "inventory", "sort", "sorting", "deposit", "drop", "alch", "highlight", "outline"
	}
)
public class AfkSalvagingPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(AfkSalvagingPlugin.class);


	/** The drop sound; the game sends it only when sound effects are on (in game, 2026-10-17). */
	private static final int DROP_SOUND = 2739;
	/** RuneScape-profile config key prefix for the remembered count of each boat slot. */
	private static final String USED_KEY_PREFIX = "used.";
	/** Per character and boat slot: the item types in that boat's hold, so stacks are known after a restart. */
	private static final String HOLD_ITEMS_KEY_PREFIX = "holdItems.";
	/** Per character and boat slot: the hold size the hold window last showed, so the total is known at login. */
	private static final String CAPACITY_KEY_PREFIX = "capacity.";
	/** RS-profile keys: each boat's salvage in the hold, kept across logins (owner, 2026-10-17). */
	private static final String HOLD_SALVAGE_KEY_PREFIX = "holdSalvage.";
	/** RuneScape-profile config key prefix for the learned rate correction of each wreck. */
	private static final String RATE_KEY_PREFIX = "rate.";
	/** How often the learned rate is written out while salvaging. */
	private static final long MEMORY_FLUSH_MILLIS = 5 * 60_000L;
	/** RuneScape-profile config key for the spots pinned in the sidebar. */
	/** Saved under its 2.0 spelling: renaming the key would lose every player's pinned spots. */
	private static final String FAVORITES_KEY = "spots.favourites";
	/**
	 * The other choices made in the sidebar, kept per character like the favorites (owner,
	 * 2026-10-03): RuneLite files them under the account's own id, so a name change keeps them and
	 * two characters on one RuneLite account do not share an Auto spot.
	 */
	private static final String FILTER_KEY = "spotFilter";
	private static final String NEAREST_FIRST_KEY = "spotNearestFirst";
	private static final String AUTO_ROUTE_KEY = "autoRouteSpot";
	/** Per character: whether each foldable block of the Spots tab is open, under this prefix and its key. */
	private static final String FOLD_KEY_PREFIX = "spotFold.";
	/** Ticks between updates of the sidebar's distances and session line. */
	private static final int SIDEBAR_REFRESH_TICKS = 4;
	/** Ticks after login before boarding counts as boarding: logging in aboard is not. */
	private static final int BOARDING_SETTLE_TICKS = 3;
	/** How long "Undim on alerts" keeps the dimmer clear after an alert with no banner. */
	private static final long DIMMER_ALERT_MILLIS = 10_000;
	/** How long the banner shows for a test alert when the banner setting keeps it up indefinitely. */
	private static final int TEST_BANNER_SECONDS = 10;
	/** The varbits naming the crewmate in each of the boat's crew slots, slot 1 first. */
	private static final int[] CREW_SLOT_VARBITS = {
		VarbitID.SAILING_CREW_SLOT_1, VarbitID.SAILING_CREW_SLOT_2, VarbitID.SAILING_CREW_SLOT_3,
		VarbitID.SAILING_CREW_SLOT_4, VarbitID.SAILING_CREW_SLOT_5
	};
	private static final int[] CREW_POSITION_VARBITS = {
		VarbitID.SAILING_CREW_SLOT_1_POSITION, VarbitID.SAILING_CREW_SLOT_2_POSITION, VarbitID.SAILING_CREW_SLOT_3_POSITION,
		VarbitID.SAILING_CREW_SLOT_4_POSITION, VarbitID.SAILING_CREW_SLOT_5_POSITION
	};
	/**
	 * World entity config ids of the player's own boats: raft, skiff, sloop. Literals because the
	 * 1.13.1 gameval classes have no constants for world entity configs; the values were read from
	 * the client in game (WorldEntity.getConfig().getId()).
	 */
	private static final int ENTITY_RAFT = 1;
	private static final int ENTITY_SKIFF = 2;
	private static final int ENTITY_SLOOP = 3;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private Notifier notifier;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private RuneLiteConfig runeLiteConfig;

	@Inject
	private WorldService worldService;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private AfkSalvagingOverlay overlay;

	@Inject
	private AfkSalvagingConfig config;

	@Inject
	private EventBus eventBus;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private InventorySortOverlay sortOverlay;

	/** The player's keep / hold / alch / drop marks, from the settings. */
	private final SalvageSorter.Lists sortLists = new SalvageSorter.Lists();
	/** Where the marks are kept: each character's own, read as one. */
	private MarkStore markStore;
	/** What the cargo hold accepts: the wiki's list, corrected by what the game says while it is open. */
	private final HoldWhitelist holdWhitelist = new HoldWhitelist();
	/** The box decided for each item id, cleared when the marks or the thresholds change and now and then for prices. */
	private final Map<Integer, SortRule> sortCache = new HashMap<>();
	/** Ticks between clearing the sort cache so Grand Exchange price changes show up. */
	private static final int SORT_CACHE_TICKS = 500;
	/** The one entry the marking choices sit under in an item's right-click menu. */
	private static final String SORT_MENU = "AFK Shipwrecks";
	/** The frame's containers for interfaces drawn over the viewport, in each layout: modals, adverts, floating windows. */
	static final int[] MAIN_VIEWPORT_CONTAINERS = {
		InterfaceID.Toplevel.MAINMODAL, InterfaceID.Toplevel.MAINCRM, InterfaceID.Toplevel.FLOATER,
		InterfaceID.ToplevelOsrsStretch.MAINMODAL, InterfaceID.ToplevelOsrsStretch.MAINMODAL_BACKGROUNDS,
		InterfaceID.ToplevelOsrsStretch.MAINCRM, InterfaceID.ToplevelOsrsStretch.FLOATER,
		InterfaceID.ToplevelPreEoc.MAINMODAL, InterfaceID.ToplevelPreEoc.MAINMODAL_BACKGROUNDS,
		InterfaceID.ToplevelPreEoc.MAINCRM, InterfaceID.ToplevelPreEoc.FLOATER
	};
	/** Whether the inventory boxes are drawn, decided once per tick rather than per item per frame. */
	private boolean sortActive;

	private HoldInfoBox infoBox;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private SalvageBoxOverlay boxOverlay;

	@Inject
	private SalvageGuideOverlay holdOverlay;

	@Inject
	private SalvagingWorldOverlay worldOverlay;

	@Inject
	private HoldSalvageOverlay holdSalvageOverlay;

	@Inject
	private CrewSwapOverlay swapOverlay;

	@Inject
	private HookGuideOverlay hookGuideOverlay;

	@Inject
	private WreckOutlineOverlay wreckOutlineOverlay;

	@Inject
	private WreckTimerOverlay wreckTimerOverlay;

	@Inject
	private DangerOverlay dangerOverlay;

	@Inject
	private HoldCountOverlay holdCountOverlay;

	@Inject
	private DimmerOverlay dimmerOverlay;

	/** The item ids in the current boat's hold when it was last read, to tell a new stack from an added-to one. */
	private final Set<Integer> holdItemIds = new HashSet<>();
	/** How many salvage the current boat's hold holds, for the hold-or-hook choice of the salvage highlight. */
	private final HoldSalvageCount holdSalvage = new HoldSalvageCount();
	/** The salvage in the inventory at its last change, or -1 before the first. */
	private int lastInventorySalvage = -1;
	/** The item id in each inventory slot, -1 for an empty one, as of the last inventory change. */
	private int[] inventorySlots = new int[0];
	/** What was last written for the hold's salvage, key and value, so it is only written when it changes. */
	private String lastSavedHoldSalvage;
	/** The inventory's items at the last change, id to quantity, to see which types a deposit took. */
	private Map<Integer, Integer> lastInventory = new HashMap<>();

	/** Damage hitsplats on the player since the last game tick, for the danger alert. */
	private int playerHitsSinceTick;

	@Inject
	private SceneEdgeOverlay sceneEdgeOverlay;

	/** The spot last sent to the map or routed to; the sidebar highlights it. */
	private SalvagingSpot pickedSpot;
	/** The route to a salvaging spot that Shortest Path is drawing for us, or null. */
	private SpotRoute spotRoute;
	/** The sea, for sailing distances; null when its map could not be read. */
	private SeaMap seaMap;
	/** Sailing distances to every dock from where the player last stood by the water, for the nearest dock. */
	private volatile Map<Mooring, Integer> seaToDocks = Collections.emptyMap();
	/** The sea cell the distances were last worked out from, so they are only redone when the player moves on. */
	private int seaFromCell = Integer.MIN_VALUE;
	private Future<?> seaRequest;
	/** Bumped for every search and on shutdown, so a search that finishes late publishes nothing. */
	private volatile int seaGeneration;
	/** At most one sea search this often while the boat is under way. */
	private static final long SEA_SEARCH_GAP_MS = 5_000;
	private long seaSearchedAt;

	/** The sidebar entry and its panel, present while the setting is on. */
	private NavigationButton spotsButton;
	private SalvagingSpotPanel spotsPanel;
	/** A spot to center the world map on once it has opened, or null. */
	private WorldPoint pendingMapTarget;
	/** Ticks to wait after the world map opens before it will take a position. */
	private int mapFocusTicks;

	private final AfkSession session = new AfkSession(new ProfileMemory());
	/** Cargo hold object id seen in each boat's world view. */
	private final Map<Integer, Integer> cargoHoldByWorldView = new HashMap<>();
	/** The cargo hold object itself, by world view, for the highlight. */
	private final Map<Integer, GameObject> cargoHoldObjects = new HashMap<>();
	/** The wreck objects in view by tile, for the tile box or hull outline; cleared whenever the scene reloads. */
	private final Map<WorldPoint, GameObject> wreckObjects = new HashMap<>();
	/** Capacity read from the cargo hold interface, indexed by boat slot 1 to 5. */
	private final int[] capacityFromInterface = new int[CargoHoldContainers.BOAT_SLOTS + 1];
	/** Hook objects on the followed boat, by object hash. */
	private final Map<Long, GameObject> hookObjects = new HashMap<>();
	/** Salvaging station objects on the followed boat, by object hash, for the salvage highlight. */
	private final Map<Long, GameObject> stationObjects = new HashMap<>();
	/** What the salvage highlight points at this tick (owner, 2026-10-12). */
	private SalvageGuide.Result guide = SalvageGuide.Result.NONE;
	/** The client cycle {@link #mainInterfaceOpen()} was last worked out in, and its answer then. */
	private int mainInterfaceCycle = Integer.MIN_VALUE;
	private boolean mainInterfaceOpenCached;
	/** Whether the hold window was open last tick. */
	private boolean holdWindowWasOpen;
	/** The hold was opened and closed with nothing taken: the highlight points at a hook only. */
	private boolean holdTurnedDown;
	private final Map<Integer, Crewmate> crewCache = new HashMap<>();
	/** Boat slot the monitor currently describes, or 0 when unknown. */
	private int monitoredSlot;
	private long alertShownAt;
	private long reminderShownAt;
	/** When the plugin last raised an alert, for the dimmer's "Undim on alerts"; 0 for none. */
	private long lastAlertAt;
	/** Whether the dimmer darkens the game, worked out once a tick (its inputs change no faster). */
	private boolean dimmedNow;
	private boolean readInterfaceNextTick;
	private int lastSailingXp = -1;
	private volatile WorldResult worldResult;
	/** The one-off world list read on the executor, kept so shutDown can cancel it. */
	private Future<?> worldRequest;
	private volatile boolean worldDirty = true;
	/**
	 * Between startUp and shutDown. Settings changes are handled later on the client thread, and a profile switch can stop
	 * the plugin before they run; they must not add the sidebar, info box or overlays back (local deep scan, 2026-11-03).
	 */
	private volatile boolean running;
	private int worldChecked = -1;
	private boolean salvagingWorld;
	private long lastMemoryFlushAt;
	/** Whether the next LOGGED_IN is a real login rather than a scene reload. */
	private boolean loginPending = true;
	/** Whether the full-hold shout for someone else's boat has been given this trip. */
	private boolean otherBoatFullNotified;
	/** Last tick's footing, to notice the player stepping from a dock onto their own boat. */
	private boolean lastSailing;
	private boolean lastOwnBoat;
	private int ticksSinceLogin;
	/** Whether the Sailing plugin's overlap was looked at since this login (once, at the first salvaging spot). */
	private boolean sailingOverlapChecked;
	private long testAlertAt;
	/** The update line owed to the player, said on the first tick they are logged in. */
	private String updateMessage;
	private final ChatLines chatLines = new ChatLines();
	/** Chat lines ordering a crewmate onto a hook or to rest, said at a salvaging spot: hidden while the setting is on. */
	final Set<Integer> hiddenCrewOrders = new java.util.LinkedHashSet<>();
	private boolean chatTransparent;

	@Provides
	AfkSalvagingConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(AfkSalvagingConfig.class);
	}

	@Override
	protected void startUp()
	{
		running = true;
		clearState();
		noteVersion();
		carryWreckMarking();
		carryWreckTile();
		carryCrewTextHiding();
		carrySwapNotice();
		try
		{
			seaMap = SeaMap.load();
		}
		catch (IOException ex)
		{
			log.warn("The sea map could not be read; the sidebar will give no sailing distances", ex);
			seaMap = null;
		}
		overlayManager.add(overlay);
		overlayManager.add(boxOverlay);
		overlayManager.add(holdOverlay);
		overlayManager.add(worldOverlay);
		overlayManager.add(holdSalvageOverlay);
		overlayManager.add(swapOverlay);
		overlayManager.add(hookGuideOverlay);
		overlayManager.add(wreckOutlineOverlay);
		overlayManager.add(wreckTimerOverlay);
		overlayManager.add(dangerOverlay);
		overlayManager.add(holdCountOverlay);
		sortOverlay.configure();
		dimmerOverlay.configure();
		overlayManager.add(dimmerOverlay);
		overlayManager.add(sceneEdgeOverlay);
		overlayManager.add(sortOverlay);
		markStore = new MarkStore(configManager);
		if (markStore.migrate())
		{
			log.debug("Moved the plugin-wide sorting marks under the character logged in");
		}
		reloadSortLists();
		applySpotSettings();
		applyInfoBox();
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				loggedIn();
			}
		});
	}

	@Override
	protected void shutDown()
	{
		running = false;
		overlayManager.remove(overlay);
		overlayManager.remove(boxOverlay);
		overlayManager.remove(holdOverlay);
		overlayManager.remove(worldOverlay);
		worldOverlay.reset();
		chatLines.clear();
		overlayManager.remove(holdSalvageOverlay);
		overlayManager.remove(swapOverlay);
		overlayManager.remove(hookGuideOverlay);
		hookGuideOverlay.reset();
		overlayManager.remove(wreckOutlineOverlay);
		overlayManager.remove(wreckTimerOverlay);
		overlayManager.remove(dangerOverlay);
		overlayManager.remove(holdCountOverlay);
		overlayManager.remove(dimmerOverlay);
		overlayManager.remove(sceneEdgeOverlay);
		overlayManager.remove(sortOverlay);
		removeInfoBox();
		if (worldRequest != null)
		{
			worldRequest.cancel(false);
			worldRequest = null;
		}
		if (seaRequest != null)
		{
			seaRequest.cancel(false);
			seaRequest = null;
		}
		seaGeneration++;
		seaFromCell = Integer.MIN_VALUE;
		seaToDocks = Collections.emptyMap();
		removeSidebar();
		pendingMapTarget = null;
		spotRoute = null;
		session.flushMemory();
		clearState();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		// RuneLite posts this on whichever thread saved the setting, the Swing thread for the config
		// panel; the sort lists and caches it rebuilds are read on the client thread, so it runs there
		// (review, 2026-10-04).
		clientThread.invokeLater(() -> configChanged(event));
	}

	private void configChanged(ConfigChanged event)
	{
		if (!running)
		{
			return;
		}
		if (AfkSalvagingConfig.GROUP.equals(event.getGroup()) && InventorySortOverlay.LAST_ALCH_KEYS.contains(event.getKey()))
		{
			sortOverlay.configure();
			return;
		}
		if (AfkSalvagingConfig.GROUP.equals(event.getGroup()) && event.getKey().startsWith("dim"))
		{
			if ("dimmerCovers".equals(event.getKey()))
			{
				// Under or over the game's windows: re-added, since RuneLite files an overlay under its layer.
				overlayManager.remove(dimmerOverlay);
				dimmerOverlay.configure();
				overlayManager.add(dimmerOverlay);
			}
			else
			{
				dimmerOverlay.configure();
			}
			return;
		}
		if ("runelite".equals(event.getGroup()) && "infoBoxSize".equals(event.getKey()))
		{
			// The label is drawn at the box's size: redraw it at the new one.
			removeInfoBox();
			applyInfoBox();
			return;
		}
		if (!AfkSalvagingConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		if (MarkStore.allKeys().contains(event.getKey()))
		{
			// A character's marks changed, ours or another's: read them all again.
			reloadSortLists();
			return;
		}
		if (event.getProfile() != null)
		{
			// Other per-character data the plugin itself writes (remembered counts, rates, favorites, dropdowns): nothing to apply.
			return;
		}
		if ("crewTextHiding".equals(event.getKey()))
		{
			// Show or hide the hook orders already in the chatbox.
			client.refreshChat();
		}
		applySpotSettings();
		applyInfoBox();
		reloadSortLists();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGIN_SCREEN:
				clearState();
				break;
			case HOPPING:
				session.worldHopped();
				forgetBoat();
				hiddenCrewOrders.clear();
				loginPending = true;
				resetBoarding();
				break;
			case CONNECTION_LOST:
				loginPending = true;
				hiddenCrewOrders.clear();
				resetBoarding();
				// No tick runs while disconnected: a player looking away has to see the "Connection lost" box.
				dimmedNow = false;
				break;
			case LOADING:
				// The scene is being replaced: the wreck objects we hold are about to be stale.
				wreckObjects.clear();
				dimmedNow = false;
				session.sceneReloading(clock());
				break;
			case LOGGED_IN:
				// The game reports LOGGED_IN after every scene load, not only at login.
				if (loginPending)
				{
					loginPending = false;
					worldDirty = true;
					clientThread.invokeLater(this::loggedIn);
				}
				break;
			default:
				break;
		}
	}

	@Subscribe
	public void onWorldsFetch(WorldsFetch event)
	{
		worldResult = event.getWorldResult();
		worldDirty = true;
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		session.flushMemory();
		reloadHold();
		// Marks saved plugin-wide by an older version move under whoever logs in first; then every
		// character's lists are read together.
		markStore.migrate();
		reloadSortLists();
		if (spotsPanel != null)
		{
			// Another character: their own favorites, dropdowns and Auto spot.
			spotsPanel.setFavorites(loadFavorites());
			spotsPanel.setChoices(spotFilterChoice(), nearestFirstChoice());
			spotsPanel.setFolds(foldChoices());
			spotsPanel.setAutoRoute(autoRouteSpot());
		}
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned event)
	{
		objectSeen(event.getGameObject());
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned event)
	{
		GameObject object = event.getGameObject();
		int worldViewId = object.getWorldView().getId();
		Integer tracked = cargoHoldByWorldView.get(worldViewId);
		if (tracked != null && tracked == resolveObjectId(object.getId()))
		{
			cargoHoldByWorldView.remove(worldViewId);
			cargoHoldObjects.remove(worldViewId);
		}
		session.boat().remove(worldViewId, object.getHash());
		if (worldViewId == session.boat().getWorldViewId())
		{
			// Object hashes carry no world view, so the same hook on another boat must not evict ours.
			hookObjects.remove(object.getHash());
			stationObjects.remove(object.getHash());
		}
		if (object.getWorldView().isTopLevel())
		{
			session.wreckGone(object.getWorldLocation(), object.getId(), clock());
			wreckObjects.remove(object.getWorldLocation(), object);
		}
	}

	@Subscribe
	public void onWorldEntitySpawned(WorldEntitySpawned event)
	{
		WorldView view = event.getWorldEntity().getWorldView();
		Player player = client.getLocalPlayer();
		if (view != null && player != null && player.getWorldView() != null && player.getWorldView().getId() == view.getId())
		{
			followBoat(view);
		}
	}

	@Subscribe
	public void onWorldEntityDespawned(WorldEntityDespawned event)
	{
		int worldViewId = event.getWorldEntity().getWorldView().getId();
		cargoHoldByWorldView.remove(worldViewId);
			cargoHoldObjects.remove(worldViewId);
		if (session.boat().getWorldViewId() == worldViewId)
		{
			session.boat().clear();
			hookObjects.clear();
			stationObjects.clear();
		}
	}

	@Subscribe
	public void onWorldViewLoaded(WorldViewLoaded event)
	{
		WorldView view = event.getWorldView();
		if (view.isTopLevel())
		{
			scanWrecks(view);
			return;
		}
		Player player = client.getLocalPlayer();
		if (player != null && player.getWorldView() != null && player.getWorldView().getId() == view.getId())
		{
			followBoat(view);
		}
	}

	@Subscribe
	public void onWorldViewUnloaded(WorldViewUnloaded event)
	{
		WorldView view = event.getWorldView();
		if (view.isTopLevel())
		{
			session.sceneReloading(clock());
		}
		else if (session.boat().getWorldViewId() == view.getId())
		{
			session.boat().clear();
			hookObjects.clear();
			stationObjects.clear();
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		int id = event.getVarbitId();
		if (id == VarbitID.CHATBOX_TRANSPARENCY)
		{
			recolorChatLines();
			return;
		}
		if (id == VarbitID.SAILING_LAST_PERSONAL_BOAT_BOARDED)
		{
			reloadHold();
			return;
		}
		for (int slot = 0; slot < CrewRoster.SLOTS; slot++)
		{
			if (id == CREW_SLOT_VARBITS[slot] || id == CREW_POSITION_VARBITS[slot])
			{
				loadCrewSlot(slot);
				return;
			}
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.INV)
		{
			inventoryChanged(event.getItemContainer());
			return;
		}

		int slot = CargoHoldContainers.slotFor(event.getContainerId());
		if (slot == 0)
		{
			return;
		}
		int current = currentBoatSlot();
		if (slot != current)
		{
			// One of the player's other boats, for example viewed from the dock, or no boat boarded yet
			// to file it under (research, 2026-10-08: the Sailing plugin's #228).
			return;
		}
		holdItemIds.clear();
		int salvageInHold = 0;
		for (Item item : event.getItemContainer().getItems())
		{
			if (item != null && item.getId() > -1 && item.getQuantity() > 0)
			{
				holdItemIds.add(item.getId());
				if (ShipwreckType.fromSalvageItemId(item.getId()) != null)
				{
					salvageInHold += item.getQuantity();
				}
			}
		}
		holdSalvage.read(salvageInHold, client.getTickCount());
		saveHoldItems();
		// The hold is known now: what the inventory would add to it may have changed.
		session.holdSpaceRecounted(holdSpace(client.getItemContainer(InventoryID.INV)));
		if (slot != monitoredSlot)
		{
			session.monitor().reset();
			monitoredSlot = slot;
		}
		int used = CargoHoldMonitor.countUsed(event.getItemContainer().getItems());
		if (session.monitor().hasCount())
		{
			// With --debug, how far the tally had drifted by the time the hold was opened.
			log.debug("Hold read {} where the tally said {} at tick {}", used, session.monitor().getUsed(), client.getTickCount());
		}
		session.holdCount(used, client.getTickCount());
		saveUsed();
		refreshCapacity();
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		String option = event.getMenuOption() == null ? "" : Text.removeTags(event.getMenuOption()).toLowerCase();
		String target = event.getMenuTarget() == null ? "" : Text.removeTags(event.getMenuTarget()).toLowerCase();
		MenuAction action = event.getMenuAction();
		// Any click at all, Examine and Cancel included, shows the player is here (review, 2026-10-04).
		session.playerClicked();
		if (event.getParam1() == InterfaceID.SailingSidepanel.FACILITIES_CONTENT_CLICKLAYER && option.equals("assign"))
		{
			hookGuideOverlay.assignClicked(event.getParam0());
		}
		if (action == MenuAction.CANCEL || option.startsWith("examine"))
		{
			return;
		}
		if (option.equals("drop") && event.getItemId() > 0 && sortRule(event.getItemId()) == SortRule.DROP)
		{
			session.stats().dropped++;
		}
		else if (option.startsWith("cast") && target.contains("high level alchemy"))
		{
			session.stats().alched++;
		}
		// A slot about to empty that is not a deposit, whichever way the menu was opened (a shift-click
		// Drop is CC_OP_LOW_PRIORITY; in game, 2026-10-17). Only an item that takes hold space matters.
		if ((option.equals("drop") || option.equals("eat") || (option.startsWith("cast") && target.contains("alchemy")))
			&& event.getItemId() > 0 && takesHoldSpace(event.getItemId()))
		{
			session.itemRemovalClicked(client.getTickCount(), event.getParam0());
		}
		boolean objectOp = action == MenuAction.GAME_OBJECT_FIRST_OPTION || action == MenuAction.GAME_OBJECT_SECOND_OPTION
			|| action == MenuAction.GAME_OBJECT_THIRD_OPTION || action == MenuAction.GAME_OBJECT_FOURTH_OPTION
			|| action == MenuAction.GAME_OBJECT_FIFTH_OPTION;
		if (objectOp && (target.contains("crystal extractor") || BoatFacilities.isExtractor(event.getId())))
		{
			session.extractorUsed(client.getTickCount());
			return;
		}
		// Crewmates bank the hold at a dock with a deposit box (owner, 2026-10-08; the Sailing plugin's #180). The
		// option's exact wording is unconfirmed, so any "bank" option about cargo counts.
		if (option.startsWith("bank") && (option.contains("cargo") || target.contains("cargo")))
		{
			session.holdBanked();
			saveUsed();
			holdItemIds.clear();
			holdSalvage.banked();
			saveHoldItems();
			return;
		}
		// Every deposit option on the hold: "Deposit", "Deposit-all", "Quick-deposit", "Deposit-held"
		// (research, 2026-10-08: the live names vary and the Sailing plugin missed some, its #177).
		boolean holdAction = option.contains("deposit") || option.startsWith("withdraw");
		if (holdAction && (target.contains("cargo hold") || isCargoInterfaceOpen()))
		{
			// Quick deposits on the hold itself never open the interface, so the container is not
			// resent. The session watches the inventory instead and applies the difference to the hold.
			// Beside the hold there is no walk, so the game acts on the click at once and a click straight
			// after cannot call it off (in game, 2026-10-17).
			session.holdActionClicked(option.startsWith("withdraw"), isCargoInterfaceOpen() || besideCargoHold(),
				client.getTickCount());
			return;
		}
		// A click that only works the interface (a tab, a side panel, choosing an item to use) does not stop
		// the walk to the hold (in game, 2026-10-17, tick 1909: Use on a salvage mid-walk, the 21 landed two
		// ticks on; the Sailing plugin's #219 says the same of tabs). An action on an item does: Drop stopped
		// it for good, every time.
		if (interfaceOnly(action, event.getItemId()))
		{
			return;
		}
		// Anything else the player does means they are not walking to the hold any more, unless they
		// reached it just as they clicked.
		session.holdActionCanceled(client.getTickCount());
	}

	/** Whether a click works the interface alone, with nothing in the game world and no item acted on. */
	static boolean interfaceOnly(MenuAction action, int itemId)
	{
		return ((action == MenuAction.CC_OP || action == MenuAction.CC_OP_LOW_PRIORITY) && itemId <= 0)
			|| action == MenuAction.WIDGET_TARGET;
	}

	/**
	 * Passes the drop sound to the session, and logs the sounds played while a hold click is being
	 * followed: 10905 for a deposit, 2266 for a withdrawal (in game, 2026-10-17). Only fires with sound
	 * effects on.
	 */
	@Subscribe
	public void onSoundEffectPlayed(SoundEffectPlayed event)
	{
		if (event.getSoundId() == DROP_SOUND)
		{
			session.dropSoundPlayed(client.getTickCount());
		}
		if (session.holdDepositPending() || session.holdWithdrawPending())
		{
			log.debug("Sound {} at tick {} while a hold {} is pending", event.getSoundId(), client.getTickCount(),
				session.holdWithdrawPending() ? "withdraw" : "deposit");
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (event.getGroupId() == InterfaceID.SAILING_BOAT_CARGOHOLD)
		{
			// The interface script fills in the numbers after the interface opens.
			readInterfaceNextTick = true;
		}
		else if (event.getGroupId() == InterfaceID.WORLDMAP && pendingMapTarget != null)
		{
			// The map takes a position only once its own script has laid it out, a tick or two later.
			mapFocusTicks = 2;
		}
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		// Only the player's own damage counts towards the danger alert; others' hits are none of ours.
		if (event.getActor() == client.getLocalPlayer() && event.getHitsplat().getAmount() > 0)
		{
			playerHitsSinceTick++;
		}
	}

	@Subscribe
	public void onOverheadTextChanged(OverheadTextChanged event)
	{
		Actor actor = event.getActor();
		WorldView theirs = actor.getWorldView();
		String text = event.getOverheadText();
		if (theirs == null || text == null || text.isEmpty())
		{
			return;
		}
		if (actor instanceof Player)
		{
			// Players' orders to their crew ("Ex-Captain Siad, take control of the ..."), the player's own included,
			// count as crew text too; anything else a player says stays.
			if (hidingCrewText() && CrewSpeech.isAnyCrewOrder(text))
			{
				actor.setOverheadText("");
			}
			return;
		}
		if (!(actor instanceof NPC))
		{
			return;
		}
		readCrewLine(actor, theirs, text);
		if (hidingCrewText() && !theirs.isTopLevel())
		{
			// Every crewmate stands on a boat, and every boat is a world view of its own: once the tally has read
			// the line, blank it, on the player's boat and on others' (owner, 2026-10-17: "hide all crew text").
			actor.setOverheadText("");
		}
	}

	/** Counts what the player's own crew say; other boats' crews are none of the tally's business. */
	private void readCrewLine(Actor actor, WorldView theirs, String text)
	{
		WorldView mine = client.getLocalPlayer() == null ? null : client.getLocalPlayer().getWorldView();
		if (!isSailing() || mine == null || mine.getId() != theirs.getId())
		{
			return;
		}
		int tick = client.getTickCount();
		if (CrewSpeech.reportsFullHold(text))
		{
			holdReportedFull();
		}
		else if (CrewSpeech.reportsCrewSalvage(text))
		{
			String name = actor.getName() == null ? "" : Text.removeTags(actor.getName());
			session.crewLine(name, tick);
		}
		else if (CrewSpeech.isGhostSpeech(text))
		{
			session.ghostLine(tick);
		}
		else
		{
			// A line the tally does not understand; with --debug these show where a count can go astray.
			log.debug("Overhead line aboard not counted: \"{}\" from {}", text, actor.getName());
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		if (event.getSkill() != Skill.SAILING)
		{
			return;
		}
		int xp = event.getXp();
		int delta = lastSailingXp >= 0 ? xp - lastSailingXp : 0;
		lastSailingXp = xp;
		if (delta > 0)
		{
			session.sailingXp(delta, client.getTickCount());
		}
		shareSailingLevel();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		ChatMessageType type = event.getType();
		if (isOwnCrewOrderToHide(event))
		{
			hiddenCrewOrders.add(event.getMessageNode().getId());
			while (hiddenCrewOrders.size() > ChatLines.KEPT)
			{
				hiddenCrewOrders.remove(hiddenCrewOrders.iterator().next());
			}
			return;
		}
		if (type != ChatMessageType.GAMEMESSAGE && type != ChatMessageType.SPAM
			&& type != ChatMessageType.ENGINE && type != ChatMessageType.MESBOX)
		{
			return;
		}
		String text = event.getMessage();
		if (CrewSpeech.reportsFullHold(text))
		{
			holdReportedFull();
		}
		else if (CrewSpeech.reportsPlayerDeposit(text))
		{
			session.depositLine();
			saveUsed();
		}
		else if (CrewSpeech.reportsHeldBackCrewXp(text))
		{
			session.heldBackXpLine(client.getTickCount());
		}
		else if (CrewSpeech.reportsHazardousWaters(text))
		{
			session.hazardLine(playerTopLevelPoint());
		}
		else if (CrewSpeech.reportsSortingDone(text))
		{
			session.sortingDoneLine(clock());
		}
	}

	/** The player's own order to a crewmate, said where "Hide crew text" applies. */
	private boolean isOwnCrewOrderToHide(ChatMessage event)
	{
		Player me = client.getLocalPlayer();
		return me != null && me.getName() != null && event.getMessageNode() != null
			&& Text.sanitize(me.getName()).equals(Text.sanitize(Text.removeTags(event.getName())))
			&& hidingCrewText() && CrewSpeech.isAnyCrewOrder(event.getMessage());
	}

	/** Whether "Hide crew text" applies right now: off, only at a salvaging spot, or everywhere (owner, 2026-10-18). */
	private boolean hidingCrewText()
	{
		return config.crewTextHiding().applies(session.view().atSpot);
	}

	/** RuneLite's chat filter hook: a line hidden here stays hidden until the setting is turned off. */
	@Subscribe
	public void onScriptCallbackEvent(ScriptCallbackEvent event)
	{
		if (!"chatFilterCheck".equals(event.getEventName()) || config.crewTextHiding() == CrewTextHiding.OFF
			|| hiddenCrewOrders.isEmpty())
		{
			return;
		}
		int[] intStack = client.getIntStack();
		int size = client.getIntStackSize();
		if (hiddenCrewOrders.contains(intStack[size - 1]))
		{
			intStack[size - 3] = 0;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		long now = clock();
		int tick = client.getTickCount();
		if (readInterfaceNextTick)
		{
			readInterfaceNextTick = false;
			readCargoInterface();
		}
		learnHoldWhitelist();
		if (mapFocusTicks > 0 && --mapFocusTicks == 0 && pendingMapTarget != null)
		{
			WorldPoint target = pendingMapTarget;
			pendingMapTarget = null;
			if (isWorldMapOpen())
			{
				client.getWorldMap().setWorldMapPositionTarget(target);
			}
		}
		refreshWorld();
		refreshCapacity();

		Player player = client.getLocalPlayer();
		boolean sailing = isSailing();
		WorldEntity boatEntity = sailing ? boatEntity() : null;
		if (sailing && player != null && session.boat().getWorldViewId() != player.getWorldView().getId())
		{
			followBoat(player.getWorldView());
		}

		if (!sailing)
		{
			otherBoatFullNotified = false;
		}
		AfkSession.Settings settings = session.settings();
		settings.warnSlotsRemaining = config.warnSlotsRemaining();
		settings.repeatFullMillis = config.repeatSeconds() * 1000L;
		settings.fullHoldWhen = config.fullHoldWhen();
		settings.graceMillis = config.reminderGraceSeconds() * 1000L;
		settings.repeatReminderMillis = config.reminderRepeatSeconds() * 1000L;
		settings.salvagingWorld = salvagingWorld;
		settings.idleWarnMillis = config.idleLogoutWarnSeconds() * 1000L;
		settings.boostWarnBefore = config.boostWarnWhen().before();
		settings.boostWarnAfter = config.boostWarnWhen().after();

		AfkSession.TickInputs in = new AfkSession.TickInputs();
		in.tick = tick;
		in.now = now;
		in.sailing = sailing;
		in.ownBoat = boatEntity != null && boatEntity.getOwnerType() == WorldEntity.OWNER_TYPE_SELF_PLAYER;
		in.boatCrewCapacity = crewCapacity(boatEntity);
		in.animation = player == null ? -1 : player.getAnimation();
		in.boostedSailingLevel = client.getBoostedSkillLevel(Skill.SAILING);
		in.realSailingLevel = client.getRealSkillLevel(Skill.SAILING);
		in.boatHp = in.ownBoat ? client.getVarbitValue(VarbitID.SAILING_SIDEPANEL_BOAT_HP) : -1;
		in.poisoned = client.getVarpValue(VarPlayerID.POISON) > 0;
		in.playerHits = playerHitsSinceTick;
		playerHitsSinceTick = 0;
		in.hooks = hookInputs(boatEntity);
		in.boatPoint = boatEntity == null ? null : topLevelPoint(boatEntity);
		in.otherBoats = otherBoatPoints(boatEntity);
		in.playerPoint = playerTopLevelPoint();
		in.deckPoint = player == null ? null : player.getLocalLocation();
		in.cargoInterfaceOpen = isCargoInterfaceOpen();
		in.idleLogoutMillis = AfkSession.idleLogoutMillis(client.getIdleTimeout(), client.getMouseIdleTicks(), client.getKeyboardIdleTicks());

		List<AfkSession.Notice> notices = session.tick(in);
		for (AfkSession.Notice notice : notices)
		{
			give(notice, now);
		}
		dimmedNow = workOutDimmed(now);
		ShipwreckType crewSalvage = session.takeCrewSalvage();
		if (crewSalvage != null && holdItemIds.add(crewSalvage.getSalvageItemId()))
		{
			saveHoldItems();
		}
		holdSalvage.crewSalvage(session.takeCrewSalvageCounted());
		saveHoldSalvage();
		if (updateMessage != null)
		{
			if (config.updateMessage())
			{
				sayTip(updateMessage);
			}
			updateMessage = null;
			noteVersionSeen();
		}
		if (in.ownBoat && !lastOwnBoat && !lastSailing && ticksSinceLogin > BOARDING_SETTLE_TICKS)
		{
			boarded();
		}
		if (in.ownBoat && !sailingOverlapChecked && ticksSinceLogin > BOARDING_SETTLE_TICKS && session.view().atSpot)
		{
			sailingOverlapChecked = true;
			tellSailingOverlap();
		}
		watchSpotRoute(in);
		lastOwnBoat = in.ownBoat;
		lastSailing = sailing;
		ticksSinceLogin++;
		if (tick % SORT_CACHE_TICKS == 0)
		{
			sortCache.clear();
		}
		sortActive = decideSortActive();
		updateGuide(in, boatEntity);
		if (spotsPanel != null && tick % SIDEBAR_REFRESH_TICKS == 0)
		{
			spotsPanel.setPosition(in.playerPoint);
			updateSeaDistances(in.playerPoint);
			ToIntFunction<Mooring> toAny = dockDistance(in.playerPoint);
			// Two answers (owner, 2026-10-03): the nearest dock you can step off at, and the nearest dock where
			// the crew bank the hold as you step off.
			ToIntFunction<Mooring> toDock = toAny;
			ToIntFunction<Mooring> toPort = toAny == null ? null
				: dock -> dock.banksCargo() ? toAny.applyAsInt(dock) : Integer.MAX_VALUE;
			Mooring nearest = Mooring.nearest(toDock);
			Mooring mooring = nearest;
			Mooring port = Mooring.nearest(toPort);
			if (config.dockRequirements())
			{
				int level = client.getRealSkillLevel(Skill.SAILING);
				// Each quest's state is a clientscript run: ask once per refresh, not once per dock per list.
				Map<Quest, QuestState> questStates = new EnumMap<>(Quest.class);
				Function<Quest, QuestState> questState = quest -> questStates.computeIfAbsent(quest, q -> q.getState(client));
				mooring = Mooring.nearestUsable(toDock, level, questState);
				port = Mooring.nearestUsable(toPort, level, questState);
			}
			spotsPanel.setDocks(port, mooring, nearest);
			spotsPanel.setStats(statsLine());
		}
		if (session.monitor().isEstimate())
		{
			saveUsed();
		}
		if (now - lastMemoryFlushAt > MEMORY_FLUSH_MILLIS)
		{
			lastMemoryFlushAt = now;
			session.flushMemory();
		}
	}

	// ---- What the overlay needs ----

	public AfkSession getSession()
	{
		return session;
	}

	/** Whether the dimmer darkens the game now (2.5); the overlay also clears it at once over an open window. */
	public boolean dimmed()
	{
		return dimmedNow;
	}

	/** Never while loading or off the own boat, and nothing to work out with every dimmer switch off. */
	private boolean workOutDimmed(long now)
	{
		if (!Dimmer.anyOn(config) || client.getGameState() != GameState.LOGGED_IN || !isOwnBoat())
		{
			return false;
		}
		if (config.dimUndimOnAlerts() && (bannerLevel(now) != CargoHoldMonitor.Level.OK || reminderBanner(now) != null
			|| (lastAlertAt > 0 && now - lastAlertAt < DIMMER_ALERT_MILLIS)))
		{
			return false;
		}
		return Dimmer.dims(config, session.view(), session.monitor());
	}

	/** Whether the local player is currently aboard a boat rather than on land. */
	public boolean isSailing()
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return false;
		}
		WorldView view = player.getWorldView();
		return view != null && !view.isTopLevel();
	}

	public boolean isSalvagingWorld()
	{
		return salvagingWorld;
	}

	/** The wreck object standing on a tile, or null when none is in view there. */
	public GameObject wreckObject(WorldPoint point)
	{
		return wreckObjects.get(point);
	}

	/** The cargo hold on the boat the player is aboard, or null ashore or before it has been seen. */
	public GameObject cargoHoldObject()
	{
		Player me = client.getLocalPlayer();
		WorldView view = me == null ? null : me.getWorldView();
		return view == null ? null : cargoHoldObjects.get(view.getId());
	}

	/** Whether the player stands on a tile next to a side of the cargo hold, where it is used without a walk. */
	private boolean besideCargoHold()
	{
		Player me = client.getLocalPlayer();
		GameObject hold = cargoHoldObject();
		LocalPoint mine = me == null ? null : me.getLocalLocation();
		if (hold == null || mine == null)
		{
			return false;
		}
		net.runelite.api.Point min = hold.getSceneMinLocation();
		return min != null && besideFootprint(mine.getSceneX(), mine.getSceneY(), min.getX(), min.getY(),
			hold.sizeX(), hold.sizeY());
	}

	/**
	 * Whether a tile touches a side of an object's footprint: next to it straight on, not on a corner
	 * diagonal (an object is used from a side) and not under it.
	 */
	static boolean besideFootprint(int x, int y, int minX, int minY, int sizeX, int sizeY)
	{
		int maxX = minX + sizeX - 1;
		int maxY = minY + sizeY - 1;
		boolean besideX = x >= minX - 1 && x <= maxX + 1;
		boolean besideY = y >= minY - 1 && y <= maxY + 1;
		boolean overX = x >= minX && x <= maxX;
		boolean overY = y >= minY && y <= maxY;
		return besideX && besideY && (overX != overY);
	}

	/** Where our own boat's hooks are in the top-level world right now; empty ashore or on another boat. */
	public List<WorldPoint> hookPoints()
	{
		List<WorldPoint> points = new ArrayList<>();
		WorldEntity boat = boatEntity();
		if (boat == null || boat.getOwnerType() != WorldEntity.OWNER_TYPE_SELF_PLAYER)
		{
			return points;
		}
		for (BoatFacilities.Hook hook : session.boat().hooks())
		{
			GameObject object = hookObjects.get(hook.getHash());
			WorldPoint point = object == null ? null : topLevelPoint(boat, object.getLocalLocation());
			if (point != null)
			{
				points.add(point);
			}
		}
		return points;
	}

	/**
	 * Whether the wreck overlays (reach and double spot boxes, tile boxes or hull outlines, timers) have a reason to show:
	 * the player is on their own boat and it carries at least one salvaging hook (owner, 2026-10-11: "when
	 * there is no salvaging hook on the boat, it doesn't highlight any overlays over the salvaging spots").
	 */
	public boolean onSalvagingBoat()
	{
		return isOwnBoat() && session.boat().hookCount() > 0;
	}

	/** Whether the player is aboard a boat that is their own. */
	public boolean isOwnBoat()
	{
		WorldEntity boat = boatEntity();
		return boat != null && boat.getOwnerType() == WorldEntity.OWNER_TYPE_SELF_PLAYER;
	}

	/** The salvaging worlds to name in the tip: the player's list, or the default if they emptied it. */
	public String salvagingWorldsText()
	{
		String configured = config.salvagingWorlds() == null ? "" : config.salvagingWorlds().trim();
		return configured.isEmpty() ? SalvagingWorlds.DEFAULT_WORLDS : configured;
	}

	/** The hold banner to draw right now, or OK for none. */
	public CargoHoldMonitor.Level bannerLevel(long now)
	{
		if (!config.showBanner())
		{
			return CargoHoldMonitor.Level.OK;
		}
		CargoHoldMonitor.Level level = session.view().holdAlertHeld ? CargoHoldMonitor.Level.OK
			: session.monitor().level(config.warnSlotsRemaining());
		int seconds = config.bannerSeconds();
		if (level == CargoHoldMonitor.Level.OK && testAlertAt > 0
			&& now - testAlertAt < (seconds > 0 ? seconds : TEST_BANNER_SECONDS) * 1000L)
		{
			return CargoHoldMonitor.Level.FULL;
		}
		if (level != CargoHoldMonitor.Level.OK && seconds > 0 && now - alertShownAt > seconds * 1000L)
		{
			return CargoHoldMonitor.Level.OK;
		}
		return level;
	}

	/** Why a reminder banner should be drawn right now, or null. */
	public HookWatch.Reason reminderBanner(long now)
	{
		if (!config.showBanner())
		{
			return null;
		}
		HookWatch.Reason reason = session.view().reminder;
		int seconds = config.bannerSeconds();
		if (reason != null && seconds > 0 && now - reminderShownAt > seconds * 1000L)
		{
			return null;
		}
		return reason;
	}

	/** A steady clock for durations, unaffected by the wall clock being adjusted. */
	public static long clock()
	{
		return System.nanoTime() / 1_000_000L;
	}

	// ---- Internals ----

	private void loggedIn()
	{
		// The stat packets may not have arrived yet; a zero would turn the first drop into a huge delta.
		int xp = client.getSkillExperience(Skill.SAILING);
		lastSailingXp = xp > 0 ? xp : -1;
		inventoryChanged(client.getItemContainer(InventoryID.INV));
		Player player = client.getLocalPlayer();
		if (player != null && player.getWorldView() != null && !player.getWorldView().isTopLevel())
		{
			followBoat(player.getWorldView());
		}
		WorldView top = client.getTopLevelWorldView();
		if (top != null)
		{
			scanWrecks(top);
		}
		for (int slot = 0; slot < CrewRoster.SLOTS; slot++)
		{
			loadCrewSlot(slot);
		}
		reloadHold();
		requestWorlds();
		shareSailingLevel();
		if (spotsPanel != null)
		{
			spotsPanel.setFavorites(loadFavorites());
		}
	}

	/**
	 * Works out whether this is the first run of a new version and, if so, what to say once the
	 * player is logged in. A fresh install is told from an update from 1.0, which remembered no
	 * version, by the one thing 1.0 wrote on its own: a remembered cargo count, kept per character
	 * once the hold had been opened. The plugin-wide settings cannot tell them apart, because
	 * RuneLite writes every default before the plugin starts (review, 2026-10-04).
	 */
	private void noteVersion()
	{
		String last = config.lastVersion();
		List<List<String>> rememberedCounts = new ArrayList<>();
		for (RuneScapeProfile profile : configManager.getRSProfiles())
		{
			if (profile.getKey() != null)
			{
				rememberedCounts.add(configManager.getRSProfileConfigurationKeys(AfkSalvagingConfig.GROUP, profile.getKey(), USED_KEY_PREFIX));
			}
		}
		updateMessage = WhatsNew.message(last, WhatsNew.usedBefore(rememberedCounts));
		if (updateMessage == null && !WhatsNew.VERSION.equals(last))
		{
			// Nothing to say. With a line to say, the version is noted once it has been said, so closing
			// the client before the first game tick does not lose it (review, 2026-10-04).
			noteVersionSeen();
		}
	}

	private void noteVersionSeen()
	{
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "lastVersion", WhatsNew.VERSION);
	}

	/**
	 * 2.1 put 2.0's "Wreck reach boxes" and "Outline wrecks that are up" switches into one "Mark wrecks"
	 * dropdown. The first start on 2.1 reads the two old switches, sets the dropdown to match and notes
	 * that it has, so a player who turned either off keeps their choice. A fresh install reads both
	 * defaults (on), which is the dropdown's own default.
	 */
	private void carryWreckMarking()
	{
		if (config.wreckMarkingCarried())
		{
			return;
		}
		WreckMarking carried = WreckMarking.of(config.outlineWrecks(), config.wreckReachBoxes());
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "wreckMarking", carried);
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "wreckMarkingCarried", true);
	}

	/**
	 * 2.2 made a tile box under each wreck the default in place of the hull outline (owner, 2026-10-14).
	 * RuneLite saves a default as a value, so the first start on 2.2 moves the old default, Hull and area,
	 * to Tile and area, once; any other choice is kept, and the hull stays a choice.
	 */
	private void carryWreckTile()
	{
		if (config.wreckTileCarried())
		{
			return;
		}
		WreckMarking moved = WreckMarking.tileDefault(config.wreckMarking());
		if (moved != config.wreckMarking())
		{
			configManager.setConfiguration(AfkSalvagingConfig.GROUP, "wreckMarking", moved);
		}
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "wreckTileCarried", true);
	}

	/**
	 * 2.3 turned 2.2's "Hide crew orders in chat" switch into the "Hide crew text" dropdown (owner, 2026-10-18). RuneLite
	 * saves the dropdown's default before the plugin starts, so the first start on 2.3 reads the old switch once: off
	 * stays off, on becomes "Salvage spots", where it always applied. A fresh install reads the switch's default
	 * (on), which is the dropdown's own default.
	 */
	private void carryCrewTextHiding()
	{
		if (config.crewTextHidingCarried())
		{
			return;
		}
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "crewTextHiding", CrewTextHiding.carried(config.hideCrewOrders()));
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "crewTextHidingCarried", true);
	}

	/** Carries 2.3's "Flash the swap on screen" switch into the "Swap on screen" dropdown, once. */
	private void carrySwapNotice()
	{
		if (config.swapNoticeCarried())
		{
			return;
		}
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "swapNotice", SwapNotice.carried(config.swapAlert()));
		configManager.setConfiguration(AfkSalvagingConfig.GROUP, "swapNoticeCarried", true);
	}

	// ---- Inventory sorting: boxes round items, marks, the sidebar lists ----

	/** Whether the inventory boxes are drawn right now, as decided on the last game tick. */
	public boolean inventorySortActive()
	{
		return sortActive;
	}

	/** The "Show boxes" setting applied to where the player is. */
	private boolean decideSortActive()
	{
		if (!config.inventorySort() || client.getGameState() != GameState.LOGGED_IN)
		{
			return false;
		}
		switch (config.sortWhere())
		{
			case EVERYWHERE:
				return true;
			case ABOARD:
				return isOwnBoat();
			default:
				AfkSession.View view = session.view();
				return isOwnBoat() && (view.wrecksUp > 0 || view.higherWrecksUp > 0 || !session.wrecks().presentSites().isEmpty());
		}
	}

	/** What the salvage highlight points at this tick. Client thread. */
	public SalvageGuide.Result guide()
	{
		return guide;
	}

	/** The salvaging station objects on the player's boat. Client thread. */
	public Collection<GameObject> stationObjects()
	{
		return stationObjects.values();
	}

	/** A hook object on the player's boat by its hash, or null. Client thread. */
	public GameObject hookObject(long hash)
	{
		return hookObjects.get(hash);
	}

	/**
	 * Works out the salvage highlight once a tick (owner, 2026-10-12), so the overlay only draws: the inventory's
	 * salvage and sort boxes, whether the hold was just turned down, and who works each hook.
	 */
	private void updateGuide(AfkSession.TickInputs in, WorldEntity boat)
	{
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		Item[] items = inventory == null ? null : inventory.getItems();
		SalvageGuide.Inputs g = new SalvageGuide.Inputs();
		int occupied = 0;
		if (items != null)
		{
			for (Item item : items)
			{
				if (item == null || item.getId() <= -1 || item.getQuantity() <= 0)
				{
					continue;
				}
				occupied++;
				if (ShipwreckType.fromSalvageItemId(item.getId()) != null)
				{
					g.inventorySalvage += item.getQuantity();
					continue;
				}
				// The boxes only count while they show: an item the player cannot see boxed holds nothing back.
				SortRule rule = sortActive ? sortRule(item.getId()) : null;
				if (rule == SortRule.DROP)
				{
					g.dropBoxed++;
				}
				else if (rule == SortRule.ALCH)
				{
					g.alchBoxed++;
				}
				else if (rule == SortRule.HOLD)
				{
					g.depositBoxed++;
				}
			}
		}
		boolean open = in.cargoInterfaceOpen;
		if (!open && holdWindowWasOpen)
		{
			// Closed with no salvage carried: nothing taken out, the hold turned down for now.
			holdTurnedDown = g.inventorySalvage == 0;
		}
		holdWindowWasOpen = open;
		PlayerActivity activity = session.view().activity;
		boolean atHook = activity != null && activity.isAtHook();
		if (open || atHook || g.inventorySalvage > 0 || !in.sailing || !in.ownBoat)
		{
			holdTurnedDown = false;
		}

		g.mode = config.salvageGuide();
		g.hookChoice = config.guideHook();
		g.ownBoat = in.sailing && in.ownBoat;
		g.hasStation = session.boat().hasStation();
		g.inventoryFull = occupied >= AfkSession.INVENTORY_SLOTS;
		g.freeSlots = items == null ? -1 : Math.max(0, AfkSession.INVENTORY_SLOTS - occupied);
		g.holdSalvage = holdSalvage.get();
		// Once counted, the count decides; before that, whether the hold was seen with salvage in it.
		g.holdHasSalvage = g.holdSalvage == HoldSalvageCount.UNKNOWN ? holdHasSalvage() : g.holdSalvage > 0;
		g.holdTurnedDown = holdTurnedDown;
		g.playerAtHook = atHook;
		g.wreckInReach = session.view().wrecksUp > 0;
		g.hooks = boat == null ? Collections.emptyList() : guideHooks(in.tick);
		// The overlays step aside while a game interface fills the middle of the screen, this one too, except
		// for the station while the cargo hold window is open: salvage just taken out is sorted by clicking the
		// station straight from that window (owner, 2026-10-13).
		if (!g.ownBoat)
		{
			guide = SalvageGuide.Result.NONE;
		}
		else if (open)
		{
			guide = SalvageGuide.decide(g).stationOnly();
		}
		else
		{
			guide = mainInterfaceOpen() ? SalvageGuide.Result.NONE : SalvageGuide.decide(g);
		}
	}

	/** Whether the hold is known to hold salvage: read when it was open, or put there since. */
	private boolean holdHasSalvage()
	{
		for (int id : holdItemIds)
		{
			if (ShipwreckType.fromSalvageItemId(id) != null)
			{
				return true;
			}
		}
		return false;
	}

	/** Each hook on the boat with the deckhandiness of the crewmate working it, and how far the player is. */
	private List<SalvageGuide.HookFacts> guideHooks(int tick)
	{
		List<BoatFacilities.Hook> hooks = session.boat().hooks();
		CrewRoster roster = session.roster();
		Player me = client.getLocalPlayer();
		LocalPoint mine = me == null ? null : me.getLocalLocation();
		List<SalvageGuide.HookFacts> facts = new ArrayList<>();
		for (BoatFacilities.Hook hook : hooks)
		{
			int crew = -1;
			for (int slot = 0; slot < CrewRoster.SLOTS; slot++)
			{
				int position = roster.getPosition(slot);
				if (roster.isOnHook(slot, tick) && CrewAssignment.isHook(position) && worksHook(position, hook, hooks.size()))
				{
					Crewmate crewmate = roster.getCrewmate(slot);
					crew = crewmate == null ? 0 : crewmate.effectiveDeckhandiness();
				}
			}
			GameObject object = hookObjects.get(hook.getHash());
			LocalPoint at = object == null ? null : object.getLocalLocation();
			int distance = at == null || mine == null ? Integer.MAX_VALUE : at.distanceTo(mine);
			facts.add(new SalvageGuide.HookFacts(hook.getHash(), hook.getTier(), crew, distance));
		}
		return facts;
	}

	/** Whether a crewmate on this hook position works this hook: a sloop's two positions are its two hooks. */
	static boolean worksHook(int position, BoatFacilities.Hook hook, int hookCount)
	{
		if (position == CrewAssignment.HOOK_SLOOP_1)
		{
			return !hook.isSecond();
		}
		if (position == CrewAssignment.HOOK_SLOOP_2)
		{
			return hook.isSecond();
		}
		// A skiff's one hook.
		return position == CrewAssignment.HOOK_SKIFF && hookCount == 1;
	}

	/** Whether the item in this inventory slot is the last of its kind there ({@link SalvageSorter#lastOfKind}). */
	public boolean lastOfKind(int slot, int itemId)
	{
		return SalvageSorter.lastOfKind(inventorySlots, slot, itemId);
	}

	/** The box for an item, or null for one the boxes never apply to. Client thread. */
	public SortRule sortRule(int itemId)
	{
		if (SalvageSorter.excluded(itemId))
		{
			return null;
		}
		// Null is a real answer here (no box), so look it up by key.
		if (sortCache.containsKey(itemId))
		{
			return sortCache.get(itemId);
		}
		SortRule rule = SalvageSorter.rule(itemFacts(itemId), sortLists, config.alchThreshold(), config.geOverAlchPercent());
		sortCache.put(itemId, rule);
		return rule;
	}

	private SalvageSorter.ItemFacts itemFacts(int itemId)
	{
		ItemComposition item = itemManager.getItemComposition(itemId);
		// A noted item is worth what the real one is worth; the hold refuses it either way.
		int real = itemManager.canonicalize(itemId);
		ItemComposition realItem = real == itemId ? item : itemManager.getItemComposition(real);
		boolean noted = item.getNote() != -1;
		return new SalvageSorter.ItemFacts(itemId, noted, realItem.isTradeable(), holdWhitelist.takes(real),
			HoldWhitelist.isDefaultDeposit(real), realItem.getHaPrice(), itemManager.getItemPrice(real));
	}

	/**
	 * Shift-right-click on an inventory item offers one "AFK Shipwrecks" entry that opens to Keep /
	 * Deposit / Alch / Drop and Unmark, so the item's own menu grows by one line rather than four.
	 * These are RuneLite-side entries: clicking one changes a setting and sends nothing to the game.
	 */
	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (!config.sortMenu() || event.getActionParam1() != InterfaceID.Inventory.ITEMS
			|| !client.isKeyPressed(KeyCode.KC_SHIFT) || !"Examine".equals(event.getOption()))
		{
			return;
		}
		// Only on your own boat (owner, 2026-10-02), unless the boxes are set to show everywhere.
		if (!isOwnBoat() && config.sortWhere() != SortWhere.EVERYWHERE)
		{
			return;
		}
		int itemId = event.getItemId();
		if (itemId <= 0 || SalvageSorter.excluded(itemId))
		{
			return;
		}
		Menu marks = client.getMenu().createMenuEntry(-1)
			.setOption(SORT_MENU)
			.setTarget(event.getTarget())
			.setType(MenuAction.RUNELITE)
			.setItemId(itemId)
			.createSubMenu();
		SortRule marked = sortLists.markOf(itemId);
		// A submenu lists its entries in the order they are made, as Inventory Tags does.
		for (SortRule rule : SortRule.values())
		{
			if (rule == marked)
			{
				continue;
			}
			marks.createMenuEntry(0)
				.setOption(markOption(rule, sortColor(rule)))
				.setType(MenuAction.RUNELITE)
				.onClick(e -> markItem(itemId, rule));
		}
		if (marked != null)
		{
			marks.createMenuEntry(0)
				.setOption("Unmark")
				.setType(MenuAction.RUNELITE)
				.onClick(e -> markItem(itemId, null));
		}
	}

	/**
	 * A marking submenu entry in its list's box color, so Drop reads red and Alch green, following the color
	 * settings (owner, 2026-10-17). Unmark keeps the menu's own color.
	 */
	static String markOption(SortRule rule, Color color)
	{
		return ColorUtil.wrapWithColorTag(rule.getLabel(), color);
	}

	/** A list's box color from the settings, as the inventory boxes draw it. */
	private Color sortColor(SortRule rule)
	{
		switch (rule)
		{
			case KEEP:
				return config.keepColor();
			case HOLD:
				return config.holdColor();
			case ALCH:
				return config.alchColor();
			default:
				return config.dropColor();
		}
	}

	/**
	 * Puts an item in one list (null: none) for the character logged in, saves, and refreshes the
	 * boxes and the sidebar. Client thread. Nobody logged in: nothing to file it under, so say so.
	 */
	private void markItem(int itemId, SortRule rule)
	{
		String name = itemManager.getItemComposition(itemId).getName();
		if (!markStore.mark(itemId, rule))
		{
			setSpotStatus("Log in first: marks are kept per character.", true);
			return;
		}
		// Saving fires ConfigChanged, which reloads the lists; this keeps the boxes right until then.
		sortLists.mark(itemId, rule);
		sortCache.clear();
		setSpotStatus(rule == null ? name + " unmarked; it is sorted by what it is again." : name + " marked: " + rule.getLabel() + ".", false);
		pushSortLists();
	}

	/**
	 * Adds the suggested drops the player agreed to as their own Drop marks, skipping anything
	 * already in a list of theirs. Client thread.
	 */
	private void addSuggestedDropMarks()
	{
		int added = markStore.markAllUnmarked(SuggestedDrops.ITEMS, SortRule.DROP);
		if (added < 0)
		{
			setSpotStatus("Log in first: marks are kept per character.", true);
			return;
		}
		reloadSortLists();
		int skipped = SuggestedDrops.ITEMS.size() - added;
		if (added == 0)
		{
			setSpotStatus("Every suggested drop is already in one of your lists.", false);
		}
		else
		{
			setSpotStatus("Added " + added + " suggested drops to Drop"
				+ (skipped > 0 ? "; " + skipped + " already in your lists were left as they were." : "."), false);
		}
	}

	/**
	 * Takes a default deposit (a ship cannonball) out of the defaults for the character logged in,
	 * so it gets no box until marked again. Client thread.
	 */
	private void excludeDefault(int itemId)
	{
		String name = itemManager.getItemComposition(itemId).getName();
		if (!markStore.exclude(itemId))
		{
			setSpotStatus("Log in first: marks are kept per character.", true);
			return;
		}
		sortLists.exclude(itemId);
		sortCache.clear();
		setSpotStatus(name + " gets no box now; mark it Deposit to bring it back.", false);
		pushSortLists();
	}

	/** Reads every character's lists and what the hold accepts from the settings, and forgets the decided boxes. */
	private void reloadSortLists()
	{
		sortLists.replaceWith(markStore.load());
		holdWhitelist.decode(config.holdAcceptedIds(), config.holdRefusedIds());
		sortCache.clear();
		pushSortLists();
	}

	/**
	 * While the cargo hold is open, the game marks each inventory slot it will accept in a varp
	 * (its own side panel grays out the rest). Learn from it, by unnoted item id. Client thread.
	 */
	private void learnHoldWhitelist()
	{
		if (!isCargoInterfaceOpen())
		{
			holdWhitelist.resetObservation();
			return;
		}
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		if (inventory == null)
		{
			return;
		}
		Item[] items = inventory.getItems();
		int[] slots = new int[items.length];
		for (int slot = 0; slot < items.length; slot++)
		{
			Item item = items[slot];
			boolean present = item != null && item.getId() > 0 && item.getQuantity() > 0;
			// A noted item is refused whatever it is, so it says nothing about the item itself.
			slots[slot] = present && itemManager.getItemComposition(item.getId()).getNote() == -1 ? item.getId() : -1;
		}
		int bits = client.getVarpValue(VarPlayerID.SAILING_BOAT_CARGOHOLD_SIDE_WHITELIST);
		CargoHoldMonitor monitor = session.monitor();
		boolean hasRoom = monitor.hasCount() && monitor.getUsed() < monitor.getCapacity();
		if (holdWhitelist.observe(slots, bits, hasRoom))
		{
			// Encode both first: saving one fires a settings reload that reads the other back.
			String accepted = holdWhitelist.encodeAccepted();
			String refused = holdWhitelist.encodeRefused();
			configManager.setConfiguration(AfkSalvagingConfig.GROUP, "holdRefusedIds", refused);
			configManager.setConfiguration(AfkSalvagingConfig.GROUP, "holdAcceptedIds", accepted);
			sortCache.clear();
		}
	}

	/** Sends the lists, with item names, to the sidebar. Names need the client thread. */
	private void pushSortLists()
	{
		if (spotsPanel == null)
		{
			return;
		}
		clientThread.invokeLater(() ->
		{
			Map<SortRule, List<String[]>> named = new EnumMap<>(SortRule.class);
			for (SortRule rule : SortRule.values())
			{
				List<String[]> rows = new ArrayList<>();
				for (int id : sortLists.ids(rule))
				{
					rows.add(new String[]{String.valueOf(id), itemManager.getItemComposition(id).getName()});
				}
				if (rule == SortRule.HOLD)
				{
					// The default deposits, listed with an × like marks (owner, 2026-10-03); a third element says so.
					List<String[]> defaults = new ArrayList<>();
					for (int id : HoldWhitelist.DEFAULT_DEPOSITS)
					{
						if (sortLists.markOf(id) == null && !sortLists.isExcluded(id))
						{
							defaults.add(new String[]{String.valueOf(id), itemManager.getItemComposition(id).getName(), "default"});
						}
					}
					defaults.sort(Comparator.comparing(row -> row[1]));
					rows.addAll(defaults);
				}
				named.put(rule, rows);
			}
			if (spotsPanel != null)
			{
				spotsPanel.setSortLists(named);
			}
		});
	}

	/**
	 * Adds an item typed into the sidebar. The search covers tradeable items by name; anything
	 * else is marked by shift-right-clicking it in the inventory.
	 */
	private void addSortItemByName(String typed, SortRule rule)
	{
		String name = typed == null ? "" : typed.trim();
		if (name.isEmpty())
		{
			return;
		}
		clientThread.invokeLater(() ->
		{
			List<ItemPrice> found = itemManager.search(name);
			ItemPrice pick = null;
			for (ItemPrice candidate : found)
			{
				if (candidate.getName().equalsIgnoreCase(name))
				{
					pick = candidate;
					break;
				}
			}
			if (pick == null && found.size() == 1)
			{
				pick = found.get(0);
			}
			if (pick == null)
			{
				if (found.isEmpty())
				{
					setSpotStatus("No tradeable item is called \"" + name + "\". Shift-right-click it in your inventory to mark it instead.", true);
				}
				else
				{
					StringBuilder names = new StringBuilder();
					for (int i = 0; i < Math.min(5, found.size()); i++)
					{
						names.append(i == 0 ? "" : ", ").append(found.get(i).getName());
					}
					setSpotStatus("Several items match \"" + name + "\": " + names + (found.size() > 5 ? ", ..." : "") + ". Type the full name.", true);
				}
				return;
			}
			markItem(pick.getId(), rule);
		});
	}

	/** Adds or removes the countdown infobox to match the setting. */
	private void applyInfoBox()
	{
		if (config.showInfoBox())
		{
			if (infoBox == null)
			{
				// Drawn at RuneLite's infobox size, so the AFK label is never scaled and never loses a column.
				infoBox = new HoldInfoBox(this, runeLiteConfig.infoBoxSize(), session::view,
					() -> session.monitor().level(config.warnSlotsRemaining()));
				infoBoxManager.addInfoBox(infoBox);
			}
		}
		else
		{
			removeInfoBox();
		}
	}

	private void removeInfoBox()
	{
		if (infoBox != null)
		{
			infoBoxManager.removeInfoBox(infoBox);
			infoBox = null;
		}
	}

	// ---- Salvage spots: sidebar, double spot boxes ----

	/** A chat line from the plugin, in the color that suits the chatbox as it is now. */
	private void sayTip(String text)
	{
		// Also when no switch was seen, such as one made while logged out.
		recolorChatLines();
		MessageNode node = client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", ChatLines.format(text, chatTransparent), null);
		chatLines.remember(node, text);
	}

	/**
	 * Once each login, the first time on the player's own boat at a salvaging spot: when the Sailing plugin also draws a
	 * count on the hold or outlines on the wrecks (all on by default there), which of its settings to turn off to see
	 * only ours (owner, 2026-10-25: "once per login once it detects it"; "Plugin conflicts" under Chat messages).
	 */
	private void tellSailingOverlap()
	{
		if (!config.pluginConflicts() || !SailingOverlap.sailingOn(pluginManager))
		{
			return;
		}
		boolean count = config.countOnHold() && SailingOverlap.on(configManager, SailingOverlap.COUNT);
		boolean wrecks = config.wreckMarking() != WreckMarking.OFF
			&& (SailingOverlap.on(configManager, SailingOverlap.ACTIVE_WRECKS) || SailingOverlap.on(configManager, SailingOverlap.INACTIVE_WRECKS));
		String message = SailingOverlap.message(count, wrecks);
		if (message != null)
		{
			sayTip(message);
		}
	}

	/** The chatbox is see-through only in resizable mode with the game's transparency setting on. */
	private boolean isChatTransparent()
	{
		return client.isResized() && client.getVarbitValue(VarbitID.CHATBOX_TRANSPARENCY) != 0;
	}

	@Subscribe
	public void onResizeableChanged(ResizeableChanged event)
	{
		recolorChatLines();
	}

	/** Re-colors the plugin's recent chat lines when the chatbox turns transparent or back. */
	private void recolorChatLines()
	{
		boolean transparent = isChatTransparent();
		if (transparent == chatTransparent || chatLines.size() == 0)
		{
			chatTransparent = transparent;
			return;
		}
		chatTransparent = transparent;
		chatLines.recolor(transparent);
		client.refreshChat();
	}

	/** The sorting colors from the settings, for the sidebar's list headings. */
	private void applyPalette()
	{
		Map<SortRule, Color> sorting = new EnumMap<>(SortRule.class);
		sorting.put(SortRule.KEEP, config.keepColor());
		sorting.put(SortRule.HOLD, config.holdColor());
		sorting.put(SortRule.ALCH, config.alchColor());
		sorting.put(SortRule.DROP, config.dropColor());
		spotsPanel.setSortColors(sorting);
	}

	/** Brings the sidebar in line with the settings. */
	private void applySpotSettings()
	{
		if (config.spotSidebar())
		{
			addSidebar();
			applyPalette();
			spotsPanel.setDockShown(config.nearestDock());
			spotsPanel.setAutoRoute(autoRouteSpot());
		}
		else
		{
			removeSidebar();
		}
	}

	private void addSidebar()
	{
		if (spotsButton != null)
		{
			return;
		}
		// A new panel knows no distances yet: have them worked out again even if the boat has not moved.
		seaFromCell = Integer.MIN_VALUE;
		spotsPanel = new SalvagingSpotPanel(new SalvagingSpotPanel.Actions()
		{
			@Override
			public void showOnMap(SalvagingSpot spot)
			{
				showSpotOnMap(spot);
			}

			@Override
			public void routeTo(SalvagingSpot spot)
			{
				routeToSpot(spot);
			}

			@Override
			public void clearRoute()
			{
				clearSpotRoute();
			}

			@Override
			public void showDockOnMap(Mooring dock)
			{
				showPointOnMap(dock.getPoint(), dock.getDisplayName() + " dock");
			}

			@Override
			public void routeToDock(Mooring dock)
			{
				route(dock.getPoint(), dock.getDisplayName() + " dock", "Route sent to Shortest Path: ", null);
			}

			@Override
			public void filterChanged(String filterKey)
			{
				saveProfileChoice(FILTER_KEY, filterKey);
			}

			@Override
			public void sortChanged(boolean nearestFirst)
			{
				saveProfileChoice(NEAREST_FIRST_KEY, Boolean.toString(nearestFirst));
			}

			@Override
			public void favoriteChanged(SalvagingSpot spot, boolean favorite)
			{
				saveFavorite(spot, favorite);
			}

			@Override
			public void autoRouteChanged(SalvagingSpot spot)
			{
				if (!saveProfileChoice(AUTO_ROUTE_KEY, spot == null ? null : spot.name()))
				{
					return;
				}
				setSpotStatus(spot == null ? "Auto route off." : "Auto route: " + spot.getSalvageName() + ", " + spot.getWhere()
					+ ". It is sent to Shortest Path when you board your boat from a dock.", false);
			}

			@Override
			public void testAlert()
			{
				sendTestAlert();
			}

			@Override
			public void sortItemAdd(String name, SortRule rule)
			{
				addSortItemByName(name, rule);
			}

			@Override
			public void addSuggestedDrops()
			{
				clientThread.invokeLater(() -> addSuggestedDropMarks());
			}

			@Override
			public void sortItemRemove(int itemId, boolean fromDefaults)
			{
				clientThread.invokeLater(() ->
				{
					if (fromDefaults)
					{
						excludeDefault(itemId);
					}
					else
					{
						markItem(itemId, null);
					}
				});
			}

			@Override
			public void foldChanged(String fold, boolean open)
			{
				// Quietly unsaved when logged out: folding a block is not worth a "log in first" line.
				if (configManager.getRSProfileKey() != null)
				{
					configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, FOLD_KEY_PREFIX + fold, Boolean.toString(open));
				}
			}

			@Override
			public void forgetLearnedRates()
			{
				clientThread.invokeLater(() ->
				{
					session.forgetLearnedRates();
					setSpotStatus("Learned rates forgotten. The timer starts again from the published tables and "
						+ "learns afresh as salvage comes in.", false);
				});
			}
		});
		spotsPanel.setChoices(spotFilterChoice(), nearestFirstChoice());
		spotsPanel.setFolds(foldChoices());
		spotsPanel.setSettings(SettingsSearch.entries(configManager.getConfigDescriptor(config)));
		pushSortLists();
		spotsPanel.setFavorites(loadFavorites());
		spotsPanel.setAutoRoute(autoRouteSpot());
		spotsPanel.setDockShown(config.nearestDock());
		spotsPanel.setSailingLevel(sailingLevelForSpots());
		spotsPanel.setPicked(pickedSpot);
		String problem = ShortestPathPresence.check(pluginManager).problem();
		spotsPanel.setStatus(problem, problem != null);
		spotsButton = NavigationButton.builder()
			.tooltip("AFK Shipwrecks")
			.icon(ImageUtil.loadImageResource(getClass(), "spots_icon.png"))
			.priority(7)
			.panel(spotsPanel)
			.build();
		clientToolbar.addNavigation(spotsButton);
	}

	private void removeSidebar()
	{
		if (spotsButton != null)
		{
			clientToolbar.removeNavigation(spotsButton);
			spotsButton = null;
			spotsPanel = null;
		}
	}

	/** Tells the sidebar what level the player salvages at. */
	private void shareSailingLevel()
	{
		int level = sailingLevelForSpots();
		if (spotsPanel != null)
		{
			spotsPanel.setSailingLevel(level);
		}
	}

	/** The level that decides which wrecks can be salvaged: the boosted one, as the crew use it. */
	private int sailingLevelForSpots()
	{
		return client.getGameState() == GameState.LOGGED_IN ? client.getBoostedSkillLevel(Skill.SAILING) : 0;
	}

	/**
	 * Centers the world map on a spot. The map can only be moved while it is open, and nothing in
	 * the API opens it for the player, so when it is closed the spot is kept until they open it.
	 * Called from the sidebar, so the work moves to the client thread.
	 */
	private void showSpotOnMap(SalvagingSpot spot)
	{
		clientThread.invokeLater(() -> pickSpot(spot));
		showPointOnMap(spot.getPoint(), spot.getSalvageName() + ", " + spot.getWhere());
	}

	private void showPointOnMap(WorldPoint point, String what)
	{
		clientThread.invokeLater(() ->
		{
			if (isWorldMapOpen())
			{
				pendingMapTarget = null;
				client.getWorldMap().setWorldMapPositionTarget(point);
			}
			else
			{
				pendingMapTarget = point;
				sayTip("Open the world map and it will jump to " + what + ".");
			}
		});
	}

	/**
	 * Hands the spot to the Shortest Path plugin over the event bus. The bus gives no reply, so the
	 * plugin list is checked first and a missing or switched-off Shortest Path is reported in the
	 * sidebar and in chat instead of silently doing nothing.
	 */
	private void routeToSpot(SalvagingSpot spot)
	{
		clientThread.invokeLater(() -> pickSpot(spot));
		route(spot.getPoint(), spot.getSalvageName() + ", " + spot.getWhere(), "Route sent to Shortest Path: ", spot);
	}

	/**
	 * Sends a route over the bus, or reports why it could not; the report starts with {@code sent}.
	 * A route to a salvaging spot is watched so it can be cleared on arrival; pass null for anything else.
	 */
	private void route(WorldPoint point, String what, String sent, SalvagingSpot spot)
	{
		clientThread.invokeLater(() ->
		{
			ShortestPathPresence presence = ShortestPathPresence.check(pluginManager);
			String problem = presence.problem();
			if (problem != null)
			{
				setSpotStatus(problem, true);
				sayTip(problem);
				return;
			}
			eventBus.post(ShortestPathMessages.routeTo(point));
			spotRoute = spot == null ? null : new SpotRoute(spot);
			setSpotStatus(sent + what + ".", false);
		});
	}

	/**
	 * Works the sailing distances out again once the player has moved to another cell of the sea
	 * map, off the client thread: one search over the sea finds every spot and dock at once.
	 */
	private void updateSeaDistances(WorldPoint from)
	{
		SalvagingSpotPanel panel = spotsPanel;
		if (seaMap == null || panel == null)
		{
			return;
		}
		int cell = from == null ? -1 : seaMap.nearestCell(from);
		long now = System.currentTimeMillis();
		if (cell == seaFromCell || (seaRequest != null && !seaRequest.isDone()) || now - seaSearchedAt < SEA_SEARCH_GAP_MS)
		{
			// The search walks the whole sea; under way, once every few seconds is plenty.
			return;
		}
		seaSearchedAt = now;
		seaFromCell = cell;
		if (cell < 0)
		{
			seaToDocks = Collections.emptyMap();
			panel.setSeaDistances(Collections.emptyMap(), Collections.emptyMap(), false);
			return;
		}
		boolean onTheWater = seaMap.isSea(from);
		int generation = ++seaGeneration;
		seaRequest = executor.submit(() ->
		{
			List<WorldPoint> targets = new ArrayList<>();
			for (SalvagingSpot spot : SalvagingSpot.values())
			{
				targets.add(spot.getPoint());
			}
			for (Mooring dock : Mooring.values())
			{
				targets.add(dock.getPoint());
			}
			int[] tiles = seaMap.distances(from, targets);
			Map<SalvagingSpot, Integer> spots = new EnumMap<>(SalvagingSpot.class);
			Map<Mooring, Integer> docks = new EnumMap<>(Mooring.class);
			int i = 0;
			for (SalvagingSpot spot : SalvagingSpot.values())
			{
				spots.put(spot, tiles[i++]);
			}
			for (Mooring dock : Mooring.values())
			{
				docks.put(dock, tiles[i++]);
			}
			if (generation != seaGeneration)
			{
				// The plugin was shut down, or a newer search is on its way: this one is stale.
				return;
			}
			seaToDocks = Collections.unmodifiableMap(docks);
			panel.setSeaDistances(Collections.unmodifiableMap(spots), seaToDocks, onTheWater);
		});
	}

	/** How far each dock is from the player: sailed when they are on the water, walked, as a straight line, when not. */
	private ToIntFunction<Mooring> dockDistance(WorldPoint from)
	{
		if (from == null)
		{
			return null;
		}
		Map<Mooring, Integer> bySea = seaToDocks;
		if (seaMap != null && seaMap.isSea(from) && !bySea.isEmpty())
		{
			return dock ->
			{
				Integer tiles = bySea.get(dock);
				return tiles == null || tiles < 0 ? Integer.MAX_VALUE : tiles;
			};
		}
		return dock -> dock.tilesFrom(from);
	}

	/** Takes a route to a salvaging spot off the screen once the player is there or has left the boat. */
	private void watchSpotRoute(AfkSession.TickInputs in)
	{
		if (spotRoute == null)
		{
			return;
		}
		SpotRoute.End end = spotRoute.tick(in.ownBoat, in.playerPoint, session.wrecks().presentSites());
		if (end == SpotRoute.End.NONE)
		{
			return;
		}
		spotRoute = null;
		eventBus.post(ShortestPathMessages.clearRoute());
		setSpotStatus(end.getStatus(), false);
	}

	/** A sidebar choice saved for the character logged in, or null when none is or nobody is. */
	private String profileChoice(String key)
	{
		return configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, key);
	}

	/**
	 * Saves a sidebar choice for the character logged in. Logged out there is nobody to file it
	 * under (RuneLite would drop it silently), so the sidebar says so and nothing is saved.
	 *
	 * @return whether it was saved
	 */
	private boolean saveProfileChoice(String key, String value)
	{
		if (configManager.getRSProfileKey() == null)
		{
			setSpotStatus("Log in first: the sidebar's choices are kept per character.", true);
			return false;
		}
		if (value == null || value.isEmpty())
		{
			configManager.unsetRSProfileConfiguration(AfkSalvagingConfig.GROUP, key);
		}
		else
		{
			configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, key, value);
		}
		return true;
	}

	private SalvagingSpot autoRouteSpot()
	{
		return SpotList.spotNamed(profileChoice(AUTO_ROUTE_KEY));
	}

	private String spotFilterChoice()
	{
		String filter = profileChoice(FILTER_KEY);
		return filter == null || filter.isEmpty() ? SpotList.FILTER_ALL : filter;
	}

	private boolean nearestFirstChoice()
	{
		return Boolean.parseBoolean(profileChoice(NEAREST_FIRST_KEY));
	}

	/** Which of the Spots tab's blocks the character logged in left open or folded; missing ones keep their default. */
	private Map<String, Boolean> foldChoices()
	{
		Map<String, Boolean> open = new HashMap<>();
		for (String fold : new String[]{SalvagingSpotPanel.FOLD_TOOLS, SalvagingSpotPanel.FOLD_DOCKS, SalvagingSpotPanel.FOLD_SESSION})
		{
			String stored = profileChoice(FOLD_KEY_PREFIX + fold);
			if (stored != null && !stored.isEmpty())
			{
				open.put(fold, Boolean.parseBoolean(stored));
			}
		}
		return open;
	}

	/** The player has just stepped from a dock onto their own boat: send the marked spot, if any. */
	private void boarded()
	{
		SalvagingSpot spot = autoRouteSpot();
		if (spot == null || !config.autoRouteOnBoarding())
		{
			return;
		}
		pickSpot(spot);
		route(spot.getPoint(), spot.getSalvageName() + ", " + spot.getWhere(), "Auto route sent to Shortest Path: ", spot);
		if (ShortestPathPresence.check(pluginManager).problem() == null)
		{
			sayTip("Auto route: " + spot.getSalvageName() + ", " + spot.getWhere() + ".");
		}
	}

	private void clearSpotRoute()
	{
		clientThread.invokeLater(() ->
		{
			eventBus.post(ShortestPathMessages.clearRoute());
			spotRoute = null;
			setSpotStatus(ShortestPathPresence.check(pluginManager).problem(), true);
		});
	}

	/** Fires the full-hold notification and banner so the player can check what they set up. */
	private void sendTestAlert()
	{
		clientThread.invokeLater(() ->
		{
			testAlertAt = clock();
			notifier.notify(resolved(config.notification()), "Test alert: this is the full cargo hold alert.");
			int seconds = config.bannerSeconds() > 0 ? config.bannerSeconds() : TEST_BANNER_SECONDS;
			setSpotStatus("Test alert sent" + (config.showBanner() ? ", with the banner for " + seconds + " s." : "."), false);
		});
	}

	private void setSpotStatus(String text, boolean problem)
	{
		if (spotsPanel != null)
		{
			spotsPanel.setStatus(text, problem);
		}
	}

	/** The sidebar's session line. */
	private String statsLine()
	{
		AfkSession.Stats stats = session.stats();
		if (stats.salvages == 0 && stats.sailingXp == 0 && stats.holdsFilled == 0 && stats.waitingMillis == 0)
		{
			return "This session: nothing salvaged yet.";
		}
		String sorted = "";
		if (stats.dropped > 0 || stats.alched > 0)
		{
			sorted = " · " + stats.dropped + " dropped · " + stats.alched + " alched";
		}
		return String.format("This session: %,d salvage · %,d Sailing XP · %d hold%s filled · %s waiting for wrecks%s",
			stats.salvages, stats.sailingXp, stats.holdsFilled, stats.holdsFilled == 1 ? "" : "s",
			Durations.coarse(stats.waitingMillis), sorted);
	}

	private Set<SalvagingSpot> loadFavorites()
	{
		if (configManager.getRSProfileKey() == null)
		{
			return SpotList.decodeFavorites(null);
		}
		return SpotList.decodeFavorites(configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, FAVORITES_KEY));
	}

	private void saveFavorite(SalvagingSpot spot, boolean favorite)
	{
		if (configManager.getRSProfileKey() == null)
		{
			setSpotStatus("Favorites are kept per character: log in and press the star again to keep it.", true);
			return;
		}
		Set<SalvagingSpot> favorites = loadFavorites();
		if (favorite)
		{
			favorites.add(spot);
		}
		else
		{
			favorites.remove(spot);
		}
		String encoded = SpotList.encodeFavorites(favorites);
		if (encoded.isEmpty())
		{
			configManager.unsetRSProfileConfiguration(AfkSalvagingConfig.GROUP, FAVORITES_KEY);
		}
		else
		{
			configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, FAVORITES_KEY, encoded);
		}
	}

	private void pickSpot(SalvagingSpot spot)
	{
		pickedSpot = spot;
		if (spotsPanel != null)
		{
			spotsPanel.setPicked(spot);
		}
	}

	private boolean isWorldMapOpen()
	{
		return client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER) != null;
	}

	/**
	 * Back to "just logged in" for the boarding check, so the boat's world loading a few ticks after a hop or a reconnect
	 * is not taken as boarding and does not start Auto route (the PR audit on #22, 2026-11-03).
	 */
	private void resetBoarding()
	{
		lastSailing = false;
		lastOwnBoat = false;
		ticksSinceLogin = 0;
	}

	private void clearState()
	{
		// A login numbers the chat messages from the start again, so an old id would hide someone else's line.
		hiddenCrewOrders.clear();
		dimmedNow = false;
		session.reset();
		cargoHoldByWorldView.clear();
		cargoHoldObjects.clear();
		wreckObjects.clear();
		Arrays.fill(capacityFromInterface, CargoHoldCapacity.UNKNOWN);
		guide = SalvageGuide.Result.NONE;
		holdWindowWasOpen = false;
		holdTurnedDown = false;
		hookObjects.clear();
		stationObjects.clear();
		monitoredSlot = 0;
		holdSalvage.forget();
		lastInventorySalvage = -1;
		lastSavedHoldSalvage = null;
		alertShownAt = 0;
		reminderShownAt = 0;
		readInterfaceNextTick = false;
		lastSailingXp = -1;
		worldChecked = -1;
		worldDirty = true;
		loginPending = true;
		resetBoarding();
		sailingOverlapChecked = false;
		sortActive = false;
	}

	private void forgetBoat()
	{
		cargoHoldByWorldView.clear();
		cargoHoldObjects.clear();
		session.boat().clear();
		hookObjects.clear();
		stationObjects.clear();
	}

	/**
	 * How a notification is sent: its own setting when that is off or custom, otherwise the Default
	 * notification (owner, 2026-10-03: "all notifications would be set to this unless a specific
	 * category is disabled or set to custom").
	 */
	private Notification resolved(Notification setting)
	{
		return setting.isEnabled() && !setting.isOverride() ? config.defaultNotification() : setting;
	}

	private void give(AfkSession.Notice notice, long now)
	{
		switch (notice)
		{
			case HOLD_FULL:
				alertShownAt = now;
				send(resolved(config.notification()), session.holdMessage(notice), now);
				break;
			case HOLD_NEARLY_FULL:
				alertShownAt = now;
				Notification notification = resolved(config.notification());
				if (!config.earlyWarningSound())
				{
					notification = withoutSound(notification);
				}
				send(notification, session.holdMessage(notice), now);
				break;
			case HOOK_EMPTY:
				reminderShownAt = now;
				send(resolved(config.hookEmptyNotification()), "A salvaging hook is empty. Assign a crewmate to it.", now);
				break;
			case HOOK_IDLE:
				reminderShownAt = now;
				send(resolved(config.hookIdleNotification()), "Your salvaging hook is idle and a wreck is up. Click the hook, or assign a crewmate.", now);
				break;
			case BETTER_CREW:
				String swap = session.betterCrewMessage();
				if (swap != null)
				{
					send(resolved(config.betterCrewNotification()), swap, now);
				}
				break;
			case BOOST_DROPPED:
				int needed = session.view().levelNeeded;
				send(resolved(config.boostDroppedNotification()), "Your crew stopped salvaging: your Sailing level is too low for this wreck"
					+ (needed > 0 ? " (needs " + needed + ")." : "."), now);
				break;
			case IDLE_LOGOUT_SOON:
				send(resolved(config.idleLogoutNotification()), "You will be logged out for idling in about "
					+ Durations.countdown(session.view().idleLogoutMillis) + ". Move the mouse or press a key.", now);
				break;
			case SORTING_DONE:
				// Off by default: for players who sort with their eyes elsewhere (owner, 2026-10-03).
				send(resolved(config.sortingDoneNotification()), "You have sorted all your salvage.", now);
				break;
			case CREW_STALLED:
				send(resolved(config.crewStalledNotification()), "Your crew have stopped salvaging although a wreck is "
					+ "in reach. Nudge the boat or assign them again.", now);
				break;
			case WRECK_ROSE:
				send(resolved(config.wreckRoseNotification()), "A wreck has risen in reach.", now);
				break;
			case BOOST_RUNNING_OUT:
				int at = session.view().boostLevelNeeded;
				send(resolved(config.boostDroppedNotification()), "Your Sailing boost is about to wear off: below level "
					+ at + " your crew stop salvaging this wreck. Top it up.", now);
				break;
			case DANGER:
				String what = session.view().danger;
				send(withSoundOn(resolved(config.dangerNotification())), "Danger at your salvaging spot: "
					+ (what == null ? "check your boat" : what.toLowerCase()) + ".", now);
				break;
			case WAITING_FOR_WRECK:
				WreckTracker.NextRise next = session.view().nextWreck;
				notifier.notify(resolved(config.waitingNotification()), "Waiting for a wreck: every wreck in reach is down."
					+ (next != null && !next.overdue ? " Next in at most " + Durations.countdown(next.withinMillis) + "." : ""));
				break;
			case WORLD_TIP:
				if (config.worldTip())
				{
					sayTip("Waiting for a wreck? On the salvaging worlds (" + salvagingWorldsText()
						+ ") every site is worked, so wrecks near you come back sooner.");
				}
				break;
			default:
				break;
		}
	}

	/** Sends a notification and, when it is switched on, notes it for the dimmer's "Undim on alerts". */
	private void send(Notification notification, String message, long now)
	{
		if (notification.isEnabled())
		{
			lastAlertAt = now;
		}
		notifier.notify(notification, message);
	}

	private void followBoat(WorldView view)
	{
		if (view == null)
		{
			return;
		}
		if (session.boat().getWorldViewId() != view.getId())
		{
			session.boat().follow(view.getId());
			hookObjects.clear();
			stationObjects.clear();
		}
		scanBoat(view);
	}

	/** Picks up the facilities on the boat that were placed before the plugin was watching. */
	private void scanBoat(WorldView view)
	{
		Scene scene = view == null ? null : view.getScene();
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		if (tiles == null)
		{
			return;
		}
		for (Tile[][] plane : tiles)
		{
			for (Tile[] row : plane)
			{
				for (Tile tile : row)
				{
					GameObject[] objects = tile == null ? null : tile.getGameObjects();
					if (objects == null)
					{
						continue;
					}
					for (GameObject object : objects)
					{
						if (object != null)
						{
							objectSeen(object);
						}
					}
				}
			}
		}
	}

	/** Picks up the wrecks already in view. */
	private void scanWrecks(WorldView top)
	{
		Scene scene = top == null ? null : top.getScene();
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		if (tiles == null)
		{
			return;
		}
		long now = clock();
		for (Tile[][] plane : tiles)
		{
			for (Tile[] row : plane)
			{
				for (Tile tile : row)
				{
					GameObject[] objects = tile == null ? null : tile.getGameObjects();
					if (objects == null)
					{
						continue;
					}
					for (GameObject object : objects)
					{
						if (object != null && ShipwreckType.fromObjectId(object.getId()) != null)
						{
							session.wreckSeen(object.getWorldLocation(), object.getId(), now);
							wreckObjects.put(object.getWorldLocation(), object);
						}
					}
				}
			}
		}
	}

	private void objectSeen(GameObject object)
	{
		int worldViewId = object.getWorldView().getId();
		int id = object.getId();
		if (object.getWorldView().isTopLevel())
		{
			if (ShipwreckType.fromObjectId(id) != null)
			{
				session.wreckSeen(object.getWorldLocation(), id, clock());
				wreckObjects.put(object.getWorldLocation(), object);
			}
			return;
		}
		int resolved = resolveObjectId(id);
		if (CargoHoldCapacity.isCargoHold(resolved))
		{
			cargoHoldByWorldView.put(worldViewId, resolved);
			cargoHoldObjects.put(worldViewId, object);
		}
		if (session.boat().add(worldViewId, object.getHash(), id))
		{
			if (SalvagingHookTier.isHook(id))
			{
				hookObjects.put(object.getHash(), object);
			}
			else if (BoatFacilities.isBoatStation(id))
			{
				stationObjects.put(object.getHash(), object);
			}
		}
		else if (worldViewId == session.boat().getWorldViewId() && SalvagingHookTier.fromObjectId(resolved) != null)
		{
			// A hook shown through a multi-state object: take the variant on display.
			session.boat().add(worldViewId, object.getHash(), resolved);
			hookObjects.put(object.getHash(), object);
		}
		else if (worldViewId == session.boat().getWorldViewId() && BoatFacilities.isBoatStation(resolved))
		{
			// The same for a station shown through a multi-state object.
			session.boat().add(worldViewId, object.getHash(), resolved);
			stationObjects.put(object.getHash(), object);
		}
	}

	private void inventoryChanged(ItemContainer inventory)
	{
		Item[] items = inventory == null ? null : inventory.getItems();
		int occupied = 0;
		int holdSpace = 0;
		int salvage = 0;
		Map<Integer, Integer> counts = new HashMap<>();
		Set<ShipwreckType> types = EnumSet.noneOf(ShipwreckType.class);
		int[] slots = new int[items == null ? 0 : items.length];
		Arrays.fill(slots, -1);
		if (items != null)
		{
			for (int i = 0; i < items.length; i++)
			{
				Item item = items[i];
				if (item == null || item.getId() <= -1 || item.getQuantity() <= 0)
				{
					continue;
				}
				slots[i] = item.getId();
				occupied++;
				counts.merge(item.getId(), item.getQuantity(), Integer::sum);
				if (takesHoldSpace(item.getId()))
				{
					holdSpace++;
				}
				ShipwreckType type = ShipwreckType.fromSalvageItemId(item.getId());
				if (type != null)
				{
					salvage += item.getQuantity();
					types.add(type);
				}
			}
		}
		inventorySlots = slots;
		session.inventoryChanged(occupied, holdSpace, salvage, types, client.getTickCount());
		if (lastInventorySalvage >= 0)
		{
			holdSalvage.inventorySalvageChanged(salvage - lastInventorySalvage, client.getTickCount(), isCargoInterfaceOpen(),
				session.holdWithdrawPending(), session.holdDepositPending());
		}
		lastInventorySalvage = salvage;
		// A deposit on the hold: any stackable type that left the inventory now has a stack there, so the
		// next deposit of it adds nothing (owner, 2026-10-08).
		if (session.holdDepositPending())
		{
			boolean learned = false;
			for (int id : HoldItems.gone(lastInventory, counts))
			{
				// Salvage too, so the salvage highlight knows the hold holds some (owner, 2026-10-12).
				boolean salvageItem = ShipwreckType.fromSalvageItemId(id) != null;
				if (!HoldWhitelist.TAKES_NO_SPACE.contains(id) && (salvageItem || client.getItemDefinition(id).isStackable()))
				{
					learned |= holdItemIds.add(id);
				}
			}
			if (learned)
			{
				saveHoldItems();
			}
		}
		lastInventory = counts;
	}

	/** How many of the inventory's slots would use a hold slot if deposited. */
	private int holdSpace(ItemContainer inventory)
	{
		int space = 0;
		Item[] items = inventory == null ? null : inventory.getItems();
		if (items != null)
		{
			for (Item item : items)
			{
				if (item != null && item.getId() > -1 && item.getQuantity() > 0 && takesHoldSpace(item.getId()))
				{
					space++;
				}
			}
		}
		return space;
	}

	private void saveHoldItems()
	{
		if (monitoredSlot == 0 || configManager.getRSProfileKey() == null)
		{
			return;
		}
		String key = HOLD_ITEMS_KEY_PREFIX + monitoredSlot;
		if (holdItemIds.isEmpty())
		{
			configManager.unsetRSProfileConfiguration(AfkSalvagingConfig.GROUP, key);
		}
		else
		{
			configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, key, HoldItems.encode(holdItemIds));
		}
	}

	private void loadHoldItems(int slot)
	{
		if (configManager.getRSProfileKey() == null)
		{
			return;
		}
		HoldItems.decode(configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, HOLD_ITEMS_KEY_PREFIX + slot), holdItemIds);
	}

	/**
	 * Whether depositing this inventory slot would use a hold slot: the Sailing kit takes none, and a
	 * stackable item the hold already holds joins its stack (research, 2026-10-08).
	 */
	private boolean takesHoldSpace(int itemId)
	{
		if (HoldWhitelist.TAKES_NO_SPACE.contains(itemId))
		{
			return false;
		}
		return !(holdItemIds.contains(itemId) && client.getItemDefinition(itemId).isStackable());
	}

	private void loadCrewSlot(int slot)
	{
		int uniqueId = client.getVarbitValue(CREW_SLOT_VARBITS[slot]);
		int position = client.getVarbitValue(CREW_POSITION_VARBITS[slot]);
		Crewmate crewmate = null;
		if (uniqueId != 0)
		{
			crewmate = crewCache.get(uniqueId);
			if (crewmate == null)
			{
				crewmate = lookupCrewmate(uniqueId);
				if (!crewmate.getName().isEmpty())
				{
					crewCache.put(uniqueId, crewmate);
				}
			}
		}
		session.roster().setCrewmate(slot, crewmate);
		session.roster().setPosition(slot, position);
	}

	/** Reads a crewmate's name and deckhandiness from the game's crew table, as far as it will let us. */
	private Crewmate lookupCrewmate(int uniqueId)
	{
		String name = "";
		int deckhandiness = 0;
		try
		{
			List<Integer> rows = client.getDBRowsByValue(DBTableID.SailingCrew.ID, DBTableID.SailingCrew.COL_UNIQUE_ID, 0, uniqueId);
			if (rows != null && !rows.isEmpty())
			{
				int row = rows.get(0);
				Object[] stat = client.getDBTableField(row, DBTableID.SailingCrew.COL_STAT_DECKHANDINESS, 0);
				if (stat != null && stat.length > 0 && stat[0] instanceof Integer)
				{
					deckhandiness = (Integer) stat[0];
				}
				name = npcName(client.getDBTableField(row, DBTableID.SailingCrew.COL_CARGO_NPC, 0));
				if (name.isEmpty())
				{
					name = npcName(client.getDBTableField(row, DBTableID.SailingCrew.COL_BOAT_NPC, 0));
				}
			}
		}
		catch (RuntimeException e)
		{
			log.debug("Could not read crewmate {} from the crew table", uniqueId, e);
		}
		return new Crewmate(uniqueId, name, deckhandiness);
	}

	private String npcName(Object[] field)
	{
		if (field == null || field.length == 0 || !(field[0] instanceof Integer))
		{
			return "";
		}
		NPCComposition definition = client.getNpcDefinition((Integer) field[0]);
		return definition == null || definition.getName() == null ? "" : Text.removeTags(definition.getName());
	}

	/** Re-reads the hold of the boat the player last boarded, falling back to the remembered count. */
	private void reloadHold()
	{
		int slot = currentBoatSlot();
		boolean newSlot = slot != monitoredSlot;
		if (newSlot)
		{
			session.monitor().reset();
			holdItemIds.clear();
			holdSalvage.forget();
			monitoredSlot = slot;
		}
		if (slot == 0)
		{
			return;
		}
		if (newSlot)
		{
			// What this boat's hold held when last seen, until it is opened again.
			loadHoldItems(slot);
			holdSalvage.restore(loadSavedHoldSalvage(slot));
			// With --debug, what the hold-or-hook choice starts from on boarding.
			log.debug("Boat {}: hold salvage remembered as {}", slot, holdSalvage.get());
			if (capacityFromInterface[slot] == CargoHoldCapacity.UNKNOWN)
			{
				// Its size as the hold window last showed it, so the counter has a total before the hold is seen.
				capacityFromInterface[slot] = loadSavedCapacity(slot);
			}
			session.holdSpaceRecounted(holdSpace(client.getItemContainer(InventoryID.INV)));
		}
		// The client keeps the hold's container after the interface closes, but the server only
		// updates it while the interface is open, so it is only the truth while that is showing.
		ItemContainer container = isCargoInterfaceOpen() ? client.getItemContainer(CargoHoldContainers.containerFor(slot)) : null;
		if (container != null)
		{
			session.holdCount(CargoHoldMonitor.countUsed(container.getItems()), client.getTickCount());
			saveUsed();
		}
		else if (session.monitor().getUsed() == CargoHoldCapacity.UNKNOWN)
		{
			loadSavedUsed(slot);
		}
		refreshCapacity();
	}

	/** A crewmate said the hold is full: ours if this is our boat, otherwise just worth a shout. */
	private void holdReportedFull()
	{
		if (isOwnBoat() || !isSailing())
		{
			session.fullLine();
			saveUsed();
			return;
		}
		if (!otherBoatFullNotified)
		{
			otherBoatFullNotified = true;
			notifier.notify(resolved(config.notification()), "The cargo hold is full.");
		}
	}

	/** Prefers the capacity the game showed in the hold interface, then the hold object on the boat. */
	private void refreshCapacity()
	{
		int slot = monitoredSlot != 0 ? monitoredSlot : currentBoatSlot();
		int capacity = slot != 0 ? capacityFromInterface[slot] : CargoHoldCapacity.UNKNOWN;
		if (capacity == CargoHoldCapacity.UNKNOWN && isSailing() && isOwnBoat())
		{
			Integer objectId = cargoHoldByWorldView.get(client.getLocalPlayer().getWorldView().getId());
			if (objectId != null)
			{
				capacity = CargoHoldCapacity.forObjectId(objectId);
			}
		}
		if (capacity != CargoHoldCapacity.UNKNOWN)
		{
			session.monitor().setCapacity(capacity);
		}
	}

	private void readCargoInterface()
	{
		int capacity = widgetNumber(InterfaceID.SailingBoatCargohold.CAPACITY, true);
		int used = widgetNumber(InterfaceID.SailingBoatCargohold.OCCUPIEDSLOTS, false);
		int slot = monitoredSlot != 0 ? monitoredSlot : currentBoatSlot();
		if (capacity > 0 && capacity <= CargoHoldCapacity.MAX_SLOTS && slot != 0)
		{
			if (capacityFromInterface[slot] != capacity)
			{
				capacityFromInterface[slot] = capacity;
				saveCapacity(slot, capacity);
			}
			session.monitor().setCapacity(capacity);
			log.debug("Cargo hold interface reports capacity {} for boat {}", capacity, slot);
		}
		if (used >= 0 && used <= CargoHoldCapacity.MAX_SLOTS)
		{
			session.holdCount(used, client.getTickCount());
			saveUsed();
		}
	}

	private int widgetNumber(int componentId, boolean last)
	{
		Widget widget = client.getWidget(componentId);
		String text = widget == null ? null : widget.getText();
		if (text == null)
		{
			return CargoHoldCapacity.UNKNOWN;
		}
		String plain = Text.removeTags(text);
		return last ? CargoHoldCapacity.lastNumber(plain) : CargoHoldCapacity.firstNumber(plain);
	}

	/** Whether the cargo hold window is open on screen. */
	boolean isCargoInterfaceOpen()
	{
		Widget root = client.getWidget(InterfaceID.SailingBoatCargohold.UNIVERSE);
		return root != null && !root.isHidden();
	}

	/**
	 * Whether a game interface fills the middle of the screen: the cargo hold, a skill guide, the
	 * quest journal, a diary, the collection log, the settings, the world map and the like. The
	 * overlays step aside while one is open and come back when it closes (owner, 2026-10-03, no
	 * setting). The open interfaces are read off the client's component table: anything opened as a
	 * modal counts, except inside the chatbox, where dialogues live; so does anything, modal or
	 * not, opened into one of the frame's containers for interfaces over the viewport (modals,
	 * adverts, floating windows) in any layout. Side panels and the HUD pieces are opened non-modal
	 * into other containers, so they do not count. Client thread only.
	 */
	public boolean mainInterfaceOpen()
	{
		// Three overlays ask every frame and the plugin once a tick; the component table is walked once per
		// client cycle at most.
		int cycle = client.getGameCycle();
		if (cycle != mainInterfaceCycle)
		{
			mainInterfaceCycle = cycle;
			mainInterfaceOpenCached = readMainInterfaceOpen();
		}
		return mainInterfaceOpenCached;
	}

	private boolean readMainInterfaceOpen()
	{
		for (WidgetNode open : client.getComponentTable())
		{
			int component = (int) open.getHash();
			boolean modalOutsideChat = open.getModalMode() != WidgetModalMode.NON_MODAL
				&& WidgetUtil.componentToInterface(component) != InterfaceID.CHATBOX;
			if (modalOutsideChat || isMainViewportContainer(component))
			{
				return true;
			}
		}
		return isCargoInterfaceOpen();
	}

	/** Whether a component is one of the frame's containers for interfaces over the viewport, in any layout. */
	static boolean isMainViewportContainer(int componentId)
	{
		for (int container : MAIN_VIEWPORT_CONTAINERS)
		{
			if (componentId == container)
			{
				return true;
			}
		}
		return false;
	}

	private void saveUsed()
	{
		if (monitoredSlot == 0 || configManager.getRSProfileKey() == null)
		{
			return;
		}
		String key = USED_KEY_PREFIX + monitoredSlot;
		int used = session.monitor().getUsed();
		if (used == CargoHoldCapacity.UNKNOWN)
		{
			configManager.unsetRSProfileConfiguration(AfkSalvagingConfig.GROUP, key);
		}
		else
		{
			String saved = configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, key);
			if (saved == null || !saved.equals(String.valueOf(used)))
			{
				configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, key, used);
			}
		}
	}

	private void saveCapacity(int slot, int capacity)
	{
		if (configManager.getRSProfileKey() != null)
		{
			configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, CAPACITY_KEY_PREFIX + slot, capacity);
		}
	}

	/**
	 * Writes the hold's salvage for this boat when it has changed, once a tick at most, so the value left at logout
	 * is the last one known (owner, 2026-10-17). An unknown count writes nothing.
	 */
	private void saveHoldSalvage()
	{
		int count = holdSalvage.get();
		if (monitoredSlot == 0 || count == HoldSalvageCount.UNKNOWN || configManager.getRSProfileKey() == null)
		{
			return;
		}
		String key = HOLD_SALVAGE_KEY_PREFIX + monitoredSlot;
		String entry = key + "=" + count;
		if (!entry.equals(lastSavedHoldSalvage))
		{
			configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, key, count);
			lastSavedHoldSalvage = entry;
		}
	}

	/** This boat's salvage in the hold as last saved, or {@link HoldSalvageCount#UNKNOWN}. */
	private int loadSavedHoldSalvage(int slot)
	{
		if (configManager.getRSProfileKey() == null)
		{
			return HoldSalvageCount.UNKNOWN;
		}
		String saved = configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, HOLD_SALVAGE_KEY_PREFIX + slot);
		try
		{
			return saved == null ? HoldSalvageCount.UNKNOWN : Integer.parseInt(saved.trim());
		}
		catch (NumberFormatException e)
		{
			log.debug("Ignoring unreadable remembered hold salvage '{}' for boat {}", saved, slot);
			return HoldSalvageCount.UNKNOWN;
		}
	}

	private int loadSavedCapacity(int slot)
	{
		if (configManager.getRSProfileKey() == null)
		{
			return CargoHoldCapacity.UNKNOWN;
		}
		return CargoHoldCapacity.parseRemembered(
			configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, CAPACITY_KEY_PREFIX + slot));
	}

	private void loadSavedUsed(int slot)
	{
		if (configManager.getRSProfileKey() == null)
		{
			return;
		}
		String saved = configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, USED_KEY_PREFIX + slot);
		if (saved == null)
		{
			return;
		}
		try
		{
			session.monitor().setEstimatedUsed(Integer.parseInt(saved.trim()));
		}
		catch (NumberFormatException e)
		{
			log.debug("Ignoring unreadable remembered cargo count '{}' for boat {}", saved, slot);
		}
	}

	/**
	 * The same notification with its sound turned off. A notification the player has not customized
	 * would otherwise be replaced by RuneLite's global settings on the way out, so those are copied in
	 * first, exactly as the Notifier does, before the sound is switched off.
	 */
	/**
	 * The danger alert always makes a sound (owner, 2026-10-08: "a flashing red overlay alert with sound"):
	 * the notification as set, but with the system sound where it would otherwise be silent.
	 */
	private Notification withSoundOn(Notification base)
	{
		if (!base.isEnabled())
		{
			return base;
		}
		Notification resolved = base;
		if (!base.isOverride() || !base.isInitialized())
		{
			resolved = withoutSound(base).withSound(runeLiteConfig.notificationSound());
		}
		return resolved.getSound() == NotificationSound.OFF ? resolved.withSound(NotificationSound.NATIVE) : resolved;
	}

	private Notification withoutSound(Notification base)
	{
		Notification resolved = base;
		if (!base.isOverride() || !base.isInitialized())
		{
			resolved = new Notification()
				.withEnabled(base.isEnabled())
				.withInitialized(true)
				.withOverride(true)
				.withTray(runeLiteConfig.enableTrayNotifications())
				.withRequestFocus(runeLiteConfig.notificationRequestFocus())
				.withVolume(runeLiteConfig.notificationVolume())
				.withTimeout(runeLiteConfig.notificationTimeout())
				.withGameMessage(runeLiteConfig.enableGameMessageNotification())
				.withFlash(runeLiteConfig.flashNotification())
				.withFlashColor(runeLiteConfig.notificationFlashColor())
				.withSendWhenFocused(runeLiteConfig.sendNotificationsWhenFocused());
		}
		return resolved.withSound(NotificationSound.OFF);
	}

	/** The boat slot (1 to 5) the player last boarded, or 0 if none. */
	private int currentBoatSlot()
	{
		int slot = client.getVarbitValue(VarbitID.SAILING_LAST_PERSONAL_BOAT_BOARDED);
		return slot >= 1 && slot <= CargoHoldContainers.BOAT_SLOTS ? slot : 0;
	}

	/** Follows a multi-state object to the variant currently shown so its tier can be read. */
	private int resolveObjectId(int objectId)
	{
		if (CargoHoldCapacity.isCargoHold(objectId) || SalvagingHookTier.isHook(objectId))
		{
			return objectId;
		}
		ObjectComposition definition = client.getObjectDefinition(objectId);
		if (definition == null || definition.getImpostorIds() == null)
		{
			return objectId;
		}
		ObjectComposition shown = definition.getImpostor();
		return shown == null ? objectId : shown.getId();
	}

	/** The world entity of the boat the player is on, or null. */
	private WorldEntity boatEntity()
	{
		Player player = client.getLocalPlayer();
		WorldView top = client.getTopLevelWorldView();
		if (player == null || top == null || player.getWorldView() == null || player.getWorldView().isTopLevel())
		{
			return null;
		}
		return top.worldEntities().byIndex(player.getWorldView().getId());
	}

	private static int crewCapacity(WorldEntity boat)
	{
		if (boat == null || boat.getConfig() == null)
		{
			return CrewRoster.SLOTS;
		}
		switch (boat.getConfig().getId())
		{
			case ENTITY_RAFT:
				return 0;
			case ENTITY_SKIFF:
				return 2;
			case ENTITY_SLOOP:
				return CrewRoster.SLOTS;
			default:
				return CrewRoster.SLOTS;
		}
	}

	/** Where the player stands in the top-level world, even while aboard a boat. */
	private WorldPoint playerTopLevelPoint()
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return null;
		}
		WorldView view = player.getWorldView();
		if (view == null || view.isTopLevel())
		{
			return player.getWorldLocation();
		}
		WorldEntity boat = boatEntity();
		return boat == null ? null : topLevelPoint(boat, player.getLocalLocation());
	}

	private WorldPoint topLevelPoint(WorldEntity boat, LocalPoint local)
	{
		if (local == null)
		{
			return null;
		}
		LocalPoint top = boat.transformToMainWorld(local);
		return top == null ? null : WorldPoint.fromLocal(client, top);
	}

	/** The middle of the player's own boat in the top-level scene, or null when not aboard it. Client thread. */
	public LocalPoint ownBoatLocation()
	{
		WorldEntity boat = boatEntity();
		return boat == null || boat.getOwnerType() != WorldEntity.OWNER_TYPE_SELF_PLAYER ? null : boat.getLocalLocation();
	}

	/** Where the boat itself is in the top-level world. */
	private WorldPoint topLevelPoint(WorldEntity boat)
	{
		LocalPoint local = boat.getLocalLocation();
		return local == null ? null : WorldPoint.fromLocal(client, local);
	}

	/** Every other boat in view, as a point in the top-level world: a boat beside a wreck is working it. */
	private List<WorldPoint> otherBoatPoints(WorldEntity ours)
	{
		WorldView top = client.getTopLevelWorldView();
		if (top == null)
		{
			return Collections.emptyList();
		}
		List<WorldPoint> points = new ArrayList<>();
		for (WorldEntity boat : top.worldEntities())
		{
			if (boat == ours)
			{
				continue;
			}
			WorldPoint point = topLevelPoint(boat);
			if (point != null)
			{
				points.add(point);
			}
		}
		return points;
	}

	private List<AfkSession.HookInput> hookInputs(WorldEntity boat)
	{
		List<AfkSession.HookInput> hooks = new ArrayList<>();
		if (boat == null)
		{
			return hooks;
		}
		for (BoatFacilities.Hook hook : session.boat().hooks())
		{
			GameObject object = hookObjects.get(hook.getHash());
			WorldPoint point = object == null ? null : topLevelPoint(boat, object.getLocalLocation());
			hooks.add(new AfkSession.HookInput(point, hook.getTier(), hook.isSecond()));
		}
		return hooks;
	}

	private void requestWorlds()
	{
		if (worldRequest != null)
		{
			worldRequest.cancel(false);
		}
		worldRequest = executor.submit(() ->
		{
			try
			{
				worldResult = worldService.getWorlds();
			}
			catch (RuntimeException e)
			{
				log.debug("World list not available", e);
			}
			worldDirty = true;
		});
	}

	private void refreshWorld()
	{
		int world = client.getWorld();
		if (!worldDirty && world == worldChecked)
		{
			return;
		}
		worldDirty = false;
		worldChecked = world;
		String activity = null;
		WorldResult result = worldResult;
		if (result != null)
		{
			World entry = result.findWorld(world);
			activity = entry == null ? null : entry.getActivity();
		}
		salvagingWorld = SalvagingWorlds.isSalvagingWorld(world, activity, SalvagingWorlds.parse(config.salvagingWorlds()));
	}

	/** Remembers the learned rate correction per wreck in the RuneScape profile's config. */
	private final class ProfileMemory implements AfkSession.MemoryStore
	{
		@Override
		public String load(ShipwreckType wreck)
		{
			if (configManager.getRSProfileKey() == null)
			{
				return null;
			}
			return configManager.getRSProfileConfiguration(AfkSalvagingConfig.GROUP, RATE_KEY_PREFIX + wreck.name());
		}

		@Override
		public void save(ShipwreckType wreck, String memory)
		{
			if (configManager.getRSProfileKey() == null || memory == null)
			{
				return;
			}
			configManager.setRSProfileConfiguration(AfkSalvagingConfig.GROUP, RATE_KEY_PREFIX + wreck.name(), memory);
		}

		@Override
		public void clear(ShipwreckType wreck)
		{
			if (configManager.getRSProfileKey() != null)
			{
				configManager.unsetRSProfileConfiguration(AfkSalvagingConfig.GROUP, RATE_KEY_PREFIX + wreck.name());
			}
		}
	}
}
