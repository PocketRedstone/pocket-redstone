/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.screen;

import dev.isxander.controlify.api.action.ActionAccessor;
import dev.isxander.controlify.impl.Controlify;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.gui.radial.RadialIcon;
import dev.isxander.controlify.impl.gui.radial.RadialIconManager;
import dev.isxander.controlify.impl.controller.ControllerImpl;
import dev.isxander.controlify.impl.ingame.AutoHold;
import dev.isxander.controlify.impl.utils.CUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.inventory.Hotbar;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.commands.GameModeCommand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

public final class RadialItems {
	public static final RadialMenuScreen.RadialItem EMPTY_ACTION = new RadialItemRecord(Component.empty(), RadialIcon.EMPTY, () -> false, RadialIconManager.EMPTY);

	public static RadialMenuScreen.RadialItem[] createActions(ControllerImpl controller) {
		List<Identifier> actions = controller.settings().input.radialMenu.radialActions;
		RadialMenuScreen.RadialItem[] items = new RadialMenuScreen.RadialItem[actions.size()];

		for (int i = 0; i < actions.size(); i++) {
			items[i] = getItemForAction(actions.get(i), controller);
		}

		return items;
	}

	public static List<RadialMenuScreen.RadialItem[]> createActionPages(ControllerImpl controller) {
		RadialMenuScreen.RadialItem[] items = createActions(controller);
		return RadialMenuPages.partition(Arrays.asList(items)).stream()
				.map(page -> page.toArray(RadialMenuScreen.RadialItem[]::new))
				.toList();
	}

	public static RadialPage createGameModes() {
		RadialMenuScreen.RadialItem[] items = new RadialMenuScreen.RadialItem[4];

		items[0] = new GameModeItem(GameType.CREATIVE);
		items[1] = new GameModeItem(GameType.SURVIVAL);
		items[2] = new GameModeItem(GameType.ADVENTURE);
		items[3] = new GameModeItem(GameType.SPECTATOR);

		return new RadialPage(
			Component.translatable("controlify.action.controlify.game_mode_switcher"),
			items
		);
	}

	/// Pages of mod key mappings that have no controller binding and are not already on the
	/// user's own wheel, so a controller player can still reach things like a map or a mute key.
	public static List<RadialPage> createUnboundModPages(ControllerImpl controller) {
		List<Identifier> onWheel = controller.settings().input.radialMenu.radialActions;
		List<RadialMenuScreen.RadialItem> items = controller.input().getAllActions().stream()
				.filter(action -> action.spec().id().getNamespace().equals(ControlifyActions.MODDED_ACTION_NAMESPACE))
				.filter(action -> action.bindings().isEmpty())
				.filter(action -> !onWheel.contains(action.spec().id()))
				.sorted(Comparator.comparing(action -> action.spec().name().getString(), String.CASE_INSENSITIVE_ORDER))
				.map(action -> getItemForAction(action.spec().id(), controller))
				.toList();

		if (items.isEmpty()) return List.of();

		List<List<RadialMenuScreen.RadialItem>> chunks = RadialMenuPages.partition(items);
		List<RadialPage> pages = new ArrayList<>(chunks.size());
		for (int i = 0; i < chunks.size(); i++) {
			Component name = chunks.size() == 1
					? Component.translatable("controlify.radial_menu.mods")
					: Component.translatable("controlify.radial_menu.mods_page", i + 1, chunks.size());
			pages.add(new RadialPage(name, chunks.get(i).toArray(RadialMenuScreen.RadialItem[]::new)));
		}
		return pages;
	}

	/// Keep attacking or using without holding the trigger; picking the one already on stops it.
	public static RadialPage createAutoHold() {
		RadialMenuScreen.RadialItem[] items = new RadialMenuScreen.RadialItem[2];
		items[0] = autoHoldItem(AutoHold.Kind.ATTACK, Items.DIAMOND_PICKAXE);
		items[1] = autoHoldItem(AutoHold.Kind.USE, Items.SHIELD);
		return new RadialPage(Component.translatable("controlify.auto_hold.page"), items);
	}

