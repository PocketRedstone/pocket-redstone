/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.screenop.behaviours.compat;

import dev.isxander.controlify.api.controller.Controller;
import dev.isxander.controlify.api.screenop.ScreenBehaviour;
import dev.isxander.controlify.api.screenop.ScreenContext;
import dev.isxander.controlify.api.screenop.VirtualMouse;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.utils.CUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/// Xaero's World Map pans only by dragging with a mouse, which takes holding A and pushing the
/// cursor across the screen again and again. Here the right stick pans the map and the triggers
/// zoom about the centre, while the left stick keeps the cursor for waypoints and the right-click
/// menu. Xaero's classes are reached by reflection, so nothing changes without the mod, and a
/// version that renames them just leaves the map on the ordinary cursor.
public final class XaeroWorldMapBehaviour implements ScreenBehaviour {
	private static final String MAP_SCREEN = "xaero.map.gui.GuiMap";
	/// Share of the window width the map moves per tick at full tilt: about two and a half seconds across.
	private static final double PAN_SHARE_PER_TICK = 0.02;
	/// Zoom steps per tick while a trigger is held; one mouse wheel notch is one step.
	private static final double ZOOM_PER_TICK = 0.35;
	private static final float DEADZONE = 0.05f;

	private static @Nullable Access access;
	private static boolean accessFailed;

	private final Screen screen;
	private final VirtualMouse mouse;
	private float panX;
	private float panY;

	public XaeroWorldMapBehaviour(ScreenContext<?> context) {
		this.screen = context.screen();
		this.mouse = context.virtualMouse();
	}

	public static boolean isMap(Screen screen) {
		return screen.getClass().getName().equals(MAP_SCREEN) && access(screen.getClass()) != null;
	}

	@Override
	public void handleNavigation(Controller controller, Runnable next) {
		this.panX = ControlifyActions.VMOUSE_SCROLL_RIGHT.on(controller).continuous().getContinuous()
				- ControlifyActions.VMOUSE_SCROLL_LEFT.on(controller).continuous().getContinuous();
		this.panY = ControlifyActions.VMOUSE_SCROLL_DOWN.on(controller).continuous().getContinuous()
				- ControlifyActions.VMOUSE_SCROLL_UP.on(controller).continuous().getContinuous();
		next.run();
		// The cursor queued this stick as scrolling, which would zoom the map at the cursor.
		this.mouse.preventScrollingThisTick();
	}

	@Override
	public void handleInteraction(Controller controller, Runnable next) {
		boolean zoomIn = ControlifyActions.GUI_PAGE_DOWN.on(controller).latch().isLatchActive();
		boolean zoomOut = ControlifyActions.GUI_PAGE_UP.on(controller).latch().isLatchActive();
		// The triggers zoom here instead of paging.
		ControlifyActions.GUI_PAGE_UP.on(controller).pulse().consumeAllPulses();
		ControlifyActions.GUI_PAGE_DOWN.on(controller).pulse().consumeAllPulses();
		Access access = access(this.screen.getClass());
		if (zoomIn != zoomOut && access != null) {
			access.zoom(this.screen, zoomIn ? ZOOM_PER_TICK : -ZOOM_PER_TICK);
		}
		next.run();
	}

	@Override
	public void update(float delta, Runnable next) {
		next.run();
		boolean panning = Math.abs(this.panX) > DEADZONE || Math.abs(this.panY) > DEADZONE;
		Access access = access(this.screen.getClass());
		if (access == null) return;
		if (panning) {
			// Moves are in window pixels, as Xaero's dragging is, so the speed on screen
			// stays the same at any zoom.
			double pixels = Minecraft.getInstance().getWindow().getWidth() * PAN_SHARE_PER_TICK * Math.clamp(delta, 0f, 1f);
			access.pan(this.screen, this.panX * pixels, this.panY * pixels);
		}
	}


	private static @Nullable Access access(Class<?> mapClass) {
		if (access != null || accessFailed) return access;
		try {
			access = new Access(mapClass);
		} catch (ReflectiveOperationException | RuntimeException e) {
			accessFailed = true;
			CUtil.LOGGER.error("Xaero's World Map controller support is off: its map screen has changed", e);
		}
		return access;
	}

	private static final class Access {
		private final Field cameraX;
		private final Field cameraZ;
		private final Field scale;
		private final Field cameraAnimX;
		private final Field cameraAnimZ;
		private final Field attachedCamera;
		private final Method changeZoom;

		Access(Class<?> mapClass) throws ReflectiveOperationException {
			this.cameraX = open(mapClass.getDeclaredField("cameraX"));
			this.cameraZ = open(mapClass.getDeclaredField("cameraZ"));
			this.scale = open(mapClass.getDeclaredField("scale"));
			this.cameraAnimX = open(mapClass.getDeclaredField("cameraDestinationAnimX"));
			this.cameraAnimZ = open(mapClass.getDeclaredField("cameraDestinationAnimZ"));
			this.attachedCamera = open(mapClass.getDeclaredField("attachedCamera"));
			this.changeZoom = mapClass.getDeclaredMethod("changeZoom", double.class, int.class);
			this.changeZoom.setAccessible(true);
		}

		private static Field open(Field field) {
			field.setAccessible(true);
			return field;
		}

		void pan(Screen screen, double pixelsX, double pixelsY) {
			try {
				double scale = this.scale.getDouble(screen);
				if (scale <= 0) return;
				// Following the player would put the camera straight back.
				this.attachedCamera.setBoolean(null, false);
				this.cameraAnimX.set(screen, null);
				this.cameraAnimZ.set(screen, null);
				this.cameraX.setDouble(screen, this.cameraX.getDouble(screen) + pixelsX / scale);
				this.cameraZ.setDouble(screen, this.cameraZ.getDouble(screen) + pixelsY / scale);
			} catch (ReflectiveOperationException e) {
				CUtil.LOGGER.error("Could not pan Xaero's World Map", e);
			}
		}

		void zoom(Screen screen, double steps) {
			try {
				// Method 1 is Xaero's zoom keys, which zoom about the centre.
				this.changeZoom.invoke(screen, steps, 1);
			} catch (ReflectiveOperationException e) {
				CUtil.LOGGER.error("Could not zoom Xaero's World Map", e);
			}
		}
	}
}
