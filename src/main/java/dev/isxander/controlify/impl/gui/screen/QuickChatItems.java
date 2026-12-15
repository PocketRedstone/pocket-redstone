/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.screen;

import dev.isxander.controlify.impl.gui.radial.RadialIcon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.function.Function;

/// Ready-made chat messages for the quick chat wheel, so a short message never needs the keyboard.
public final class QuickChatItems {
	private QuickChatItems() {
	}

	public static RadialMenuScreen.RadialItem[] create() {
		return new RadialMenuScreen.RadialItem[]{
				fixed("hello", Items.PLAYER_HEAD),
				fixed("thanks", Items.POPPY),
				fixed("gg", Items.CAKE),
				fixed("help", Items.BELL),
				fixed("follow", Items.COMPASS),
				fixed("wait", Items.CLOCK),
				fixed("coming", Items.LEATHER_BOOTS),
				fixed("yes", Items.EMERALD),
				fixed("no", Items.BARRIER),
				new QuickChatItem(Component.translatable("controlify.quick_chat.location"), icon(Items.FILLED_MAP), player -> {
					BlockPos pos = player.blockPosition();
					return Component.translatable("controlify.quick_chat.location.message", pos.getX(), pos.getY(), pos.getZ()).getString();
				}),
		};
	}

	private static QuickChatItem fixed(String key, Item icon) {
		Component name = Component.translatable("controlify.quick_chat." + key);
		return new QuickChatItem(name, icon(icon), player -> name.getString());
	}

	private static RadialIcon icon(Item item) {
		return RadialIcon.model(BuiltInRegistries.ITEM.getKey(item));
	}

	private record QuickChatItem(Component name, RadialIcon icon, Function<LocalPlayer, String> message) implements RadialMenuScreen.RadialItem {
		@Override
		public boolean playAction() {
			Minecraft minecraft = Minecraft.getInstance();
			LocalPlayer player = minecraft.player;
			if (player == null) {
				return false;
			}
			String text = this.message.apply(player);
			if (text.isBlank()) {
				return false;
			}
			minecraft.gui.hud.getChat().addRecentChat(text);
			player.connection.sendChat(text);
			return true;
		}
	}
}
