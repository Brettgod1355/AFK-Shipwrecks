/*
 * SPDX-License-Identifier: BSD-2-Clause
 * Copyright (c) 2027, Brettgod1355 <github.com/Brettgod1355>
 * See LICENSE for redistribution conditions and disclaimer.
 */
package com.afksalvaging;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import javax.swing.Icon;

/**
 * The favorite star, filled or hollow, in its component's text color. Drawn, since the RuneScape fonts have no star and
 * a Mac shows a broken box for it (owner, 2027-01-01).
 */
final class StarIcon implements Icon
{
	private static final int SIZE = 11;

	private final boolean filled;

	StarIcon(boolean filled)
	{
		this.filled = filled;
	}

	@Override
	public void paintIcon(Component c, Graphics g, int x, int y)
	{
		Path2D star = new Path2D.Double();
		for (int i = 0; i < 10; i++)
		{
			double radius = i % 2 == 0 ? SIZE / 2.0 : SIZE / 5.0;
			double angle = Math.PI * i / 5 - Math.PI / 2;
			double px = x + SIZE / 2.0 + radius * Math.cos(angle);
			double py = y + SIZE / 2.0 + radius * Math.sin(angle);
			if (i == 0)
			{
				star.moveTo(px, py);
			}
			else
			{
				star.lineTo(px, py);
			}
		}
		star.closePath();

		Graphics2D graphics = (Graphics2D) g.create();
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setColor(c.getForeground());
		if (filled)
		{
			graphics.fill(star);
		}
		graphics.draw(star);
		graphics.dispose();
	}

	@Override
	public int getIconWidth()
	{
		return SIZE;
	}

	@Override
	public int getIconHeight()
	{
		return SIZE;
	}
}
