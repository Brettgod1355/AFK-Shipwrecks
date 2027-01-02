/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import com.afksalvaging.AfkEstimate.State;
import com.afksalvaging.AfkSession.Notice;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.ObjectID;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Scripted sessions: a sloop with two dragon hooks parked at a merchant wreck, and what the plugin
 * should make of what the client reports.
 */
public class AfkSessionTest
{
	private static final long TICK = 600;
	private static final int BOAT_VIEW = 7;
	private static final WorldPoint HOOK_A = new WorldPoint(1800, 4000, 0);
	private static final WorldPoint HOOK_B = new WorldPoint(1800, 4004, 0);
	private static final WorldPoint PLAYER = new WorldPoint(1801, 4001, 0);
	private static final WorldPoint BOAT = new WorldPoint(1799, 4002, 0);
	private static final WorldPoint WRECK = new WorldPoint(1806, 4002, 0);
	/** A wreck site in view but well beyond hook reach, as seen from a dock beside the spots. */
	private static final WorldPoint FAR_WRECK = new WorldPoint(1830, 4002, 0);
	private static final int SALVAGING = AnimationID.SAILING_HUMAN_SALVAGE_HOOK_KANDARIN_3X8_DROP01;
	private static final int SORTING = AnimationID.HUMAN_SAILING_SALVAGE01_LARGE01_INTERACT01;
	private static final Crewmate JENKINS = new Crewmate(7, "Cabin Boy Jenkins", 4);
	private static final Crewmate JOLLY = new Crewmate(9, "Jolly Jim", 4);
	private static final Crewmate ADA = new Crewmate(3, "Adventurer Ada", 1);

	private final Map<ShipwreckType, String> memory = new EnumMap<>(ShipwreckType.class);
	private final AfkSession session = new AfkSession(new AfkSession.MemoryStore()
	{
		@Override
		public String load(ShipwreckType wreck)
		{
			return memory.get(wreck);
		}

		@Override
		public void save(ShipwreckType wreck, String value)
		{
			memory.put(wreck, value);
		}

		@Override
		public void clear(ShipwreckType wreck)
		{
			memory.remove(wreck);
		}
	});

	private int tick;
	private long now = 1_000_000;
	private int animation = -1;
	private boolean sailing = true;
	private boolean ownBoat = true;
	private int level = 99;
	/** The unboosted level; follows {@link #level} unless a test sets it. */
	private int realLevel = -1;
	private int boatHp = -1;
	private boolean poisoned;
	private int playerHits;
	private boolean interfaceOpen;
	private WorldPoint playerPoint = PLAYER;
	private WorldPoint boatPoint = BOAT;
	private long idleLogout = -1;
	private final List<Notice> notices = new ArrayList<>();

	@Before
	public void parkAtAMerchantWreck()
	{
		session.boat().follow(BOAT_VIEW);
		session.boat().add(BOAT_VIEW, 1L, ObjectID.SALVAGING_HOOK_LARGE_DRAGON);
		session.boat().add(BOAT_VIEW, 2L, ObjectID.SALVAGING_HOOK_LARGE_DRAGON_B);
		session.monitor().setCapacity(240);
		session.holdCount(200, tick);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		session.settings().salvagingWorld = true;
		// The plugin reads the inventory once at login so later changes have a baseline.
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
	}

