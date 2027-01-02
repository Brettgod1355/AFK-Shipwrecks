/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.runelite.api.coords.WorldPoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Everything the plugin knows about the current salvaging session, and how it fits together.
 * <p>
 * The plugin turns client events into calls on this class and reads back a {@link View} each tick;
 * nothing in here touches the client, so the way the signals combine can be tested with scripted
 * sessions. Times are milliseconds from a steady clock; ticks are game ticks.
 */
public final class AfkSession
{
	private static final Logger log = LoggerFactory.getLogger(AfkSession.class);

	/** Tiles from a hook within which a wreck can be worked. */
	public static final int HOOK_RANGE = 8;
	/** How near another boat's center must be to a wreck to be taken as working it: hook reach plus half a sloop. */
	public static final int OTHER_BOAT_REACH = HOOK_RANGE + 5;
	/** Tiles from the player used when no hook position is known. */
	public static final int PLAYER_RANGE = 12;
	/** Ticks the boat must have stood still before it counts as parked. */
	public static final int PARKED_TICKS = 5;
	/** Ticks to wait for the inventory to change after a deposit or withdraw click: the walk to the hold takes a few. */
	public static final int HOLD_ACTION_TICKS = 10;
	/** Ticks the player needs to sort one piece of salvage. */
	public static final int SORT_TICKS = 3;
	/** How close together the player getting onto a hook and a crewmate leaving one must be to call it a takeover. */
	static final int TAKEOVER_TICKS = 5;
	/** Unanswered wails from the ghost, in a row, before he is taken to have stopped salvaging. */
	public static final int GHOST_SILENCE_LINES = 6;
	/** How near capacity the tally must be for the ghost's silence to mean the hold is full. */
	public static final int GHOST_SILENCE_SLOTS = 3;
	/** Assumed share of time a wreck is up when nothing has been measured yet. */
	public static final double AVAILABILITY_PRIOR_SALVAGING_WORLD = 0.93;
	public static final double AVAILABILITY_PRIOR_OTHER_WORLD = 0.8;
	public static final long AVAILABILITY_PRIOR_WEIGHT_MILLIS = 5 * 60_000L;
	/** How long the crew must have waited for a wreck before the world tip is offered. */
	public static final long WORLD_TIP_AFTER_MILLIS = 60_000;
	/** How long every wreck in reach must have been down before the (optional) waiting notification. */
	public static final long WAITING_ALERT_AFTER_MILLIS = 10_000;
	/** How long the danger notice stays up after the last hit. */
	static final long DANGER_SHOWN_MILLIS = 10_000;
	/** At most one danger notification this often; the flashing notice covers the rest. */
	static final long DANGER_REPEAT_MILLIS = 30_000;

	/** Grace after "no more salvage to sort" before the (optional) done-sorting notification (owner: five seconds). */
	public static final long SORTING_DONE_GRACE_MILLIS = 5_000;
	/** Client ticks are 20 ms; the game's idle timeout is measured in them. */
	public static final int CLIENT_TICK_MILLIS = 20;
	/** Inventory slots. */
	public static final int INVENTORY_SLOTS = 28;

	/** Somewhere to remember the learned rate correction between sessions. */
	public interface MemoryStore
	{
		String load(ShipwreckType wreck);

		void save(ShipwreckType wreck, String memory);

		/** Forgets what was remembered for a wreck. */
		void clear(ShipwreckType wreck);
	}

	/** Running totals since the client started, for the sidebar. Logging out does not clear them. */
	public static final class Stats
	{
		/** Salvage hooked aboard the player's own boat, by crew and player. */
		public int salvages;
		/** Sailing XP earned aboard, salvaging and sorting alike. */
		public long sailingXp;
		/** Times the hold was confirmed full. */
		public int holdsFilled;
		/** Time spent with no wreck up to salvage. */
		public long waitingMillis;
		/** Drop clicks on items the sorter boxed red. */
		public int dropped;
		/** High Level Alchemy casts. */
		public int alched;

		public void reset()
		{
			salvages = 0;
			sailingXp = 0;
			holdsFilled = 0;
			waitingMillis = 0;
			dropped = 0;
			alched = 0;
		}
	}

	/** Player choices the session needs. */
	public static final class Settings
	{
		public int warnSlotsRemaining;
		public long repeatFullMillis;
		public long graceMillis = 15_000;
		public long repeatReminderMillis = 60_000;
		public boolean salvagingWorld;
		/** Warn this long before the idle logout; 0 for never. */
		public long idleWarnMillis = 60_000;
		/** Warn a little before a Sailing boost wears off below the wreck's level (owner, 2026-10-08). */
		public boolean boostWarnBefore = true;
		/** Say so once the crew have stopped because the boost wore off (2.0's warning). */
		public boolean boostWarnAfter = true;
		/** When a full or nearly full hold is worth an alert. */
		public FullHoldWhen fullHoldWhen = FullHoldWhen.ALWAYS;
	}

	/** A hook on the boat as the client sees it right now. */
	public static final class HookInput
	{
		public final WorldPoint point;
		public final SalvagingHookTier tier;
		public final boolean second;

		public HookInput(WorldPoint point, SalvagingHookTier tier, boolean second)
		{
			this.point = point;
			this.tier = tier;
			this.second = second;
		}
	}

	/** What the client knows this tick. */
	public static final class TickInputs
	{
		public int tick;
		public long now;
		public boolean sailing;
		public boolean ownBoat;
		/** Crew slots the boat can carry. */
		public int boatCrewCapacity;
		public int animation;
		public int boostedSailingLevel;
		/** The Sailing level without boosts: a boost never wears off below it. */
		public int realSailingLevel;
		/** The boat's hit points as the Sailing side panel shows them, or -1 when unknown. */
		public int boatHp = -1;
		/** Whether the player is poisoned or envenomed. */
		public boolean poisoned;
		/** Damage hitsplats on the player since the last tick. */
		public int playerHits;
		public List<HookInput> hooks = Collections.emptyList();
		/** Where the boat itself is, in the top-level world; it does not move when the player walks the deck. */
		public WorldPoint boatPoint;
		/** Where the player stands, in the top-level world. */
		public WorldPoint playerPoint;
		/** Where the player stands in their own world view (on a boat: the deck, which moves with it), or null. */
		public Object deckPoint;
		/** Other players' boats in view, in the top-level world; ours left out. */
		public List<WorldPoint> otherBoats = Collections.emptyList();
		public boolean cargoInterfaceOpen;
		/** Milliseconds before the game logs the player out for idling, or -1 when not known. */
		public long idleLogoutMillis = -1;
	}

	/** Things the plugin should tell the player about this tick. */
	public enum Notice
	{
		HOLD_FULL,
		HOLD_NEARLY_FULL,
		HOOK_EMPTY,
		HOOK_IDLE,
		/** A stronger crewmate is idle while a weaker one works a hook. */
		BETTER_CREW,
		/** Every wreck in reach has been down for a little while. */
		WAITING_FOR_WRECK,
		/** The station ran out of salvage to sort a few seconds ago and the player has not started again. */
		SORTING_DONE,
		BOOST_DROPPED,
		WORLD_TIP,
		/** The game will log the player out for idling soon, and they are aboard their own boat. */
		IDLE_LOGOUT_SOON,
		/** The crew stopped bringing salvage in although a wreck they can work is in reach (owner, 2026-10-08). */
		CREW_STALLED,
		/** A wreck rose in reach after a wait (owner, 2026-10-08). */
		WRECK_ROSE,
		/** A boost is about to wear off below the level the wreck in reach needs (owner, 2026-10-08). */
		BOOST_RUNNING_OUT,
		/** The boat is being damaged, or the player hit or poisoned, while parked at a spot (owner, 2026-10-08). */
		DANGER
	}

