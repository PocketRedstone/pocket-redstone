/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.ingame;

import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.action.KeyMappingHandle;
import dev.isxander.controlify.impl.utils.MinecraftUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.EntityHitResult;
import org.jspecify.annotations.Nullable;

/// Keeps attack or use held without the trigger, for long mining, mob farms and the like.
/// It stops when the player presses the same trigger, opens any screen, or leaves the world.
public final class AutoHold {
	public enum Kind {
		ATTACK("controlify.auto_hold.attack"),
		USE("controlify.auto_hold.use");

		private final String translationKey;

		Kind(String translationKey) {
			this.translationKey = translationKey;
		}

		public Component displayName() {
			return Component.translatable(this.translationKey);
		}

		Identifier actionId() {
			return this == ATTACK ? ControlifyActions.ATTACK.actionId() : ControlifyActions.USE.actionId();
		}
	}

	private static @Nullable Kind active;

	/// Whether the proxy for this action should hold its key down.
	public static boolean isHeld(Identifier actionId) {
		Kind kind = active;
		return kind != null && kind.actionId().equals(actionId);
	}

	public static @Nullable Kind active() {
		return active;
	}

	/// Starts holding, or stops if this kind is already held. Only one is held at a time.
	public static void toggle(Kind kind) {
		if (active == kind) {
			stop();
			return;
		}
		active = kind;
		message(Component.translatable("controlify.auto_hold.started", kind.displayName()));
	}

	/// The player pressed the trigger themselves: hand control back to them.
	public static void pressedByPlayer(Identifier actionId) {
		if (isHeld(actionId)) {
			stop();
		}
	}

	public static void stop() {
		Kind kind = active;
		if (kind == null) return;
		active = null;
		message(Component.translatable("controlify.auto_hold.stopped", kind.displayName()));
	}

	/// Once a tick in game. Holding attack only mines; hitting a mob again needs a click each time,
	/// so one is sent whenever the weapon has fully recharged.
	public static void tick(Minecraft minecraft) {
		if (active == null) return;
		if (minecraft.player == null || minecraft.level == null || MinecraftUtil.getScreen() != null) {
			active = null;
			return;
		}
		if (active == Kind.ATTACK
				&& minecraft.hitResult instanceof EntityHitResult
				&& minecraft.player.getAttackStrengthScale(0f) >= 1f) {
			((KeyMappingHandle) minecraft.options.keyAttack).controlify$click();
		}
	}

	private static void message(Component text) {
		var player = Minecraft.getInstance().player;
		if (player != null) {
			player.sendOverlayMessage(text);
		}
	}

	private AutoHold() {
	}
}
