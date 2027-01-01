/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2026, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.MessageNode;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ChatLinesTest
{
	/** A message node that only remembers its value. */
	private static MessageNode node(AtomicReference<String> value)
	{
		return node(value, new AtomicReference<>(1));
	}

	private static MessageNode node(AtomicReference<String> value, AtomicReference<Integer> id)
	{
		return (MessageNode) Proxy.newProxyInstance(MessageNode.class.getClassLoader(), new Class<?>[]{MessageNode.class},
			(proxy, method, args) ->
			{
				if (method.getName().equals("setValue"))
				{
					value.set((String) args[0]);
				}
				return method.getName().equals("getId") ? id.get() : method.getName().equals("getValue") ? value.get() : null;
			});
	}

	@Test
	public void darkRedOnTheParchmentAndYellowOnTheTransparentChatbox()
	{
		assertEquals("<col=7f0000>Hi</col>", ChatLines.format("Hi", false));
		assertEquals("<col=ffff00>Hi</col>", ChatLines.format("Hi", true));
	}

	@Test
	public void theColorIsSaidAgainOnEveryLine()
	{
		assertEquals("<col=7f0000>New:<br><col=7f0000>* A note</col>", ChatLines.format("New:<br>* A note", false));
		assertEquals("<col=ffff00>New:<br><col=ffff00>* A note</col>", ChatLines.format("New:<br>* A note", true));
	}

	@Test
	public void switchingTransparencyRecolorsTheLinesAlreadyShown()
	{
		ChatLines lines = new ChatLines();
		AtomicReference<String> value = new AtomicReference<>(ChatLines.format("Auto route", false));
		lines.remember(node(value), "Auto route");

		lines.recolor(true);
		assertEquals(ChatLines.format("Auto route", true), value.get());
		lines.recolor(false);
		assertEquals(ChatLines.format("Auto route", false), value.get());
	}

	@Test
	public void aMessageTheGameHasReusedIsLeftAlone()
	{
		ChatLines lines = new ChatLines();
		AtomicReference<String> value = new AtomicReference<>();
		AtomicReference<Integer> id = new AtomicReference<>(7);
		lines.remember(node(value, id), "Auto route");
		id.set(150);
		value.set("You catch a shark.");
		lines.recolor(true);
		assertEquals("You catch a shark.", value.get());
	}

	@Test
	public void onlyTheRecentLinesAreKept()
	{
		ChatLines lines = new ChatLines();
		lines.remember(null, "lost");
		assertEquals(0, lines.size());
		AtomicReference<String> first = new AtomicReference<>("first");
		lines.remember(node(first), "first");
		for (int i = 0; i < ChatLines.KEPT; i++)
		{
			lines.remember(node(new AtomicReference<>()), "line " + i);
		}
		assertEquals(ChatLines.KEPT, lines.size());
		lines.recolor(true);
		// The oldest line has been dropped, so it is left as it was.
		assertEquals("first", first.get());
	}
}