	/** What to show. */
	public static final class View
	{
		public AfkEstimate estimate = AfkEstimate.of(AfkEstimate.State.NOT_SAILING);
		/** Smoothed countdown for the estimate, or -1. */
		public long countdownMillis = -1;
		public PlayerActivity activity = PlayerActivity.IDLE;
		public int hookCount;
		public List<Crewmate> crewOnHooks = Collections.emptyList();
		/** The crew can salvage a wreck now and have not stalled (the dimmer, 2.5). */
		public boolean crewSalvaging;
		/**
		 * No free inventory slot, and it filled while the player was at a hook: their own salvaging, not salvage taken
		 * out of the cargo hold to sort (the dimmer's "Undim when inventory full", owner 2026-11-03).
		 */
		public boolean inventoryFullFromHook;
		/** "Alert when", or being off the own boat, holds the hold alerts back right now, and the hold banner with them (owner, 2027-01-01). */
		public boolean holdAlertHeld = true;
		/** Aboard, and the boat has stood still for {@link #PARKED_TICKS}. */
		public boolean parked;
		public boolean playerAtHook;
		public int emptyHooks;
		public int spareCrew;
		public boolean spareCrewCannotUseHook;
		public HookWatch.Reason reminder;
		/** Whether to flash the guide to assign a crewmate to the empty hook (before the reminder once sorting). */
		public boolean assignGuide;
		/** A swap already suggested and still worth making, or null. */
		public CrewSwapWatch.Suggestion betterCrew;
		/** How long the boat has stood on one tile, 0 while it moves or when not sailing. */
		public long boatStillMillis;
		/** When a wreck should next rise in reach while we wait, or null when nothing says. */
		public WreckTracker.NextRise nextWreck;
		/** Whether a wreck site, up or sunk, is within reach of a hook: the boat is at a spot, not merely beside one. */
		public boolean atSpot;
		/** Usable wrecks up in reach. */
		public int wrecksUp;
		/** Wrecks up in reach that the player's level is too low for. */
		public int higherWrecksUp;
		public long wreckWindowMillis;
		public boolean wreckWindowAnchored;
		/** Every usable wreck in reach has outlived its clock and is still up: it sinks any moment, at no time we can name. */
		public boolean wreckWindowOverdue;
		public ShipwreckType wreckType;
		public int levelNeeded;
		public long waitingMillis = -1;
		public long sortingLeftMillis = -1;
		public long idleLogoutMillis = -1;
		/** The idle logout is within the warning window and the player is aboard their own boat. */
		public boolean idleWarning;
		public boolean showWorldTip;
		/** What is endangering the boat right now, worded for the flashing notice, or null. */
		public String danger;
		/** The highest level a usable wreck in reach needs, or 0. */
		public int boostLevelNeeded;
		public boolean hazardous;
	}

	private final CargoHoldMonitor monitor = new CargoHoldMonitor();
	private final CrewRoster roster = new CrewRoster();
	private final BoatFacilities boat = new BoatFacilities();
	private final WreckTracker wrecks = new WreckTracker();
	private final SalvageEvents events = new SalvageEvents();
	private final HookWatch hookWatch = new HookWatch();
	private final CrewSwapWatch crewSwap = new CrewSwapWatch();
	/** Crewmates on hooks last tick, by unique id, to see who the player takes a hook from. */
	private Set<Integer> onHooksLastTick = Collections.emptySet();
	/** The last crewmate to leave a hook, and when; 0 and -1 for none. */
	private int leftHookId;
	private int leftHookTick = -1;
	/** When the player last got onto a hook, or -1 while they are not on one. */
	private int onHookSince = -1;
	/** The crewmate whose hook the player took, while the player stays on it; 0 for none. */
	private int hookTakenFrom;
	private final PlayerActivity.Detector activity = new PlayerActivity.Detector();
	private final SmoothedCountdown countdown = new SmoothedCountdown();
	private final MemoryStore memory;
	private SalvageRateModel rate = new SalvageRateModel();
	private ShipwreckType rateWreck;

	private final Settings settings = new Settings();
	/** Replaced, not cleared, on a reset, so nothing of the last session shows before the first tick (review, 2026-10-04). */
	private View view = new View();
	private final Stats stats = new Stats();
	private boolean wasConfirmedFull;
	private long lastTickNow = -1;

	private int tick;
	private long now;
	/** Whether the last tick found the player on their own boat: crew speech heard elsewhere is not ours. */
	private boolean aboard;
	private int lastContainerTick = Integer.MIN_VALUE;
	/** The last tick the cargo hold interface was open; crew XP right after it is held-back pay. */
	private int holdOpenTick = Integer.MIN_VALUE / 2;
	private static final int HELD_BACK_XP_TICKS = 2;
	/**
	 * Salvage the hold's reads showed arriving while it was open (not a deposit): the only salvage whose XP the
	 * game can hold back. With none, XP just after closing is a new salvage (in game, 2026-10-13, 16:21).
	 */
	private int landedWhileOpen;
	/** Salvage a hold read showed before its event was counted, and the tick of that read. */
	private int heldAhead;
	/** More than this between reads is not salvage landing early (a login, a deposit). */
	private static final int HELD_AHEAD_MAX = 3;
	private int heldAheadTick = Integer.MIN_VALUE;
	private int fullLineTick = Integer.MIN_VALUE;
	private boolean inventoryKnown;
	private int inventorySalvage;
	private int freeInventorySlots = INVENTORY_SLOTS;
	/** The inventory is full and filled while the player was at a hook; cleared once a slot frees up. */
	private boolean inventoryFilledAtHook;
	/** Whether the inventory was full last tick, so only the tick it fills decides where it filled. */
	private boolean inventoryWasFull;
	/**
	 * The tick a withdraw from the hold last went through, or NONE: the pending click is resolved before the inventory is
	 * looked at, so it is noted here (the PR audit on #22, 2026-11-03).
	 */
	private int lastWithdrawTick = NONE;
	/**
	 * Inventory slots whose items would take hold space if deposited: tools take none, and a stack the
	 * hold already has adds to it (research, 2026-10-08: the Sailing plugin counted both, its #226).
	 */
	private int occupiedInventorySlots;
	/** The tick the session last ran, and when a hold click last turned into a counted inventory change. */
	private int currentTick;
	private int holdActionResolvedTick = Integer.MIN_VALUE;
	private Set<ShipwreckType> inventorySalvageTypes = Collections.emptySet();
	private int pendingHoldTicks;
	private boolean pendingWithdraw;
	/** The pending click was made inside the open hold, so nothing the player does next can stop it. */
	private boolean pendingInInterface;
	private int inventoryBefore;
	private boolean inventoryChanged;
	/**
	 * The tick another click was made while a hold click was pending, or NONE. The game may already be
	 * carrying out the hold click when that click arrives, so it is called off only once a tick has passed
	 * with no change (in game, 2026-10-17: Deposit-all, then Walk here, Drop, Command or Open just as the
	 * player reached the hold, eight times, the deposit landing every time).
	 */
	private static final int NONE = Integer.MIN_VALUE;
	private int cancelClickTick = NONE;
	/**
	 * Ticks of the Drop, eat and alchemy clicks on items that take hold space whose items have not left the
	 * inventory yet, oldest first. A click older than a tick that never showed found nothing (a Drop after a
	 * deposit that emptied the inventory) and is forgotten.
	 */
	private final List<RemovalClick> removalClicks = new ArrayList<>();

	/** A Drop, eat or alchemy click: when, and on which inventory slot (-1 when unknown). */
	private static final class RemovalClick
	{
		final int tick;
		final int slot;

		RemovalClick(int tick, int slot)
		{
			this.tick = tick;
			this.slot = slot;
		}
	}
	/**
	 * How many of those were clicked ahead of the pending deposit click: each goes through whatever the
	 * deposit does, in the same inventory change when the player is beside the hold.
	 */
	private int removalsBeforeHold;
	/** The tick the game last played the drop sound. */
	private int dropSoundTick = NONE;
	/** The tick of the pending hold click. */
	private int holdClickTick = NONE;
	private int sortingFinishTick = -1;
	private PlayerActivity lastActivity = PlayerActivity.IDLE;
	private WorldPoint lastBoatPoint;
	private int stillTicks;
	private boolean hazardous;
	private WorldPoint hazardAt;
	private long waitingSince = -1;
	private boolean worldTipGiven;
	private boolean waitingNotified;
	private boolean crewStallNotified;
	private boolean boostRunningOutNotified;
	/** The boat's hit points last tick, and whether the player was poisoned then. */
	private int lastBoatHp = -1;
	/** The kind of salvage the crew last put into the hold, until the plugin has taken note of it. */
	private ShipwreckType crewSalvageType;
	/** Crew salvage the tally counted with the hold shut, until the plugin has taken note of it. */
	private int crewSalvageCounted;
	private boolean lastPoisoned;
	/** Until when the last danger is shown, what it was, and when the last danger notification went out. */
	private long dangerUntil = -1;
	private String dangerText;
	private long dangerNotifiedAt = -1;
	/** When the game last said there was no more salvage to sort, or -1. */
	private long sortingDoneAt = -1;
	private boolean boostDropNotified;
	/** Whether the crew had a wreck they could work in reach on the last tick. */
	private boolean usableWreckLastTick;
	private boolean idleWarned;
	private long lastAvailabilityAt = Long.MIN_VALUE;

	public AfkSession(MemoryStore memory)
	{
		this.memory = memory;
	}

	public Settings settings()
	{
		return settings;
	}

	public Stats stats()
	{
		return stats;
	}

	/**
	 * Throws away the learned rate correction for every wreck, in memory and in the store, so the
	 * timer starts again from the published tables.
	 */
	public void forgetLearnedRates()
	{
		rate = new SalvageRateModel();
		if (memory != null)
		{
			for (ShipwreckType type : ShipwreckType.values())
			{
				memory.clear(type);
			}
		}
	}

	/** The highest Sailing level among the wrecks the crew can work in reach: a boost below it stops one of them. */
	static int highestLevelNeeded(List<WreckTracker.Site> eligible)
	{
		int needed = 0;
		for (WreckTracker.Site site : eligible)
		{
			needed = Math.max(needed, site.getType().getSailingLevel());
		}
		return needed;
	}

