/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.mixins.feature.look;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/// Vanilla's own view narrowing (spyglass, bow, speed effects), to tell it apart from a zoom mod's.
@Mixin(Camera.class)
public interface CameraAccessor {
	@Accessor("fovModifier")
	float controlify$getFovModifier();
}
