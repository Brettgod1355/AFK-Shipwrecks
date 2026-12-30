/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

/**
 * When a full or nearly full hold is worth an alert. A full hold stops crewmates on hooks at once, but someone salvaging
 * alone fills their inventory, not the hold, so it only gets in their way once the inventory is full too.
 */
public enum FullHoldWhen
{
	ALWAYS("Always"),
	CREW_ON_HOOK("Crew on a hook"),
	INVENTORY_FULL("Inventory full"),
	CREW_OR_INVENTORY("Crew or inventory");

	private final String label;

	FullHoldWhen(String label)
	{
		this.label = label;
	}

	/** Whether the hold alerts may go out now, with this many crewmates on hooks and the inventory full or not. */
	public boolean matters(int crewOnHooks, boolean inventoryFull)
	{
		switch (this)
		{
			case CREW_ON_HOOK:
				return crewOnHooks > 0;
			case INVENTORY_FULL:
				return inventoryFull;
			case CREW_OR_INVENTORY:
				return crewOnHooks > 0 || inventoryFull;
			default:
				return true;
		}
	}

	@Override
	public String toString()
	{
		return label;
	}
}