	public CargoHoldMonitor monitor()
	{
		return monitor;
	}

	/** Crew salvage that has landed but waits on its line or XP to be counted; for the replay's drift check. */
	int pendingCrewSalvage()
	{
		return events.pending();
	}

	public CrewRoster roster()
	{
		return roster;
	}

	/** The idle crewmate with the most deckhandiness who can work a hook needing this much, or null. */
	public Crewmate bestIdleFor(int needed, int tick)
	{
		int floor = boat.hasWhirlpoolKeg() ? 2 : 0;
		Crewmate best = null;
		int bestDeckhandiness = 0;
		for (Crewmate crewmate : roster.idle(tick))
		{
			int deckhandiness = Math.max(floor, crewmate.effectiveDeckhandiness());
			if (deckhandiness >= needed && (best == null || deckhandiness > bestDeckhandiness))
			{
				best = crewmate;
				bestDeckhandiness = deckhandiness;
			}
		}
		return best;
	}

	public BoatFacilities boat()
	{
		return boat;
	}

	public WreckTracker wrecks()
	{
		return wrecks;
	}

	public SalvageRateModel rate()
	{
		return rate;
	}

	public View view()
	{
		return view;
	}

	public PlayerActivity activity()
	{
		return activity.current();
	}

	/** Milliseconds before the game's idle logout, from the client's idle counters, or -1 when it is not counting. */
	public static long idleLogoutMillis(int timeoutClientTicks, int mouseIdleTicks, int keyboardIdleTicks)
	{
		if (timeoutClientTicks <= 0)
		{
			return -1;
		}
		int idle = Math.min(mouseIdleTicks, keyboardIdleTicks);
		return Math.max(0, (long) (timeoutClientTicks - idle) * CLIENT_TICK_MILLIS);
	}

	// ---- Events from the client ----

	/** A crewmate on this boat said they hooked salvage. Ignored unless the player is on their own boat. */
	public void crewLine(String speakerName, int tick)
	{
		if (!aboard)
		{
			return;
		}
		int slot = roster.slotByName(speakerName);
		int deckhandiness = 0;
		if (slot >= 0)
		{
			roster.noteSalvage(slot, tick);
			deckhandiness = effectiveDeckhandiness(roster.getCrewmate(slot));
		}
		events.crewLine(deckhandiness, tick);
	}

	/** The ghost crewmate wailed. */
	/**
	 * The kind of salvage the crew have put into the hold since the last call, or null for none; the call
	 * clears it. The hold's contents are only read while it is open, so this is how the plugin knows there is
	 * salvage waiting in it in between.
	 */
	public ShipwreckType takeCrewSalvage()
	{
		ShipwreckType taken = crewSalvageType;
		crewSalvageType = null;
		return taken;
	}

	/**
	 * How many crew salvages the tally counted since the last call, with the hold shut; the call clears it.
	 * Salvage the hold's reads already held is not in it, so the plugin can add it to the hold's salvage count.
	 */
	public int takeCrewSalvageCounted()
	{
		int taken = crewSalvageCounted;
		crewSalvageCounted = 0;
		return taken;
	}

	public void ghostLine(int tick)
	{
		if (aboard)
		{
			events.ghostLine(tick);
		}
	}

	/** The game said the crew's held-back XP is being paid; see {@link SalvageEvents#heldBackXpLine}. */
	public void heldBackXpLine(int tick)
	{
		if (aboard)
		{
			events.heldBackXpLine(tick);
		}
	}

	/** A crewmate on this boat, or the game, said the hold is full. */
	public void fullLine()
	{
		monitor.markFullByGame();
		fullLineTick = tick;
	}

	/** The game said it is not safe to salvage here. */
	public void hazardLine(WorldPoint boatPoint)
	{
		hazardous = true;
		hazardAt = boatPoint;
	}

	/** Sailing XP arrived. */
	public void sailingXp(int delta, int tick)
	{
		if (!aboard)
		{
			return;
		}
		if (tick - holdOpenTick <= HELD_BACK_XP_TICKS && landedWhileOpen > 0)
		{
			// The game holds the crew's XP back while the hold is open and pays it all on closing ("You gain
			// some experience by watching your crew work."). It is for salvage the hold reads already counted
			// (in game, 2026-10-11: 260 XP, four level 4 shares, counted as four new salvages).
			log.debug("{} Sailing XP at tick {} is held-back pay from the open hold, not counted", delta, tick);
			stats.sailingXp += delta;
			// What the open hold's reads and lines were still owed is in this pay too.
			heldAhead = 0;
			landedWhileOpen = 0;
			events.heldBackXpPaid();
			return;
		}
		SalvageEvents.XpContext context = new SalvageEvents.XpContext();
		context.wreck = view.wreckType;
		context.playerSalvaging = activity.current() == PlayerActivity.SALVAGING;
		context.playerSorting = activity.current() == PlayerActivity.SORTING;
		context.crewDeckhandiness = deckhandinessOnHooks(tick);
		double[] sorting = new double[inventorySalvageTypes.size()];
		int i = 0;
		for (ShipwreckType type : inventorySalvageTypes)
		{
			sorting[i++] = type.getSortingXp();
		}
		context.sortingXp = sorting;
		events.sailingXp(delta, tick, context);
		stats.sailingXp += delta;
	}

	/** The player used the crystal extractor, whose XP must not be read as salvage. */
	public void extractorUsed(int tick)
	{
		events.ignoreXpUntil(tick + SalvageEvents.WINDOW_TICKS);
	}

	/**
	 * The player's inventory changed. The first call after a reset only records where things stand.
	 *
	 * @param occupied     occupied inventory slots
	 * @param salvage      unsorted salvage items in it
	 * @param salvageTypes which wrecks that salvage came from
	 */
	public void inventoryChanged(int occupied, int salvage, Set<ShipwreckType> salvageTypes, int tick)
	{
		inventoryChanged(occupied, occupied, salvage, salvageTypes, tick);
	}

	/**
	 * The inventory changed.
	 *
	 * @param occupied   slots with anything in them
	 * @param holdSpace  of those, the slots that would take hold space if deposited (see {@link #occupiedInventorySlots})
	 */
	public void inventoryChanged(int occupied, int holdSpace, int salvage, Set<ShipwreckType> salvageTypes, int tick)
	{
		if (inventoryKnown)
		{
			int fall = inventoryBefore - holdSpace;
			forgetStaleRemovals(tick);
			if (pendingHoldTicks > 0)
			{
				if (!pendingWithdraw && fall > 0 && fall <= removalClicks.size())
				{
					// No more slots gone than the player just dropped, ate or alched: those items, not the
					// deposit, which may still land (in game, 2026-10-17: Drop then Deposit-all in one tick,
					// the drop landing first and the 19 deposited a tick later; two Drops around a Deposit-all
					// from afar, both landing, no deposit).
					removalsLanded(fall);
					inventoryBefore = holdSpace;
				}
				else
				{
					// Only a change in the direction the click implies can be that click's doing.
					boolean matches = pendingWithdraw ? holdSpace > inventoryBefore : holdSpace < inventoryBefore;
					if (matches)
					{
						inventoryChanged = true;
					}
					else if (holdSpace != inventoryBefore)
					{
						// The other way: a pickup ahead of the deposit, or a drop ahead of the withdrawal,
						// which the hold click then moves too, so the baseline follows it (in game,
						// 2026-10-17, tick 2383: a salvage picked up in the tick of the Deposit-all click
						// landed after it; 4 went in, 3 were counted).
						inventoryBefore = holdSpace;
					}
				}
			}
			else if (holdSpace < occupiedInventorySlots)
			{
				// The dropped items left on their own, before any hold click: a deposit clicked straight after
				// gets all of its slots (in game, 2026-10-17: Drop at tick 617, Deposit-all at 618, 21 in).
				removalsLanded(occupiedInventorySlots - holdSpace);
			}
			int gained = salvage - inventorySalvage;
			boolean withdrawing = pendingHoldTicks > 0 && pendingWithdraw;
			if (gained > 0 && !withdrawing && aboard && activity.current() == PlayerActivity.SALVAGING)
			{
				events.playerGain(gained, tick);
			}
		}
		inventoryKnown = true;
		occupiedInventorySlots = holdSpace;
		inventorySalvage = salvage;
		freeInventorySlots = Math.max(0, INVENTORY_SLOTS - occupied);
		inventorySalvageTypes = salvageTypes == null ? Collections.emptySet() : salvageTypes;
	}

	/** The player clicked Deposit or Withdraw on the hold, so the inventory is about to change. */
	public void holdActionClicked(boolean withdraw)
	{
		holdActionClicked(withdraw, false);
	}

	/**
	 * The player clicked Deposit or Withdraw on the hold, so the inventory is about to change.
	 *
	 * @param inInterface clicked inside the open hold, or on the hold while standing beside it: the game
	 *                    already has the order, so a click elsewhere straight after cannot call it off (in
	 *                    game, 2026-10-10: Withdraw-All, Esc and a quick click on, and 21 salvage left the
	 *                    hold uncounted; 2026-10-17: Deposit-all beside the hold, then Command or Walk here in
	 *                    the same tick, four times, 22 salvage each left uncounted)
	 */
	public void holdActionClicked(boolean withdraw, boolean inInterface)
	{
		holdActionClicked(withdraw, inInterface, currentTick);
	}

