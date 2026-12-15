/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/// Suggests how to finish the word being typed, so a controller player types less.
///
/// Words come from, in order of preference: what the player has sent before,
/// the names of players online, and a built-in list of common chat and Minecraft words.
public final class WordSuggestions {
	private static final int SCORE_HISTORY = 3000;
	private static final int SCORE_PLAYER = 2000;
	private static final int SCORE_COMMON = 1000;

	/// Common chat and Minecraft words, most likely first.
	private static final List<String> COMMON_WORDS = List.copyOf(new LinkedHashSet<>(List.of((
			"the you and to it is that what for in this have are can not but with just was get yes yeah no "
					+ "okay ok lol here there where when how why who going come coming want need know think like "
					+ "good great nice thanks thank please sorry help wait follow back home base now later soon "
					+ "again first next right left down over around under inside outside near far about they them "
					+ "their your my me we our us he she his her all some any more much many one two three got make "
					+ "made build building built find found look looking see saw give take bring put use used let "
					+ "try trying keep stop start done ready still already really very maybe probably everyone anyone "
					+ "someone something anything nothing everything time day night morning tonight tomorrow today "
					+ "world server game play playing friend friends hello hey bye welcome awesome cool fun funny wow "
					+ "oops careful danger dead died die respawn spawn village villager villagers trade trading "
					+ "diamond diamonds iron gold emerald emeralds netherite redstone coal copper stone cobblestone "
					+ "wood planks sticks torch torches crafting table furnace chest chests pickaxe sword axe shovel "
					+ "armor shield bow arrows food bread steak sheep cow pig chicken horse wolf cat creeper creepers "
					+ "zombie zombies skeleton skeletons spider enderman ender dragon wither nether portal end "
					+ "stronghold fortress bastion mansion temple mine mining cave caves farm farming wheat seeds "
					+ "water lava bed beds house tower bridge path road boat minecart rail rails enchant enchanting "
					+ "enchanted potion potions brewing blaze rods pearls eye elytra shulker beacon totem mending "
					+ "coordinates coords level levels inventory hotbar stack block blocks items item loot mob mobs "
					+ "kill killed fight attack run hide safe lost after before because then than also too only even "
					+ "well which would could should will don't can't i'm it's that's let's i'll you're we're didn't "
					+ "doesn't isn't won't"
	).split(" "))));

	private @Nullable String lastText;
	private List<String> lastResult = List.of();

	/// Suggestions for the word that ends at the cursor, best first.
	/// Remembers the last answer, so calling it every frame is cheap.
	public List<String> suggest(@Nullable String textBeforeCursor, int max) {
		if (textBeforeCursor == null) {
			this.lastText = null;
			this.lastResult = List.of();
			return this.lastResult;
		}
		if (!textBeforeCursor.equals(this.lastText)) {
			this.lastText = textBeforeCursor;
			this.lastResult = compute(textBeforeCursor, max);
		}
		return this.lastResult;
	}

	/// The part of the current word already typed, which accepting a suggestion replaces.
	public static String currentPrefix(String textBeforeCursor) {
		int start = textBeforeCursor.length();
		while (start > 0 && isWordChar(textBeforeCursor.charAt(start - 1))) {
			start--;
		}
		return textBeforeCursor.substring(start);
	}

	private static List<String> compute(String text, int max) {
		// Commands have their own suggestions.
		if (text.startsWith("/")) {
			return List.of();
		}
		String prefix = currentPrefix(text);
		if (prefix.isEmpty()) {
			return List.of();
		}
		String lowerPrefix = prefix.toLowerCase(Locale.ROOT);

		Map<String, Candidate> candidates = new HashMap<>();
		Minecraft minecraft = Minecraft.getInstance();

		// Words the player has sent before, more often sent first.
		for (String message : minecraft.gui.hud.getChat().getRecentChat()) {
			if (message.startsWith("/")) continue;
			for (String word : splitWords(message)) {
				if (word.length() < 2) continue;
				String key = word.toLowerCase(Locale.ROOT);
				Candidate existing = candidates.get(key);
				if (existing == null) {
					candidates.put(key, new Candidate(key, SCORE_HISTORY + 1, false));
				} else {
					existing.score++;
				}
			}
		}

		ClientPacketListener connection = minecraft.getConnection();
		if (connection != null) {
			for (PlayerInfo player : connection.getOnlinePlayers()) {
				String name = player.getProfile().name();
				if (name == null || name.isEmpty()) continue;
				String key = name.toLowerCase(Locale.ROOT);
				Candidate existing = candidates.get(key);
				if (existing == null || existing.score < SCORE_PLAYER) {
					candidates.put(key, new Candidate(name, SCORE_PLAYER, true));
				} else {
					// keep the history score, but spell the name as the player does
					candidates.put(key, new Candidate(name, existing.score, true));
				}
			}
		}

		for (int i = 0; i < COMMON_WORDS.size(); i++) {
			String word = COMMON_WORDS.get(i);
			candidates.putIfAbsent(word, new Candidate(word, SCORE_COMMON - i, false));
		}

		List<Candidate> matches = new ArrayList<>();
		for (Map.Entry<String, Candidate> entry : candidates.entrySet()) {
			String key = entry.getKey();
			if (key.length() > lowerPrefix.length() && key.startsWith(lowerPrefix)) {
				matches.add(entry.getValue());
			}
		}
		matches.sort((a, b) -> b.score != a.score ? Integer.compare(b.score, a.score) : a.word.compareTo(b.word));

		List<String> result = new ArrayList<>(Math.min(max, matches.size()));
		Set<String> seen = new LinkedHashSet<>();
		for (Candidate candidate : matches) {
			if (result.size() >= max) break;
			String word = candidate.isName ? candidate.word : matchCase(candidate.word, prefix);
			if (seen.add(word)) {
				result.add(word);
			}
		}
		return List.copyOf(result);
	}

	/// Follows the case the player started typing in: "He" gives "Hello", "HE" gives "HELLO".
	private static String matchCase(String word, String prefix) {
		if (prefix.length() > 1 && prefix.equals(prefix.toUpperCase(Locale.ROOT)) && !prefix.equals(prefix.toLowerCase(Locale.ROOT))) {
			return word.toUpperCase(Locale.ROOT);
		}
		if (Character.isUpperCase(prefix.charAt(0))) {
			return Character.toUpperCase(word.charAt(0)) + word.substring(1);
		}
		return word;
	}

	private static List<String> splitWords(String message) {
		List<String> words = new ArrayList<>();
		int start = -1;
		for (int i = 0; i <= message.length(); i++) {
			boolean wordChar = i < message.length() && isWordChar(message.charAt(i));
			if (wordChar && start < 0) {
				start = i;
			} else if (!wordChar && start >= 0) {
				words.add(message.substring(start, i));
				start = -1;
			}
		}
		return words;
	}

	private static boolean isWordChar(char ch) {
		return Character.isLetterOrDigit(ch) || ch == '\'' || ch == '_';
	}

	private static final class Candidate {
		final String word;
		int score;
		final boolean isName;

		Candidate(String word, int score, boolean isName) {
			this.word = word;
			this.score = score;
			this.isName = isName;
		}
	}
}
