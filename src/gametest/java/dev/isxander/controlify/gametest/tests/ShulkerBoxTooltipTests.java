/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.gametest.tests;

import dev.isxander.controlify.api.InputMode;
import dev.isxander.controlify.gametest.framework.TestUnitWorldContext;
import dev.isxander.controlify.gametest.framework.controller.ControlifyGameTestContext;
import dev.isxander.controlify.impl.Controlify;
import dev.isxander.controlify.impl.utils.MinecraftUtil;
import dev.isxander.sdl.SdlGamepad;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/// Only runs when ShulkerBoxTooltip is loaded, for example with
/// `-Dfabric.addMods=<path to the shulkerboxtooltip jar>`. On a controller the compact box preview is
/// always shown in a container, and holding the right stick click shows the full grid.
@SuppressWarnings("UnstableApiUsage")
public class ShulkerBoxTooltipTests implements FabricClientGameTest {
	private static final String CLIENT = "com.misterpemodder.shulkerboxtooltip.ShulkerBoxTooltipClient";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("shulkerboxtooltip")) {
			return;
		}
		var controlify = new ControlifyGameTestContext(context);
		controlify.resetSettings();

		try (var controller = controlify.virtualControllerBuilder().withXbox().attach();
			var world = new TestUnitWorldContext(context);
			var region = world.allocateRegion(3, 3, 3)) {
			var chestPos = new BlockPos(1, 1, 2);
			region.setBlock(chestPos, Blocks.CHEST);
			region.runOnServer((level, player) -> player.setGameMode(GameType.SURVIVAL));
			context.runOnClient(_ -> {
				Controlify.instance().setCurrentController(controller.getControllerImpl(), true);
				Controlify.instance().setInputMode(InputMode.CONTROLLER);
			});

			if (context.computeOnClient(_ -> call("isPreviewKeyPressed"))) {
				throw new AssertionError("The box preview was forced on with no screen open");
			}

			region.runOnServer((level, player) -> {
				var pos = region.absolutePos(chestPos);
				player.openMenu(level.getBlockState(pos).getMenuProvider(level, pos));
			});
			context.waitForScreen(ContainerScreen.class);
			context.waitTicks(5);

			if (!context.computeOnClient(_ -> call("isPreviewKeyPressed"))) {
				throw new AssertionError("The compact box preview is not shown on a controller");
			}
			if (context.computeOnClient(_ -> call("isFullPreviewKeyPressed"))) {
				throw new AssertionError("The full box preview is shown without holding the right stick");
			}

			controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_STICK);
			context.waitTicks(3);
			if (!context.computeOnClient(_ -> call("isFullPreviewKeyPressed"))) {
				throw new AssertionError("Holding the right stick did not show the full box preview");
			}
			controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_STICK);
			context.waitTicks(3);
			if (context.computeOnClient(_ -> call("isFullPreviewKeyPressed"))) {
				throw new AssertionError("The full box preview stayed on after letting go of the right stick");
			}

			context.runOnClient(_ -> MinecraftUtil.setScreen(null));
			context.waitForScreen(null);
		}
	}

	private static boolean call(String method) {
		try {
			return (boolean) Class.forName(CLIENT).getMethod(method).invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Could not call ShulkerBoxTooltip's " + method, e);
		}
	}
}