	/**
	 * The player clicked Deposit or Withdraw on the hold, so the inventory is about to change.
	 *
	 * @param tick the tick of the click; a Drop, eat or alchemy click in this tick or the one before
	 *             that no change has shown yet went to the game first, so it goes through whatever the
	 *             deposit does, and may land in the same inventory change as the deposit (in game,
	 *             2026-10-17: eight times, the hold one short of the tally each time)
	 */
	public void holdActionClicked(boolean withdraw, boolean inInterface, int tick)
	{
		if (pendingHoldTicks > 0 && inventoryChanged)
		{
			// The last click's change has landed but the tick has not come round to count it: a second
			// click in the same tick must not wipe it (in game, 2026-10-17: Deposit-all, then Deposit-all
			// again in the tick the first landed, 21 left uncounted).
			applyPendingChange();
		}
		pendingHoldTicks = HOLD_ACTION_TICKS;
		pendingWithdraw = withdraw;
		pendingInInterface = inInterface;
		holdClickTick = tick;
		inventoryBefore = occupiedInventorySlots;
		inventoryChanged = false;
		cancelClickTick = NONE;
		forgetStaleRemovals(tick);
		removalsBeforeHold = withdraw ? 0 : removalClicks.size();
		hookWatch.noteHoldUse();
	}

	/**
	 * The player clicked Drop, eat or an alchemy spell on an inventory item that takes hold space: a
	 * slot about to empty that is not a deposit.
	 */
	public void itemRemovalClicked(int tick)
	{
		itemRemovalClicked(tick, -1);
	}

	/**
	 * The player clicked Drop, eat or an alchemy spell on an inventory item that takes hold space: a
	 * slot about to empty that is not a deposit.
	 *
	 * @param slot the inventory slot clicked, or -1 if unknown; a second click on a slot whose first has
	 *             not shown yet finds nothing (in game, 2026-10-17, tick 2351: ten Drop clicks in four
	 *             ticks, nine items gone, slot 23 clicked twice)
	 */
	public void itemRemovalClicked(int tick, int slot)
	{
		if (slot >= 0)
		{
			for (RemovalClick click : removalClicks)
			{
				if (click.slot == slot)
				{
					return;
				}
			}
		}
		removalClicks.add(new RemovalClick(tick, slot));
	}

	/** The game played the sound of an item being dropped. */
	public void dropSoundPlayed(int tick)
	{
		dropSoundTick = tick;
	}

	/** Removal clicks older than a tick whose items never left found nothing to remove. */
	private void forgetStaleRemovals(int tick)
	{
		while (!removalClicks.isEmpty() && tick - removalClicks.get(0).tick > 1)
		{
			removalsLanded(1);
		}
	}

	/** The oldest removal clicks are accounted for: their items have left the inventory, or never will. */
	private void removalsLanded(int count)
	{
		int n = Math.min(count, removalClicks.size());
		removalClicks.subList(0, n).clear();
		removalsBeforeHold = Math.max(0, removalsBeforeHold - n);
	}

	/** The game said there is no more salvage to sort; the notice follows after a grace, unless sorting starts again. */
	public void sortingDoneLine(long now)
	{
		sortingDoneAt = now;
	}

	/**
	 * The player clicked something in the game. A pending done-sorting notice is dropped: the notice
	 * is for a player who wandered off, not one dropping the loot (owner, 2026-10-04).
	 */
	public void playerClicked()
	{
		sortingDoneAt = -1;
	}

	/**
	 * The player clicked something else, so the deposit or withdrawal is off unless the game was already
	 * carrying it out: a change in the inventory by the end of the next tick still counts (see
	 * {@link #cancelClickTick}).
	 */
	public void holdActionCanceled(int tick)
	{
		if (pendingInInterface || pendingHoldTicks <= 0 || cancelClickTick != NONE)
		{
			return;
		}
		cancelClickTick = tick;
	}

	/**
	 * An exact count of the hold arrived from the game. A withdrawal still being followed stays followed
	 * unless the count went down: the game can resend the hold before the click has gone through (in
	 * game, 2026-10-10: Withdraw-All, the hold resent unchanged a tick later, then the window closed and
	 * 19 salvage left uncounted until it was opened again). A deposit ends here either way: an unchanged
	 * hold means what was deposited joined a stack, and following on let an item that left the inventory
	 * some other way be counted as a deposit (in game the same day, 19:50).
	 */
	public void holdCount(int used, int tick)
	{
		boolean showsPending = pendingHoldTicks <= 0 || !monitor.hasCount() || !pendingWithdraw
			|| used < monitor.getUsed();
		boolean depositPending = pendingHoldTicks > 0 && !pendingWithdraw;
		int ahead = used - monitor.getUsed();
		if (monitor.hasCount() && lastContainerTick != Integer.MIN_VALUE && ahead > 0 && ahead <= HELD_AHEAD_MAX
			&& !depositPending)
		{
			// Salvage already in the hold that has not been counted yet; its event is still to come.
			heldAhead += ahead;
			heldAheadTick = tick;
		}
		if (monitor.hasCount() && ahead > 0 && !depositPending)
		{
			// The hold is read only while its window is open: this salvage's XP may be held back until it closes.
			landedWhileOpen += ahead;
		}
		monitor.setUsed(used);
		lastContainerTick = tick;
		if (showsPending)
		{
			if (pendingHoldTicks > 0 && pendingWithdraw)
			{
				lastWithdrawTick = tick;
			}
			pendingHoldTicks = 0;
			inventoryChanged = false;
			cancelClickTick = NONE;
			removalsBeforeHold = 0;
		}
	}

	/**
	 * The game said the player deposited one piece of carried cargo without opening the hold. A hold
	 * click being followed through the inventory already counts it, so then nothing is added: the
	 * line and the inventory change are the same deposit (research, 2026-10-08).
	 */
	public void depositLine()
	{
		if (pendingHoldTicks > 0 || currentTick - holdActionResolvedTick <= 1)
		{
			return;
		}
		monitor.adjust(1);
		log.debug("Tally +1 from the deposit line at tick {}: {}", currentTick, monitor.getUsed());
	}

	/** Whether a deposit click on the hold is being followed through the inventory right now. */
	public boolean holdDepositPending()
	{
		return pendingHoldTicks > 0 && !pendingWithdraw;
	}

	/** Whether a withdraw click on the hold is being followed through the inventory right now. */
	public boolean holdWithdrawPending()
	{
		return pendingHoldTicks > 0 && pendingWithdraw;
	}

	/**
	 * The inventory's hold-space count, worked out again because what the hold holds became known: a
	 * cannonball the hold turns out to have no longer counts as a slot to deposit.
	 */
	public void holdSpaceRecounted(int holdSpace)
	{
		if (pendingHoldTicks <= 0)
		{
			occupiedInventorySlots = holdSpace;
		}
	}

	/**
	 * A crewmate at a dock was asked to bank the hold's cargo (owner, 2026-10-08; the
	 * Sailing plugin's #180). The hold is taken as emptied, as an estimate until it is next opened.
	 */
	public void holdBanked()
	{
		pendingHoldTicks = 0;
		inventoryChanged = false;
		cancelClickTick = NONE;
		removalsBeforeHold = 0;
		monitor.setEstimatedUsed(0);
	}

	/** A wreck object is in view. */
	public void wreckSeen(WorldPoint point, int objectId, long now)
	{
		wrecks.observe(point, objectId, now);
	}

	/** A wreck object left the scene. */
	public void wreckGone(WorldPoint point, int objectId, long now)
	{
		wrecks.despawn(point, objectId, now);
	}

	/** The top-level scene is being reloaded, so wreck objects will be seen again shortly. */
	public void sceneReloading(long now)
	{
		wrecks.markAllAbsent(now);
	}

	/** The player hopped worlds: the wrecks are different ones, the crew and the hold are the same. */
	public void worldHopped()
	{
		wrecks.clear();
		hookWatch.reset();
		crewSwap.forgetPending();
		activity.reset();
		waitingSince = -1;
		worldTipGiven = false;
		waitingNotified = false;
		sortingDoneAt = -1;
		usableWreckLastTick = false;
		hazardous = false;
		countdown.reset();
		clearDanger();
	}

	/** Forgets the danger notice and the last boat hit points: a new world or a new login starts clean. */
	private void clearDanger()
	{
		lastBoatHp = -1;
		lastPoisoned = false;
		dangerUntil = -1;
		dangerText = null;
		crewStallNotified = false;
		boostRunningOutNotified = false;
	}

