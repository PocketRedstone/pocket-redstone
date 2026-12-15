/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.compat.shulkerboxtooltip.mixins;

import dev.isxander.controlify.compat.shulkerboxtooltip.ShulkerBoxTooltipCompat;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.misterpemodder.shulkerboxtooltip.ShulkerBoxTooltipClient")
public class ShulkerBoxTooltipClientMixin {
	@Dynamic
	@Inject(method = "isPreviewKeyPressed", at = @At("HEAD"), cancellable = true, require = 0)
	private static void controlify$previewOnController(CallbackInfoReturnable<Boolean> cir) {
		if (ShulkerBoxTooltipCompat.previewWanted()) {
			cir.setReturnValue(true);
		}
	}

	@Dynamic
	@Inject(method = "isFullPreviewKeyPressed", at = @At("HEAD"), cancellable = true, require = 0)
	private static void controlify$fullPreviewOnController(CallbackInfoReturnable<Boolean> cir) {
		if (ShulkerBoxTooltipCompat.fullPreviewWanted()) {
			cir.setReturnValue(true);
		}
	}
}
