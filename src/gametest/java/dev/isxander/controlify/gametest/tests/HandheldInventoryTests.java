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
import dev.isxander.controlify.gametest.framework.controller.TestControllerContext;
import dev.isxander.controlify.impl.Controlify;
import dev.isxander.controlify.impl.utils.MinecraftUtil;
import dev.isxander.controlify.mixins.feature.guide.screen.AbstractContainerScreenAccessor;
import dev.isxander.sdl.SdlGamepad;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/// Containers on a handheld: the left stick hops slot to slot, holding A while hopping spreads
/// the carried stack evenly, and holding Y while hopping quick-moves every slot passed.
@SuppressWarnings("UnstableApiUsage")
public class HandheldInventoryTests implements FabricClientGameTest {
	private static final int CHEST_SLOTS = 27;

	@Override
	public void runTest(ClientGameTestContext context) {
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
			region.runOnServer((level, player) -> {
				var pos = region.absolutePos(chestPos);
				player.openMenu(level.getBlockState(pos).getMenuProvider(level, pos));
			});
			context.waitForScreen(ContainerScreen.class);
			context.waitTicks(5);

			goToFirstChestSlot(context, controller);

			// Hop right: the next slot along the row.
			hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, 1f);
			assertHovered(context, 1);
			hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, -1f);
			assertHovered(context, 0);

			// Hold A with a stack, hop over three slots, let go: spread evenly.
			region.runOnServer((level, player) -> {
				player.containerMenu.setCarried(new ItemStack(Items.STONE, 64));
				player.containerMenu.broadcastChanges();
			});
			context.waitFor(_ -> carriedCount() == 64, 20);
			controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_SOUTH);
			context.waitTicks(3);
			hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, 1f);
			hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, 1f);
			controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_SOUTH);
			context.waitFor(_ -> count(0) == 21 && count(1) == 21 && count(2) == 21 && carriedCount() == 1, 40);

			// Put the last one down on the next slot.
			hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, 1f);
			assertHovered(context, 3);
			controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_SOUTH);
			context.waitFor(_ -> count(3) == 1 && carriedCount() == 0, 20);

			// Hold Y and sweep back left: every slot passed moves to the player's inventory.
			controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_NORTH);
			context.waitTicks(3);
			for (int i = 0; i < 3; i++) {
				hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, -1f);
			}
			controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_NORTH);
			context.waitFor(_ -> count(0) + count(1) + count(2) + count(3) == 0, 40);

			context.runOnClient(_ -> MinecraftUtil.setScreen(null));
			context.waitForScreen(null);
		}
	}

	/// From wherever the cursor starts, hop up into the chest and left to its first slot.
	private static void goToFirstChestSlot(ClientGameTestContext context, TestControllerContext<?> controller) {
		for (int i = 0; i < 8 && !(hoveredIndex(context) >= 0 && hoveredIndex(context) < 9); i++) {
			hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTY, -1f);
		}
		for (int i = 0; i < 10 && hoveredIndex(context) != 0; i++) {
			hop(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, -1f);
		}
		assertHovered(context, 0);
	}

	private static void hop(ClientGameTestContext context, TestControllerContext<?> controller, int axis, float value) {
		controller.holdAxis(axis, value);
		context.waitTicks(2);
		controller.releaseAxis(axis);
		context.waitTicks(3);
	}

	private static void assertHovered(ClientGameTestContext context, int expected) {
		int index = hoveredIndex(context);
		if (index != expected) {
			throw new AssertionError("Expected the cursor on chest slot " + expected + " but it is on " + index);
		}
	}

	private static int hoveredIndex(ClientGameTestContext context) {
		return context.computeOnClient(_ -> {
			@Nullable Slot slot = MinecraftUtil.getScreen() instanceof ContainerScreen screen
					? ((AbstractContainerScreenAccessor) screen).controlify$getHoveredSlot()
					: null;
			return slot == null || slot.index >= CHEST_SLOTS ? -1 - (slot == null ? 0 : slot.index) : slot.index;
		});
	}

	private static int count(int slot) {
		return MinecraftUtil.getScreen() instanceof ContainerScreen screen
				? screen.getMenu().slots.get(slot).getItem().getCount()
				: -1;
	}

	private static int carriedCount() {
		return MinecraftUtil.getScreen() instanceof ContainerScreen screen
				? screen.getMenu().getCarried().getCount()
				: -1;
	}
}
