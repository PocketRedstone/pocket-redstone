/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.keyboard;

import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.font.ActiveArea;
import net.minecraft.client.gui.font.EmptyArea;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/// Finds every clickable piece of text in the chat and where it sits on screen, so a controller
/// can step from link to link instead of pointing at one with a cursor.
///
/// It reads the chat the same way a mouse click does, through
/// {@link ChatComponent#captureClickableText}, so positions match what is drawn, including
/// the chat being moved up above the on-screen keyboard.
public final class ChatLinkFinder implements ActiveTextCollector {
	/// One link: its style (which holds the click and hover) and its box in screen coordinates.
	public record Link(Style style, int left, int top, int right, int bottom) {
		public int centreX() {
			return (this.left + this.right) / 2;
		}

		public int centreY() {
			return (this.top + this.bottom) / 2;
		}
	}

	private static final Parameters INITIAL = new Parameters(new Matrix3x2f());

	private final Font font;
	private Parameters defaultParameters = INITIAL;
	private final List<Link> links = new ArrayList<>();

	private ChatLinkFinder(Font font) {
		this.font = font;
	}

	/// The links on screen, newest first: bottom line first, and left to right within a line.
	public static List<Link> find(ChatComponent chat, Font font, int screenHeight, int ticks, ChatComponent.DisplayMode mode) {
		ChatLinkFinder finder = new ChatLinkFinder(font);
		chat.captureClickableText(finder, screenHeight, ticks, mode);
		finder.links.sort(Comparator.comparingInt(Link::bottom).reversed().thenComparingInt(Link::left));
		return List.copyOf(finder.links);
	}

	@Override
	public Parameters defaultParameters() {
		return this.defaultParameters;
	}

	@Override
	public void defaultParameters(Parameters newParameters) {
		this.defaultParameters = newParameters;
	}

	@Override
	public void accept(TextAlignment alignment, int anchorX, int y, Parameters parameters, FormattedCharSequence text) {
		int leftX = alignment.calculateLeft(anchorX, this.font, text);
		GuiTextRenderState state = new GuiTextRenderState(
				this.font, text, parameters.pose(), leftX, y, ARGB.white(parameters.opacity()), 0, true, true, parameters.scissor()
		);
		Matrix3x2fc pose = parameters.pose();

		// Glyphs next to each other with the same click make one link.
		var run = new Object() {
			@Nullable Style style;
			float left, top, right, bottom;

			void add(ActiveArea area) {
				Style areaStyle = area.style();
				if (areaStyle.getClickEvent() == null) {
					this.flush();
					return;
				}
				if (this.style != null && this.style.equals(areaStyle) && area.activeLeft() <= this.right + 1) {
					this.right = Math.max(this.right, area.activeRight());
					this.top = Math.min(this.top, area.activeTop());
					this.bottom = Math.max(this.bottom, area.activeBottom());
					return;
				}
				this.flush();
				this.style = areaStyle;
				this.left = area.activeLeft();
				this.top = area.activeTop();
				this.right = area.activeRight();
				this.bottom = area.activeBottom();
			}

			void flush() {
				if (this.style != null && this.right > this.left) {
					Vector2f topLeft = pose.transformPosition(this.left, this.top, new Vector2f());
					Vector2f bottomRight = pose.transformPosition(this.right, this.bottom, new Vector2f());
					ChatLinkFinder.this.links.add(new Link(
							this.style,
							(int) Math.floor(Math.min(topLeft.x, bottomRight.x)),
							(int) Math.floor(Math.min(topLeft.y, bottomRight.y)),
							(int) Math.ceil(Math.max(topLeft.x, bottomRight.x)),
							(int) Math.ceil(Math.max(topLeft.y, bottomRight.y))
					));
				}
				this.style = null;
			}
		};

		state.ensurePrepared().visit(new Font.GlyphVisitor() {
			@Override
			public void acceptGlyph(TextRenderable.Styled glyph) {
				run.add(glyph);
			}

			@Override
			public void acceptEmptyArea(EmptyArea empty) {
				run.add(empty);
			}
		});
		run.flush();
	}

	@Override
	public void acceptScrolling(Component message, int centerX, int left, int right, int top, int bottom, Parameters parameters) {
		int lineWidth = this.font.width(message);
		this.defaultScrollingHelper(message, centerX, left, right, top, bottom, lineWidth, 9, parameters);
	}
}
