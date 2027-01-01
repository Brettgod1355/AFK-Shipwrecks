/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2027, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class HiddenCrewOrdersTest
{
	/** The game numbers its chat messages from the start again at a login, so an old id is someone else's line. */
	@Test
	public void areForgottenWhenTheMessagesStartOver()
	{
		for (GameState state : new GameState[]{GameState.HOPPING, GameState.CONNECTION_LOST, GameState.LOGIN_SCREEN})
		{
			AfkSalvagingPlugin plugin = new AfkSalvagingPlugin();
			plugin.hiddenCrewOrders.add(57);
			GameStateChanged event = new GameStateChanged();
			event.setGameState(state);
			plugin.onGameStateChanged(event);
			assertTrue(state.name(), plugin.hiddenCrewOrders.isEmpty());
		}
	}
}
