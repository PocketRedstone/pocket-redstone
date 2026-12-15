/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.screenop.behaviours.element;

import dev.isxander.controlify.api.action.ActionAccessor;
import dev.isxander.controlify.api.controller.Controller;
import dev.isxander.controlify.api.screenop.ElementBehaviour;
import dev.isxander.controlify.api.screenop.ScreenContext;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.utils.MinecraftUtil;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public final class SliderBehaviour implements ElementBehaviour {
	private final IntConsumer adjust;
	private final BooleanSupplier isEditing;
	private final Consumer<Boolean> setEditing;
	private boolean editing;
	private boolean toggleEditing = true;

	/// Repeats closer together than this count as one held direction.
	private static final long HELD_GAP_NANOS = 250_000_000L;
	private int heldDirection;
	private int heldRepeats;
	private long lastAdjustNanos;

	public SliderBehaviour(IntConsumer adjust) {
		this.adjust = adjust;
		this.isEditing = () -> editing;
		this.setEditing = editing -> this.editing = editing;
	}

	public static SliderBehaviour secondaryNavigation(IntConsumer adjust) {
		var behaviour = new SliderBehaviour(adjust);
		behaviour.toggleEditing = false;
		return behaviour;
	}

	public SliderBehaviour(IntConsumer adjust, BooleanSupplier isEditing, Consumer<Boolean> setEditing) {
		this.adjust = adjust;
		this.isEditing = isEditing;
		this.setEditing = setEditing;
	}

	@Override
	public void handleNavigation(ScreenContext<?> screen, Controller controller, Runnable next) {
		if (screen.isVirtualMouseEnabled()) {
			next.run();
			return;
		}

		adjustPulses(screen, controller, ControlifyActions.GUI_SECONDARY_NAVI_LEFT, -1);
		adjustPulses(screen, controller, ControlifyActions.GUI_SECONDARY_NAVI_RIGHT, 1);
		if (isEditing.getAsBoolean()) {
			adjustPulses(screen, controller, ControlifyActions.GUI_NAVI_LEFT, -1);
			adjustPulses(screen, controller, ControlifyActions.GUI_NAVI_RIGHT, 1);
		}
		// Handled pulses are consumed, so continuing cannot double-handle them and
		// other actions this tick (tab switching, d-pad) are not swallowed.
		next.run();
	}

	private boolean adjustPulses(ScreenContext<?> screen, Controller controller, ActionAccessor action, int direction) {
		boolean handled = false;
		while (MinecraftUtil.getScreen() == screen.screen() && action.on(controller).pulse().consumePulse()) {
			int steps = this.accelerate(direction);
			for (int i = 0; i < steps; i++) {
				adjust.accept(direction);
			}
			screen.playNavigationHaptic(controller);
			handled = true;
		}
		return handled;
	}

	/// Holding a direction speeds the slider up, so a full sweep takes a couple of seconds
	/// instead of a long hold. A hold shows up as repeats arriving close together.
	private int accelerate(int direction) {
		long now = System.nanoTime();
		boolean held = direction == this.heldDirection && now - this.lastAdjustNanos <= HELD_GAP_NANOS;
		this.heldRepeats = held ? this.heldRepeats + 1 : 0;
		this.heldDirection = direction;
		this.lastAdjustNanos = now;

		if (this.heldRepeats < 4) return 1;
		if (this.heldRepeats < 10) return 2;
		if (this.heldRepeats < 18) return 4;
		return 8;
	}

	@Override
	public void handleInteraction(ScreenContext<?> screen, Controller controller, Runnable next) {
		if (!toggleEditing || screen.isVirtualMouseEnabled()) {
			next.run();
			return;
		}
		if (isEditing.getAsBoolean() && ControlifyActions.GUI_BACK.on(controller).pulse().consumeAllPulses()) {
			// Back wins if both were pressed, so Press cannot immediately reopen editing.
			ControlifyActions.GUI_PRESS.on(controller).pulse().consumeAllPulses();
			setEditing.accept(false);
			next.run();
			return;
		}
		if (ControlifyActions.GUI_PRESS.on(controller).pulse().consumeAllPulses()) {
			setEditing.accept(!isEditing.getAsBoolean());
			screen.playNavigationHaptic(controller);
		}
		next.run();
	}

	@Override
	public void onFocusChanged(ScreenContext<?> screen, boolean focused) {
		// Vanilla enables value changing itself when keyboard focus lands on a slider,
		// so only reset on focus loss or controller-driven focus.
		if (!focused || screen.inputMode().isController()) {
			setEditing.accept(false);
		}
	}
}