	/** Everything the boat knows is stale, for example after logging out. Learned rates are kept in memory. */
	public void reset()
	{
		inventoryFilledAtHook = false;
		inventoryWasFull = false;
		lastWithdrawTick = NONE;
		clearDanger();
		flushMemory();
		view = new View();
		monitor.reset();
		roster.clear();
		boat.clear();
		wrecks.clear();
		events.reset();
		hookWatch.reset();
		crewSwap.reset();
		onHooksLastTick = Collections.emptySet();
		leftHookId = 0;
		leftHookTick = -1;
		onHookSince = -1;
		hookTakenFrom = 0;
		activity.reset();
		countdown.reset();
		rate = new SalvageRateModel();
		rateWreck = null;
		aboard = false;
		lastContainerTick = Integer.MIN_VALUE;
		holdOpenTick = Integer.MIN_VALUE / 2;
		landedWhileOpen = 0;
		heldAhead = 0;
		heldAheadTick = Integer.MIN_VALUE;
		fullLineTick = Integer.MIN_VALUE;
		inventoryKnown = false;
		inventorySalvage = 0;
		freeInventorySlots = INVENTORY_SLOTS;
		occupiedInventorySlots = 0;
		inventorySalvageTypes = Collections.emptySet();
		pendingHoldTicks = 0;
		pendingWithdraw = false;
		pendingInInterface = false;
		inventoryChanged = false;
		cancelClickTick = NONE;
		removalClicks.clear();
		dropSoundTick = NONE;
		holdClickTick = NONE;
		removalsBeforeHold = 0;
		sortingFinishTick = -1;
		lastActivity = PlayerActivity.IDLE;
		lastBoatPoint = null;
		crewSalvageType = null;
		crewSalvageCounted = 0;
		stillTicks = 0;
		hazardous = false;
		hazardAt = null;
		waitingSince = -1;
		worldTipGiven = false;
		waitingNotified = false;
		sortingDoneAt = -1;
		boostDropNotified = false;
		usableWreckLastTick = false;
		idleWarned = false;
		lastAvailabilityAt = Long.MIN_VALUE;
		wasConfirmedFull = false;
		lastTickNow = -1;
	}

	/** Writes the learned rate correction to memory. */
	public void flushMemory()
	{
		if (memory != null && rateWreck != null)
		{
			String encoded = rate.encodeMemory();
			if (encoded != null)
			{
				memory.save(rateWreck, encoded);
			}
		}
	}

	// ---- The tick ----