	private static RadialMenuScreen.RadialItem autoHoldItem(AutoHold.Kind kind, net.minecraft.world.item.Item icon) {
		Component name = AutoHold.active() == kind
				? Component.translatable("controlify.auto_hold.stop", kind.displayName())
				: Component.translatable("controlify.auto_hold.start", kind.displayName());
		return new RadialItemRecord(
				name,
				RadialIcon.model(BuiltInRegistries.ITEM.getKey(icon)),
				() -> {
					AutoHold.toggle(kind);
					return true;
				},
				CUtil.rl("auto_hold/" + kind.name().toLowerCase(java.util.Locale.ROOT))
		);
	}

	public static RadialPage createHotbarSave() {
		Minecraft mc = Minecraft.getInstance();
		RadialMenuScreen.RadialItem[] items = new RadialMenuScreen.RadialItem[9];

		for (int i = 0; i < 9; i++) {
			int j = i;
			items[i] = new RadialItemRecord(
					Component.translatable("controlify.radial.hotbar", Component.literal(Integer.toString(j + 1))),
					getIconForHotbar(i, true),
					() -> {
						CreativeModeInventoryScreen.handleHotbarLoadOrSave(mc, j, false, true);
						return true;
					},
					CUtil.rl("hotbar_save/" + j)
			);
		}

		return new RadialPage(
			Component.translatable("controlify.radial.hotbar_save_hint"),
			items
		);
	}

	public static RadialPage createHotbarLoad() {
		Minecraft mc = Minecraft.getInstance();
		RadialMenuScreen.RadialItem[] items = new RadialMenuScreen.RadialItem[9];

		for (int i = 0; i < items.length; i++) {
			int j = i;
			items[i] = new RadialItemRecord(
					Component.translatable("controlify.radial.hotbar", Component.literal(Integer.toString(j + 1))),
					getIconForHotbar(i, true),
					() -> {
						CreativeModeInventoryScreen.handleHotbarLoadOrSave(mc, j, true, false);
						return true;
					},
					CUtil.rl("hotbar_load/" + j)
			);
		}

		return new RadialPage(
			Component.translatable("controlify.radial.hotbar_load_hint"),
			items
		);
	}

	public static RadialMenuScreen.RadialItem[] createHotbarItemSelect() {
		Minecraft mc = Minecraft.getInstance();
		RadialMenuScreen.RadialItem[] items = new RadialMenuScreen.RadialItem[9];

		for (int i = 0; i < items.length; i++) {
			int slot = i;

			ItemStack stack = mc.player.getInventory().getItem(slot);

			items[i] = new RadialItemRecord(
					stack.getDisplayName(),
					getIconForItem(mc.player.getInventory().getItem(slot)),
					() -> {
						mc.player.getInventory().setSelectedSlot(slot);
						return true;
					},
					CUtil.rl("hotbar_item_select/" + slot)
			);
		}

		return items;
	}

	public static RadialMenuScreen.RadialItem[] createDebug(ControllerImpl controller) {
		return List.of(
				ControlifyActions.TOGGLE_DEBUG_MENU,
				ControlifyActions.TOGGLE_DEBUG_MENU_FPS,
				ControlifyActions.TOGGLE_DEBUG_MENU_NET,
				ControlifyActions.TOGGLE_DEBUG_MENU_PROF,
				ControlifyActions.DEBUG_RELOAD_CHUNKS,
				ControlifyActions.DEBUG_TOGGLE_CHUNK_BORDERS,
				ControlifyActions.DEBUG_TOGGLE_ADVANCED_TOOLTIPS,
				ControlifyActions.DEBUG_TOGGLE_ENTITY_HITBOXES,
				ControlifyActions.DEBUG_RELOAD_RESOURCE_PACKS,
				ControlifyActions.DEBUG_CLEAR_CHAT,
				ControlifyActions.DEBUG_START_STOP_PROFILING
		).stream()
				.map(ActionAccessor::actionId)
				.map(id -> getItemForAction(id, controller))
				.toArray(RadialMenuScreen.RadialItem[]::new);
	}

