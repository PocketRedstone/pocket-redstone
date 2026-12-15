/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.screenop.behaviours.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.isxander.controlify.api.controller.Controller;
import dev.isxander.controlify.api.screenop.*;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.screenop.ScreenContextImpl;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import dev.isxander.controlify.api.action.ActionAccessor;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.input.KeyEvent;

import java.util.List;

/// Navigation and activation through the focused element path.
public final class FocusInputBehaviour implements ScreenBehaviour {
	private final ScreenContextImpl<?> context;

	public FocusInputBehaviour(ScreenContextImpl<?> context) {
		this.context = context;
	}

	@Override
	public void handleNavigation(Controller controller, Runnable next) {
		if (context.screen().getFocused() == null) {
			context.setInitialFocus();
		}
		for (ScreenDirection direction : List.of(ScreenDirection.RIGHT, ScreenDirection.LEFT, ScreenDirection.UP, ScreenDirection.DOWN)) {
			var action = switch (direction) {
				case RIGHT -> ControlifyActions.GUI_NAVI_RIGHT;
				case LEFT -> ControlifyActions.GUI_NAVI_LEFT;
				case UP -> ControlifyActions.GUI_NAVI_UP;
				case DOWN -> ControlifyActions.GUI_NAVI_DOWN;
			};
			while (context.isCurrentScreen() && action.on(controller).pulse().consumePulse()) {
				var path = context.screen().nextFocusPath(new FocusNavigationEvent.ArrowNavigation(direction));
				if (path != null) {
					Minecraft.getInstance().setLastInputType(InputType.KEYBOARD_ARROW);
					context.changeFocus(path);
					context.notifyNavigation(controller);
				}
			}
		}
		this.pageJump(controller, ControlifyActions.GUI_PAGE_UP, ScreenDirection.UP);
		this.pageJump(controller, ControlifyActions.GUI_PAGE_DOWN, ScreenDirection.DOWN);
		next.run();
	}

	/// Moves focus a page through the focused scrolling list, stopping at its first or last row
	/// rather than leaving the list for the buttons around it.
	private void pageJump(Controller controller, ActionAccessor action, ScreenDirection direction) {
		while (context.isCurrentScreen() && action.on(controller).pulse().consumePulse()) {
			AbstractSelectionList<?> list = null;
			int rowHeight = 0;
			for (GuiEventListener element : context.focusPath()) {
				if (list == null && element instanceof AbstractSelectionList<?> found) {
					list = found;
				} else if (list != null && rowHeight == 0 && element instanceof LayoutElement row) {
					// The element right under the list is the focused row.
					rowHeight = row.getHeight();
				}
			}
			if (list == null) continue;

			int steps = Math.max(1, list.getHeight() / Math.max(1, rowHeight > 0 ? rowHeight : 20) - 1);
			boolean moved = false;
			for (int i = 0; i < steps; i++) {
				ComponentPath path = context.screen().nextFocusPath(new FocusNavigationEvent.ArrowNavigation(direction));
				if (path == null || !passesThrough(path, list)) break;
				context.changeFocus(path);
				moved = true;
			}
			if (moved) {
				Minecraft.getInstance().setLastInputType(InputType.KEYBOARD_ARROW);
				context.notifyNavigation(controller);
			}
		}
	}

	private static boolean passesThrough(ComponentPath path, GuiEventListener target) {
		ComponentPath current = path;
		while (true) {
			if (current.component() == target) return true;
			if (current instanceof ComponentPath.Path node) {
				current = node.childPath();
			} else {
				return false;
			}
		}
	}

	@Override
	public void handleInteraction(Controller controller, Runnable next) {
		if (ControlifyActions.GUI_PRESS.on(controller).pulse().consumeAllPulses()) {
			var focused = context.focusPath();
			// A widget can be disabled or hidden while it still holds focus. Do not
			// reactivate it through the generic keyboard path after its behaviour skips.
			boolean unavailable = focused.stream().anyMatch(element ->
					element instanceof AbstractWidget widget && (!widget.active || !widget.visible));
			if (!unavailable && !context.tryOpenKeyboard(controller, focused.isEmpty() ? null : focused.getFirst())) {
				context.screen().keyPressed(dev.isxander.controlify.impl.utils.KeyEvents.of(InputConstants.KEY_RETURN, 0, 0));
			}
		}
		next.run();
	}
}
