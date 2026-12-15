/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.gametest.tests;

import dev.isxander.controlify.gametest.framework.controller.ControlifyGameTestContext;
import dev.isxander.controlify.gametest.framework.controller.TestControllerContext;
import dev.isxander.controlify.impl.gui.screen.RadialMenuScreen;
import dev.isxander.controlify.impl.ingame.AutoHold;
import dev.isxander.sdl.SdlGamepad;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;

/// The handheld in-game controls: tapping RB moves one hotbar slot, holding RB opens the hotbar
/// wheel instead, d-pad right still opens the action wheel (now with mod key and hands-free pages),
/// and hands-free attack holds the key until the trigger is pressed.
@SuppressWarnings("UnstableApiUsage")
public class HandheldInGameTests implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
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
				tapNextSlot(context, controller);
				holdHotbarWheel(context, controller);
				hotbarWheelLeftStick(context, controller);
				actionWheel(context, controller);
				handsFree(context, controller);
			}
		}
	}

	private static void tapNextSlot(ClientGameTestContext context, TestControllerContext<?> controller) {
		setSlot(context, 0);
		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitFor(_ -> selectedSlot(context) == 1, 20);
	}

	private static void holdHotbarWheel(ClientGameTestContext context, TestControllerContext<?> controller) {
		setSlot(context, 4);
		controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitForScreen(RadialMenuScreen.class);
		controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitForScreen(null);
		context.waitTicks(5);
		int slot = selectedSlot(context);
		if (slot != 4) {
			throw new AssertionError("Holding RB for the wheel also changed slot, to " + slot);
		}
	}

	/// The left stick chooses on the wheel too, but a stick already held from walking does not.
	private static void hotbarWheelLeftStick(ClientGameTestContext context, TestControllerContext<?> controller) {
		// Walking forward while opening the wheel: letting go of RB must not pick the top slot.
		setSlot(context, 4);
		controller.holdAxis(SdlGamepad.SDL_GAMEPAD_AXIS_LEFTY, -1f);
		context.waitTicks(2);
		controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitForScreen(RadialMenuScreen.class);
		context.waitTicks(3);
		controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		controller.releaseAxis(SdlGamepad.SDL_GAMEPAD_AXIS_LEFTY);
		context.waitForScreen(null);
		context.waitTicks(5);
		int slot = selectedSlot(context);
		if (slot != 4) {
			throw new AssertionError("A stick held when the wheel opened picked slot " + slot);
		}

		// Stick centred, then pushed right: the third slot (the wheel starts at the top).
		setSlot(context, 0);
		controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitForScreen(RadialMenuScreen.class);
		context.waitTicks(5);
		controller.holdAxis(SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX, 1f);
		context.waitTicks(3);
		controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitForScreen(null);
		controller.releaseAxis(SdlGamepad.SDL_GAMEPAD_AXIS_LEFTX);
		context.waitFor(_ -> selectedSlot(context) == 2, 20);
	}

	private static void actionWheel(ClientGameTestContext context, TestControllerContext<?> controller) {
		controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_DPAD_RIGHT);
		context.waitForScreen(RadialMenuScreen.class);
		controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_DPAD_RIGHT);
		context.waitForScreen(null);
	}

	/// Hands-free attack holds the attack key with no trigger held; pressing the trigger hands it back.
	private static void handsFree(ClientGameTestContext context, TestControllerContext<?> controller) {
		context.runOnClient(_ -> AutoHold.toggle(AutoHold.Kind.ATTACK));
		context.waitFor((Minecraft mc) -> mc.options.keyAttack.isDown(), 20);

		controller.holdAxis(SdlGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER, 1f);
		context.waitFor(_ -> AutoHold.active() == null, 20);
		controller.releaseAxis(SdlGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER);
		context.waitFor((Minecraft mc) -> !mc.options.keyAttack.isDown(), 20);
	}

	private static void setSlot(ClientGameTestContext context, int slot) {
		context.runOnClient((Minecraft mc) -> mc.player.getInventory().setSelectedSlot(slot));
		context.waitTick();
	}

	private static int selectedSlot(ClientGameTestContext context) {
		return context.computeOnClient((Minecraft mc) -> mc.player.getInventory().getSelectedSlot());
	}
}