	private static RadialIcon getIconForHotbar(int hotbarIndex, boolean showNumbers) {
		Minecraft mc = Minecraft.getInstance();
		Hotbar hotbar = mc.getHotbarManager().get(hotbarIndex);

		List<ItemStack> hotbarItems = hotbar.load(mc.player.registryAccess());

		for (int i = 0; i < 9; i++) {
			ItemStack stack = hotbarItems.get(i);

			if (!stack.is(Items.AIR)) {
				RadialIcon icon = getIconForItem(stack);
				return showNumbers
						? icon.withOverlay(Component.literal(Integer.toString(hotbarIndex + 1)))
						: icon;
			}
		}

		return showNumbers
				? RadialIcon.EMPTY.withOverlay(Component.literal(Integer.toString(hotbarIndex + 1)))
				: RadialIcon.EMPTY;
	}

	private static RadialIcon getIconForItem(ItemStack stack) {
		Identifier model = stack.get(DataComponents.ITEM_MODEL);
		return model != null ? RadialIcon.model(model) : RadialIcon.EMPTY;
	}

	private static RadialMenuScreen.RadialItem getItemForAction(Identifier id, ControllerImpl controller) {
		var action = controller.input().getAction(id);
		RadialIconManager radialIconManager = Controlify.instance().radialIconManager();

		if (action == null || !radialIconManager.isRadialCandidate(action.spec().id())) {
			CUtil.LOGGER.warn("Action {} does not exist or is not a radial candidate", action);
			return EMPTY_ACTION;
		}

		return new RadialItemRecord(
				action.spec().name(),
				radialIconManager.getIcon(action.spec().id()),
				() -> {
					var currentAction = controller.input().getAction(id);
					if (currentAction == null) {
						return false;
					}
					currentAction.state().firePulse();
					return true;
				},
				id
		);
	}

	public record RadialPage(Component name, RadialMenuScreen.RadialItem[] items) {
	}

	private record RadialItemRecord(Component name, RadialIcon icon, Supplier<Boolean> action, Identifier id) implements RadialMenuScreen.RadialItem {
		@Override
		public boolean playAction() {
			return action.get();
		}

		@Override
		public boolean equals(Object obj) {
			if (this == obj) {
				return true;
			}
			if (obj instanceof RadialItemRecord record) {
				return id.equals(record.id);
			}
			return false;
		}
	}

	private static class GameModeItem implements RadialMenuScreen.RadialItem {
		private final GameType gameType;
		private final Component name;
		private final RadialIcon icon;
		private final String command;

		public GameModeItem(GameType gameType) {
			this.gameType = gameType;
			this.name = gameType.getShortDisplayName();
			Identifier iconId = switch (gameType) {
				case CREATIVE -> BuiltInRegistries.ITEM.getKey(Items.GRASS_BLOCK);
				case SURVIVAL -> BuiltInRegistries.ITEM.getKey(Items.IRON_SWORD);
				case ADVENTURE -> BuiltInRegistries.ITEM.getKey(Items.MAP);
				case SPECTATOR -> BuiltInRegistries.ITEM.getKey(Items.ENDER_EYE);
			};
			this.icon = RadialIcon.model(iconId);
			this.command = switch (gameType) {
				case CREATIVE -> "gamemode creative";
				case SURVIVAL -> "gamemode survival";
				case ADVENTURE -> "gamemode adventure";
				case SPECTATOR -> "gamemode spectator";
			};
		}

		@Override
		public Component name() {
			return name;
		}

		@Override
		public RadialIcon icon() {
			return icon;
		}

		@Override
		public boolean playAction() {
			Minecraft client = Minecraft.getInstance();
			if (client.gameMode != null && client.player != null) {
				if (client.canSwitchGameMode()
					&& GameModeCommand.PERMISSION_CHECK.check(client.player.permissions())
					&& client.gameMode.getPlayerMode() != gameType) {
					client.player.connection.sendCommand(command);
					return true;
				}
			}

			return false;
		}
	}

}
