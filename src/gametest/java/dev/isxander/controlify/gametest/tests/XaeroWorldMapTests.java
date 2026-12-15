/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.gametest.tests;

import dev.isxander.controlify.gametest.framework.controller.ControlifyGameTestContext;
import dev.isxander.controlify.gametest.framework.controller.TestControllerContext;
import dev.isxander.controlify.impl.gui.screen.RadialItems;
import dev.isxander.controlify.impl.gui.screen.RadialMenuScreen;
import dev.isxander.controlify.impl.utils.MinecraftUtil;
import dev.isxander.sdl.SdlGamepad;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Field;

/// Only runs when Xaero's World Map is loaded, for example with
/// `-Dfabric.addMods=<path to the xaeroworldmap jar>`. The map opens from the Mod Keys page of the
/// action wheel, the right stick pans it, and the right trigger zooms in.
@SuppressWarnings("UnstableApiUsage")
public class XaeroWorldMapTests implements FabricClientGameTest {
	private static final String MAP_SCREEN = "xaero.map.gui.GuiMap";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("xaeroworldmap")) {
			return;
		}
		var controlify = new ControlifyGameTestContext(context);

		try (var world = context.worldBuilder().create()) {
			//? if >=26.2 {
			world.getConnection().waitForChunksRender();
			//?} else {
			//world.getClientLevel().waitForChunksRender();
			//?}

			try (var controller = controlify.virtualControllerBuilder()
					.withXbox()
					.attach()) {
				openFromModKeys(context, controller);
				context.waitFor(_ -> isMapOpen(), 100);
				context.waitTicks(10);

				double startX = context.computeOnClient(_ -> readDouble(MinecraftUtil.getScreen(), "cameraX"));
				controller.holdAxis(SdlGamepad.SDL_GAMEPAD_AXIS_RIGHTX, 1f);
				context.waitTicks(20);
				controller.releaseAxis(SdlGamepad.SDL_GAMEPAD_AXIS_RIGHTX);
				double endX = context.computeOnClient(_ -> readDouble(MinecraftUtil.getScreen(), "cameraX"));
				if (!(endX > startX + 1)) {
					throw new AssertionError("The right stick did not pan the map: cameraX " + startX + " -> " + endX);
				}

				double startScale = context.computeOnClient(_ -> readDouble(null, "destScale"));
				controller.holdAxis(SdlGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER, 1f);
				context.waitTicks(10);
				controller.releaseAxis(SdlGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER);
				double endScale = context.computeOnClient(_ -> readDouble(null, "destScale"));
				if (!(endScale > startScale)) {
					throw new AssertionError("The right trigger did not zoom in: destScale " + startScale + " -> " + endScale);
				}

				context.runOnClient(_ -> MinecraftUtil.setScreen(null));
				context.waitForScreen(null);
			}
		}
	}

	/// Xaero's open map key has no controller binding, so it is on the Mod Keys page.
	private static void openFromModKeys(ClientGameTestContext context, TestControllerContext<?> controller) {
		boolean found = context.computeOnClient(_ -> {
			for (RadialItems.RadialPage page : RadialItems.createUnboundModPages(controller.getControllerImpl())) {
				for (RadialMenuScreen.RadialItem item : page.items()) {
					if (item.name().getString().equals("Open World Map")) {
						return item.playAction();
					}
				}
			}
			return false;
		});
		if (!found) {
			throw new AssertionError("Open World Map is missing from the Mod Keys page");
		}
	}

	private static boolean isMapOpen() {
		Screen screen = MinecraftUtil.getScreen();
		return screen != null && screen.getClass().getName().equals(MAP_SCREEN);
	}

	private static double readDouble(Object screen, String name) {
		try {
			Field field = Class.forName(MAP_SCREEN).getDeclaredField(name);
			field.setAccessible(true);
			return field.getDouble(screen);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Cannot read " + name + " from Xaero's map", e);
		}
	}
}
