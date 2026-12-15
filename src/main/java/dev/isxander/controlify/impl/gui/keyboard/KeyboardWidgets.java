/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.keyboard;

import dev.isxander.controlify.api.gui.keyboard.InputTarget;
import dev.isxander.controlify.impl.debug.DebugProperties;

/// Creates the on-screen keyboard every text screen uses, so they all get the same style.
public final class KeyboardWidgets {
	private KeyboardWidgets() {
	}

	/// Game tests of the grid keyboard turn this on while they run.
	private static volatile boolean gridForTests;

	public static boolean useFlower() {
		return !DebugProperties.GRID_KEYBOARD && !gridForTests;
	}

	public static void setGridForTests(boolean grid) {
		gridForTests = grid;
	}

	/// The keyboard's height on a screen of this height.
	public static int height(int screenHeight) {
		return useFlower() ? FlowerKeyboardWidget.preferredHeight(screenHeight) : screenHeight / 2;
	}

	public static KeyboardWidget create(int x, int y, int width, int height, KeyboardLayoutWithId layout, InputTarget target) {
		return useFlower()
				? new FlowerKeyboardWidget(x, y, width, height, layout, target)
				: new KeyboardWidget(x, y, width, height, layout, target);
	}
}
