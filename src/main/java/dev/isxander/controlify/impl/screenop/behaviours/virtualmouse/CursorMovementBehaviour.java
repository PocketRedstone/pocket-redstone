/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.screenop.behaviours.virtualmouse;

import dev.isxander.controlify.api.controller.Controller;
import dev.isxander.controlify.api.screenop.*;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.controller.ControllerImpl;
import dev.isxander.controlify.impl.screenop.ScreenContextImpl;
import dev.isxander.controlify.impl.screenop.VirtualMouseState;
import dev.isxander.controlify.impl.utils.ControllerUtils;
import dev.isxander.controlify.impl.utils.HoldRepeatHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenDirection;
import org.joml.Vector2d;
import org.jspecify.annotations.Nullable;

public final class CursorMovementBehaviour implements ScreenBehaviour {
	/// How far the stick must lean before a hop, so a resting stick never drifts a slot.
	private static final double HOP_TILT = 0.5;

	private final ScreenContextImpl<?> context;
	private final VirtualMouseState mouse;
	/// One hop at once, then after a quarter second one every tenth of a second.
	private final HoldRepeatHelper hopRepeat = new HoldRepeatHelper(5, 2);
	private @Nullable ScreenDirection hopDirection;

	public CursorMovementBehaviour(ScreenContextImpl<?> context) {
		this.context = context;
		this.mouse = context.virtualMouse();
	}

	@Override
	public void handleNavigation(Controller controller, Runnable next) {
		double stickX = ControlifyActions.VMOUSE_MOVE_RIGHT.on(controller).continuous().getContinuous() - ControlifyActions.VMOUSE_MOVE_LEFT.on(controller).continuous().getContinuous();
		double stickY = ControlifyActions.VMOUSE_MOVE_DOWN.on(controller).continuous().getContinuous() - ControlifyActions.VMOUSE_MOVE_UP.on(controller).continuous().getContinuous();
		if (mouse.hopMovement()) {
			this.hop(stickX, stickY);
		} else {
			this.hopDirection = null;
			this.hopRepeat.reset();
			this.glide(controller, stickX, stickY);
		}
		for (ScreenDirection direction : ScreenDirection.values()) {
			var action = switch (direction) {
				case UP -> ControlifyActions.VMOUSE_SNAP_UP;
				case DOWN -> ControlifyActions.VMOUSE_SNAP_DOWN;
				case LEFT -> ControlifyActions.VMOUSE_SNAP_LEFT;
				case RIGHT -> ControlifyActions.VMOUSE_SNAP_RIGHT;
			};
			while (context.isCurrentScreen() && action.on(controller).pulse().consumePulse()) {
				mouse.snapInDirection(direction);
			}
		}
		next.run();
	}

	/// The stick jumps the cursor to the next slot or button in the way it leans.
	private void hop(double stickX, double stickY) {
		mouse.setMoveImpulse(new Vector2d());
		ScreenDirection direction = null;
		if (Math.max(Math.abs(stickX), Math.abs(stickY)) > HOP_TILT) {
			direction = Math.abs(stickX) >= Math.abs(stickY)
					? (stickX > 0 ? ScreenDirection.RIGHT : ScreenDirection.LEFT)
					: (stickY > 0 ? ScreenDirection.DOWN : ScreenDirection.UP);
		}
		if (direction != this.hopDirection) {
			this.hopRepeat.reset();
			this.hopDirection = direction;
		}
		if (this.hopRepeat.shouldAction(direction != null) && context.isCurrentScreen()) {
			mouse.snapInDirection(direction);
		}
	}

	private void glide(Controller controller, double stickX, double stickY) {
		Vector2d impulse = ControllerUtils.applyEasingToLength(stickX, stickY, x -> Math.pow(x, 3));
		Vector2d previous = mouse.previousMoveImpulse();
		mouse.setMoveImpulse(impulse);
		mouse.refreshSnapPoints();
		if (impulse.x == 0 && impulse.y == 0 && (previous.x != 0 || previous.y != 0)) {
			mouse.snapToClosestPoint();
		}
		var settings = ((ControllerImpl) controller).input().settings().sensitivity;
		var window = Minecraft.getInstance().getWindow();
		double scale = settings.isLCE ? 10.0 * window.getScreenWidth() / window.getGuiScaledWidth()
				: 20.0 * Math.max(window.getWidth(), window.getHeight()) / 800.0;
		mouse.move(impulse.x * scale * settings.virtualMouseSensitivity, impulse.y * scale * settings.virtualMouseSensitivity);
	}
}
