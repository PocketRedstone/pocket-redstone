/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.mixins.feature.screenop.impl.chat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import dev.isxander.controlify.impl.gui.keyboard.ChatKeyboardDucky;
import dev.isxander.controlify.impl.gui.keyboard.FlowerKeyboardWidget;
import dev.isxander.controlify.impl.screenop.behaviours.vanilla.ChatScreenBehaviour;
import dev.isxander.controlify.impl.utils.MinecraftUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@Mixin(CommandSuggestions.class)
public class CommandSuggestionsMixin implements ChatScreenBehaviour.CmdSuggestionsController {
	@Shadow
	@Final
	Minecraft minecraft;

	@Shadow
	@Final
	private Screen screen;

	@Shadow
	@Final
	private EditBox input;

	@Shadow
	@Nullable private CommandSuggestions.@Nullable SuggestionsList suggestions;

	@Shadow
	private @Nullable CompletableFuture<Suggestions> pendingSuggestions;

	@Shadow
	private boolean currentParseIsCommand;

	@Shadow
	private List<Suggestion> sortSuggestions(Suggestions suggestions) {
		throw new AssertionError();
	}

	/// The sorted copy of {@link #pendingSuggestions}, kept so the same list comes back each tick.
	@Unique private @Nullable CompletableFuture<Suggestions> controlify$sortedFor;
	@Unique private List<Suggestion> controlify$sorted = List.of();

	@ModifyExpressionValue(
			method = {
					//? if >=26.2 {
					"extractUsage",
					//?} else {
					//"renderUsage",
					//?}
					"showSuggestions"
			},
			at = @At(
					value = "FIELD",
					target = "Lnet/minecraft/client/gui/screens/Screen;height:I",
					opcode = Opcodes.GETFIELD
			)
	)
	private int modifyUsageHeight(int height) {
		if (MinecraftUtil.getScreen() instanceof ChatScreen chat)
			return (int) (height * (1 - ChatKeyboardDucky.getKeyboardShiftAmount(chat)));
		return height;
	}

	/// The flower keyboard shows the suggestions itself, picked with the right stick, so the
	/// vanilla list stays closed and the usage hint (such as {@code <item>}) shows instead.
	@Inject(method = "showSuggestions", at = @At("HEAD"), cancellable = true)
	private void keepListForFlowerKeyboard(boolean immediateNarration, CallbackInfo ci) {
		if (this.screen instanceof ChatScreenBehaviour.Access access
				&& access.controlify$getKeyboard() instanceof FlowerKeyboardWidget keyboard
				&& keyboard.visible) {
			ci.cancel();
		}
	}

	@Override
	public boolean controlify$cycle(int amount) {
		if (this.suggestions == null) return false;

		this.suggestions.cycle(amount);
		return true;
	}

	@Override
	public boolean controlify$useSuggestion() {
		if (this.suggestions == null) return false;

		this.suggestions.useSuggestion();
		return true;
	}

	@Override
	public boolean controlify$hasAvailableSuggestions() {
		return this.suggestions != null;
	}

	@Override
	public List<Suggestion> controlify$serverSuggestions() {
		CompletableFuture<Suggestions> pending = this.pendingSuggestions;
		if (!this.currentParseIsCommand || pending == null || !pending.isDone() || pending.isCompletedExceptionally()) {
			return List.of();
		}
		if (pending != this.controlify$sortedFor) {
			this.controlify$sortedFor = pending;
			Suggestions result = pending.join();
			this.controlify$sorted = result.isEmpty() ? List.of() : List.copyOf(this.sortSuggestions(result));
		}
		return this.controlify$sorted;
	}

	@Override
	public boolean controlify$applySuggestion(Suggestion suggestion) {
		String value = this.input.getValue();
		if (suggestion.getRange().getEnd() > value.length()) return false;

		String applied = suggestion.apply(value);
		int end = suggestion.getRange().getStart() + suggestion.getText().length();
		if (end == applied.length() && !applied.endsWith(" ")) {
			applied += " ";
			end++;
		}
		this.input.setValue(applied);
		this.input.setCursorPosition(end);
		this.input.setHighlightPos(end);
		return true;
	}
}