	private void twoCrewOnHooks()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		session.roster().setPosition(1, CrewAssignment.HOOK_SLOOP_2);
	}

	private AfkSession.View tick()
	{
		tick++;
		now += TICK;
		AfkSession.TickInputs in = new AfkSession.TickInputs();
		in.tick = tick;
		in.now = now;
		in.sailing = sailing;
		in.ownBoat = ownBoat;
		in.boatCrewCapacity = 5;
		in.animation = animation;
		in.boostedSailingLevel = level;
		in.realSailingLevel = realLevel < 0 ? level : realLevel;
		in.boatHp = boatHp;
		in.poisoned = poisoned;
		in.playerHits = playerHits;
		playerHits = 0;
		in.hooks = Arrays.asList(
			new AfkSession.HookInput(HOOK_A, SalvagingHookTier.DRAGON, false),
			new AfkSession.HookInput(HOOK_B, SalvagingHookTier.DRAGON, true));
		in.boatPoint = boatPoint;
		in.playerPoint = playerPoint;
		in.cargoInterfaceOpen = interfaceOpen;
		in.idleLogoutMillis = idleLogout;
		notices.addAll(session.tick(in));
		return session.view();
	}

	private AfkSession.View ticks(int count)
	{
		AfkSession.View view = null;
		for (int i = 0; i < count; i++)
		{
			view = tick();
		}
		return view;
	}

	private int count(Notice notice)
	{
		int n = 0;
		for (Notice given : notices)
		{
			if (given == notice)
			{
				n++;
			}
		}
		return n;
	}

	@Test
	public void crewSalvagingFollowsTheCrewTheWreckAndTheHold()
	{
		// What the dimmer's "While the crew salvage" reads (2.5; first written by trippy22, AFK-Shipwrecks#20).
		assertFalse(tick().crewSalvaging);
		twoCrewOnHooks();
		assertTrue(tick().crewSalvaging);
		session.roster().setPosition(0, CrewAssignment.NONE);
		session.roster().setPosition(1, CrewAssignment.NONE);
		assertFalse("nobody on a hook", tick().crewSalvaging);
		twoCrewOnHooks();
		assertTrue(tick().crewSalvaging);
		session.wreckGone(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		assertFalse("no wreck in reach", tick().crewSalvaging);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		assertTrue(tick().crewSalvaging);
		session.holdCount(240, tick);
		assertFalse("the hold is full", tick().crewSalvaging);
		session.holdCount(200, tick);
		ownBoat = false;
		assertFalse("not on your own boat", tick().crewSalvaging);
	}

	@Test
	public void onlyYourOwnHookFillingTheInventoryCountsForTheDimmer()
	{
		// Owner, 2026-11-03: "only ... if you were just on the hook yourself, not pulling out salvage from the hold".
		twoCrewOnHooks();
		tick();
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		assertFalse("filled from the hold, away from the hooks", tick().inventoryFullFromHook);

		session.inventoryChanged(20, 12, Collections.singleton(ShipwreckType.MERCHANT), tick);
		animation = SALVAGING;
		tick();
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		assertTrue("filled at your own hook", tick().inventoryFullFromHook);
		animation = -1;
		ticks(10);
		assertTrue("still full after stepping away to sort", session.view().inventoryFullFromHook);
		session.inventoryChanged(27, 19, Collections.singleton(ShipwreckType.MERCHANT), tick);
		assertFalse("a slot freed up", tick().inventoryFullFromHook);

		// Straight from the hook to the hold: the activity still reads the hook for a few ticks, but a Withdraw-All
		// there is the hold's (the PR audit on #22).
		animation = SALVAGING;
		tick();
		animation = -1;
		interfaceOpen = true;
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		assertFalse("withdrawn with the hold open", tick().inventoryFullFromHook);
		interfaceOpen = false;
		assertFalse("and it stays the hold's once the window closes", tick().inventoryFullFromHook);

		// The same with the window already closed: Withdraw on the hold itself, or Withdraw-All and Esc in one tick.
		session.inventoryChanged(20, 12, Collections.singleton(ShipwreckType.MERCHANT), tick);
		tick();
		animation = SALVAGING;
		tick();
		animation = -1;
		session.holdActionClicked(true);
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		assertFalse("withdrawn with the window closed", tick().inventoryFullFromHook);
	}

	@Test
	public void alertWhenHoldsTheBannerBackWithTheAlert()
	{
		session.settings().fullHoldWhen = FullHoldWhen.CREW_OR_INVENTORY;
		session.holdCount(240, tick);
		assertTrue("alone with room in the inventory", tick().holdAlertHeld);
		assertFalse(notices.contains(Notice.HOLD_FULL));
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		assertFalse("the inventory filled", tick().holdAlertHeld);
		assertTrue(notices.contains(Notice.HOLD_FULL));
		session.inventoryChanged(20, 12, Collections.singleton(ShipwreckType.MERCHANT), tick);
		assertTrue("room again", tick().holdAlertHeld);
		twoCrewOnHooks();
		assertFalse("a full hold stops the crew", tick().holdAlertHeld);

		session.settings().fullHoldWhen = FullHoldWhen.INVENTORY_FULL;
		assertTrue("crew or not", tick().holdAlertHeld);
		session.settings().fullHoldWhen = FullHoldWhen.ALWAYS;
		assertFalse(tick().holdAlertHeld);
	}

	@Test
	public void aFullHoldStaysQuietAshoreWithAlways()
	{
		aFullHoldStaysQuietAshore(FullHoldWhen.ALWAYS);
	}

	@Test
	public void aFullHoldStaysQuietAshoreWithCrewOrInventory()
	{
		aFullHoldStaysQuietAshore(FullHoldWhen.CREW_OR_INVENTORY);
	}

	@Test
	public void aFullHoldStaysQuietAshoreWithInventoryFull()
	{
		aFullHoldStaysQuietAshore(FullHoldWhen.INVENTORY_FULL);
	}

	private void aFullHoldStaysQuietAshore(FullHoldWhen when)
	{
		session.settings().fullHoldWhen = when;
		session.settings().repeatFullMillis = 60_000;
		twoCrewOnHooks();
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		session.holdCount(240, tick);
		assertFalse("the banner shows aboard", tick().holdAlertHeld);
		assertEquals("alerted aboard", 1, count(Notice.HOLD_FULL));

		sailing = false;
		ownBoat = false;
		assertTrue("no banner ashore", tick().holdAlertHeld);
		ticks(300);
		assertEquals("no repeats ashore", 1, count(Notice.HOLD_FULL));

		sailing = true;
		ownBoat = true;
		assertFalse("the banner is back aboard", tick().holdAlertHeld);
		ticks(50);
		assertEquals("stepping aboard is not a new alert", 1, count(Notice.HOLD_FULL));
		ticks(70);
		assertEquals("the repeats carry on a whole interval later", 2, count(Notice.HOLD_FULL));
	}

	@Test
	public void loggingInAshoreWithAFullHoldWaitsForTheBoat()
	{
		sailing = false;
		ownBoat = false;
		session.holdCount(240, tick);
		ticks(5);
		assertFalse("full", notices.contains(Notice.HOLD_FULL));
		session.holdCount(237, tick);
		session.settings().warnSlotsRemaining = 5;
		ticks(5);
		assertFalse("nearly full", notices.contains(Notice.HOLD_NEARLY_FULL));
		session.holdCount(240, tick);
		sailing = true;
		ownBoat = true;
		ticks(3);
		assertEquals("told once aboard", 1, count(Notice.HOLD_FULL));
	}

	@Test
	public void aHoldRefilledAshoreIsToldAgainAboard()
	{
		session.settings().warnSlotsRemaining = 5;
		session.holdCount(240, tick);
		tick();
		assertEquals(1, count(Notice.HOLD_FULL));
		sailing = false;
		ownBoat = false;
		session.holdCount(237, tick);
		tick();
		session.holdCount(240, tick);
		tick();
		assertEquals(1, count(Notice.HOLD_FULL));
		sailing = true;
		ownBoat = true;
		ticks(3);
		assertEquals(2, count(Notice.HOLD_FULL));
		assertEquals(0, count(Notice.HOLD_NEARLY_FULL));
	}

	@Test
	public void anInventoryFilledAshoreIsNotTheHolds()
	{
		session.settings().fullHoldWhen = FullHoldWhen.INVENTORY_FULL;
		session.holdCount(240, tick);
		tick();
		sailing = false;
		ownBoat = false;
		for (int i = 0; i < 3; i++)
		{
			session.inventoryChanged(28, 0, Collections.emptySet(), tick);
			assertTrue("fishing with the boat at the dock", tick().holdAlertHeld);
			session.inventoryChanged(4, 0, Collections.emptySet(), tick);
			tick();
		}
		assertFalse(notices.contains(Notice.HOLD_FULL));
	}

	@Test
	public void aHopDoesNotRepeatTheHoldAlert()
	{
		assertTrue("no banner before the first tick has decided", session.view().holdAlertHeld);
		session.settings().fullHoldWhen = FullHoldWhen.INVENTORY_FULL;
		session.holdCount(240, tick);
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		tick();
		assertEquals(1, Collections.frequency(notices, Notice.HOLD_FULL));

		session.worldHopped();
		ownBoat = false;
		ticks(3);
		ownBoat = true;
		ticks(3);
		assertEquals("the boat took a few ticks to load", 1, Collections.frequency(notices, Notice.HOLD_FULL));

		session.inventoryChanged(20, 12, Collections.singleton(ShipwreckType.MERCHANT), tick);
		tick();
		session.inventoryChanged(28, 20, Collections.singleton(ShipwreckType.MERCHANT), tick);
		tick();
		assertEquals("filled again", 2, Collections.frequency(notices, Notice.HOLD_FULL));

		ownBoat = false;
		session.inventoryChanged(4, 0, Collections.emptySet(), tick);
		tick();
		session.inventoryChanged(28, 0, Collections.emptySet(), tick);
		ticks(3);
		assertEquals("refilled ashore", 2, Collections.frequency(notices, Notice.HOLD_FULL));
		ownBoat = true;
		ticks(3);
		assertEquals("and brought aboard", 3, Collections.frequency(notices, Notice.HOLD_FULL));
	}

	@Test
	public void twoCrewGiveACountdownFromTheFirstTick()
	{
		twoCrewOnHooks();
		AfkSession.View view = ticks(AfkSession.PARKED_TICKS + 1);
		assertEquals(State.COUNTING_DOWN, view.estimate.getState());
		assertTrue(view.estimate.isApproximate());
		// Merchant with a dragon hook at 99: (1 + 67) / 256 per player roll; each level 4 deckhand
		// gets 40% of that every 5 ticks. Two of them: 0.0425 per tick, 0.0708 per second. The wreck
		// is good for 240 s (17 slots); the other 23 come at the salvaging-world availability of 93%.
		// A few ticks of expected-but-unseen salvage nudge the correction a percent under 1, hence the slack.
		double perSecond = 2 * (68 / 256.0) * 0.4 / 5 / 0.6;
		double expected = 240 + (40 - perSecond * 240) / (perSecond * AfkSession.AVAILABILITY_PRIOR_SALVAGING_WORLD);
		assertEquals(expected * 1000, view.estimate.getEtaMillis(), 12_000);
		assertEquals(40 / perSecond * 1000, view.estimate.getWorkMillis(), 12_000);
		assertEquals(2, view.crewOnHooks.size());
		assertEquals(0, view.emptyHooks);
		assertEquals(1, view.wrecksUp);
		assertEquals(ShipwreckType.MERCHANT, view.wreckType);
		assertTrue(view.wreckWindowAnchored);
		assertTrue(notices.isEmpty());
	}

	@Test
	public void crewLinesFillTheHoldAndTeachTheRate()
	{
		twoCrewOnHooks();
		ticks(10);
		// Fifteen salvages from Jenkins (by his XP: 40% of 200) and Jolly Jim (line plus XP).
		for (int i = 0; i < 15; i++)
		{
			ticks(20);
			session.sailingXp(80, tick);
			session.crewLine("Jolly Jim", tick);
			session.sailingXp(80, tick);
		}
		ticks(3);
		assertEquals(230, session.monitor().getUsed());
		assertTrue(session.monitor().isEstimate());
		assertEquals(30, session.rate().lifetimeEvents());
		assertTrue(session.rate().correction() > 1.0);
		assertEquals(State.COUNTING_DOWN, session.view().estimate.getState());
	}

	@Test
	public void theHoldFillsAndTheAlertFires()
	{
		twoCrewOnHooks();
		session.holdCount(238, tick);
		ticks(6);
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(239, session.monitor().getUsed());
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(240, session.monitor().getUsed());
		assertEquals(1, count(Notice.HOLD_FULL));
		assertEquals(State.HOLD_FULL_UNCONFIRMED, session.view().estimate.getState());
		assertEquals("Your cargo hold is full (240/240).", session.holdMessage(Notice.HOLD_FULL));
		session.fullLine();
		ticks(1);
		assertEquals(State.HOLD_FULL, session.view().estimate.getState());
		assertEquals(1, count(Notice.HOLD_FULL));
	}

	@Test
	public void fullHoldRepeatsWaitWhileTheBoatSails()
	{
		// Owner, 2026-10-12: a full hold on the way to the bank needs no nagging; repeats resume once it stops.
		session.settings().repeatFullMillis = 10_000;
		session.holdCount(240, tick);
		ticks(6);
		assertEquals(1, count(Notice.HOLD_FULL));
		for (int i = 1; i <= 50; i++)
		{
			boatPoint = new WorldPoint(BOAT.getX() + i, BOAT.getY(), 0);
			tick();
		}
		assertEquals("no repeat in 30 s under way", 1, count(Notice.HOLD_FULL));
		// Ties up: the first repeat comes a whole interval after the boat stopped moving.
		ticks(AfkSession.PARKED_TICKS + 10);
		assertEquals(1, count(Notice.HOLD_FULL));
		ticks(10);
		assertEquals(2, count(Notice.HOLD_FULL));
	}

	@Test
	public void salvageAlreadyInAHoldReadIsNotCountedAgain()
	{
		// In game (2026-10-10): a crewmate's salvage at tick 150 was counted at tick 153, after the hold
		// was opened at tick 151 and already held it, so the tally ran one high until the next opening.
		twoCrewOnHooks();
		session.holdCount(100, tick);
		ticks(6);
		session.crewLine("Jolly Jim", tick);
		ticks(1);
		session.holdCount(101, tick);
		ticks(3);
		assertEquals(101, session.monitor().getUsed());
		// Salvage after the read still counts.
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(102, session.monitor().getUsed());
	}

	@Test
	public void xpHeldBackWhileTheHoldWasOpenIsNotCountedAgain()
	{
		// In game (2026-10-11, 11:21): four salvages landed while the hold was open, the game held the crew's
		// XP back, and on closing paid it in one drop (four shares), which was counted as four new salvages.
		twoCrewOnHooks();
		ticks(10);
		session.holdCount(140, tick);
		interfaceOpen = true;
		for (int i = 1; i <= 4; i++)
		{
			ticks(5);
			session.holdCount(140 + i, tick);
		}
		// In game the hold stayed open about 100 ticks; anything waiting on a read had long expired.
		ticks(40);
		interfaceOpen = false;
		session.sailingXp(320, tick);
		ticks(4);
		assertEquals(144, session.monitor().getUsed());
		// Salvage after that counts as usual.
		ticks(10);
		session.sailingXp(80, tick);
		ticks(4);
		assertEquals(145, session.monitor().getUsed());
	}

	@Test
	public void crewSalvageCountedWithTheHoldShutIsHandedOnOnce()
	{
		// For the hold's salvage count (owner, 2026-10-17): only salvage the tally counted, never what a read held.
		twoCrewOnHooks();
		ticks(10);
		session.crewLine("Jolly Jim", tick);
		ticks(4);
		assertEquals(201, session.monitor().getUsed());
		assertEquals(1, session.takeCrewSalvageCounted());
		assertEquals("taken once", 0, session.takeCrewSalvageCounted());
		interfaceOpen = true;
		ticks(1);
		session.crewLine("Jolly Jim", tick);
		ticks(4);
		assertEquals("with the hold open the read counts it", 0, session.takeCrewSalvageCounted());
	}

	@Test
	public void xpJustAfterClosingIsNewSalvageWhenNoneLandedWhileOpen()
	{
		// In game (2026-10-13, 16:21, Air Marshal): the hold opened at 18, 8 were taken out (10), the hold
		// closed, and two ticks later a crew salvage paid its XP. Nothing had landed while the hold was open, so
		// nothing was held back, but the XP was taken for held-back pay and the count ran one low (11 counted,
		// 12 in the hold at the next opening).
		twoCrewOnHooks();
		ticks(10);
		session.holdCount(18, tick);
		interfaceOpen = true;
		ticks(1);
		session.holdCount(18, tick);
		ticks(1);
		session.holdCount(10, tick);
		ticks(1);
		interfaceOpen = false;
		ticks(2);
		session.sailingXp(80, tick);
		ticks(4);
		assertEquals(11, session.monitor().getUsed());
	}

	@Test
	public void salvageAReadShowedEarlyIsNotCountedWhenItsEventComesLate()
	{
		// In game (2026-10-10, 21:26): a salvage with no crew line showed in a hold read, and its XP came a
		// few ticks after the read; it was counted again and the tally ran one high.
		twoCrewOnHooks();
		session.holdCount(147, tick);
		ticks(6);
		session.holdCount(148, tick);
		ticks(1);
		session.crewLine("Jolly Jim", tick);
		ticks(4);
		assertEquals(148, session.monitor().getUsed());
		// The next salvage counts as usual.
		session.crewLine("Jolly Jim", tick);
		ticks(4);
		assertEquals(149, session.monitor().getUsed());

		// A withdrawal read between the early read and the late event does not lose it (21:42 the same day:
		// 158, then 159 with the salvage, then 141 after taking 18 out, then the salvage's late XP).
		ticks(30);
		session.holdCount(150, tick);
		ticks(1);
		session.holdCount(132, tick);
		ticks(1);
		session.crewLine("Jolly Jim", tick);
		ticks(4);
		assertEquals(132, session.monitor().getUsed());
	}

	@Test
	public void crewStillProducingMeansTheTallyWasHigh()
	{
		twoCrewOnHooks();
		session.holdCount(238, tick);
		ticks(6);
		session.crewLine("Jolly Jim", tick);
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(State.HOLD_FULL_UNCONFIRMED, session.view().estimate.getState());
		assertEquals(1, count(Notice.HOLD_FULL));
		// One more could be a race with the count.
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(State.HOLD_FULL_UNCONFIRMED, session.view().estimate.getState());
		// Two mean the tally was high: it is held just under capacity and the timer says so.
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(239, session.monitor().getUsed());
		assertEquals(State.HOLD_DRIFTED, session.view().estimate.getState());
		// However much more arrives, it does not announce full again on its own.
		for (int i = 0; i < 5; i++)
		{
			session.crewLine("Jolly Jim", tick);
			ticks(3);
		}
		assertEquals(239, session.monitor().getUsed());
		assertEquals(State.HOLD_DRIFTED, session.view().estimate.getState());
		assertEquals(1, count(Notice.HOLD_FULL));
		// A real count puts things right.
		session.holdCount(236, tick);
		ticks(1);
		assertEquals(State.COUNTING_DOWN, session.view().estimate.getState());
		// And the game's own word is final.
		session.fullLine();
		ticks(1);
		assertEquals(State.HOLD_FULL, session.view().estimate.getState());
		assertEquals(2, count(Notice.HOLD_FULL));
	}

	@Test
	public void salvageHookedBeforeTheGameSaidFullIsNotAddedAgain()
	{
		twoCrewOnHooks();
		session.holdCount(238, tick);
		ticks(6);
		// The crewmate's line and the "full" message arrive together, and the player opens the hold
		// in the same tick: the delayed crew event must not push the fresh count back up.
		session.crewLine("Jolly Jim", tick);
		session.fullLine();
		session.holdCount(239, tick);
		ticks(3);
		assertEquals(239, session.monitor().getUsed());
		assertEquals(State.COUNTING_DOWN, session.view().estimate.getState());
		assertEquals(0, count(Notice.HOLD_FULL));
	}

	@Test
	public void theEarlyWarningFiresAtTheChosenMargin()
	{
		twoCrewOnHooks();
		session.settings().warnSlotsRemaining = 2;
		session.holdCount(237, tick);
		ticks(6);
		assertEquals(0, count(Notice.HOLD_NEARLY_FULL));
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(238, session.monitor().getUsed());
		assertEquals(1, count(Notice.HOLD_NEARLY_FULL));
		assertEquals("Your cargo hold is nearly full (238/240).", session.holdMessage(Notice.HOLD_NEARLY_FULL));
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(1, count(Notice.HOLD_NEARLY_FULL));
		assertEquals(0, count(Notice.HOLD_FULL));
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(1, count(Notice.HOLD_FULL));
	}

	@Test
	public void steppingOffAHookRemindsToAssignTheSpareCrewmate()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		animation = SALVAGING;
		AfkSession.View view = ticks(10);
		assertTrue(view.playerAtHook);
		assertEquals(0, view.emptyHooks);
		assertEquals(State.COUNTING_DOWN, view.estimate.getState());

		// The player walks to the station and sorts.
		animation = SORTING;
		session.settings().graceMillis = 15_000;
		ticks(PlayerActivity.Detector.HOLD_TICKS + 1);
		assertEquals(1, session.view().emptyHooks);
		assertEquals(PlayerActivity.SORTING, session.view().activity);
		// Sorting brings the assign guide forward at once, but the reminder waits the whole grace (owner, 2026-10-17).
		assertTrue("the guide as soon as sorting starts", session.view().assignGuide);
		ticks(6);
		assertEquals("no reminder 3 s in", 0, count(Notice.HOOK_EMPTY));
		assertNull(session.view().reminder);
		ticks(20);
		assertEquals("the reminder after the 15 s grace", 1, count(Notice.HOOK_EMPTY));
		assertEquals(HookWatch.Reason.SPARE_CREW, session.view().reminder);
		assertTrue(session.view().assignGuide);

		// Jolly Jim is put on the hook.
		session.roster().setPosition(1, CrewAssignment.HOOK_SLOOP_2);
		ticks(2);
		assertNull(session.view().reminder);
		assertFalse("the guide goes with the reminder", session.view().assignGuide);
		assertEquals(0, session.view().emptyHooks);
		assertEquals(1, count(Notice.HOOK_EMPTY));
	}

	@Test
	public void takingOverACrewedHookRaisesNoReminderUntilThePlayerLeavesIt()
	{
		// Owner, 2026-10-12: clicking a hook a crewmate is on dismisses them and they go idle. That is the
		// player on the hook, not a hook gone empty or the player's hook standing idle.
		twoCrewOnHooks();
		session.settings().graceMillis = 3_000;
		ticks(5);
		session.roster().setPosition(1, CrewAssignment.NONE);
		animation = SALVAGING;
		for (int i = 0; i < 100; i++)
		{
			if (i % 10 == 0)
			{
				session.crewLine("Cabin Boy Jenkins", tick);
			}
			tick();
		}
		assertTrue(session.view().playerAtHook);
		assertEquals(0, session.view().emptyHooks);
		assertEquals(0, count(Notice.HOOK_EMPTY));
		assertEquals(0, count(Notice.HOOK_IDLE));
		assertEquals(0, count(Notice.BETTER_CREW));

		// The player steps off: now the hook is empty and the idle crewmate can go back on it.
		animation = -1;
		ticks(PlayerActivity.Detector.HOLD_TICKS + 8);
		assertEquals(1, count(Notice.HOOK_EMPTY));
		assertEquals(HookWatch.Reason.SPARE_CREW, session.view().reminder);
	}

	@Test
	public void takingTheStrongerCrewmatesHookSaysSoAndWhatToDoNextTime()
	{
		// Original RS2, 2026-10-22 tick 271: the player took Jenkins's (4) hook while Siad (3) kept the other.
		session.roster().setCrewmate(0, ADA);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JENKINS);
		session.roster().setPosition(1, CrewAssignment.HOOK_SLOOP_2);
		ticks(5);
		session.roster().setPosition(1, CrewAssignment.NONE);
		animation = SALVAGING;
		AfkSession.View view = ticks(30);
		assertEquals(1, count(Notice.BETTER_CREW));
		assertTrue(view.betterCrew.playerTookTheirHook);
		assertEquals("You took Cabin Boy Jenkins's hook (deckhandiness 4) while Adventurer Ada (1) works the other: put Jenkins "
			+ "on in Ada's place, and next time take Ada's hook instead.", session.betterCrewMessage());
	}

	@Test
	public void anIdleStrongerCrewmateTheyDidNotBumpKeepsThePlainWording()
	{
		session.roster().setCrewmate(0, ADA);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JENKINS);
		ticks(5);
		animation = SALVAGING;
		AfkSession.View view = ticks(30);
		assertEquals(1, count(Notice.BETTER_CREW));
		assertFalse(view.betterCrew.playerTookTheirHook);
		assertTrue(session.betterCrewMessage().startsWith("Cabin Boy Jenkins (deckhandiness 4) is free"));
	}

	@Test
	public void aCrewmateWhoCannotUseTheHookIsNotOffered()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, ADA);
		session.settings().graceMillis = 3_000;
		AfkSession.View view = ticks(40);
		assertEquals(1, view.emptyHooks);
		assertTrue(view.spareCrewCannotUseHook);
		assertEquals(0, count(Notice.HOOK_EMPTY));
		// With a wreck up and nobody else able to take it, the player is asked instead.
		assertEquals(1, count(Notice.HOOK_IDLE));
		assertEquals(HookWatch.Reason.PLAYER_NEEDED, view.reminder);
	}

	@Test
	public void aStrongerIdleCrewmateIsSuggestedOnceForAWeakerOneOnAHook()
	{
		session.roster().setCrewmate(0, ADA);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		session.roster().setPosition(1, CrewAssignment.HOOK_SLOOP_2);
		session.roster().setCrewmate(2, JENKINS);
		AfkSession.View view = ticks(10);
		// Ten seconds of grace first, in case the crew are only being shuffled (the boat also has to
		// settle as parked before the watch starts counting).
		assertEquals(0, count(Notice.BETTER_CREW));
		assertNull(view.betterCrew);
		view = ticks(20);
		assertEquals(1, count(Notice.BETTER_CREW));
		assertEquals(JENKINS, view.betterCrew.in);
		assertEquals(ADA, view.betterCrew.out);
		assertTrue(session.betterCrewMessage().startsWith("Cabin Boy Jenkins (deckhandiness 4) is free"));
		// Said once; it stands on the overlay but is not repeated.
		ticks(40);
		assertEquals(1, count(Notice.BETTER_CREW));
		// Once swapped, nothing more to say.
		session.roster().setPosition(0, CrewAssignment.NONE);
		session.roster().setPosition(2, CrewAssignment.HOOK_SLOOP_1);
		view = ticks(2);
		assertNull(view.betterCrew);
		assertNull(session.betterCrewMessage());
	}

	@Test
	public void aSwapNeedsTheIdleCrewmateToMeetTheHookAndToReallyBeBetter()
	{
		// The test boat's hooks are dragon, which need deckhandiness 4: a 3 cannot take one, however weak the 1 on it.
		Crewmate tom = new Crewmate(11, "Test Tom", 3);
		session.roster().setCrewmate(0, ADA);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		session.roster().setPosition(1, CrewAssignment.HOOK_SLOOP_2);
		session.roster().setCrewmate(2, tom);
		ticks(40);
		assertEquals(0, count(Notice.BETTER_CREW));
		// A crewmate whose deckhandiness is only guessed at is never offered either.
		session.roster().setCrewmate(2, new Crewmate(12, "", 0));
		ticks(40);
		assertEquals(0, count(Notice.BETTER_CREW));
	}

	@Test
	public void noSwapIsSuggestedWhileAHookIsEmptyOrTheIdleCrewmateIsNoBetter()
	{
		// One hook empty: filling it comes first, and the hook watch says so.
		session.roster().setCrewmate(0, ADA);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(2, JENKINS);
		ticks(40);
		assertEquals(0, count(Notice.BETTER_CREW));
		// Both hooks manned by the strong pair, a weak one idle: nothing to gain.
		session.roster().setPosition(0, CrewAssignment.NONE);
		session.roster().setPosition(2, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		session.roster().setPosition(1, CrewAssignment.HOOK_SLOOP_2);
		ticks(40);
		assertEquals(0, count(Notice.BETTER_CREW));
	}

	@Test
	public void theBoatsStillTimeGrowsWhileItStandsAndResetsWhenItMoves()
	{
		AfkSession.View view = ticks(10);
		assertTrue("stood " + view.boatStillMillis, view.boatStillMillis >= 5_000);
		boatPoint = new WorldPoint(BOAT.getX() + 3, BOAT.getY(), 0);
		view = tick();
		assertEquals(0, view.boatStillMillis);
		view = ticks(4);
		assertEquals(4 * 600L, view.boatStillMillis);
		boatPoint = BOAT;
	}

	@Test
	public void anEmptyHookAwayFromAnySpotIsNobodysBusiness()
	{
		// No wreck site in view: parked at a dock, say. A spare crewmate and an empty hook, but no reminder.
		session.wrecks().clear();
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		session.settings().graceMillis = 3_000;
		AfkSession.View view = ticks(40);
		assertEquals(1, view.emptyHooks);
		assertEquals(0, count(Notice.HOOK_EMPTY));
		assertNull(view.reminder);
		assertFalse(view.atSpot);
		// A wreck site in view but out of reach, as from a dock beside the spots: still nobody's business.
		session.wreckSeen(FAR_WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		view = ticks(40);
		assertEquals(0, count(Notice.HOOK_EMPTY));
		assertFalse(view.atSpot);
		// A wreck site within reach of a hook: now it matters.
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		view = ticks(40);
		assertEquals(1, count(Notice.HOOK_EMPTY));
		assertTrue(view.atSpot);
	}

	@Test
	public void waitingIsNotSaidAtADockBesideTheSpots()
	{
		// Crew on the hooks, a sunk wreck in view but out of reach: not at a spot, so the estimate says
		// waiting but the clock does not run, and there is no waiting notice and no world tip.
		session.wrecks().clear();
		twoCrewOnHooks();
		session.settings().salvagingWorld = false;
		session.wreckSeen(FAR_WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		AfkSession.View view = ticks(120);
		assertEquals(State.WAITING_FOR_WRECK, view.estimate.getState());
		assertFalse(view.atSpot);
		assertEquals(-1, view.waitingMillis);
		assertEquals(0, count(Notice.WAITING_FOR_WRECK));
		assertEquals(0, count(Notice.WORLD_TIP));
		assertFalse(view.showWorldTip);
		// Pull up to the spot: the sunk wreck is in reach, the clock starts there, and the wait is a wait.
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		view = ticks(10);
		assertTrue(view.atSpot);
		assertEquals(10 * TICK, view.waitingMillis, TICK);
		assertEquals("six seconds at the spot: not yet", 0, count(Notice.WAITING_FOR_WRECK));
		ticks(10);
		assertEquals(1, count(Notice.WAITING_FOR_WRECK));
	}

	@Test
	public void waitingForAWreckIsSaidOncePerStretchAfterTenSeconds()
	{
		twoCrewOnHooks();
		ticks(10);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		ticks(10);
		assertEquals("six seconds in: not yet", 0, count(Notice.WAITING_FOR_WRECK));
		ticks(10);
		assertEquals(1, count(Notice.WAITING_FOR_WRECK));
		ticks(40);
		assertEquals("not repeated while the wait goes on", 1, count(Notice.WAITING_FOR_WRECK));
		// A wreck rises, then sinks again: a new stretch, said again.
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		ticks(5);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		ticks(25);
		assertEquals(2, count(Notice.WAITING_FOR_WRECK));
	}

	@Test
	public void doneSortingIsSaidFiveSecondsAfterTheGameSaysSoUnlessSortingResumes()
	{
		twoCrewOnHooks();
		ticks(2);
		session.sortingDoneLine(now);
		ticks(7);
		assertEquals("4.2 s in: not yet", 0, count(Notice.SORTING_DONE));
		ticks(2);
		assertEquals(1, count(Notice.SORTING_DONE));
		ticks(10);
		assertEquals("said once", 1, count(Notice.SORTING_DONE));
	}

	@Test
	public void doneSortingIsDroppedWhenThePlayerClicksWithinTheGrace()
	{
		// Dropping the loot is clicking: the player is here, so there is nobody to call back.
		twoCrewOnHooks();
		ticks(2);
		session.sortingDoneLine(now);
		ticks(3);
		session.playerClicked();
		ticks(20);
		assertEquals(0, count(Notice.SORTING_DONE));
	}

	@Test
	public void doneSortingIsDroppedWhenSortingStartsAgainWithinTheGrace()
	{
		twoCrewOnHooks();
		ticks(2);
		session.sortingDoneLine(now);
		animation = SORTING;
		ticks(1);
		animation = -1;
		ticks(1);
		animation = SORTING;
		ticks(3);
		animation = -1;
		ticks(20);
		assertEquals("the old animation finishing does not count; starting again does", 0, count(Notice.SORTING_DONE));
	}

	@Test
	public void theWreckSinksAndTheTimerWaits()
	{
		twoCrewOnHooks();
		ticks(10);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		AfkSession.View view = ticks(2);
		assertEquals(State.WAITING_FOR_WRECK, view.estimate.getState());
		assertTrue(view.estimate.hasWork());
		assertEquals(0, view.wrecksUp);
		assertTrue(view.waitingMillis >= 0);
		assertFalse(view.showWorldTip);
		long waited = view.waitingMillis;
		view = ticks(10);
		assertTrue(view.waitingMillis > waited);

		// Another rises; the clock is anchored once our crew are rolling on it.
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		view = ticks(2);
		assertEquals(State.COUNTING_DOWN, view.estimate.getState());
		assertTrue(view.wreckWindowAnchored);
		assertEquals(240_000 - TICK, view.wreckWindowMillis, TICK);
		assertNull(session.view().reminder);
	}

	@Test
	public void waitingOnAnOrdinaryWorldEarnsTheTipOnce()
	{
		twoCrewOnHooks();
		session.settings().salvagingWorld = false;
		ticks(5);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		ticks((int) (AfkSession.WORLD_TIP_AFTER_MILLIS / TICK) - 1);
		assertEquals(0, count(Notice.WORLD_TIP));
		assertFalse(session.view().showWorldTip);
		ticks(3);
		assertEquals(1, count(Notice.WORLD_TIP));
		assertTrue(session.view().showWorldTip);
		ticks(200);
		assertEquals(1, count(Notice.WORLD_TIP));
	}

	@Test
	public void losingTheLevelStopsTheCrewAndSaysSoOnce()
	{
		twoCrewOnHooks();
		ticks(6);
		level = 85;
		AfkSession.View view = ticks(2);
		assertEquals(State.LEVEL_TOO_LOW, view.estimate.getState());
		assertEquals(87, view.levelNeeded);
		assertEquals(1, count(Notice.BOOST_DROPPED));
		ticks(50);
		assertEquals(1, count(Notice.BOOST_DROPPED));
		level = 99;
		ticks(2);
		assertEquals(State.COUNTING_DOWN, session.view().estimate.getState());
		level = 80;
		ticks(2);
		assertEquals(2, count(Notice.BOOST_DROPPED));
	}

	@Test
	public void standingIdleAtAHookWhileAWreckIsUpLeavesItEmpty()
	{
		// Jenkins on one hook, the player standing at the other but not working it.
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.settings().graceMillis = 3_000;
		animation = AnimationID.SAILING_HUMAN_SALVAGE_HOOK_KANDARIN_1X3_INACTIVE01;
		AfkSession.View view = ticks(15);
		assertFalse("idle with a wreck up is not working the hook", view.playerAtHook);
		assertEquals(1, view.emptyHooks);
		assertEquals("nobody else can take it: the player is asked to click it", 1, count(Notice.HOOK_IDLE));
		// With no wreck in reach, standing there is all there is to do: the hook counts as manned.
		session.wrecks().clear();
		view = ticks(2);
		assertTrue(view.playerAtHook);
		assertEquals(0, view.emptyHooks);
	}

	@Test
	public void theOldSortingAnimationFinishingDoesNotCancelTheDoneSortingAlert()
	{
		twoCrewOnHooks();
		ticks(2);
		session.sortingDoneLine(now);
		// One tick after the line the last sort is still playing out: that is not sorting again.
		animation = SORTING;
		ticks(1);
		animation = -1;
		ticks(9);
		assertEquals(1, count(Notice.SORTING_DONE));
	}

	@Test
	public void aWhirlpoolKegLetsALowCrewmateTakeAMithrilHook()
	{
		session.boat().clear();
		session.boat().follow(BOAT_VIEW);
		session.boat().add(BOAT_VIEW, 1L, ObjectID.SALVAGING_HOOK_LARGE_MITHRIL);
		session.boat().add(BOAT_VIEW, 2L, ObjectID.SALVAGING_HOOK_LARGE_MITHRIL_B);
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, ADA);
		AfkSession.View view = ticks(3);
		assertEquals("Ada (1) cannot work mithril (2)", 0, view.spareCrew);
		assertTrue(session.boat().add(BOAT_VIEW, 3L, ObjectID.SAILING_KEG_WHIRLPOOL_SURPRISE));
		assertTrue(session.boat().hasWhirlpoolKeg());
		view = ticks(3);
		assertEquals("the keg lifts her to 2", 1, view.spareCrew);
	}

	@Test
	public void loggingOutLeavesNothingOfTheSessionOnScreen()
	{
		twoCrewOnHooks();
		AfkSession.View view = ticks(6);
		assertEquals(State.COUNTING_DOWN, view.estimate.getState());
		session.reset();
		// Before the first tick after logging back in, the overlay and infobox see a blank view.
		assertEquals(State.NOT_SAILING, session.view().estimate.getState());
		assertEquals(-1, session.view().countdownMillis);
		assertEquals(0, session.view().hookCount);
	}

	@Test
	public void arrivingAtAWreckAboveYourLevelStopsNobodyAndSaysNothing()
	{
		// The fixture's wreck is a merchant (87). Sail up to it at 80: the overlay names the level, no notification.
		session.wrecks().clear();
		level = 80;
		twoCrewOnHooks();
		ticks(6);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		AfkSession.View view = ticks(4);
		assertEquals(State.LEVEL_TOO_LOW, view.estimate.getState());
		assertEquals(87, view.levelNeeded);
		assertEquals(0, count(Notice.BOOST_DROPPED));
		ticks(30);
		assertEquals(0, count(Notice.BOOST_DROPPED));
		// A boost lets the crew start, then it wears off: that is a stop, and it is said.
		level = 88;
		ticks(2);
		level = 80;
		ticks(2);
		assertEquals(1, count(Notice.BOOST_DROPPED));
	}

	@Test
	public void theGhostsSilenceNearCapacityMeansTheHoldIsFull()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.holdCount(238, tick);
		ticks(6);
		for (int i = 0; i < AfkSession.GHOST_SILENCE_LINES; i++)
		{
			session.ghostLine(tick);
			ticks(5);
		}
		assertTrue(session.monitor().isReportedFullByGame());
		assertEquals(State.HOLD_FULL, session.view().estimate.getState());
		assertEquals(1, count(Notice.HOLD_FULL));
	}

	@Test
	public void theGhostsSilenceWithRoomLeftMeansNothing()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		ticks(6);
		for (int i = 0; i < 2 * AfkSession.GHOST_SILENCE_LINES; i++)
		{
			session.ghostLine(tick);
			ticks(5);
		}
		assertFalse(session.monitor().isReportedFullByGame());
		assertEquals(200, session.monitor().getUsed());
	}

	@Test
	public void ghostXpCountsForTheHoldWithoutAnyLine()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		ticks(6);
		session.ghostLine(tick);
		session.sailingXp(80, tick);
		ticks(4);
		assertEquals(201, session.monitor().getUsed());
		session.sailingXp(80, tick);
		ticks(4);
		assertEquals(202, session.monitor().getUsed());
		// Harvesting the extractor is not salvage.
		session.extractorUsed(tick);
		session.sailingXp(250, tick);
		ticks(4);
		assertEquals(202, session.monitor().getUsed());
	}

	@Test
	public void thePlayersOwnSalvageOnlyCountsOnceDeposited()
	{
		twoCrewOnHooks();
		animation = SALVAGING;
		ticks(10);
		session.inventoryChanged(5, 5, java.util.Collections.singleton(ShipwreckType.MERCHANT), tick);
		ticks(1);
		// Carried salvage may be sorted at the station instead, so only the hold counts.
		assertEquals(200, session.monitor().getUsed());
		assertEquals(5, session.rate().lifetimeEvents());

		// Depositing them moves them into the hold.
		animation = -1;
		session.holdActionClicked(false);
		session.inventoryChanged(0, 0, java.util.Collections.emptySet(), tick);
		ticks(1);
		assertEquals(205, session.monitor().getUsed());

		// Withdrawing to sort takes them back out and they do not count.
		session.holdActionClicked(true);
		session.inventoryChanged(28, 28, java.util.Collections.singleton(ShipwreckType.MERCHANT), tick);
		ticks(1);
		assertEquals(177, session.monitor().getUsed());
		animation = SORTING;
		AfkSession.View view = ticks(2);
		assertEquals(PlayerActivity.SORTING, view.activity);
		assertEquals(28 * 3 * TICK - 2 * TICK, view.sortingLeftMillis, TICK);
	}

	@Test
	public void nothingIsShownOrSaidOnSomeoneElsesBoat()
	{
		twoCrewOnHooks();
		ownBoat = false;
		AfkSession.View view = ticks(60);
		assertEquals(State.NOT_SAILING, view.estimate.getState());
		assertTrue(notices.isEmpty());
		// A crewmate's line about the full hold waits for the own boat. On another's boat the plugin gives its own alert and
		// never passes the line on (holdReportedFull).
		session.fullLine();
		ticks(5);
		assertEquals(0, count(Notice.HOLD_FULL));
		ownBoat = true;
		ticks(5);
		assertEquals(1, count(Notice.HOLD_FULL));
	}

	@Test
	public void movingTheBoatSuspendsTheReminder()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		session.settings().graceMillis = 3_000;
		for (int i = 0; i < 40; i++)
		{
			boatPoint = new WorldPoint(1799 + i, 4002, 0);
			tick();
		}
		assertEquals(0, count(Notice.HOOK_EMPTY));
		boatPoint = BOAT;
		ticks(AfkSession.PARKED_TICKS + 6);
		assertEquals(1, count(Notice.HOOK_EMPTY));
	}

	@Test
	public void walkingTheDeckIsNotMovingTheBoat()
	{
		session.roster().setCrewmate(0, JENKINS);
		session.roster().setPosition(0, CrewAssignment.HOOK_SLOOP_1);
		session.roster().setCrewmate(1, JOLLY);
		session.settings().graceMillis = 3_000;
		for (int i = 0; i < 12; i++)
		{
			playerPoint = new WorldPoint(1801, 4001 + (i % 4), 0);
			tick();
		}
		assertEquals(1, count(Notice.HOOK_EMPTY));
	}

	@Test
	public void forgettingTheLearnedRatesClearsTheStoreAndTheModel()
	{
		memory.put(ShipwreckType.BARRACUDA, "0.8000");
		memory.put(ShipwreckType.SMALL, "1.2000");
		session.forgetLearnedRates();
		assertTrue(memory.isEmpty());
	}

	@Test
	public void theLearnedRateIsRememberedPerWreck()
	{
		twoCrewOnHooks();
		ticks(10);
		for (int i = 0; i < 30; i++)
		{
			ticks(10);
			session.crewLine("Jolly Jim", tick);
			session.sailingXp(80, tick);
		}
		ticks(3);
		// 30 salvage against about 13 expected, shrunk towards the prior: roughly 1.4.
		double learned = session.rate().correction();
		assertTrue(String.valueOf(learned), learned > 1.3 && learned < 1.6);
		session.flushMemory();
		assertTrue(memory.containsKey(ShipwreckType.MERCHANT));

		// Sail to a pirate wreck and back: the pirate memory is empty, the merchant one comes back.
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		session.wreckSeen(new WorldPoint(1806, 4006, 0), ObjectID.SAILING_PIRATE_SHIPWRECK, now);
		ticks(2);
		assertEquals(ShipwreckType.PIRATE, session.view().wreckType);
		assertEquals(1.0, session.rate().correction(), 0.02);
		session.wreckGone(new WorldPoint(1806, 4006, 0), ObjectID.SAILING_PIRATE_SHIPWRECK, now);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		ticks(2);
		assertEquals(ShipwreckType.MERCHANT, session.view().wreckType);
		assertEquals(learned, session.rate().correction(), 0.02);
		assertFalse(session.rate().isConfident());
	}

	@Test
	public void hazardousWaterIsReportedUntilTheBoatMoves()
	{
		twoCrewOnHooks();
		ticks(6);
		session.hazardLine(boatPoint);
		assertEquals(State.HAZARDOUS, tick().estimate.getState());
		boatPoint = new WorldPoint(1810, 4002, 0);
		ticks(1);
		boatPoint = BOAT;
		assertEquals(State.COUNTING_DOWN, ticks(AfkSession.PARKED_TICKS + 1).estimate.getState());
	}

	@Test
	public void leavingTheBoatHidesEverythingAndForgetsTheFullLine()
	{
		twoCrewOnHooks();
		session.fullLine();
		ticks(2);
		assertTrue(session.monitor().isReportedFullByGame());
		sailing = false;
		AfkSession.View view = ticks(2);
		assertEquals(State.NOT_SAILING, view.estimate.getState());
		assertFalse(session.monitor().isReportedFullByGame());
	}

	@Test
	public void crewSpeechOnSomeoneElsesBoatIsNotCounted()
	{
		twoCrewOnHooks();
		ownBoat = false;
		ticks(6);
		session.crewLine("Jolly Jim", tick);
		session.sailingXp(80, tick);
		session.ghostLine(tick);
		session.sailingXp(80, tick);
		ticks(4);
		assertEquals(200, session.monitor().getUsed());
		assertEquals(0, session.rate().lifetimeEvents());
		// Back on our own boat the same speech counts.
		ownBoat = true;
		ticks(2);
		session.crewLine("Jolly Jim", tick);
		ticks(4);
		assertEquals(201, session.monitor().getUsed());
	}

	@Test
	public void hoppingWorldsKeepsTheHoldAndForgetsTheWrecks()
	{
		twoCrewOnHooks();
		ticks(10);
		assertEquals(State.COUNTING_DOWN, session.view().estimate.getState());
		session.worldHopped();
		AfkSession.View view = ticks(2);
		assertEquals(State.WAITING_FOR_WRECK, view.estimate.getState());
		assertEquals(200, session.monitor().getUsed());
		assertEquals(2, view.crewOnHooks.size());
		assertEquals(0, view.wrecksUp);
		// The new world's wreck is seen and things carry on.
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		view = ticks(AfkSession.PARKED_TICKS + 1);
		assertEquals(State.COUNTING_DOWN, view.estimate.getState());
	}

	@Test
	public void aHoldClickOnlyExplainsAnInventoryChangeInItsOwnDirection()
	{
		twoCrewOnHooks();
		ticks(6);
		session.inventoryChanged(5, 5, Collections.singleton(ShipwreckType.MERCHANT), tick);
		ticks(1);
		// A withdraw click followed by the inventory shrinking is not a withdrawal.
		session.holdActionClicked(true);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(AfkSession.HOLD_ACTION_TICKS + 1);
		assertEquals(200, session.monitor().getUsed());

		// A deposit click the player walked away from changes nothing either, once a tick has passed.
		session.inventoryChanged(5, 5, Collections.singleton(ShipwreckType.MERCHANT), tick);
		session.holdActionClicked(false);
		session.holdActionCanceled(tick);
		ticks(2);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(2);
		assertEquals(200, session.monitor().getUsed());

		// The walk to the hold takes a few ticks; the deposit is still recognized when it lands.
		session.inventoryChanged(5, 5, Collections.singleton(ShipwreckType.MERCHANT), tick);
		session.holdActionClicked(false);
		ticks(AfkSession.HOLD_ACTION_TICKS - 2);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(205, session.monitor().getUsed());

		// Deposit-all beside the hold, then another click in the same tick: the game already has the
		// deposit, so it still counts (in game, 2026-10-17).
		session.inventoryChanged(5, 5, Collections.singleton(ShipwreckType.MERCHANT), tick);
		session.holdActionClicked(false, true);
		session.holdActionCanceled(tick);
		ticks(3);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(210, session.monitor().getUsed());
	}

	@Test
	public void aClickJustAsTheDepositLandsDoesNotCallItOff()
	{
		twoCrewOnHooks();
		ticks(6);
		session.monitor().setCapacity(300);
		Set<ShipwreckType> merchant = Collections.singleton(ShipwreckType.MERCHANT);

		// Deposit-all from afar, then Walk here the tick the player reaches the hold: the 22 go in
		// (in game, 2026-10-17, ticks 960-961).
		session.inventoryChanged(22, 22, merchant, tick);
		session.holdActionClicked(false);
		ticks(1);
		session.holdActionCanceled(tick);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(222, session.monitor().getUsed());

		// Deposit-all, then Drop a tick later, and the drop goes through: one slot on the floor, no deposit
		// (ticks 380-381).
		session.inventoryChanged(22, 22, merchant, tick);
		session.holdActionClicked(false);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionCanceled(tick);
		session.inventoryChanged(21, 21, merchant, tick);
		ticks(AfkSession.HOLD_ACTION_TICKS);
		assertEquals(222, session.monitor().getUsed());

		// Deposit-all, then Drop as the player reaches the hold: the deposit wins and the drop finds
		// nothing (ticks 344-345).
		session.holdActionClicked(false);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionCanceled(tick);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(243, session.monitor().getUsed());
	}

	@Test
	public void aDropJustBeforeTheDepositIsNotTheDeposit()
	{
		twoCrewOnHooks();
		ticks(6);
		session.monitor().setCapacity(400);
		Set<ShipwreckType> merchant = Collections.singleton(ShipwreckType.MERCHANT);
		session.inventoryChanged(20, 20, merchant, tick);
		ticks(1);

		// Drop, then Deposit-all in the same tick: the drop lands first, the 19 a tick later (ticks 872-873).
		session.itemRemovalClicked(tick);
		session.holdActionClicked(false);
		session.inventoryChanged(19, 19, merchant, tick);
		ticks(1);
		assertEquals(200, session.monitor().getUsed());
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(219, session.monitor().getUsed());

		// Both in one change, with the drop sound: one of the 22 went to the floor (ticks 571, 580, 607).
		session.inventoryChanged(22, 22, merchant, tick);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionClicked(false);
		session.dropSoundPlayed(tick);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(240, session.monitor().getUsed());

		// The same with sound off: the drop was clicked ahead of the deposit, so it went through (ticks
		// 547, 635, 664, 890; 848 and 893 with the game muted).
		session.inventoryChanged(22, 22, merchant, tick);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionClicked(false);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(261, session.monitor().getUsed());

		// Drop a tick earlier that landed on its own, then Deposit-all: nothing to take off (ticks 617-618).
		session.inventoryChanged(22, 22, merchant, tick);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.inventoryChanged(21, 21, merchant, tick);
		ticks(1);
		session.holdActionClicked(false);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(282, session.monitor().getUsed());

		// Drop clicked AFTER Deposit-all beside the hold, finding nothing: the full 22 count, and the
		// stale drop click is not charged to a deposit made later (ticks 344-345, then 370).
		session.inventoryChanged(22, 22, merchant, tick);
		ticks(1);
		session.holdActionClicked(false, true);
		session.itemRemovalClicked(tick);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(304, session.monitor().getUsed());
		session.inventoryChanged(22, 22, merchant, tick);
		ticks(20);
		session.holdActionClicked(false, true);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(326, session.monitor().getUsed());
	}

	@Test
	public void aSecondHoldClickInTheTickTheFirstLandsKeepsTheFirst()
	{
		// In game (2026-10-17, ticks 148-149): Deposit-all from the station; next tick a Drop, the 21 landing,
		// and Deposit-all clicked again before the tick counted the first. The second click must not wipe it.
		twoCrewOnHooks();
		ticks(6);
		session.monitor().setCapacity(300);
		Set<ShipwreckType> merchant = Collections.singleton(ShipwreckType.MERCHANT);
		session.inventoryChanged(21, 21, merchant, tick);
		ticks(1);
		session.holdActionClicked(false);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionCanceled(tick);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		session.holdActionClicked(false);
		ticks(1);
		assertEquals(221, session.monitor().getUsed());

		// That Drop found nothing, so a deposit a tick later gets its full count.
		session.inventoryChanged(22, 22, merchant, tick);
		session.holdActionClicked(false, true);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(243, session.monitor().getUsed());
	}

	@Test
	public void twoDropsAroundADepositFromAfarAreNotADeposit()
	{
		// In game (2026-10-17, ticks 103-104): Drop, Deposit-all from afar, Drop again; both drops landed in one
		// change (21 -> 19) and the deposit never happened. Then (tick 114) Drop and Deposit-all beside the hold:
		// the drop inside the change, 18 in.
		twoCrewOnHooks();
		ticks(6);
		session.monitor().setCapacity(300);
		Set<ShipwreckType> merchant = Collections.singleton(ShipwreckType.MERCHANT);
		session.inventoryChanged(21, 21, merchant, tick);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionClicked(false);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionCanceled(tick);
		session.inventoryChanged(19, 19, merchant, tick);
		ticks(AfkSession.HOLD_ACTION_TICKS);
		assertEquals(200, session.monitor().getUsed());

		session.itemRemovalClicked(tick);
		session.holdActionClicked(false, true);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(218, session.monitor().getUsed());
	}

	@Test
	public void aRepeatDropClickOnTheSameSlotIsNotAnotherDrop()
	{
		// In game (2026-10-17, ticks 2351-2355): Drop spam-clicked, slot 23 twice; nine items left, then
		// Deposit-all took the 12 that were left. The repeat click found nothing and must not cut the deposit.
		twoCrewOnHooks();
		ticks(6);
		session.monitor().setCapacity(300);
		Set<ShipwreckType> merchant = Collections.singleton(ShipwreckType.MERCHANT);
		session.inventoryChanged(14, 14, merchant, tick);
		ticks(1);
		session.itemRemovalClicked(tick, 23);
		session.itemRemovalClicked(tick, 23);
		session.itemRemovalClicked(tick, 22);
		session.inventoryChanged(13, 13, merchant, tick);
		ticks(1);
		session.itemRemovalClicked(tick, 15);
		session.holdActionClicked(false);
		session.inventoryChanged(11, 11, merchant, tick);
		ticks(1);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(211, session.monitor().getUsed());
	}

	@Test
	public void aPickupInTheTickOfTheDepositClickGoesInToo()
	{
		// In game (2026-10-17, ticks 2383-2384): Take, then Deposit-all, the pickup landing after the click;
		// the deposit took all 4.
		twoCrewOnHooks();
		ticks(6);
		session.monitor().setCapacity(300);
		Set<ShipwreckType> merchant = Collections.singleton(ShipwreckType.MERCHANT);
		session.inventoryChanged(3, 3, merchant, tick);
		ticks(1);
		session.holdActionClicked(false);
		session.inventoryChanged(4, 4, merchant, tick);
		ticks(1);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(204, session.monitor().getUsed());
	}

	@Test
	public void aSecondDropAfterTheFirstLandedDoesNotCutTheDeposit()
	{
		// Drop (lands alone), Deposit-all, then another Drop a moment after the deposit: the first drop is
		// spent, so the whole deposit counts; the second drop finds nothing once the deposit has landed.
		twoCrewOnHooks();
		ticks(6);
		session.monitor().setCapacity(300);
		Set<ShipwreckType> merchant = Collections.singleton(ShipwreckType.MERCHANT);
		session.inventoryChanged(22, 22, merchant, tick);
		ticks(1);
		session.itemRemovalClicked(tick);
		session.holdActionClicked(false);
		session.inventoryChanged(21, 21, merchant, tick);
		session.itemRemovalClicked(tick);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(221, session.monitor().getUsed());
	}

	@Test
	public void besideTheHoldMeansNextToASideOfIt()
	{
		// A 2x1 hold at scene (10, 20).
		assertTrue(AfkSalvagingPlugin.besideFootprint(9, 20, 10, 20, 2, 1));
		assertTrue(AfkSalvagingPlugin.besideFootprint(12, 20, 10, 20, 2, 1));
		assertTrue(AfkSalvagingPlugin.besideFootprint(11, 21, 10, 20, 2, 1));
		assertTrue(AfkSalvagingPlugin.besideFootprint(10, 19, 10, 20, 2, 1));
		// Corners, under it and further off are not.
		assertFalse(AfkSalvagingPlugin.besideFootprint(9, 21, 10, 20, 2, 1));
		assertFalse(AfkSalvagingPlugin.besideFootprint(12, 19, 10, 20, 2, 1));
		assertFalse(AfkSalvagingPlugin.besideFootprint(10, 20, 10, 20, 2, 1));
		assertFalse(AfkSalvagingPlugin.besideFootprint(8, 20, 10, 20, 2, 1));
		assertFalse(AfkSalvagingPlugin.besideFootprint(11, 22, 10, 20, 2, 1));
	}

	@Test
	public void theHoldResentBeforeAWithdrawLandsDoesNotEndIt()
	{
		// In game (2026-10-10): Withdraw-All, the hold resent unchanged a tick later, the window closed,
		// and the 19 salvage that then left were only noticed when the hold was opened again.
		twoCrewOnHooks();
		ticks(6);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		session.holdCount(78, tick);
		ticks(1);
		session.holdActionClicked(true, true);
		ticks(1);
		session.holdCount(78, tick);
		ticks(1);
		session.inventoryChanged(19, 19, Collections.singleton(ShipwreckType.MERCHANT), tick);
		ticks(1);
		assertEquals(59, session.monitor().getUsed());

		// When the resent hold already shows the withdrawal, the inventory change is not applied again.
		session.holdActionClicked(true, true);
		ticks(1);
		session.holdCount(40, tick);
		session.inventoryChanged(38, 38, Collections.singleton(ShipwreckType.MERCHANT), tick);
		ticks(1);
		assertEquals(40, session.monitor().getUsed());
	}

	@Test
	public void aDepositEndsWithTheNextHoldReadEvenIfNothingChanged()
	{
		// In game (2026-10-10, 19:50): a deposit that joined a stack left the hold at 92; an item that then
		// left the inventory some other way was counted as a deposit, and the tally ran one high.
		twoCrewOnHooks();
		ticks(6);
		session.inventoryChanged(10, 10, Collections.emptySet(), tick);
		session.holdCount(92, tick);
		ticks(1);
		session.holdActionClicked(false, true);
		ticks(1);
		session.holdCount(92, tick);
		ticks(1);
		session.inventoryChanged(9, 9, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(92, session.monitor().getUsed());
	}

	@Test
	public void aWithdrawInsideTheOpenHoldStandsWhateverIsClickedNext()
	{
		// In game (2026-10-10): Withdraw-All in the open hold, Esc and a quick click elsewhere; the hold was
		// not read again, and the tally kept 21 salvage that had left until the hold was next opened.
		twoCrewOnHooks();
		ticks(6);
		session.inventoryChanged(0, 0, Collections.emptySet(), tick);
		ticks(1);
		session.holdActionClicked(true, true);
		session.holdActionCanceled(tick);
		ticks(3);
		session.inventoryChanged(21, 21, Collections.singleton(ShipwreckType.MERCHANT), tick);
		ticks(1);
		assertEquals(179, session.monitor().getUsed());
	}

	@Test
	public void aStallKeepsTheLastCountdownUp()
	{
		twoCrewOnHooks();
		ticks(10);
		long shown = session.view().countdownMillis;
		assertTrue(shown > 0);
		// Long enough with nothing arriving that the crew cannot really be salvaging. The figure
		// grew as the correction learned they were slow; now it is held rather than blanked.
		ticks(320);
		assertEquals(State.STALLED, session.view().estimate.getState());
		long held = session.view().countdownMillis;
		assertTrue(held > shown);
		ticks(20);
		assertEquals(State.STALLED, session.view().estimate.getState());
		assertEquals(held, session.view().countdownMillis);
		// The first piece to arrive ends the stall.
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(State.COUNTING_DOWN, session.view().estimate.getState());
	}

	@Test
	public void theIdleLogoutIsWarnedOncePerIdleStretchAndOnlyAboard()
	{
		session.settings().idleWarnMillis = 60_000;
		idleLogout = 120_000;
		tick();
		assertFalse(notices.contains(Notice.IDLE_LOGOUT_SOON));
		idleLogout = 59_000;
		AfkSession.View view = tick();
		assertTrue(view.idleWarning);
		assertEquals(1, count(Notice.IDLE_LOGOUT_SOON));
		idleLogout = 30_000;
		ticks(5);
		assertEquals("said once", 1, count(Notice.IDLE_LOGOUT_SOON));
		// The player moved: the idle clock is back up, and the next stretch warns again.
		idleLogout = 300_000;
		assertFalse(tick().idleWarning);
		idleLogout = 10_000;
		tick();
		assertEquals(2, count(Notice.IDLE_LOGOUT_SOON));
		// Not on our own boat: nothing, however idle.
		ownBoat = false;
		idleLogout = 300_000;
		tick();
		idleLogout = 5_000;
		assertFalse(tick().idleWarning);
		assertEquals(2, count(Notice.IDLE_LOGOUT_SOON));
		// Switched off.
		ownBoat = true;
		session.settings().idleWarnMillis = 0;
		idleLogout = 300_000;
		tick();
		idleLogout = 5_000;
		assertFalse(tick().idleWarning);
		assertEquals(2, count(Notice.IDLE_LOGOUT_SOON));
	}

	@Test
	public void idleLogoutComesFromTheClientsIdleCounters()
	{
		assertEquals(-1, AfkSession.idleLogoutMillis(0, 10, 10));
		assertEquals(-1, AfkSession.idleLogoutMillis(-1, 10, 10));
		// 1000 client ticks of 20 ms, the keyboard idle 200 of them and the mouse 500: the keyboard counts.
		assertEquals(16_000, AfkSession.idleLogoutMillis(1000, 500, 200));
		assertEquals(0, AfkSession.idleLogoutMillis(100, 200, 300));
	}

	@Test
	public void theCrewStoppingWithAWreckInReachIsSaidOnce()
	{
		twoCrewOnHooks();
		ticks(330);
		assertEquals(State.STALLED, session.view().estimate.getState());
		assertEquals(1, count(Notice.CREW_STALLED));
		ticks(50);
		assertEquals("once per stall", 1, count(Notice.CREW_STALLED));
		// Salvage arrives again, then they stop again later: said again.
		session.crewLine("Jolly Jim", tick);
		ticks(3);
		assertEquals(State.COUNTING_DOWN, session.view().estimate.getState());
		ticks(400);
		assertEquals(2, count(Notice.CREW_STALLED));
	}

	@Test
	public void aWreckRisingAfterARealWaitIsSaid()
	{
		twoCrewOnHooks();
		ticks(10);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		ticks(5);
		// A few seconds is no wait: nothing said when it rises.
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		ticks(3);
		assertEquals(0, count(Notice.WRECK_ROSE));
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK_STUMP, now);
		ticks(30);
		session.wreckSeen(WRECK, ObjectID.SAILING_MERCHANT_SHIPWRECK, now);
		ticks(3);
		assertEquals(1, count(Notice.WRECK_ROSE));
	}

	@Test
	public void aBoostAtTheWrecksLevelIsWarnedBeforeItWearsOff()
	{
		twoCrewOnHooks();
		realLevel = 85;
		level = 89;
		ticks(5);
		assertEquals("two levels of boost to spare", 0, count(Notice.BOOST_RUNNING_OUT));
		level = 87;
		ticks(2);
		assertEquals(1, count(Notice.BOOST_RUNNING_OUT));
		assertEquals(87, session.view().boostLevelNeeded);
		ticks(20);
		assertEquals("once until topped up", 1, count(Notice.BOOST_RUNNING_OUT));
		// It wears off: the after-warning follows, as in 2.0.
		level = 86;
		ticks(2);
		assertEquals(1, count(Notice.BOOST_DROPPED));
	}

	@Test
	public void theBoostWarningsFollowTheBeforeAndAfterChoice()
	{
		twoCrewOnHooks();
		session.settings().boostWarnBefore = false;
		session.settings().boostWarnAfter = true;
		realLevel = 85;
		level = 87;
		ticks(5);
		assertEquals(0, count(Notice.BOOST_RUNNING_OUT));
		level = 86;
		ticks(2);
		assertEquals(1, count(Notice.BOOST_DROPPED));

		session.settings().boostWarnBefore = true;
		session.settings().boostWarnAfter = false;
		level = 87;
		ticks(5);
		assertEquals(1, count(Notice.BOOST_RUNNING_OUT));
		level = 86;
		ticks(2);
		assertEquals("after is off", 1, count(Notice.BOOST_DROPPED));
	}

	@Test
	public void noBoostWarningWhenTheRealLevelIsEnough()
	{
		twoCrewOnHooks();
		realLevel = 87;
		level = 87;
		ticks(10);
		assertEquals(0, count(Notice.BOOST_RUNNING_OUT));
	}

	@Test
	public void theBoatTakingDamageAtASpotIsDanger()
	{
		twoCrewOnHooks();
		boatHp = 100;
		ticks(3);
		assertNull(session.view().danger);
		boatHp = 90;
		tick();
		assertEquals("Your boat is taking damage", session.view().danger);
		assertEquals(1, count(Notice.DANGER));
		boatHp = 80;
		ticks(5);
		assertEquals("at most one notification every 30 seconds", 1, count(Notice.DANGER));
		ticks(20);
		assertNull("ten seconds after the last hit it goes", session.view().danger);
		boatHp = 70;
		ticks(60);
		boatHp = 60;
		tick();
		assertEquals(2, count(Notice.DANGER));
	}

	@Test
	public void poisonStaysUpUntilCuredAndHitsCount()
	{
		twoCrewOnHooks();
		ticks(3);
		poisoned = true;
		tick();
		assertEquals("You have been poisoned", session.view().danger);
		ticks(40);
		assertEquals("You are poisoned", session.view().danger);
		poisoned = false;
		tick();
		assertNull(session.view().danger);
		playerHits = 1;
		tick();
		assertEquals("You are being hit", session.view().danger);
	}

	@Test
	public void noDangerAwayFromASpotOrOnSomeoneElsesBoat()
	{
		twoCrewOnHooks();
		ownBoat = false;
		boatHp = 100;
		ticks(2);
		boatHp = 50;
		poisoned = true;
		ticks(2);
		assertNull(session.view().danger);
		assertEquals(0, count(Notice.DANGER));
	}

	@Test
	public void bankingTheHoldAtADockEmptiesTheCount()
	{
		twoCrewOnHooks();
		ticks(2);
		assertEquals(200, session.monitor().getUsed());
		session.holdBanked();
		assertEquals(0, session.monitor().getUsed());
		assertTrue("an estimate until the hold is opened", session.monitor().isEstimate());
		session.holdCount(3, tick);
		assertEquals(3, session.monitor().getUsed());
	}

	@Test
	public void theDepositLineIsNotCountedOnTopOfTheInventoryChange()
	{
		ticks(2);
		session.inventoryChanged(5, 5, 0, Collections.emptySet(), tick);
		session.holdActionClicked(false);
		// The game's line arrives while the click is still being followed: the inventory change counts it.
		session.depositLine();
		ticks(1);
		session.inventoryChanged(4, 4, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(201, session.monitor().getUsed());
		// Right after it resolved, the same deposit's line is not counted again either.
		session.depositLine();
		assertEquals(201, session.monitor().getUsed());
		// A line with no hold click behind it is a deposit of its own.
		ticks(5);
		session.depositLine();
		assertEquals(202, session.monitor().getUsed());
	}

	@Test
	public void depositingSomethingThatTakesNoHoldSpaceLeavesTheCount()
	{
		ticks(2);
		// Five items, of which two take no hold space (a tool, or a stack the hold already has).
		session.inventoryChanged(5, 3, 0, Collections.emptySet(), tick);
		session.holdActionClicked(false);
		// Deposit-all: everything leaves the inventory, but only three new slots are used in the hold.
		session.inventoryChanged(0, 0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals(203, session.monitor().getUsed());
	}

	@Test
	public void learningWhatTheHoldHoldsChangesWhatADepositAdds()
	{
		ticks(2);
		// Two cannonball stacks in the inventory, not yet known to be in the hold: two slots' worth.
		session.inventoryChanged(2, 2, 0, Collections.emptySet(), tick);
		// The hold is read and turns out to hold both types already.
		session.holdSpaceRecounted(0);
		session.holdActionClicked(false);
		assertTrue(session.holdDepositPending());
		session.inventoryChanged(0, 0, 0, Collections.emptySet(), tick);
		ticks(1);
		assertEquals("joining existing stacks uses no slot", 200, session.monitor().getUsed());
		// No slot changed hands, so the click is followed for its usual window and then let go.
		ticks(AfkSession.HOLD_ACTION_TICKS);
		assertFalse(session.holdDepositPending());
		assertEquals(200, session.monitor().getUsed());
	}
}
