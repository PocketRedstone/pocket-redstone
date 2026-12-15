/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.gametest.tests;

import com.mojang.brigadier.suggestion.Suggestion;
import dev.isxander.controlify.gametest.framework.controller.ControlifyGameTestContext;
import dev.isxander.controlify.gametest.framework.controller.TestControllerContext;
import dev.isxander.controlify.impl.gui.keyboard.FlowerKeyboardWidget;
import dev.isxander.controlify.impl.gui.screen.CommandWheel;
import dev.isxander.controlify.impl.gui.screen.RadialMenuScreen;
import dev.isxander.controlify.impl.screenop.behaviours.vanilla.ChatScreenBehaviour;
import dev.isxander.controlify.impl.utils.MinecraftUtil;
import dev.isxander.sdl.SdlGamepad;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/// The handheld chat features: the suggestion strip picks the server's command suggestions with
/// the right stick, RB and A use a link in chat, LB pins a command to the quick chat wheel.
@SuppressWarnings("UnstableApiUsage")
public class HandheldChatTests implements FabricClientGameTest {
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
				openChat(context, controller);
				suggestionStrip(context, controller);
				chatLink(context, controller);
				scrollToOldLink(context, controller);
				pinCommand(context, controller);

				// B with the stick centred closes chat.
				controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_EAST);
				context.waitForScreen(null);

				quickChatWheel(context, controller);
			}
		}
	}

	private static void openChat(ClientGameTestContext context, TestControllerContext<?> controller) {
		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_DPAD_UP);
		context.waitForScreen(ChatScreen.class);
		context.waitFor(_ -> FlowerKeyboardWidget.isFocusedOn(MinecraftUtil.getScreen()), 40);
	}

	/// Typing "/" lists the server's commands in the strip; down shows the next three, and a
	/// right flick picks the first one shown, followed by a space.
	private static void suggestionStrip(ClientGameTestContext context, TestControllerContext<?> controller) {
		setChatText(context, "/");
		context.waitFor(_ -> serverSuggestions().size() > 3, 100);

		boolean vanillaListShowing = context.computeOnClient(_ -> {
			ChatScreenBehaviour.CmdSuggestionsController suggestions = access().controlify$getSuggestionsController();
			return suggestions != null && suggestions.controlify$hasAvailableSuggestions();
		});
		if (vanillaListShowing) {
			throw new AssertionError("The vanilla suggestion list opened over the flower keyboard");
		}

		List<Suggestion> listed = context.computeOnClient(_ -> serverSuggestions());
		String expected = "/" + listed.get(3).getText() + " ";

		flick(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_RIGHTY, 1f);
		flick(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_RIGHTX, 1f);
		assertChatText(context, expected);
	}

	/// RB steps into the chat's links and A uses one, as a mouse click would.
	private static void chatLink(ClientGameTestContext context, TestControllerContext<?> controller) {
		setChatText(context, "");
		context.runOnClient(minecraft -> minecraft.gui.hud.getChat().addClientSystemMessage(
				Component.literal("Try ").append(Component.literal("[this]").withStyle(style ->
						style.withClickEvent(new ClickEvent.SuggestCommand("/say from a link"))))
		));
		context.waitFor(_ -> !access().controlify$findLinks().isEmpty(), 40);
		// The keyboard counts links every few ticks for its hint.
		context.waitTicks(12);

		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitTicks(2);
		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_SOUTH);
		assertChatText(context, "/say from a link");
	}

	/// RB opens reading mode even with no link on screen, and the right stick scrolls back to an
	/// older one.
	private static void scrollToOldLink(ClientGameTestContext context, TestControllerContext<?> controller) {
		setChatText(context, "");
		context.runOnClient(minecraft -> {
			var chat = minecraft.gui.hud.getChat();
			chat.addClientSystemMessage(Component.literal("Old ").append(Component.literal("[link]").withStyle(style ->
					style.withClickEvent(new ClickEvent.SuggestCommand("/say an old link")))));
			for (int i = 0; i < 60; i++) {
				chat.addClientSystemMessage(Component.literal("filler " + i));
			}
		});
		context.waitFor(_ -> access().controlify$findLinks().isEmpty(), 40);

		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER);
		context.waitTicks(2);
		for (int i = 0; i < 30 && context.computeOnClient(_ -> access().controlify$findLinks().isEmpty()); i++) {
			flick(context, controller, SdlGamepad.SDL_GAMEPAD_AXIS_RIGHTY, -1f);
		}
		context.waitFor(_ -> !access().controlify$findLinks().isEmpty(), 20);
		context.waitTicks(2);
		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_SOUTH);
		assertChatText(context, "/say an old link");
		setChatText(context, "");
	}

	/// LB pins the command in the chat box to the wheel, and unpins it when pressed again.
	private static void pinCommand(ClientGameTestContext context, TestControllerContext<?> controller) {
		String command = "/say pinned by a test";
		setChatText(context, command);
		context.waitTicks(2);

		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_LEFT_SHOULDER);
		context.waitFor(_ -> CommandWheel.isPinned(command), 20);
		int items = context.computeOnClient(_ -> CommandWheel.items().length);
		if (items == 0) {
			throw new AssertionError("A pinned command is missing from the wheel");
		}

		controller.tapButton(SdlGamepad.SDL_GAMEPAD_BUTTON_LEFT_SHOULDER);
		context.waitFor(_ -> !CommandWheel.isPinned(command), 20);
		setChatText(context, "");
	}

	/// Holding d-pad up in game opens the quick chat wheel.
	private static void quickChatWheel(ClientGameTestContext context, TestControllerContext<?> controller) {
		controller.holdButton(SdlGamepad.SDL_GAMEPAD_BUTTON_DPAD_UP);
		context.waitForScreen(RadialMenuScreen.class);
		controller.releaseButton(SdlGamepad.SDL_GAMEPAD_BUTTON_DPAD_UP);
		context.waitForScreen(null);
	}

	private static void flick(ClientGameTestContext context, TestControllerContext<?> controller, int axis, float value) {
		controller.holdAxis(axis, value);
		context.waitTicks(3);
		controller.releaseAxis(axis);
		context.waitTicks(3);
	}

	private static ChatScreenBehaviour.Access access() {
		if (!(MinecraftUtil.getScreen() instanceof ChatScreen chat)) {
			throw new AssertionError("Chat is not open");
		}
		return (ChatScreenBehaviour.Access) chat;
	}

	private static List<Suggestion> serverSuggestions() {
		ChatScreenBehaviour.CmdSuggestionsController suggestions = access().controlify$getSuggestionsController();
		return suggestions == null ? List.of() : suggestions.controlify$serverSuggestions();
	}

	private static void setChatText(ClientGameTestContext context, String text) {
		context.runOnClient((Minecraft _) -> access().controlify$getInput().setValue(text));
	}

	private static void assertChatText(ClientGameTestContext context, String expected) {
		try {
			context.waitFor(_ -> access().controlify$getInput().getValue().equals(expected), 40);
		} catch (AssertionError e) {
			String actual = context.computeOnClient(_ -> access().controlify$getInput().getValue());
			throw new AssertionError("Expected chat box to contain '" + expected + "' but was '" + actual + "'", e);
		}
	}
}
