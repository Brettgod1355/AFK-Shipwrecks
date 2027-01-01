/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2027, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.swing.JLabel;
import net.runelite.client.ui.FontManager;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SymbolPictureTest
{
	/** Draws the stars and the timer text to build/symbols.png, which the Windows workflow keeps to look at. */
	@Test
	public void picture() throws IOException
	{
		BufferedImage image = new BufferedImage(640, 220, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = image.createGraphics();
		JLabel label = new JLabel();
		label.setForeground(Color.YELLOW);
		new StarIcon(true).paintIcon(label, graphics, 0, 0);
		new StarIcon(false).paintIcon(label, graphics, 16, 0);
		assertEquals(Color.YELLOW.getRGB(), image.getRGB(5, 5));
		assertEquals(Color.BLACK.getRGB(), image.getRGB(21, 5));

		for (double scale : new double[]{1.25, 1.5, 1.75, 4})
		{
			graphics.translate(0, 20);
			Graphics2D row = (Graphics2D) graphics.create();
			row.scale(scale, scale);
			new StarIcon(true).paintIcon(label, row, 0, 0);
			new StarIcon(false).paintIcon(label, row, 16, 0);
			int x = 36;
			for (Font font : new Font[]{FontManager.getRunescapeFont(), FontManager.getRunescapeSmallFont(), FontManager.getRunescapeBoldFont()})
			{
				row.setFont(font);
				row.drawString("< 0:52", x, 11);
				x += 40;
			}
			row.dispose();
			graphics.translate(0, 8);
		}
		graphics.drawString(System.getProperty("os.name"), 0, 80);
		graphics.dispose();
		ImageIO.write(image, "png", new File("build/symbols.png"));
	}
}