	/**
	 * Advances the session by one game tick.
	 *
	 * @return notices due this tick, in the order they should be given
	 */
	public List<Notice> tick(TickInputs in)
	{
		currentTick = in.tick;
		List<Notice> notices = new ArrayList<>();
		tick = in.tick;
		now = in.now;
		aboard = in.sailing && in.ownBoat;
		if (in.cargoInterfaceOpen)
		{
			holdOpenTick = in.tick;
		}
		else if (in.tick - holdOpenTick > HELD_BACK_XP_TICKS)
		{
			// Any held-back pay has come by now; the next opening starts afresh.
			landedWhileOpen = 0;
		}

		resolvePendingHoldAction();

		PlayerActivity current;
		if (in.sailing)
		{
			current = activity.update(in.animation, tick, in.deckPoint);
		}
		else
		{
			activity.reset();
			current = PlayerActivity.IDLE;
			if (monitor.isReportedFullByGame())
			{
				monitor.clearFullByGame();
			}
		}
		if (current == PlayerActivity.SORTING && lastActivity != PlayerActivity.SORTING)
		{
			hookWatch.noteSortingStarted();
			sortingFinishTick = tick + SORT_TICKS * inventorySalvage;
		}
		else if (current != PlayerActivity.SORTING)
		{
			sortingFinishTick = -1;
		}
		lastActivity = current;

		boolean parked = updateParked(in);
		roster.setBoatCapacity(in.boatCrewCapacity);

		List<WorldPoint> points = new ArrayList<>();
		for (HookInput hook : in.hooks)
		{
			if (hook.point != null)
			{
				points.add(hook.point);
			}
		}
		int range = HOOK_RANGE;
		if (points.isEmpty() && in.playerPoint != null)
		{
			points.add(in.playerPoint);
			range = PLAYER_RANGE;
		}
		int level = Math.max(1, in.boostedSailingLevel);

		wrecks.prune(now);
		List<WreckTracker.Site> eligible = aboard ? wrecks.eligibleActive(points, range, level) : Collections.emptyList();
		boolean wreckInReach = !eligible.isEmpty();
		ShipwreckType type = wreckInReach ? eligible.get(0).getType() : null;
		// Sites in reach, wrecks up or sunk: being at a spot means one of these, not merely a site in
		// view, which a dock beside the spots also has (owner, 2026-10-04, Pandemonium).
		List<WreckTracker.Site> sitesInReach = aboard ? wrecks.nearby(points, range) : Collections.emptyList();
		boolean atSpot = !sitesInReach.isEmpty();
		int levelNeeded = 0;
		int higherWrecksUp = 0;
		if (aboard)
		{
			for (WreckTracker.Site site : sitesInReach)
			{
				if (site.isActive() && site.getType().getSailingLevel() > level)
				{
					higherWrecksUp++;
					if (levelNeeded == 0 || site.getType().getSailingLevel() < levelNeeded)
					{
						levelNeeded = site.getType().getSailingLevel();
					}
				}
			}
		}
		if (type != null)
		{
			rekeyRate(type);
		}

		boolean confirmedFull = monitor.isConfirmedFull();
		List<Integer> hookSlots = roster.hookSlots(tick);
		boolean crewOnHooks = !hookSlots.isEmpty();
		int playerLevel = boat.hasWhirlpoolKeg() ? level + 2 : level;

		// What the tables say everyone on a hook would produce with a wreck up.
		ShipwreckType rateType = type != null ? type : rateWreck;
		double crewPotential = 0;
		if (rateType != null)
		{
			for (int slot : hookSlots)
			{
				SalvagingHookTier tier = boat.tierForAssignment(roster.getPosition(slot));
				int d = effectiveDeckhandiness(roster.getCrewmate(slot));
				crewPotential += SalvageChance.crew(rateType, tier, level, d) / SalvageRateModel.CREW_ROLL_TICKS;
			}
		}
		boolean inventoryFull = freeInventorySlots <= 0;
		if (!inventoryFull)
		{
			inventoryFilledAtHook = false;
		}
		else if (!inventoryWasFull && current.isAtHook() && !in.cargoInterfaceOpen && !holdWithdrawPending()
			&& !(lastWithdrawTick != NONE && currentTick - lastWithdrawTick <= 1))
		{
			// Only the tick it fills, and never from the hold: the activity is held a few ticks after the player leaves
			// the hook, so a Withdraw-All just after would look like the hook (the PR audit on #22, 2026-11-03).
			inventoryFilledAtHook = true;
		}
		inventoryWasFull = inventoryFull;
		boolean playerRolling = aboard && current == PlayerActivity.SALVAGING && wreckInReach && !inventoryFull;
		// Standing at a hook with a wreck up and not rolling is not manning it: the player will not restart.
		boolean playerAtHook = aboard && (current == PlayerActivity.SALVAGING
			|| (current == PlayerActivity.AT_HOOK_IDLE && !wreckInReach));
		double playerPotential = rateType == null ? 0
			: SalvageChance.player(rateType, playerHookTier(in), playerLevel) / SalvageRateModel.PLAYER_ROLL_TICKS;

		boolean crewRolling = aboard && wreckInReach && !confirmedFull && crewOnHooks;
		double expected = (crewRolling ? crewPotential : 0) + (playerRolling ? playerPotential : 0);
		if (type != null)
		{
			rate.addExpected(expected);
			if (expected > 0)
			{
				wrecks.noteRolling(points, range, level, now);
			}
		}

		// Salvage that has arrived since last tick.
		for (SalvageEvents.Event event : events.drain(tick))
		{
			if (!aboard)
			{
				continue;
			}
			rate.recordSalvage();
			stats.salvages++;
			if (event.getSource() != SalvageEvents.Source.CREW || event.getTick() <= fullLineTick)
			{
				// The player's own salvage goes to their inventory; salvage hooked before the game said
				// "full" was already in the hold when it said so.
				continue;
			}
			// The crew's salvage goes into the hold: the salvage highlight can send the player there for it.
			ShipwreckType hooked = type != null ? type : rateWreck;
			if (hooked != null)
			{
				crewSalvageType = hooked;
			}
			if (monitor.isFullByEstimate())
			{
				monitor.crewSalvagedWhileFull();
			}
			else if (in.cargoInterfaceOpen || event.getTick() <= lastContainerTick)
			{
				// Salvage is counted a few ticks after it lands; a hold read since then already holds it
				// (seen in game, 2026-10-10: salvage at tick 150, the hold opened at 151, counted at 153).
				heldAhead = Math.max(0, heldAhead - 1);
				log.debug("Crew salvage not counted (event tick {}, hold open {}, last hold read at tick {}) at tick {}",
					event.getTick(), in.cargoInterfaceOpen, lastContainerTick, tick);
			}
			else if (heldAhead > 0 && tick - heldAheadTick <= SalvageEvents.LATE_XP_TICKS)
			{
				// A hold read showed salvage nothing had counted yet, and this is its late event: a salvage with
				// no crew line whose XP came after the hold was read (in game, 2026-10-10, 21:26).
				heldAhead--;
				log.debug("Crew salvage already in the hold read at tick {} (event tick {}) at tick {}",
					heldAheadTick, event.getTick(), tick);
			}
			else
			{
				monitor.adjust(1);
				crewSalvageCounted++;
				log.debug("Tally +1 from crew salvage (deckhandiness {}, event tick {}) at tick {}: {}",
					event.getDeckhandiness(), event.getTick(), tick, monitor.getUsed());
			}
		}
		boolean ghostShouldBeSalvaging = ghostOnHook(hookSlots) && wreckInReach && parked && !confirmedFull;
		if (!ghostShouldBeSalvaging)
		{
			// His wails only mean something while he ought to be hooking salvage.
			events.resetUnmatchedGhostLines();
		}
		else if (events.unmatchedGhostLines() >= GHOST_SILENCE_LINES)
		{
			events.resetUnmatchedGhostLines();
			if (monitor.hasCount() && monitor.remaining() <= GHOST_SILENCE_SLOTS)
			{
				monitor.markFullByGame();
				fullLineTick = tick;
			}
		}
		confirmedFull = monitor.isConfirmedFull();
		if (confirmedFull && !wasConfirmedFull)
		{
			stats.holdsFilled++;
		}
		wasConfirmedFull = confirmedFull;

		if (aboard && parked && !confirmedFull && (crewOnHooks || playerAtHook))
		{
			long dt = lastAvailabilityAt == Long.MIN_VALUE ? 600 : Math.max(0, Math.min(5_000, now - lastAvailabilityAt));
			wrecks.recordAvailability(wreckInReach, dt, now);
		}
		lastAvailabilityAt = now;

		AfkEstimator.Inputs est = new AfkEstimator.Inputs();
		est.sailing = aboard;
		est.hookCount = boat.hookCount();
		est.holdKnown = monitor.hasCount();
		est.holdFull = confirmedFull;
		est.holdFullUnconfirmed = monitor.isFullByEstimate();
		est.holdDrifted = monitor.isDriftKnown();
		est.holdRemaining = monitor.remaining();
		est.crewOnHooks = crewOnHooks;
		est.crewExpectedPerTick = crewPotential;
		est.playerExpectedPerTick = playerPotential;
		est.playerAtHook = playerAtHook || (aboard && current == PlayerActivity.AT_HOOK_IDLE);
		est.playerRolling = playerRolling;
		est.inventoryFull = inventoryFull;
		est.freeInventorySlots = freeInventorySlots;
		est.wreckInReach = wreckInReach;
		est.onlyHigherWrecksInReach = higherWrecksUp > 0 && !wreckInReach;
		est.hazardous = hazardous;
		est.stalled = rate.isStalled() && expected > 0;
		wrecks.noteBoatsNear(in.otherBoats, OTHER_BOAT_REACH, now);
		wrecks.forgetStaleClocks(now);
		est.wreckWindowMillis = wrecks.allSunkWithin(points, range, level, now);
		est.availability = wrecks.availability(settings.salvagingWorld ? AVAILABILITY_PRIOR_SALVAGING_WORLD
			: AVAILABILITY_PRIOR_OTHER_WORLD, AVAILABILITY_PRIOR_WEIGHT_MILLIS, now);
		est.correction = rate.correction();
		est.confident = rate.isConfident();
		AfkEstimate estimate = AfkEstimator.estimate(est);

		long shown;
		if (estimate.getState() == AfkEstimate.State.STALLED)
		{
			// Hold the last figure rather than blanking it for what is probably a short gap.
			shown = countdown.hold(now);
		}
		else
		{
			boolean running = estimate.getState() == AfkEstimate.State.COUNTING_DOWN
				|| estimate.getState() == AfkEstimate.State.INVENTORY_FILLS_FIRST
				|| estimate.getState() == AfkEstimate.State.WRECK_SINKS_FIRST;
			shown = countdown.update(estimate.hasEta() ? estimate.getEtaMillis() : -1, running, now);
		}

		// A wreck rising after a real wait is worth a word (owner, 2026-10-08); a wait of a tick or two is not.
		boolean waitedLong = waitingSince >= 0 && now - waitingSince >= WAITING_ALERT_AFTER_MILLIS;
		// Waiting is only waiting at a spot: the voyage there, with the crew on hooks and nothing in
		// reach, is the same estimate state but not time waited (owner, 2026-10-04).
		if (estimate.getState() == AfkEstimate.State.WAITING_FOR_WRECK && atSpot)
		{
			if (waitingSince < 0)
			{
				waitingSince = now;
			}
			else if (lastTickNow >= 0 && now > lastTickNow)
			{
				stats.waitingMillis += now - lastTickNow;
			}
		}
		else
		{
			waitingSince = -1;
		}
		lastTickNow = now;

		// Alerts.
		// Under way on the own boat: the full-hold repeats wait until it stands still again (owner, 2026-10-12).
		boolean underWay = aboard && !parked;
		// Ashore an inventory fills with anything, such as fish, and the hold is not in its way.
		boolean held = !settings.fullHoldWhen.matters(hookSlots.size(), aboard && inventoryFull);
		CargoHoldMonitor.Level alert = null;
		if (aboard)
		{
			alert = monitor.poll(now, settings.warnSlotsRemaining, settings.repeatFullMillis, underWay, held);
		}
		else
		{
			// Nothing to say off the boat, also for the few ticks it takes to load after a hop. Only room in the
			// inventory re-arms the alert, so one still full does not give it again on the way back.
			monitor.ashore(now, settings.warnSlotsRemaining, held && !inventoryFull);
		}
		if (alert == CargoHoldMonitor.Level.FULL)
		{
			notices.add(Notice.HOLD_FULL);
		}
		else if (alert == CargoHoldMonitor.Level.NEARLY_FULL)
		{
			notices.add(Notice.HOLD_NEARLY_FULL);
		}

		int spare = roster.countSpareFor(emptyHookTier(in, hookSlots), tick, boat.hasWhirlpoolKeg() ? 2 : 0);
		HookWatch.Situation situation = new HookWatch.Situation();
		situation.hookCount = boat.hookCount();
		situation.crewOnHooks = hookSlots.size();
		situation.playerAtHook = playerAtHook;
		situation.playerIdleAtHook = aboard && current == PlayerActivity.AT_HOOK_IDLE;
		situation.playerSorting = current == PlayerActivity.SORTING;
		situation.spareCrew = spare;
		situation.holdFull = confirmedFull;
		situation.wreckInReach = wreckInReach;
		situation.parked = aboard && parked;
		situation.atSpot = atSpot;
		HookWatch.Signal signal = hookWatch.update(now, situation, settings.graceMillis, settings.repeatReminderMillis);
		if (signal != HookWatch.Signal.NONE)
		{
			notices.add(hookWatch.getReason() == HookWatch.Reason.PLAYER_NEEDED ? Notice.HOOK_IDLE : Notice.HOOK_EMPTY);
		}

		// Only once every hook is manned: an empty hook is the thing to fix first, and the hook watch says so.
		noteHookTakeover(aboard && current.isAtHook(), tick);
		boolean hooksAllManned = situation.parked && !confirmedFull && boat.hookCount() > 0
			&& HookWatch.emptyHooks(boat.hookCount(), hookSlots.size(), playerAtHook) == 0;
		if (crewSwap.update(now, hooksAllManned ? betterCrew(tick) : null) != null)
		{
			notices.add(Notice.BETTER_CREW);
		}

		if (estimate.getState() == AfkEstimate.State.LEVEL_TOO_LOW && crewOnHooks)
		{
			if (!boostDropNotified)
			{
				boostDropNotified = true;
				// Only when the crew were salvaging a wreck they could work a tick ago: arriving at a
				// wreck above your level stops nobody, and the overlay already names the level needed
				// (review, 2026-10-04).
				if (usableWreckLastTick && settings.boostWarnAfter)
				{
					notices.add(Notice.BOOST_DROPPED);
				}
			}
		}
		else if (wreckInReach)
		{
			boostDropNotified = false;
		}
		usableWreckLastTick = wreckInReach && crewOnHooks;

		// Before the boost wears off: boosts fall back one level at a time, so a boosted level that is
		// exactly what the wreck needs, above the real level, stops the crew at the next drop.
		int needed = wreckInReach ? highestLevelNeeded(eligible) : 0;
		boolean boostAtTheEdge = aboard && crewOnHooks && wreckInReach && needed > 0
			&& in.boostedSailingLevel > in.realSailingLevel && in.boostedSailingLevel - 1 < needed;
		if (boostAtTheEdge)
		{
			if (!boostRunningOutNotified && settings.boostWarnBefore)
			{
				notices.add(Notice.BOOST_RUNNING_OUT);
			}
			boostRunningOutNotified = true;
		}
		else
		{
			boostRunningOutNotified = false;
		}
		view.boostLevelNeeded = needed;

		// The crew have stopped although a wreck is in reach: the game shows nothing for it, and a nudge
		// of the boat or a fresh assignment usually starts them again (owner, 2026-10-08).
		boolean crewStalled = aboard && atSpot && crewOnHooks && wreckInReach
			&& estimate.getState() == AfkEstimate.State.STALLED;
		if (crewStalled)
		{
			if (!crewStallNotified)
			{
				crewStallNotified = true;
				notices.add(Notice.CREW_STALLED);
			}
		}
		else
		{
			crewStallNotified = false;
		}

		if (waitedLong && wreckInReach && atSpot)
		{
			notices.add(Notice.WRECK_ROSE);
		}

		// Danger while parked at a spot: the boat losing hit points, the player being hit, or poison.
		// Only on the player's own boat at a salvaging spot, so ship combat elsewhere never sets it off.
		String danger = null;
		if (aboard && in.ownBoat && atSpot)
		{
			if (in.boatHp >= 0 && lastBoatHp >= 0 && in.boatHp < lastBoatHp)
			{
				danger = "Your boat is taking damage";
			}
			else if (in.playerHits > 0)
			{
				danger = "You are being hit";
			}
			else if (in.poisoned && !lastPoisoned)
			{
				danger = "You have been poisoned";
			}
		}
		lastBoatHp = in.ownBoat ? in.boatHp : -1;
		lastPoisoned = in.poisoned;
		if (danger != null)
		{
			dangerText = danger;
			dangerUntil = now + DANGER_SHOWN_MILLIS;
			if (dangerNotifiedAt < 0 || now - dangerNotifiedAt >= DANGER_REPEAT_MILLIS)
			{
				dangerNotifiedAt = now;
				notices.add(Notice.DANGER);
			}
		}
		// Poison keeps the notice up until it is cured; a hit shows for a few seconds after the last one.
		boolean dangerShown = aboard && in.ownBoat && atSpot && (now < dangerUntil || (in.poisoned && dangerText != null));
		view.danger = dangerShown ? (in.poisoned && now >= dangerUntil ? "You are poisoned" : dangerText) : null;
		if (!dangerShown)
		{
			dangerText = null;
		}

		// The idle logout: one warning per idle stretch, only aboard the player's own boat, where
		// being logged out is what the whole plugin exists to prevent going unnoticed.
		boolean idleWarning = in.sailing && in.ownBoat && settings.idleWarnMillis > 0
			&& in.idleLogoutMillis >= 0 && in.idleLogoutMillis <= settings.idleWarnMillis;
		if (idleWarning)
		{
			if (!idleWarned)
			{
				idleWarned = true;
				notices.add(Notice.IDLE_LOGOUT_SOON);
			}
		}
		else
		{
			idleWarned = false;
		}

		if (sortingDoneAt >= 0)
		{
			if (PlayerActivity.fromAnimation(in.animation) == PlayerActivity.SORTING && now - sortingDoneAt >= 1_200)
			{
				// Sorting again within the grace (a tick or two after the line is the old animation finishing): more to sort after all.
				sortingDoneAt = -1;
			}
			else if (now - sortingDoneAt >= SORTING_DONE_GRACE_MILLIS)
			{
				sortingDoneAt = -1;
				notices.add(Notice.SORTING_DONE);
			}
		}

		if (waitingSince < 0)
		{
			waitingNotified = false;
		}
		else if (!waitingNotified && now - waitingSince >= WAITING_ALERT_AFTER_MILLIS)
		{
			// Once per stretch of waiting, after a pause in case the next wreck rises at once.
			waitingNotified = true;
			notices.add(Notice.WAITING_FOR_WRECK);
		}

		boolean showTip = false;
		if (!settings.salvagingWorld && waitingSince >= 0 && now - waitingSince >= WORLD_TIP_AFTER_MILLIS)
		{
			showTip = true;
			if (!worldTipGiven)
			{
				worldTipGiven = true;
				notices.add(Notice.WORLD_TIP);
			}
		}

		// The view.
		view.estimate = estimate;
		view.countdownMillis = shown;
		view.activity = current;
		view.hookCount = boat.hookCount();
		view.crewOnHooks = roster.onHooks(tick);
		view.crewSalvaging = crewRolling && !crewStalled && !hazardous;
		view.inventoryFullFromHook = inventoryFilledAtHook;
		view.holdAlertHeld = held || !aboard;
		view.parked = aboard && parked;
		view.playerAtHook = playerAtHook;
		view.emptyHooks = HookWatch.emptyHooks(boat.hookCount(), hookSlots.size(), playerAtHook);
		view.spareCrew = spare;
		view.spareCrewCannotUseHook = spare == 0 && !roster.idle(tick).isEmpty();
		view.reminder = hookWatch.getReason();
		view.assignGuide = hookWatch.showAssignGuide();
		view.betterCrew = crewSwap.standing();
		view.boatStillMillis = stillTicks * 600L;
		view.atSpot = atSpot;
		view.wrecksUp = eligible.size();
		view.higherWrecksUp = higherWrecksUp;
		view.wreckWindowMillis = est.wreckWindowMillis;
		view.wreckWindowAnchored = wrecks.allAnchored(points, range, level);
		view.wreckWindowOverdue = view.wreckWindowAnchored && view.wreckWindowMillis == 0 && !eligible.isEmpty();
		view.nextWreck = aboard ? wrecks.nextRise(points, range, level, now) : null;
		view.wreckType = type;
		view.levelNeeded = levelNeeded;
		view.waitingMillis = waitingSince < 0 ? -1 : now - waitingSince;
		view.sortingLeftMillis = sortingFinishTick < 0 ? -1 : Math.max(0, (sortingFinishTick - tick) * 600L);
		view.idleLogoutMillis = in.idleLogoutMillis;
		view.idleWarning = idleWarning;
		view.showWorldTip = showTip;
		view.hazardous = hazardous;
		return notices;
	}

