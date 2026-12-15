/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.screen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.isxander.controlify.impl.gui.radial.RadialIcon;
import dev.isxander.controlify.impl.utils.CUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/// Commands for the quick chat wheel, kept for each server: the ones the player pinned from chat,
/// then the ones they send most, so the wheel fills itself without a setup screen.
///
/// A command that ends in a space, such as {@code /tp }, is a starter: picking it opens
/// chat with the command typed, ready for the last word.
public final class CommandWheel {
	public static final int MAX_ITEMS = 8;
	/// How many times a command must be sent before the wheel offers it unpinned.
	private static final int MIN_USES = 2;
	private static final int MAX_TRACKED = 50;
	private static final String FILE_NAME = "controlify-command-wheel.json";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static @Nullable Store store;

	private CommandWheel() {
	}

	/// Tidies a command as it will be stored: one space between words, and a single trailing
	/// space kept when there was one, which marks a starter.
	public static String normalize(String text) {
		boolean starter = !text.isEmpty() && Character.isWhitespace(text.charAt(text.length() - 1));
		String collapsed = text.trim().replaceAll("\\s+", " ");
		return starter && !collapsed.isEmpty() ? collapsed + " " : collapsed;
	}

	public static boolean isCommand(String text) {
		String normalized = normalize(text);
		return normalized.length() > 1 && normalized.startsWith("/");
	}

	public static boolean isPinned(String text) {
		return server().pinned.contains(normalize(text));
	}

	/// Pins the command, or unpins it if it is already pinned. Returns false when the wheel is
	/// full and nothing changed.
	public static boolean togglePin(String text) {
		if (!isCommand(text)) return false;
		String command = normalize(text);
		ServerCommands commands = server();
		if (!commands.pinned.remove(command)) {
			if (commands.pinned.size() >= MAX_ITEMS) return false;
			commands.pinned.add(command);
		}
		save();
		return true;
	}

	/// Counts a command the player sent, for the most-used part of the wheel.
	public static void recordUse(String text) {
		if (!isCommand(text)) return;
		String command = normalize(text).trim();
		ServerCommands commands = server();
		commands.uses.merge(command, 1, Integer::sum);
		if (commands.uses.size() > MAX_TRACKED) {
			// Forget the least used.
			commands.uses.entrySet().stream()
					.min(Map.Entry.comparingByValue())
					.map(Map.Entry::getKey)
					.ifPresent(commands.uses::remove);
		}
		save();
	}

	/// The wheel's commands: pinned first, in the order pinned, then the most used.
	public static RadialMenuScreen.RadialItem[] items() {
		ServerCommands commands = server();
		List<RadialMenuScreen.RadialItem> items = new ArrayList<>();
		for (String command : commands.pinned) {
			if (items.size() >= MAX_ITEMS) break;
			items.add(new CommandItem(command));
		}
		commands.uses.entrySet().stream()
				.filter(entry -> entry.getValue() >= MIN_USES)
				.filter(entry -> !commands.pinned.contains(entry.getKey()) && !commands.pinned.contains(entry.getKey() + " "))
				.sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
				.limit(Math.max(0, MAX_ITEMS - items.size()))
				.forEach(entry -> items.add(new CommandItem(entry.getKey())));
		return items.toArray(RadialMenuScreen.RadialItem[]::new);
	}

	private static String serverKey() {
		Minecraft minecraft = Minecraft.getInstance();
		ServerData current = minecraft.getCurrentServer();
		if (current != null) return current.ip.toLowerCase(Locale.ROOT);
		return minecraft.isLocalServer() ? "singleplayer" : "unknown";
	}

	private static ServerCommands server() {
		return load().servers.computeIfAbsent(serverKey(), key -> new ServerCommands());
	}

	private static Path file() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(FILE_NAME);
	}

	private static Store load() {
		if (store != null) return store;
		Path path = file();
		Store loaded = null;
		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path)) {
				loaded = GSON.fromJson(reader, Store.class);
			} catch (IOException | JsonParseException e) {
				CUtil.LOGGER.error("Could not read the command wheel from {}", e, path);
			}
		}
		store = loaded != null ? loaded.tidy() : new Store();
		return store;
	}

	private static void save() {
		Path path = file();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path)) {
				GSON.toJson(load(), writer);
			}
		} catch (IOException e) {
			CUtil.LOGGER.error("Could not save the command wheel to {}", e, path);
		}
	}

	private static final class Store {
		Map<String, ServerCommands> servers = new LinkedHashMap<>();

		Store tidy() {
			if (this.servers == null) this.servers = new LinkedHashMap<>();
			this.servers.values().forEach(ServerCommands::tidy);
			return this;
		}
	}

	private static final class ServerCommands {
		List<String> pinned = new ArrayList<>();
		Map<String, Integer> uses = new LinkedHashMap<>();

		void tidy() {
			if (this.pinned == null) this.pinned = new ArrayList<>();
			if (this.uses == null) this.uses = new LinkedHashMap<>();
		}
	}

	private record CommandItem(String command) implements RadialMenuScreen.RadialItem {
		private boolean starter() {
			return this.command.endsWith(" ");
		}

		@Override
		public Component name() {
			String shown = this.command.trim();
			return Component.literal(this.starter() ? shown + " …" : shown);
		}

		@Override
		public RadialIcon icon() {
			return icon(this.starter() ? Items.WRITABLE_BOOK : Items.COMMAND_BLOCK);
		}

		@Override
		public boolean playAction() {
			Minecraft minecraft = Minecraft.getInstance();
			LocalPlayer player = minecraft.player;
			if (player == null) return false;

			if (this.starter()) {
				// Open chat with the command typed, so the server's suggestions show for the last word.
				minecraft.gui.setScreen(new ChatScreen(this.command, false));
				return true;
			}

			minecraft.gui.hud.getChat().addRecentChat(this.command);
			player.connection.sendCommand(this.command.substring(1));
			recordUse(this.command);
			return true;
		}

		private static RadialIcon icon(Item item) {
			return RadialIcon.model(BuiltInRegistries.ITEM.getKey(item));
		}
	}
}
