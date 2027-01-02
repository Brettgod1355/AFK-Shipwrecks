/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.util.Arrays;
import java.util.Collection;

/**
 * The chat message said once after the Plugin Hub updates the plugin: a title, then a line for each note. The Hub swaps the jar and
 * restarts the plugin in place, and the plugin also restarts with the client, so the only way to
 * tell an update from a restart is to remember the last version seen.
 * <p>
 * Bump {@link #VERSION} and rewrite {@link #NOTES} with every release; a test keeps the version in
 * step with the build.
 */
public final class WhatsNew
{
	/** The version being run. Must match {@code version} in build.gradle and runelite-plugin.properties. */
	public static final String VERSION = "2.6.1";

	/**
	 * What this version brings, a short sentence each, no links. The message may fill the chatbox's eight lines: the
	 * title and up to {@link #MAX_NOTES}, none long enough to wrap (owner, 2027-01-01; the same in all of the owner's
	 * plugins, after GOTR Autopilot). Leave it empty for a release not worth a word and nothing is said.
	 */
	static final String[] NOTES = {
		"New: choose when a full cargo hold alerts you.",
		"Salvaging alone? It can wait until your inventory is full.",
		"Find it in the settings: Full hold, then Alert when.",
	};
	/**
	 * The versions that already said {@link #NOTES}: a player coming from one hears nothing. 2.6.1 is a small fix with no
	 * message of its own (owner, 2027-01-01), and a player who skipped 2.6 still hears what it brought. Empty it with new notes.
	 */
	static final String[] NOTES_SAID_IN = {"2.6"};
	static final int MAX_NOTES = 7;
	/** The longest line that fits the chatbox without wrapping, with its "* ". */
	static final int MAX_LINE = 60;

	/**
	 * What the rename to AFK Shipwrecks brought, said to a Cargo Hold Alert 1.0 player whatever version
	 * they land on, since {@link #NOTES} only covers the latest step (2.0's note, kept for them in 2.1).
	 */
	static final String[] RENAME_NOTES = {
		"Hook and crew reminders, and wreck timers.",
		"Loot sorting, with boxes on your inventory.",
		"A sidebar of salvaging spots, with routes and docks.",
	};

	private WhatsNew()
	{
	}

	/**
	 * Whether Cargo Hold Alert 1.0 was really used here: some character has a remembered cargo
	 * count, which only the plugin itself ever writes. Plugin-wide settings prove nothing, since
	 * RuneLite stores every default before the plugin starts.
	 *
	 * @param rememberedCountsPerCharacter for each character RuneLite knows, its remembered-count keys
	 */
	public static boolean usedBefore(Collection<? extends Collection<String>> rememberedCountsPerCharacter)
	{
		for (Collection<String> counts : rememberedCountsPerCharacter)
		{
			if (counts != null && !counts.isEmpty())
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * The message to say, its lines split by {@link ChatLines#BREAK}, or null when nothing changed.
	 *
	 * @param lastVersion     the version the plugin last ran as, or null when none was remembered
	 * @param installedBefore whether Cargo Hold Alert 1.0 was used here (see {@link #usedBefore}),
	 *                        which tells a fresh install (say nothing) from an update from a version
	 *                        too old to remember itself
	 */
	public static String message(String lastVersion, boolean installedBefore)
	{
		if (VERSION.equals(lastVersion))
		{
			return null;
		}
		if (lastVersion == null || lastVersion.isEmpty())
		{
			return installedBefore
				? lines("Cargo Hold Alert is now AFK Shipwrecks " + VERSION + ":", RENAME_NOTES)
				: null;
		}
		boolean heard = Arrays.asList(NOTES_SAID_IN).contains(lastVersion);
		return NOTES.length == 0 || heard ? null : lines("AFK Shipwrecks updated to " + VERSION + ":", NOTES);
	}

	private static String lines(String title, String[] notes)
	{
		StringBuilder message = new StringBuilder(title);
		for (String note : notes)
		{
			message.append(ChatLines.BREAK).append("* ").append(note);
		}
		return message.toString();
	}
}
