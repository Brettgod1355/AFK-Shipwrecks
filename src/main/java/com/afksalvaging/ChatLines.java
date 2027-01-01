/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.util.ArrayDeque;
import java.util.Deque;
import net.runelite.api.MessageNode;

/**
 * The plugin's own chat lines, in a color that suits the chatbox: dark red on the parchment, yellow on
 * the transparent chatbox (owner, 2026-12-27, in place of two blues). The recent lines are
 * kept so they can be re-colored when the player switches transparency or between fixed and
 * resizable.
 */
final class ChatLines
{
	/** How many recent lines are re-colored: as many as the game itself keeps of one type. */
	static final int KEPT = 100;

	/** Starts a new line within one chat message. */
	static final String BREAK = "<br>";

	private final Deque<Line> lines = new ArrayDeque<>();

	/** The text in the chatbox's color, said again after every line break, where the game drops it. */
	static String format(String text, boolean transparent)
	{
		String color = "<col=" + (transparent ? Palette.CHAT_TIP_TRANSPARENT : Palette.CHAT_TIP) + ">";
		return color + text.replace(BREAK, BREAK + color) + "</col>";
	}

	void remember(MessageNode node, String text)
	{
		if (node == null)
		{
			return;
		}
		lines.addLast(new Line(node, text));
		while (lines.size() > KEPT)
		{
			lines.removeFirst();
		}
	}

	void recolor(boolean transparent)
	{
		for (Line line : lines)
		{
			// The game reuses a message after 100 more of its type: by then it is someone else's, under a new id.
			if (line.node.getId() == line.id)
			{
				line.node.setValue(format(line.text, transparent));
			}
		}
	}

	int size()
	{
		return lines.size();
	}

	void clear()
	{
		lines.clear();
	}

	private static final class Line
	{
		final MessageNode node;
		final int id;
		final String text;

		Line(MessageNode node, String text)
		{
			this.node = node;
			this.id = node.getId();
			this.text = text;
		}
	}
}
