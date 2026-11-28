/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.util.HashSet;
import java.util.function.Function;
import java.util.Set;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MooringTest
{
	@Test
	public void everyDockOnTheMapIsListedOnce()
	{
		// RuneLite's World Map plugin draws 61 mooring icons (1.13.1). The bank boat is gone since 2.5.1: it banks
		// the player's items, never the hold (issue #23).
		assertEquals(61, Mooring.values().length);
		Set<String> names = new HashSet<>();
		Set<WorldPoint> points = new HashSet<>();
		for (Mooring dock : Mooring.values())
		{
			assertTrue(dock.name(), names.add(dock.getDisplayName()));
			assertTrue(dock.name(), points.add(dock.getPoint()));
		}
	}

	@Test
	public void theNearestDockIsByTheLongerAxis()
	{
		// Just off Port Sarim's dock: 10 east, 3 north.
		assertEquals(Mooring.PORT_SARIM, Mooring.nearest(new WorldPoint(3060, 3195, 0)));
		assertEquals(10, Mooring.PORT_SARIM.tilesFrom(new WorldPoint(3060, 3195, 0)));
		// Out at the Unkah Barracuda spot, the ruins are the nearest dock.
		assertEquals(Mooring.RUINS_OF_UNKAH, Mooring.nearest(SalvagingSpot.BARRACUDA_UNKAH.getPoint()));
		assertNull(Mooring.nearest((WorldPoint) null));
	}

	@Test
	public void everyDockHasALevelAndTheQuestedOnesNameTheirQuest()
	{
		for (Mooring dock : Mooring.values())
		{
			assertTrue(dock.name(), dock.getSailingLevel() >= 1 && dock.getSailingLevel() <= 99);
			assertTrue(dock.name(), dock.requirementText().startsWith("level " + dock.getSailingLevel() + " Sailing"));
		}
		assertEquals(1, Mooring.PORT_SARIM.getSailingLevel());
		assertEquals(Quest.SONG_OF_THE_ELVES, Mooring.PRIFDDINAS.getQuest());
		assertEquals("level 70 Sailing, Song of the Elves", Mooring.PRIFDDINAS.requirementText());
		assertEquals("level 45 Sailing, Troubled Tortugans started", Mooring.THE_SUMMER_SHORE.requirementText());
		assertEquals("level 62 Sailing, Fallen From Grace started, raft or skiff only", Mooring.WYRMSCRAIG_CAVERN.requirementText());
		assertEquals("level 5 Sailing, must have visited Kourend", Mooring.LANDS_END.requirementText());
	}

	@Test
	public void usableMeansTheUnboostedLevelAndTheQuestState()
	{
		Function<Quest, QuestState> nothingDone = quest -> QuestState.NOT_STARTED;
		Function<Quest, QuestState> allStarted = quest -> QuestState.IN_PROGRESS;
		Function<Quest, QuestState> allDone = quest -> QuestState.FINISHED;
		assertTrue(Mooring.PORT_SARIM.usable(1, nothingDone));
		assertFalse("level 70 needed", Mooring.PRIFDDINAS.usable(69, allDone));
		assertFalse("quest must be finished", Mooring.PRIFDDINAS.usable(70, allStarted));
		assertTrue(Mooring.PRIFDDINAS.usable(70, allDone));
		assertFalse(Mooring.THE_SUMMER_SHORE.usable(45, nothingDone));
		assertTrue("partial completion: started is enough", Mooring.THE_SUMMER_SHORE.usable(45, allStarted));
		// A condition the client cannot see is taken as met.
		assertTrue(Mooring.LANDS_END.usable(5, nothingDone));
	}

	@Test
	public void theNearestUsableDockSkipsWhatThePlayerCannotUse()
	{
		WorldPoint nearPrifddinas = new WorldPoint(2160, 3330, 0);
		Function<Quest, QuestState> nothingDone = quest -> QuestState.NOT_STARTED;
		assertEquals(Mooring.PRIFDDINAS, Mooring.nearest(nearPrifddinas));
		Mooring usable = Mooring.nearestUsable(nearPrifddinas, 99, nothingDone);
		assertTrue(usable != Mooring.PRIFDDINAS);
		assertTrue(usable.usable(99, nothingDone));
		assertNull("nothing at level 0", Mooring.nearestUsable(nearPrifddinas, 0, nothingDone));
		assertNull(Mooring.nearestUsable((WorldPoint) null, 99, nothingDone));
	}

	@Test
	public void thePlaneDoesNotCount()
	{
		assertEquals(0, Mooring.PORT_SARIM.tilesFrom(new WorldPoint(3050, 3192, 1)));
	}

	@Test
	public void portsAreTheDocksWhereTheCrewBankTheHold()
	{
		int ports = 0;
		for (Mooring mooring : Mooring.values())
		{
			if (mooring.banksCargo())
			{
				ports++;
			}
		}
		assertEquals("the wiki's Bank deposit box column, 2026-10-03", 21, ports);
		assertTrue(Mooring.PORT_SARIM.banksCargo());
		assertTrue(Mooring.ETCETERIA.banksCargo());
		assertTrue("an island with a bank is still not a port", !Mooring.RELLEKKA.banksCargo());
		assertTrue(!Mooring.WYRMSCRAIG_CAVERN.banksCargo());
		// Issue #23: beside the bank boat in the Barracuda Belt, the hold's nearest banking dock is Deepfin Point (the
		// player's answer), not the bank boat, which banks only the player's own items.
		WorldPoint besideBankBoat = new WorldPoint(2250, 2537, 0);
		Mooring port = null;
		int best = Integer.MAX_VALUE;
		for (Mooring mooring : Mooring.values())
		{
			if (mooring.banksCargo() && mooring.tilesFrom(besideBankBoat) < best)
			{
				port = mooring;
				best = mooring.tilesFrom(besideBankBoat);
			}
		}
		assertEquals(Mooring.DEEPFIN_POINT, port);
	}
}