	/** The swap to suggest, in words, or null when none stands. */
	public String betterCrewMessage()
	{
		CrewSwapWatch.Suggestion swap = crewSwap.standing();
		if (swap == null)
		{
			return null;
		}
		if (swap.playerTookTheirHook)
		{
			// Owner, 2026-10-22: say that the player caused it, and what to do next time.
			return "You took " + crewName(swap.in) + "'s hook (deckhandiness " + swap.inDeckhandiness + ") while "
				+ crewName(swap.out) + " (" + swap.outDeckhandiness + ") works the other: put " + swap.in.shortName()
				+ " on in " + swap.out.shortName() + "'s place, and next time take " + swap.out.shortName() + "'s hook instead.";
		}
		return crewName(swap.in) + " (deckhandiness " + swap.inDeckhandiness + ") is free: put them on the hook instead of "
			+ crewName(swap.out) + " (" + swap.outDeckhandiness + ").";
	}

	/** A crewmate's name, or a stand-in when the crew table could not be read for them. */
	private static String crewName(Crewmate crewmate)
	{
		String name = crewmate.getName();
		return name == null || name.trim().isEmpty() ? "A crewmate" : name;
	}

	/**
	 * The weakest crewmate on a hook and the strongest idle crewmate who could take that hook, when
	 * the idle one is deckhandier; null otherwise. A crewmate must meet the hook's deckhandiness to
	 * work it, and a keg of whirlpool surprise lifts everyone to at least 2.
	 */
	private CrewSwapWatch.Suggestion betterCrew(int tick)
	{
		int floor = boat.hasWhirlpoolKeg() ? 2 : 0;
		Crewmate weakest = null;
		int weakestDeckhandiness = Integer.MAX_VALUE;
		SalvagingHookTier tier = null;
		for (int slot : roster.hookSlots(tick))
		{
			Crewmate crewmate = roster.getCrewmate(slot);
			if (crewmate == null)
			{
				continue;
			}
			int d = effectiveDeckhandiness(crewmate);
			if (d < weakestDeckhandiness)
			{
				weakest = crewmate;
				weakestDeckhandiness = d;
				tier = boat.tierForAssignment(roster.getPosition(slot));
			}
		}
		if (weakest == null)
		{
			return null;
		}
		int needed = tier == null ? 1 : tier.getDeckhandiness();
		Crewmate best = null;
		int bestDeckhandiness = weakestDeckhandiness;
		for (Crewmate crewmate : roster.idle(tick))
		{
			if (crewmate.getDeckhandiness() <= 0 && Crewmate.knownDeckhandiness(crewmate.getName()) <= 0)
			{
				// Only a guess at this one's deckhandiness: not grounds to send someone off a hook.
				continue;
			}
			int d = effectiveDeckhandiness(crewmate);
			if (d > bestDeckhandiness && Math.max(floor, crewmate.effectiveDeckhandiness()) >= needed)
			{
				best = crewmate;
				bestDeckhandiness = d;
			}
		}
		return best == null ? null : new CrewSwapWatch.Suggestion(weakest, best, weakestDeckhandiness, bestDeckhandiness,
			hookTakenFrom != 0 && best.getUniqueId() == hookTakenFrom);
	}

