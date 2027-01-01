/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2027, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.awt.Font;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.client.ui.FontManager;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class FontGlyphsTest
{
	private static final Pattern TEXT = Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"");

	/** Windows borrows a missing character from another font; a Mac draws a broken box (owner, 2027-01-01). */
	@Test
	public void everyCharacterIsInTheRuneScapeFonts() throws IOException
	{
		Font[] fonts = {FontManager.getRunescapeFont(), FontManager.getRunescapeSmallFont(), FontManager.getRunescapeBoldFont()};
		List<Path> sources;
		try (Stream<Path> files = Files.walk(Paths.get("src/main/java")))
		{
			sources = files.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList());
		}
		for (Path source : sources)
		{
			Matcher text = TEXT.matcher(new String(Files.readAllBytes(source), StandardCharsets.UTF_8));
			while (text.find())
			{
				for (Font font : fonts)
				{
					assertTrue(source.getFileName() + ": " + text.group(), font.canDisplayUpTo(text.group()) == -1);
				}
			}
		}
	}
}
