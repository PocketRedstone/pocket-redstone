/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.compat.shulkerboxtooltip;

import dev.isxander.controlify.impl.Controlify;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.controller.ControllerImpl;
import dev.isxander.controlify.impl.utils.MinecraftUtil;

/**
 * ShulkerBoxTooltip only previews a box's contents while Shift (or Alt+Shift for the full grid) is held,
 * and only re-reads those keys on keyboard events. A controller player has neither, so while a controller
 * is in use on a screen the compact preview is always shown, and holding the full-preview action shows the grid.
 */
public final class ShulkerBoxTooltipCompat {
	private ShulkerBoxTooltipCompat() {}

	public static boolean previewWanted() {
		return controllerOnScreen() != null;
	}

	public static boolean fullPreviewWanted() {
		ControllerImpl controller = controllerOnScreen();
		return controller != null
				&& ControlifyActions.INV_FULL_PREVIEW.on(controller).latch().isLatchActive();
	}

	private static ControllerImpl controllerOnScreen() {
		Controlify controlify = Controlify.instance();
		if (!controlify.currentInputMode().isController() || MinecraftUtil.getScreen() == null) {
			return null;
		}
		return controlify.getCurrentController().orElse(null);
	}
}