	/**
	 * Remembers whose hook the player took. Clicking a hook a crewmate is working sends them to rest; the game changes
	 * their job within a few ticks of the player starting on it (Original RS2, 2026-10-22: Deploy at 271, on the hook
	 * at 274).
	 */
	private void noteHookTakeover(boolean playerOnHook, int tick)
	{
		Set<Integer> now = new HashSet<>();
		for (Crewmate crewmate : roster.onHooks(tick))
		{
			now.add(crewmate.getUniqueId());
		}
		for (int id : onHooksLastTick)
		{
			if (!now.contains(id))
			{
				leftHookId = id;
				leftHookTick = tick;
			}
		}
		onHooksLastTick = now;
		if (!playerOnHook)
		{
			onHookSince = -1;
			hookTakenFrom = 0;
			return;
		}
		if (onHookSince < 0)
		{
			onHookSince = tick;
		}
		if (hookTakenFrom == 0 && leftHookId != 0 && Math.abs(leftHookTick - onHookSince) <= TAKEOVER_TICKS)
		{
			hookTakenFrom = leftHookId;
		}
	}

	public String holdMessage(Notice notice)
	{
		String count = "";
		if (monitor.hasCount() && !monitor.isReportedFullByGame())
		{
			count = " (" + monitor.getUsed() + "/" + monitor.getCapacity() + ")";
		}
		return notice == Notice.HOLD_FULL
			? "Your cargo hold is full" + count + "."
			: "Your cargo hold is nearly full" + count + ".";
	}

	// ---- Internals ----

	private void resolvePendingHoldAction()
	{
		if (pendingHoldTicks <= 0)
		{
			return;
		}
		if (inventoryChanged)
		{
			applyPendingChange();
		}
		else if (cancelClickTick != NONE && currentTick > cancelClickTick + 1)
		{
			log.debug("Hold {} click called off by a click at tick {}", pendingWithdraw ? "withdraw" : "deposit", cancelClickTick);
			pendingHoldTicks = 0;
			cancelClickTick = NONE;
			removalsBeforeHold = 0;
		}
		else
		{
			pendingHoldTicks--;
		}
	}

	/** The pending hold click's inventory change has arrived: count it and end the click. */
	private void applyPendingChange()
	{
		if (pendingWithdraw)
		{
			lastWithdrawTick = currentTick;
		}
		int delta = inventoryBefore - occupiedInventorySlots;
		if (!pendingWithdraw && delta > 0)
		{
			forgetStaleRemovals(currentTick);
			// Drops clicked ahead of the deposit always go through, so they are inside this change (in game,
			// 2026-10-17: eight times, the hold one short of the tally each time); the drop sound, when
			// sound is on, says the same for a drop the clicks did not place first.
			int inside = Math.min(removalsBeforeHold, delta - 1);
			if (inside == 0 && delta > 1 && !removalClicks.isEmpty() && dropSoundTick != NONE && currentTick - dropSoundTick <= 1)
			{
				inside = 1;
			}
			delta -= inside;
			// Any drop clicked after the deposit found nothing once the deposit landed (never both), so
			// none of them can be charged to the next deposit.
			removalClicks.clear();
			removalsBeforeHold = 0;
		}
		pendingHoldTicks = 0;
		inventoryChanged = false;
		cancelClickTick = NONE;
		removalsBeforeHold = 0;
		holdActionResolvedTick = currentTick;
		if (delta != 0)
		{
			monitor.adjust(delta);
			log.debug("Tally {} from a hold {} click at tick {}: {}", delta, pendingWithdraw ? "withdraw" : "deposit",
				currentTick, monitor.getUsed());
		}
	}

	/** Whether the boat has stood still for a while. The boat's own position, not the player's on deck. */
	private boolean updateParked(TickInputs in)
	{
		WorldPoint point = in.boatPoint;
		if (point == null)
		{
			for (HookInput hook : in.hooks)
			{
				if (hook.point != null)
				{
					point = hook.point;
					break;
				}
			}
		}
		if (point == null)
		{
			point = in.playerPoint;
		}
		if (point == null || !in.sailing)
		{
			stillTicks = 0;
			lastBoatPoint = point;
			hazardous = false;
			return false;
		}
		if (lastBoatPoint != null && lastBoatPoint.getPlane() == point.getPlane() && lastBoatPoint.distanceTo2D(point) == 0)
		{
			stillTicks++;
		}
		else
		{
			stillTicks = 0;
		}
		lastBoatPoint = point;
		if (hazardous && hazardAt != null && hazardAt.distanceTo2D(point) > 1)
		{
			hazardous = false;
		}
		return stillTicks >= PARKED_TICKS;
	}

	private void rekeyRate(ShipwreckType type)
	{
		if (type == rateWreck)
		{
			return;
		}
		flushMemory();
		rate = new SalvageRateModel();
		if (memory != null)
		{
			rate.restoreMemory(memory.load(type));
		}
		rateWreck = type;
	}

	private int effectiveDeckhandiness(Crewmate crewmate)
	{
		int d = crewmate == null ? SalvageRateModel.DEFAULT_DECKHANDINESS : crewmate.effectiveDeckhandiness();
		return boat.hasWhirlpoolKeg() ? Math.max(2, d) : d;
	}

	private int[] deckhandinessOnHooks(int tick)
	{
		boolean[] seen = new boolean[5];
		for (int slot : roster.hookSlots(tick))
		{
			seen[effectiveDeckhandiness(roster.getCrewmate(slot))] = true;
		}
		int count = 0;
		for (int d = 1; d <= 4; d++)
		{
			if (seen[d])
			{
				count++;
			}
		}
		int[] values = new int[count];
		int i = 0;
		for (int d = 1; d <= 4; d++)
		{
			if (seen[d])
			{
				values[i++] = d;
			}
		}
		return values;
	}

	private boolean ghostOnHook(List<Integer> hookSlots)
	{
		for (int slot : hookSlots)
		{
			Crewmate crewmate = roster.getCrewmate(slot);
			if (crewmate != null && crewmate.getName().toLowerCase(Locale.ROOT).contains("jenkins"))
			{
				return true;
			}
		}
		return false;
	}

	/** The hook nearest the player, if they are standing at one. */
	private HookInput hookAtPlayer(TickInputs in)
	{
		if (in.playerPoint == null)
		{
			return null;
		}
		HookInput nearest = null;
		int nearestDistance = Integer.MAX_VALUE;
		for (HookInput hook : in.hooks)
		{
			if (hook.point == null || hook.point.getPlane() != in.playerPoint.getPlane())
			{
				continue;
			}
			int distance = hook.point.distanceTo2D(in.playerPoint);
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearest = hook;
			}
		}
		return nearest != null && nearestDistance <= 2 ? nearest : null;
	}

	/** The hook the player is standing at, else the best hook aboard: the player normally takes the best. */
	private SalvagingHookTier playerHookTier(TickInputs in)
	{
		HookInput at = hookAtPlayer(in);
		if (at != null && at.tier != null)
		{
			return at.tier;
		}
		SalvagingHookTier best = boat.bestHookTier();
		return best != null ? best : SalvagingHookTier.BRONZE;
	}

	/**
	 * The easiest hook nobody is working, which is where a spare crewmate would go. Crew are matched
	 * to hooks by their assignment and the player to the hook they stand at; anything left is empty.
	 * Falls back to the weakest hook aboard when nothing can be told apart.
	 */
	private SalvagingHookTier emptyHookTier(TickInputs in, List<Integer> hookSlots)
	{
		List<BoatFacilities.Hook> free = new ArrayList<>(boat.hooks());
		if (free.isEmpty())
		{
			return null;
		}
		for (int slot : hookSlots)
		{
			int position = roster.getPosition(slot);
			boolean wantSecond = position == CrewAssignment.HOOK_SLOOP_2;
			boolean known = position == CrewAssignment.HOOK_SLOOP_1 || position == CrewAssignment.HOOK_SLOOP_2;
			removeOne(free, known ? wantSecond : null);
		}
		HookInput at = hookAtPlayer(in);
		if (at != null && aboard && activity.current().isAtHook())
		{
			removeOne(free, at.second);
		}
		SalvagingHookTier easiest = null;
		for (BoatFacilities.Hook hook : free)
		{
			if (easiest == null || hook.getTier().ordinal() < easiest.ordinal())
			{
				easiest = hook.getTier();
			}
		}
		return easiest != null ? easiest : boat.lowestHookTier();
	}

	/** Removes the hook in the given position (null for any) from the list, if there is one. */
	private static void removeOne(List<BoatFacilities.Hook> hooks, Boolean second)
	{
		for (int i = 0; i < hooks.size(); i++)
		{
			if (second == null || hooks.get(i).isSecond() == second)
			{
				hooks.remove(i);
				return;
			}
		}
		if (!hooks.isEmpty())
		{
			hooks.remove(0);
		}
	}
}
