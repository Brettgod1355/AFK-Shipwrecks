/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import com.afksalvaging.CargoHoldMonitor.Level;
import net.runelite.api.Item;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CargoHoldMonitorTest
{
	private static final long NO_REPEAT = 0;

	private final CargoHoldMonitor monitor = new CargoHoldMonitor();

	@Test
	public void countsOnlyOccupiedSlots()
	{
		Item[] items = {new Item(995, 1), new Item(-1, 0), null, new Item(1511, 0), new Item(1513, 5)};
		assertEquals(2, CargoHoldMonitor.countUsed(items));
		assertEquals(0, CargoHoldMonitor.countUsed(null));
		assertEquals(0, CargoHoldMonitor.countUsed(new Item[0]));
	}

	@Test
	public void alertsOnceWhenTheHoldFills()
	{
		monitor.setCapacity(40);
		monitor.setUsed(39);
		assertNull(monitor.poll(0, 0, NO_REPEAT));

		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(1, 0, NO_REPEAT));
		assertNull(monitor.poll(2, 0, NO_REPEAT));
		assertNull(monitor.poll(60_000, 0, NO_REPEAT));
	}

	@Test
	public void reArmsOnceSpaceIsMade()
	{
		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(0, 0, NO_REPEAT));

		monitor.setUsed(12);
		assertNull(monitor.poll(1, 0, NO_REPEAT));
		assertEquals(Level.OK, monitor.level(0));

		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(2, 0, NO_REPEAT));
	}

	@Test
	public void warnsEarlyThenEscalatesToFull()
	{
		int warnAt = 3;
		monitor.setCapacity(40);
		monitor.setUsed(36);
		assertNull(monitor.poll(0, warnAt, NO_REPEAT));

		monitor.setUsed(37);
		assertEquals(Level.NEARLY_FULL, monitor.poll(1, warnAt, NO_REPEAT));
		monitor.setUsed(38);
		assertNull(monitor.poll(2, warnAt, NO_REPEAT));

		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(3, warnAt, NO_REPEAT));
		assertNull(monitor.poll(4, warnAt, NO_REPEAT));
	}

	@Test
	public void takingOneItemOutDoesNotReAlertUntilFullAgain()
	{
		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(0, 3, NO_REPEAT));

		monitor.setUsed(39);
		assertNull(monitor.poll(1, 3, NO_REPEAT));
		assertEquals(Level.NEARLY_FULL, monitor.level(3));

		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(2, 3, NO_REPEAT));
	}

	@Test
	public void repeatsWhileItStaysFull()
	{
		long every = 10_000;
		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(0, 0, every));
		assertNull(monitor.poll(5_000, 0, every));
		assertEquals(Level.FULL, monitor.poll(10_000, 0, every));
		assertNull(monitor.poll(15_000, 0, every));
		assertEquals(Level.FULL, monitor.poll(20_000, 0, every));
	}

	@Test
	public void repeatsWaitWhilePausedAndRestartTheirClock()
	{
		long every = 10_000;
		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(0, 0, every, false));
		// Under way for 25 s: no repeats at all.
		assertNull(monitor.poll(10_000, 0, every, true));
		assertNull(monitor.poll(25_000, 0, every, true));
		// Stopped: the next repeat is a whole interval after the last paused poll, not at once.
		assertNull(monitor.poll(26_000, 0, every, false));
		assertEquals(Level.FULL, monitor.poll(35_000, 0, every, false));
	}

	@Test
	public void aRiseInLevelStillAlertsWhilePaused()
	{
		monitor.setCapacity(40);
		monitor.setUsed(37);
		assertEquals(Level.NEARLY_FULL, monitor.poll(0, 3, 10_000, true));
		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(600, 3, 10_000, true));
	}

	@Test
	public void gameMessageCountsAsFullUntilTheNextCount()
	{
		monitor.markFullByGame();
		assertTrue(monitor.isReportedFullByGame());
		assertEquals(Level.FULL, monitor.level(0));
		assertEquals(Level.FULL, monitor.poll(0, 0, NO_REPEAT));
		assertNull(monitor.poll(1, 0, NO_REPEAT));

		monitor.setCapacity(40);
		monitor.setUsed(10);
		assertFalse(monitor.isReportedFullByGame());
		assertEquals(Level.OK, monitor.level(0));
	}

	@Test
	public void gameMessageCanBeForgotten()
	{
		monitor.markFullByGame();
		monitor.clearFullByGame();
		assertEquals(Level.OK, monitor.level(0));
	}

	@Test
	public void nothingFiresWithoutBothNumbers()
	{
		monitor.setUsed(240);
		assertFalse(monitor.hasCount());
		assertNull(monitor.poll(0, 0, NO_REPEAT));
		assertEquals(CargoHoldCapacity.UNKNOWN, monitor.remaining());

		monitor.reset();
		monitor.setCapacity(40);
		assertFalse(monitor.hasCount());
		assertNull(monitor.poll(1, 0, NO_REPEAT));
	}

	@Test
	public void capacityNeverShowsLessThanTheCount()
	{
		monitor.setCapacity(40);
		monitor.setUsed(45);
		assertEquals(45, monitor.getCapacity());
		assertEquals(0, monitor.remaining());
		assertEquals(Level.FULL, monitor.level(0));
	}

	@Test
	public void estimatesBetweenContainerUpdates()
	{
		monitor.setCapacity(160);
		monitor.setUsed(154);
		assertFalse(monitor.isEstimate());

		assertTrue(monitor.adjust(1));
		assertTrue(monitor.adjust(1));
		assertEquals(156, monitor.getUsed());
		assertTrue(monitor.isEstimate());

		assertTrue(monitor.adjust(-2));
		assertEquals(154, monitor.getUsed());

		monitor.setUsed(158);
		assertEquals(158, monitor.getUsed());
		assertFalse(monitor.isEstimate());
	}

	@Test
	public void estimateStaysWithinTheHold()
	{
		monitor.setCapacity(40);
		monitor.setUsed(39);
		monitor.adjust(5);
		assertEquals(40, monitor.getUsed());
		assertEquals(Level.FULL, monitor.level(0));

		monitor.adjust(-100);
		assertEquals(0, monitor.getUsed());
		assertEquals(Level.OK, monitor.level(0));
	}

	@Test
	public void estimateWithoutCapacityIsCappedAtTheLargestHold()
	{
		monitor.setUsed(239);
		monitor.adjust(5);
		assertEquals(CargoHoldCapacity.MAX_SLOTS, monitor.getUsed());
	}

	@Test
	public void cannotEstimateWithoutAStartingCount()
	{
		assertFalse(monitor.adjust(1));
		assertEquals(CargoHoldCapacity.UNKNOWN, monitor.getUsed());

		monitor.setEstimatedUsed(12);
		assertEquals(12, monitor.getUsed());
		assertTrue(monitor.isEstimate());
		assertTrue(monitor.adjust(1));
		assertEquals(13, monitor.getUsed());
	}

	@Test
	public void fullMessageFillsTheCounterUntilTheNextRealCount()
	{
		monitor.setCapacity(40);
		monitor.setUsed(37);
		monitor.markFullByGame();
		assertEquals(40, monitor.getUsed());
		assertTrue(monitor.isEstimate());
		assertEquals(Level.FULL, monitor.poll(0, 0, NO_REPEAT));

		monitor.setUsed(38);
		assertFalse(monitor.isEstimate());
		assertFalse(monitor.isReportedFullByGame());
		assertEquals(Level.OK, monitor.level(0));
	}

	@Test
	public void newSalvageAfterAFullMessageMeansTheHoldHadRoom()
	{
		monitor.setCapacity(40);
		monitor.setUsed(40);
		monitor.markFullByGame();
		monitor.adjust(-3);
		assertFalse(monitor.isReportedFullByGame());
		assertEquals(37, monitor.getUsed());
		assertEquals(Level.OK, monitor.level(0));
	}

	@Test
	public void resetForgetsEverything()
	{
		monitor.setCapacity(40);
		monitor.setUsed(40);
		monitor.markFullByGame();
		assertEquals(Level.FULL, monitor.poll(0, 0, NO_REPEAT));

		monitor.reset();
		assertEquals(CargoHoldCapacity.UNKNOWN, monitor.getUsed());
		assertEquals(CargoHoldCapacity.UNKNOWN, monitor.getCapacity());
		assertFalse(monitor.isReportedFullByGame());
		assertEquals(Level.OK, monitor.level(0));

		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertEquals(Level.FULL, monitor.poll(1, 0, NO_REPEAT));
	}

	@Test
	public void crewSalvageWhileTheTallySaysFullPullsTheTallyBack()
	{
		monitor.setCapacity(40);
		monitor.setUsed(38);
		monitor.adjust(1);
		monitor.adjust(1);
		assertTrue(monitor.isFullByEstimate());
		assertFalse(monitor.isConfirmedFull());
		assertEquals(Level.FULL, monitor.poll(0, 0, NO_REPEAT));

		// One event could be a race with the count; two mean the tally was high.
		assertFalse(monitor.crewSalvagedWhileFull());
		assertTrue(monitor.isFullByEstimate());
		assertFalse(monitor.isDriftKnown());
		assertTrue(monitor.crewSalvagedWhileFull());
		assertEquals(39, monitor.getUsed());
		assertTrue(monitor.isEstimate());
		assertTrue(monitor.isDriftKnown());
		assertFalse(monitor.isFullByEstimate());
		assertNull(monitor.poll(1, 0, NO_REPEAT));
		assertEquals(Level.OK, monitor.level(0));

		// Until a real count arrives the tally may not claim full again by itself.
		monitor.adjust(2);
		assertEquals(39, monitor.getUsed());
		assertNull(monitor.poll(2, 0, NO_REPEAT));
		monitor.adjust(-3);
		assertEquals(36, monitor.getUsed());
		assertTrue(monitor.isDriftKnown());

		// A real count, or the game's own word, settles it.
		monitor.setUsed(40);
		assertFalse(monitor.isDriftKnown());
		assertEquals(Level.FULL, monitor.poll(3, 0, NO_REPEAT));
		monitor.setEstimatedUsed(38);
		monitor.adjust(2);
		assertTrue(monitor.crewSalvagedWhileFull() || monitor.crewSalvagedWhileFull());
		assertTrue(monitor.isDriftKnown());
		monitor.markFullByGame();
		assertFalse(monitor.isDriftKnown());
		assertTrue(monitor.isConfirmedFull());
	}

	@Test
	public void cargoMovingClearsTheGamesFullMessageUnlessStillAtCapacity()
	{
		monitor.setCapacity(40);
		monitor.setUsed(39);
		monitor.markFullByGame();
		assertEquals(40, monitor.getUsed());
		// Another piece arriving after the message changes nothing.
		monitor.adjust(1);
		assertTrue(monitor.isReportedFullByGame());
		assertEquals(40, monitor.getUsed());
		// Cargo leaving does.
		monitor.adjust(-1);
		assertFalse(monitor.isReportedFullByGame());
		assertEquals(39, monitor.getUsed());
	}

	@Test
	public void aRealCountOrTheGameMakesFullConfirmed()
	{
		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertTrue(monitor.isConfirmedFull());
		assertFalse(monitor.isFullByEstimate());
		assertFalse(monitor.crewSalvagedWhileFull());
		assertEquals(40, monitor.getUsed());

		monitor.setUsed(30);
		monitor.markFullByGame();
		assertTrue(monitor.isConfirmedFull());
		assertFalse(monitor.crewSalvagedWhileFull());

		monitor.setEstimatedUsed(40);
		assertTrue(monitor.isFullByEstimate());
		monitor.adjust(-1);
		assertFalse(monitor.isFullByEstimate());
		assertFalse(monitor.isConfirmedFull());
	}

	@Test
	public void heldAlertsGoOutTheMomentTheyMatter()
	{
		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertNull("held: nothing goes out", monitor.poll(0, 0, 10_000, false, true));
		assertNull("held: no repeats either", monitor.poll(20_000, 0, 10_000, false, true));
		assertEquals("matters now: the alert goes out at once", Level.FULL, monitor.poll(20_001, 0, 10_000, false, false));
		assertNull(monitor.poll(25_000, 0, 10_000, false, false));
		assertEquals("then repeats as set", Level.FULL, monitor.poll(30_001, 0, 10_000, false, false));
	}

	@Test
	public void eachTimeItStartsToMatterItAlertsAgain()
	{
		monitor.setCapacity(40);
		monitor.setUsed(40);
		assertEquals("inventory filled", Level.FULL, monitor.poll(0, 0, NO_REPEAT, false, false));
		assertNull("no repeat while it still matters", monitor.poll(1, 0, NO_REPEAT, false, false));
		assertNull("inventory emptied: held", monitor.poll(2, 0, NO_REPEAT, false, true));
		assertEquals("inventory full again, hold still full", Level.FULL, monitor.poll(3, 0, NO_REPEAT, false, false));
	}

	@Test
	public void theEarlyWarningIsHeldTheSameWay()
	{
		monitor.setCapacity(40);
		monitor.setUsed(36);
		assertNull(monitor.poll(0, 5, NO_REPEAT, false, true));
		assertEquals(Level.NEARLY_FULL, monitor.poll(1, 5, NO_REPEAT, false, false));
		monitor.setUsed(40);
		assertNull("filling while held says nothing", monitor.poll(2, 5, NO_REPEAT, false, true));
		assertEquals(Level.FULL, monitor.poll(3, 5, NO_REPEAT, false, false));
	}

	@Test
	public void whenAFullHoldMatters()
	{
		assertTrue(FullHoldWhen.ALWAYS.matters(0, false));
		assertFalse("alone, inventory not full", FullHoldWhen.CREW_OR_INVENTORY.matters(0, false));
		assertTrue("crew on a hook", FullHoldWhen.CREW_OR_INVENTORY.matters(1, false));
		assertTrue("alone, inventory full", FullHoldWhen.CREW_OR_INVENTORY.matters(0, true));
		assertFalse("crew on a hook, inventory not full", FullHoldWhen.INVENTORY_FULL.matters(2, false));
		assertTrue(FullHoldWhen.INVENTORY_FULL.matters(0, true));
		assertTrue(FullHoldWhen.INVENTORY_FULL.matters(2, true));
	}
}
