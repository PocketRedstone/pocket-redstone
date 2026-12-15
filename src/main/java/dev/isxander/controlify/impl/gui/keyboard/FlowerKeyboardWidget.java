/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.keyboard;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import dev.isxander.controlify.api.action.ActionAccessor;
import dev.isxander.controlify.api.controller.Controller;
import dev.isxander.controlify.api.gui.font.ActionGlyphs;
import dev.isxander.controlify.api.gui.keyboard.InputTarget;
import dev.isxander.controlify.api.gui.keyboard.KeyboardLayouts;
import dev.isxander.controlify.api.screenop.ScreenContext;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.controller.ControllerImpl;
import dev.isxander.controlify.impl.gui.screen.CommandWheel;
import dev.isxander.controlify.impl.screenop.behaviours.vanilla.ChatScreenBehaviour;
import dev.isxander.controlify.impl.utils.HoldRepeatHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/// A compact on-screen keyboard built for thumbs, not for a pointer.
///
/// The left stick points at one of eight petals and the face buttons type the four
/// characters on that petal, so any character is one tilt and one press away.
/// With the stick centred, the face buttons do the common jobs: A space, X delete,
/// Y Tab (or the first command suggestion) and B close. LT is shift, RT numbers and symbols,
/// Start sends.
///
/// The right stick picks from the suggestion strip: the server's suggestions while a command
/// has any, three at a time with down for more, otherwise suggested words. In chat the View
/// button lists the server's commands, RB steps through the links in chat, and LB pins the
/// command being typed to the quick chat wheel.
///
/// The stick, face buttons, triggers and d-pad belong to the
/// {@link dev.isxander.controlify.api.action.BuiltinActionLayers#KEYBOARD_WHEEL} layer while this
/// keyboard is focused, so the screen behind it never moves focus or closes by accident.
public class FlowerKeyboardWidget extends KeyboardWidget {
	/// Petals clockwise from the top; each holds its characters clockwise from the top:
	/// top (Y), right (B), bottom (A), left (X).
	private static final String[] LETTERS = {"abcd", "efgh", "ijkl", "mnop", "qrst", "uvwx", "yz.,", "?!'/"};
	private static final String[] SYMBOLS = {"1234", "5678", "90.#", "-_+=", "()[]", "*&%$", ":;\"~", "<>@|"};
	/// Labels for the centre, in the same top, right, bottom, left order.
	private static final String[] CENTRE = {"⇥", "×", "␣", "⌫"};

	private static final int TAP_TICKS = 6;
	private static final float MIN_TILT = 0.5f;
	private static final int MAX_SUGGESTIONS = 3;
	private static final int LINK_SCAN_TICKS = 10;
	/// Links whose centres are this close vertically are on the same chat line.
	private static final int LINE_TOLERANCE = 3;
	/// Chat lines moved per right stick flick while reading chat; a mouse wheel notch moves 7.
	private static final int CHAT_SCROLL_LINES = 3;
	private static final int COLOR_LINK = 0xFFFFD54A;
	private static final int COLOR_LINK_FILL = 0x40FFD54A;
	/// Which right stick flick picks each suggestion, best suggestion first.
	private static final ActionAccessor[] SUGGESTION_ACTIONS = {
			ControlifyActions.GUI_SECONDARY_NAVI_RIGHT,
			ControlifyActions.GUI_SECONDARY_NAVI_UP,
			ControlifyActions.GUI_SECONDARY_NAVI_LEFT,
	};

	private static final int COLOR_BAND = 0xA0000000;
	private static final int COLOR_PETAL = 0xC0303030;
	private static final int COLOR_PETAL_EDGE = 0xFF5A5A5A;
	private static final int COLOR_SELECTED = 0xE0385C9C;
	private static final int COLOR_SELECTED_EDGE = 0xFFFFFFFF;
	private static final int COLOR_CENTRE = 0xC0181818;
	private static final int COLOR_TEXT = 0xFFFFFFFF;
	private static final int COLOR_DIM_TEXT = 0xFFAAAAAA;
	private static final int COLOR_LOCKED = 0xFFFFD54A;
	private static final int COLOR_SUGGESTION = 0xFF9FE0FF;

	private int selectedPetal = -1;

	private boolean capsLock;
	private boolean symbolsLock;
	private final TapToggle shiftTap = new TapToggle();
	private final TapToggle symbolsTap = new TapToggle();
	private boolean shiftHeld, symbolsHeld;

	private boolean deleteHeld;
	private final HoldRepeatHelper deleteRepeat = new HoldRepeatHelper(10, 2);

	private final WordSuggestions wordSuggestions = new WordSuggestions();
	private List<String> suggestions = List.of();

	/// The server's suggestions when the strip shows them; empty when it shows words.
	private List<Suggestion> serverStrip = List.of();
	private int stripPage;

	private boolean commandMode;
	private List<String> commands = List.of();
	private int commandIndex;
	private final HoldRepeatHelper commandStickRepeat = new HoldRepeatHelper(6, 2);

	private boolean linkMode;
	private List<ChatLinkFinder.Link> links = List.of();
	private int linkIndex;
	private int linkCount;
	private int linkScanCooldown;
	private final HoldRepeatHelper linkStickRepeat = new HoldRepeatHelper(6, 3);

	private @Nullable String chatText;
	private PinState pinState = PinState.NONE;

	private final List<Hint> flowerHints;
	private final Hint commandsHint;
	private final Hint linksHint;
	private final Hint pinHint;
	private final Hint unpinHint;
	private final List<Hint> commandHints;
	private final List<Hint> linkHints;
	private final Component[] suggestionGlyphs;
	private final Component moreGlyph;

	public FlowerKeyboardWidget(int x, int y, int width, int height, KeyboardLayoutWithId layout, InputTarget inputConsumer) {
		super(x, y, width, height, layout, inputConsumer);
		// Server addresses are mostly digits and dots, so start on the numbers page.
		this.symbolsLock = KeyboardLayouts.SERVER_IP.equals(layout.id());
		this.flowerHints = List.of(
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_SHIFT), Component.translatable("controlify.keyboard.flower.shift")),
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_SYMBOLS), Component.translatable("controlify.keyboard.flower.symbols")),
				new Hint(ActionGlyphs.action(ControlifyActions.GUI_KEYBOARD_ENTER), Component.translatable("controlify.keyboard.flower.send")),
				new Hint(glyphs(ControlifyActions.KEYBOARD_CURSOR_LEFT, ControlifyActions.KEYBOARD_CURSOR_RIGHT), Component.translatable("controlify.keyboard.flower.cursor")),
				new Hint(glyphs(ControlifyActions.KEYBOARD_HISTORY_UP, ControlifyActions.KEYBOARD_HISTORY_DOWN), Component.translatable("controlify.keyboard.flower.history"))
		);
		this.commandsHint = new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_COMMANDS), Component.translatable("controlify.keyboard.flower.commands"));
		this.commandHints = List.of(
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_KEY_SOUTH), Component.translatable("controlify.keyboard.flower.insert")),
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_KEY_EAST), Component.translatable("controlify.keyboard.flower.back")),
				new Hint(glyphs(ControlifyActions.KEYBOARD_HISTORY_UP, ControlifyActions.KEYBOARD_HISTORY_DOWN), Component.translatable("controlify.keyboard.flower.move"))
		);
		this.linksHint = new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_LINKS), Component.translatable("controlify.keyboard.flower.links"));
		this.pinHint = new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_PIN_COMMAND), Component.translatable("controlify.keyboard.flower.pin"));
		this.unpinHint = new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_PIN_COMMAND), Component.translatable("controlify.keyboard.flower.unpin"));
		this.linkHints = List.of(
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_KEY_SOUTH), Component.translatable("controlify.keyboard.flower.insert")),
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_KEY_EAST), Component.translatable("controlify.keyboard.flower.back")),
				new Hint(Component.empty()
						.append(ActionGlyphs.action(ControlifyActions.KEYBOARD_HISTORY_UP))
						.append(ActionGlyphs.action(ControlifyActions.KEYBOARD_HISTORY_DOWN))
						.append(ActionGlyphs.action(ControlifyActions.KEYBOARD_CURSOR_LEFT))
						.append(ActionGlyphs.action(ControlifyActions.KEYBOARD_CURSOR_RIGHT)),
						Component.translatable("controlify.keyboard.flower.move")),
				new Hint(glyphs(ControlifyActions.GUI_SECONDARY_NAVI_UP, ControlifyActions.GUI_SECONDARY_NAVI_DOWN),
						Component.translatable("controlify.keyboard.flower.scroll"))
		);
		this.suggestionGlyphs = new Component[SUGGESTION_ACTIONS.length];
		for (int i = 0; i < SUGGESTION_ACTIONS.length; i++) {
			this.suggestionGlyphs[i] = ActionGlyphs.action(SUGGESTION_ACTIONS[i]);
		}
		this.moreGlyph = ActionGlyphs.action(ControlifyActions.GUI_SECONDARY_NAVI_DOWN);
	}

	private enum PinState { NONE, PIN, UNPIN }

	private static Component glyphs(ActionAccessor first, ActionAccessor second) {
		return Component.empty().append(ActionGlyphs.action(first)).append(ActionGlyphs.action(second));
	}

	/// How tall the keyboard should be on a screen of this height: big enough to read on a
	/// handheld, small enough to leave the chat visible.
	public static int preferredHeight(int screenHeight) {
		int preferred = Mth.clamp(Math.round(screenHeight * 0.42f), 96, 150);
		return Math.min(preferred, Math.round(screenHeight * 0.6f));
	}

	/// Whether the given screen's focused element is a flower keyboard, which makes the
	/// keyboard wheel action layer active.
	public static boolean isFocusedOn(@Nullable Screen screen) {
		return screen != null
				&& screen.getFocused() instanceof FlowerKeyboardWidget keyboard
				&& keyboard.visible
				&& keyboard.active;
	}

	@Override
	protected void arrangeKeys(KeyboardLayout layout) {
		// The flower draws its own petals instead of a grid of keys.
	}

	/// Having no child keys, the flower takes focus itself.
	@Override
	public @Nullable ComponentPath nextFocusPath(@NonNull FocusNavigationEvent event) {
		return this.isFocused() ? null : ComponentPath.leaf(this);
	}

	private boolean isShiftedNow() {
		return this.capsLock != this.shiftHeld;
	}

	private boolean isSymbolsNow() {
		return this.symbolsLock != this.symbolsHeld;
	}

	private String[] currentPage() {
		return this.isSymbolsNow() ? SYMBOLS : LETTERS;
	}

	@Override
	public void handleInteraction(@NonNull ScreenContext<?> screen, @NonNull Controller controller, @NonNull Runnable next) {
		var impl = (ControllerImpl) controller;
		InputTarget target = this.getInputTarget();

		if (this.commandMode) {
			this.handleCommandList(screen, impl, target);
			next.run();
			return;
		}
		if (this.linkMode) {
			this.handleLinks(screen, impl);
			next.run();
			return;
		}

		// The suggestion strip: the server's suggestions while a command has any, else words.
		List<Suggestion> server = serverSuggestions(screen.screen());
		if (server != this.serverStrip) {
			this.serverStrip = server;
			this.stripPage = 0;
		}
		this.suggestions = server.isEmpty()
				? this.wordSuggestions.suggest(target.textBeforeCursor(), MAX_SUGGESTIONS)
				: List.of();
		this.refreshChatState(screen.screen());

		this.updateSelectedPetal(screen, impl);

		// Shift and symbols: hold for one character, tap to lock.
		this.shiftHeld = ControlifyActions.KEYBOARD_SHIFT.on(controller).latch().isLatchActive();
		this.symbolsHeld = ControlifyActions.KEYBOARD_SYMBOLS.on(controller).latch().isLatchActive();
		ControlifyActions.KEYBOARD_SHIFT.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_SYMBOLS.on(controller).pulse().consumeAllPulses();
		if (this.shiftTap.update(this.shiftHeld)) {
			this.capsLock = !this.capsLock;
			screen.playClickSound();
		}
		if (this.symbolsTap.update(this.symbolsHeld)) {
			this.symbolsLock = !this.symbolsLock;
			screen.playClickSound();
		}
		if (ControlifyActions.GUI_ABSTRACT_ACTION_3.on(controller).pulse().consumeAllPulses()) {
			this.capsLock = !this.capsLock;
			screen.playClickSound();
		}

		// Face buttons, in petal order: top, right, bottom, left.
		boolean[] pressed = {
				ControlifyActions.KEYBOARD_KEY_NORTH.on(controller).pulse().consumeAllPulses(),
				ControlifyActions.KEYBOARD_KEY_EAST.on(controller).pulse().consumeAllPulses(),
				ControlifyActions.KEYBOARD_KEY_SOUTH.on(controller).pulse().consumeAllPulses(),
				ControlifyActions.KEYBOARD_KEY_WEST.on(controller).pulse().consumeAllPulses(),
		};
		for (int slot = 0; slot < 4; slot++) {
			if (!pressed[slot]) continue;
			if (this.selectedPetal >= 0) {
				this.typeChar(target, this.currentPage()[this.selectedPetal].charAt(slot));
			} else {
				switch (slot) {
					case 0 -> {
						// Y picks the first suggestion on show for a command; elsewhere it is Tab.
						if (!this.serverStrip.isEmpty()) {
							this.applyServerSuggestion(screen, this.stripPage * MAX_SUGGESTIONS);
						} else {
							target.acceptKeyCode(InputConstants.KEY_TAB, 0, 0);
						}
					}
					case 1 -> {
						screen.screen().onClose();
						return;
					}
					case 2 -> this.typeChar(target, ' ');
					case 3 -> this.deleteHeld = true;
				}
			}
		}

		// Delete repeats while X stays held, as long as the press started with the stick centred.
		boolean deleteActive = this.deleteHeld && ControlifyActions.KEYBOARD_KEY_WEST.on(controller).latch().isLatchActive();
		if (!deleteActive) this.deleteHeld = false;
		if (this.deleteRepeat.shouldAction(deleteActive)) {
			target.acceptKeyCode(InputConstants.KEY_BACKSPACE, 0, 0);
		}

		if (ControlifyActions.GUI_KEYBOARD_ENTER.on(controller).pulse().consumeAllPulses()) {
			target.acceptKeyCode(InputConstants.KEY_RETURN, 0, 0);
		}

		while (ControlifyActions.KEYBOARD_HISTORY_UP.on(controller).pulse().consumePulse()) {
			target.acceptKeyCode(InputConstants.KEY_UP, 0, 0);
		}
		while (ControlifyActions.KEYBOARD_HISTORY_DOWN.on(controller).pulse().consumePulse()) {
			target.acceptKeyCode(InputConstants.KEY_DOWN, 0, 0);
		}
		while (ControlifyActions.KEYBOARD_CURSOR_LEFT.on(controller).pulse().consumePulse()) {
			if (target.supportsCursorMovement()) target.moveCursor(-1);
		}
		while (ControlifyActions.KEYBOARD_CURSOR_RIGHT.on(controller).pulse().consumePulse()) {
			if (target.supportsCursorMovement()) target.moveCursor(1);
		}

		if (ControlifyActions.KEYBOARD_COMMANDS.on(controller).pulse().consumeAllPulses()) {
			this.openCommandList(screen, target);
		}

		if (ControlifyActions.KEYBOARD_LINKS.on(controller).pulse().consumeAllPulses()) {
			this.openLinks(screen);
		}

		if (ControlifyActions.KEYBOARD_PIN_COMMAND.on(controller).pulse().consumeAllPulses() && this.pinState != PinState.NONE) {
			if (this.chatText != null && CommandWheel.togglePin(this.chatText)) {
				this.pinState = CommandWheel.isPinned(this.chatText) ? PinState.UNPIN : PinState.PIN;
				screen.playClickSound();
			}
		}

		// The strip: right stick right, up and left pick the three shown; down shows the next three.
		int pages = this.stripPages();
		if (pages > 1) {
			while (ControlifyActions.GUI_SECONDARY_NAVI_DOWN.on(controller).pulse().consumePulse()) {
				this.stripPage = (this.stripPage + 1) % pages;
				screen.playFocusChangeSound();
			}
		}
		for (int i = 0; i < SUGGESTION_ACTIONS.length; i++) {
			if (!SUGGESTION_ACTIONS[i].on(controller).pulse().consumeAllPulses()) continue;
			if (!this.serverStrip.isEmpty()) {
				this.applyServerSuggestion(screen, this.stripPage * MAX_SUGGESTIONS + i);
			} else if (i < this.suggestions.size()) {
				this.acceptSuggestion(target, this.suggestions.get(i));
				screen.playClickSound();
			}
		}

		next.run();
	}

	private static ChatScreenBehaviour.@Nullable Access chatAccess(Screen screen) {
		return screen instanceof ChatScreenBehaviour.Access access ? access : null;
	}

	/// The server's suggestions for the command in the chat box, best first.
	private static List<Suggestion> serverSuggestions(Screen screen) {
		ChatScreenBehaviour.Access access = chatAccess(screen);
		if (access == null) return List.of();
		ChatScreenBehaviour.CmdSuggestionsController suggestions = access.controlify$getSuggestionsController();
		return suggestions == null ? List.of() : suggestions.controlify$serverSuggestions();
	}

	private void applyServerSuggestion(ScreenContext<?> screen, int index) {
		ChatScreenBehaviour.Access access = chatAccess(screen.screen());
		if (access == null || index < 0 || index >= this.serverStrip.size()) return;
		ChatScreenBehaviour.CmdSuggestionsController suggestions = access.controlify$getSuggestionsController();
		if (suggestions != null && suggestions.controlify$applySuggestion(this.serverStrip.get(index))) {
			screen.playClickSound();
		}
	}

	private int stripPages() {
		return this.serverStrip.isEmpty() ? 1 : (this.serverStrip.size() + MAX_SUGGESTIONS - 1) / MAX_SUGGESTIONS;
	}

	/// What the strip shows now, up to three entries.
	private List<String> stripLabels() {
		if (this.serverStrip.isEmpty()) return this.suggestions;
		int from = Math.min(this.stripPage * MAX_SUGGESTIONS, this.serverStrip.size());
		int to = Math.min(from + MAX_SUGGESTIONS, this.serverStrip.size());
		return this.serverStrip.subList(from, to).stream().map(Suggestion::getText).toList();
	}

	/// Keeps the pin and links hints up to date. Links are counted every few ticks, as finding
	/// them lays out every chat line.
	private void refreshChatState(Screen screen) {
		ChatScreenBehaviour.Access access = chatAccess(screen);
		if (access == null) {
			this.chatText = null;
			this.pinState = PinState.NONE;
			this.linkCount = 0;
			return;
		}
		this.chatText = access.controlify$getInput().getValue();
		this.pinState = !CommandWheel.isCommand(this.chatText)
				? PinState.NONE
				: CommandWheel.isPinned(this.chatText) ? PinState.UNPIN : PinState.PIN;
		if (--this.linkScanCooldown <= 0) {
			this.linkScanCooldown = LINK_SCAN_TICKS;
			this.linkCount = access.controlify$findLinks().size();
		}
	}

	private void openLinks(ScreenContext<?> screen) {
		ChatScreenBehaviour.Access access = chatAccess(screen.screen());
		if (access == null) return;
		// Opens even with no links on screen: the right stick then scrolls back to find some.
		this.links = access.controlify$findLinks();
		this.linkCount = this.links.size();

		this.linkMode = true;
		this.linkIndex = 0;
		this.linkStickRepeat.reset();
		this.selectedPetal = -1;
		screen.playClickSound();
	}

	/// Reading chat: the right stick scrolls the history, the d-pad or left stick moves between
	/// links, A uses one, B or RB goes back.
	private void handleLinks(ScreenContext<?> screen, ControllerImpl controller) {
		ChatScreenBehaviour.Access access = chatAccess(screen.screen());
		if (access == null) {
			this.linkMode = false;
			return;
		}

		int scroll = 0;
		while (ControlifyActions.GUI_SECONDARY_NAVI_UP.on(controller).pulse().consumePulse()) scroll += CHAT_SCROLL_LINES;
		while (ControlifyActions.GUI_SECONDARY_NAVI_DOWN.on(controller).pulse().consumePulse()) scroll -= CHAT_SCROLL_LINES;
		if (scroll != 0) {
			Minecraft.getInstance().gui.hud.getChat().scrollChat(scroll);
		}

		// New messages and scrolling move the links: find the selected one again.
		ChatLinkFinder.Link previous = this.linkIndex >= 0 && this.linkIndex < this.links.size() ? this.links.get(this.linkIndex) : null;
		this.links = access.controlify$findLinks();
		this.linkCount = this.links.size();
		this.linkIndex = this.links.isEmpty() ? 0 : this.reselectLink(previous);

		int vertical = 0;
		int horizontal = 0;
		while (ControlifyActions.KEYBOARD_HISTORY_UP.on(controller).pulse().consumePulse()) vertical--;
		while (ControlifyActions.KEYBOARD_HISTORY_DOWN.on(controller).pulse().consumePulse()) vertical++;
		while (ControlifyActions.KEYBOARD_CURSOR_LEFT.on(controller).pulse().consumePulse()) horizontal--;
		while (ControlifyActions.KEYBOARD_CURSOR_RIGHT.on(controller).pulse().consumePulse()) horizontal++;

		float x = ControlifyActions.KEYBOARD_PETAL_RIGHT.on(controller).continuous().getContinuous()
				- ControlifyActions.KEYBOARD_PETAL_LEFT.on(controller).continuous().getContinuous();
		float y = ControlifyActions.KEYBOARD_PETAL_DOWN.on(controller).continuous().getContinuous()
				- ControlifyActions.KEYBOARD_PETAL_UP.on(controller).continuous().getContinuous();
		boolean tilted = Math.max(Math.abs(x), Math.abs(y)) > MIN_TILT;
		if (this.linkStickRepeat.shouldAction(tilted)) {
			if (Math.abs(y) >= Math.abs(x)) {
				vertical += y > 0 ? 1 : -1;
			} else {
				horizontal += x > 0 ? 1 : -1;
			}
		}

		int index = this.linkIndex;
		if (this.links.isEmpty()) vertical = horizontal = 0;
		for (int i = 0; i < Math.abs(vertical); i++) index = this.linkAcrossLines(index, Integer.signum(vertical));
		for (int i = 0; i < Math.abs(horizontal); i++) index = this.linkOnLine(index, Integer.signum(horizontal));
		if (index != this.linkIndex) {
			this.linkIndex = index;
			screen.playFocusChangeSound();
		}

		boolean use = ControlifyActions.KEYBOARD_KEY_SOUTH.on(controller).pulse().consumeAllPulses();
		boolean back = ControlifyActions.KEYBOARD_KEY_EAST.on(controller).pulse().consumeAllPulses()
				| ControlifyActions.KEYBOARD_LINKS.on(controller).pulse().consumeAllPulses();

		// Nothing else does anything while reading chat.
		ControlifyActions.KEYBOARD_KEY_NORTH.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_KEY_WEST.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_SHIFT.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_SYMBOLS.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_COMMANDS.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_PIN_COMMAND.on(controller).pulse().consumeAllPulses();
		ControlifyActions.GUI_KEYBOARD_ENTER.on(controller).pulse().consumeAllPulses();
		ControlifyActions.GUI_ABSTRACT_ACTION_3.on(controller).pulse().consumeAllPulses();
		ControlifyActions.GUI_SECONDARY_NAVI_DOWN.on(controller).pulse().consumeAllPulses();
		for (ActionAccessor action : SUGGESTION_ACTIONS) {
			action.on(controller).pulse().consumeAllPulses();
		}

		if (use && !this.links.isEmpty()) {
			this.linkMode = false;
			screen.playClickSound();
			access.controlify$clickLink(this.links.get(this.linkIndex).style());
		} else if (back) {
			this.linkMode = false;
			screen.playClickSound();
		}
	}

	private int reselectLink(ChatLinkFinder.@Nullable Link previous) {
		if (previous == null) return 0;
		int best = -1;
		int bestDistance = Integer.MAX_VALUE;
		for (int i = 0; i < this.links.size(); i++) {
			ChatLinkFinder.Link link = this.links.get(i);
			if (!link.style().equals(previous.style())) continue;
			int distance = Math.abs(link.centreY() - previous.centreY()) + Math.abs(link.centreX() - previous.centreX());
			if (distance < bestDistance) {
				best = i;
				bestDistance = distance;
			}
		}
		return best >= 0 ? best : Mth.clamp(this.linkIndex, 0, this.links.size() - 1);
	}

	/// The nearest link on the closest line above (-1) or below (1), or the same link if none.
	private int linkAcrossLines(int from, int direction) {
		ChatLinkFinder.Link current = this.links.get(from);
		int best = from;
		long bestScore = Long.MAX_VALUE;
		for (int i = 0; i < this.links.size(); i++) {
			ChatLinkFinder.Link link = this.links.get(i);
			int dy = link.centreY() - current.centreY();
			if (direction < 0 ? dy >= -LINE_TOLERANCE : dy <= LINE_TOLERANCE) continue;
			long score = Math.abs(dy) * 10_000L + Math.abs(link.centreX() - current.centreX());
			if (score < bestScore) {
				best = i;
				bestScore = score;
			}
		}
		return best;
	}

	/// The nearest link on the same line to the left (-1) or right (1), or the same link if none.
	private int linkOnLine(int from, int direction) {
		ChatLinkFinder.Link current = this.links.get(from);
		int best = from;
		int bestDistance = Integer.MAX_VALUE;
		for (int i = 0; i < this.links.size(); i++) {
			ChatLinkFinder.Link link = this.links.get(i);
			if (Math.abs(link.centreY() - current.centreY()) > LINE_TOLERANCE) continue;
			int dx = link.centreX() - current.centreX();
			if (direction < 0 ? dx >= 0 : dx <= 0) continue;
			if (Math.abs(dx) < bestDistance) {
				best = i;
				bestDistance = Math.abs(dx);
			}
		}
		return best;
	}

	/// Says what a link will do before it is used, since there is no hover to find out.
	private static Component describeClick(ChatLinkFinder.Link link) {
		ClickEvent event = link.style().getClickEvent();
		if (event instanceof ClickEvent.RunCommand run) {
			String command = run.command().startsWith("/") ? run.command() : "/" + run.command();
			return Component.translatable("controlify.keyboard.flower.link_run", command);
		}
		if (event instanceof ClickEvent.SuggestCommand suggest) {
			return Component.translatable("controlify.keyboard.flower.link_suggest", suggest.command());
		}
		if (event instanceof ClickEvent.OpenUrl url) {
			return Component.translatable("controlify.keyboard.flower.link_url", url.uri().toString());
		}
		if (event instanceof ClickEvent.CopyToClipboard copy) {
			return Component.translatable("controlify.keyboard.flower.link_copy", copy.value());
		}
		if (event instanceof ClickEvent.ShowDialog) {
			return Component.translatable("controlify.keyboard.flower.link_dialog");
		}
		if (event instanceof ClickEvent.ChangePage page) {
			return Component.translatable("controlify.keyboard.flower.link_page", page.page());
		}
		return Component.translatable("controlify.keyboard.flower.link_other");
	}

	private void updateSelectedPetal(ScreenContext<?> screen, ControllerImpl controller) {
		float x = ControlifyActions.KEYBOARD_PETAL_RIGHT.on(controller).continuous().getContinuous()
				- ControlifyActions.KEYBOARD_PETAL_LEFT.on(controller).continuous().getContinuous();
		float y = ControlifyActions.KEYBOARD_PETAL_DOWN.on(controller).continuous().getContinuous()
				- ControlifyActions.KEYBOARD_PETAL_UP.on(controller).continuous().getContinuous();
		float threshold = Math.max(MIN_TILT, controller.input().settings().buttonActivationThreshold);

		int petal = -1;
		if (x * x + y * y >= threshold * threshold) {
			// 0 is straight up, counting clockwise.
			float angle = Mth.wrapDegrees(Mth.RAD_TO_DEG * (float) Mth.atan2(y, x) - 90f) + 180f;
			petal = Mth.floor((angle + 22.5f) / 45f) % 8;
		}

		if (petal != this.selectedPetal) {
			this.selectedPetal = petal;
			if (petal >= 0) {
				screen.playFocusChangeSound();
			}
		}
	}

	private void typeChar(InputTarget target, char ch) {
		if (!target.supportsCharInput()) return;
		if (this.isShiftedNow()) {
			ch = Character.toUpperCase(ch);
		}
		int modifiers = Character.isUpperCase(ch) ? InputConstants.MOD_SHIFT : 0;
		target.acceptChar(ch, modifiers);
		// A held trigger counts as used, so letting go of it is not read as a tap.
		this.shiftTap.markUsed();
		this.symbolsTap.markUsed();
	}

	/// Replaces the part of the word already typed with the whole word, then a space.
	private void acceptSuggestion(InputTarget target, String word) {
		String text = target.textBeforeCursor();
		if (text == null || !target.supportsCharInput() || !target.supportsKeyCodeInput()) return;
		int typed = WordSuggestions.currentPrefix(text).length();
		for (int i = 0; i < typed; i++) {
			target.acceptKeyCode(InputConstants.KEY_BACKSPACE, 0, 0);
		}
		for (int i = 0; i < word.length(); i++) {
			char ch = word.charAt(i);
			target.acceptChar(ch, Character.isUpperCase(ch) ? InputConstants.MOD_SHIFT : 0);
		}
		target.acceptChar(' ', 0);
	}

	private void openCommandList(ScreenContext<?> screen, InputTarget target) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (!target.acceptsCommands() || connection == null) return;

		List<String> all = connection.getCommands().getRoot().getChildren().stream()
				.map(CommandNode::getName)
				.filter(name -> !name.isEmpty())
				.distinct()
				.sorted()
				.toList();

		// Typing "/te" first narrows the list to commands starting with "te".
		String text = target.textBeforeCursor();
		if (text != null && text.startsWith("/") && !text.contains(" ") && text.length() > 1) {
			String filter = text.substring(1).toLowerCase(Locale.ROOT);
			List<String> filtered = all.stream().filter(name -> name.toLowerCase(Locale.ROOT).startsWith(filter)).toList();
			if (!filtered.isEmpty()) {
				all = filtered;
			}
		}

		this.commands = all;
		this.commandIndex = 0;
		this.commandMode = true;
		this.commandStickRepeat.reset();
		this.selectedPetal = -1;
		screen.playClickSound();
	}

	private void handleCommandList(ScreenContext<?> screen, ControllerImpl controller, InputTarget target) {
		int move = 0;
		while (ControlifyActions.KEYBOARD_HISTORY_UP.on(controller).pulse().consumePulse()) move--;
		while (ControlifyActions.KEYBOARD_HISTORY_DOWN.on(controller).pulse().consumePulse()) move++;

		float y = ControlifyActions.KEYBOARD_PETAL_DOWN.on(controller).continuous().getContinuous()
				- ControlifyActions.KEYBOARD_PETAL_UP.on(controller).continuous().getContinuous();
		int stickDirection = y > MIN_TILT ? 1 : y < -MIN_TILT ? -1 : 0;
		if (this.commandStickRepeat.shouldAction(stickDirection != 0)) {
			move += stickDirection;
		}

		if (move != 0 && !this.commands.isEmpty()) {
			int newIndex = Mth.clamp(this.commandIndex + move, 0, this.commands.size() - 1);
			if (newIndex != this.commandIndex) {
				this.commandIndex = newIndex;
				screen.playFocusChangeSound();
			}
		}

		boolean use = ControlifyActions.KEYBOARD_KEY_SOUTH.on(controller).pulse().consumeAllPulses();
		boolean back = ControlifyActions.KEYBOARD_KEY_EAST.on(controller).pulse().consumeAllPulses()
				| ControlifyActions.KEYBOARD_COMMANDS.on(controller).pulse().consumeAllPulses();

		// Nothing else does anything while the list is open.
		ControlifyActions.KEYBOARD_KEY_NORTH.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_KEY_WEST.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_SHIFT.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_SYMBOLS.on(controller).pulse().consumeAllPulses();
		ControlifyActions.GUI_KEYBOARD_ENTER.on(controller).pulse().consumeAllPulses();
		ControlifyActions.GUI_ABSTRACT_ACTION_3.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_CURSOR_LEFT.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_CURSOR_RIGHT.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_LINKS.on(controller).pulse().consumeAllPulses();
		ControlifyActions.KEYBOARD_PIN_COMMAND.on(controller).pulse().consumeAllPulses();
		for (ActionAccessor action : SUGGESTION_ACTIONS) {
			action.on(controller).pulse().consumeAllPulses();
		}

		if (use && !this.commands.isEmpty()) {
			target.replaceText("/" + this.commands.get(this.commandIndex) + " ");
			this.commandMode = false;
			screen.playClickSound();
		} else if (back) {
			this.commandMode = false;
			screen.playClickSound();
		}
	}

	@Override
	protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		Font font = Minecraft.getInstance().font;
		graphics.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), COLOR_BAND);

		if (this.commandMode) {
			this.extractCommandList(graphics, font);
			this.extractHints(graphics, font, this.commandHints, this.getX() + this.getWidth() / 2 + 110);
			return;
		}
		if (this.linkMode) {
			this.extractLinks(graphics, font);
			this.extractHints(graphics, font, this.linkHints, this.getX() + this.getWidth() / 2 + 110);
			return;
		}

		int cx = this.getX() + this.getWidth() / 2;
		int cy = this.getY() + this.getHeight() / 2;
		float outer = this.getHeight() / 2f - 3;
		int petalRadius = Math.max(10, Math.round(outer * 0.27f));
		float petalDistance = outer - petalRadius;
		int centreRadius = Math.max(8, Math.round(petalDistance - petalRadius - 2));
		int spread = Math.max(6, Math.round(petalRadius * 0.55f));

		String[] page = this.currentPage();
		boolean shifted = this.isShiftedNow();

		// Backgrounds first, then all text on top.
		int[][] centres = new int[8][2];
		for (int i = 0; i < 8; i++) {
			double rad = Math.toRadians(i * 45 - 90);
			centres[i][0] = cx + (int) Math.round(Math.cos(rad) * petalDistance);
			centres[i][1] = cy + (int) Math.round(Math.sin(rad) * petalDistance);
			boolean selected = i == this.selectedPetal;
			int r = selected ? petalRadius + 2 : petalRadius;
			fillCircle(graphics, centres[i][0], centres[i][1], r + 1, selected ? COLOR_SELECTED_EDGE : COLOR_PETAL_EDGE);
			fillCircle(graphics, centres[i][0], centres[i][1], r, selected ? COLOR_SELECTED : COLOR_PETAL);
		}
		fillCircle(graphics, cx, cy, centreRadius + 1, this.selectedPetal < 0 ? COLOR_SELECTED_EDGE : COLOR_PETAL_EDGE);
		fillCircle(graphics, cx, cy, centreRadius, COLOR_CENTRE);

		for (int i = 0; i < 8; i++) {
			String chars = page[i];
			int color = i == this.selectedPetal || this.selectedPetal < 0 ? COLOR_TEXT : COLOR_DIM_TEXT;
			for (int slot = 0; slot < 4; slot++) {
				char ch = chars.charAt(slot);
				if (shifted) ch = Character.toUpperCase(ch);
				drawDiamondText(graphics, font, String.valueOf(ch), centres[i][0], centres[i][1], slot, spread, color);
			}
		}
		int centreSpread = Math.max(6, Math.min(spread, centreRadius - 6));
		int centreColor = this.selectedPetal < 0 ? COLOR_TEXT : COLOR_DIM_TEXT;
		for (int slot = 0; slot < 4; slot++) {
			drawDiamondText(graphics, font, CENTRE[slot], cx, cy, slot, centreSpread, centreColor);
		}

		// Hints down the right side.
		List<Hint> hints = new ArrayList<>(this.flowerHints);
		if (this.getInputTarget().acceptsCommands()) hints.add(this.commandsHint);
		if (this.chatText != null) hints.add(this.linksHint);
		if (this.pinState == PinState.PIN) hints.add(this.pinHint);
		if (this.pinState == PinState.UNPIN) hints.add(this.unpinHint);
		this.extractHints(graphics, font, hints, cx + Math.round(outer) + 8);

		// Mode and suggestions down the left side.
		int leftX = this.getX() + 6;
		int leftY = this.getY() + 4;
		int lineStep = font.lineHeight + 3;
		Component pageLabel = Component.translatable(this.isSymbolsNow() ? "controlify.keyboard.flower.symbols" : "controlify.keyboard.flower.letters");
		graphics.text(font, pageLabel, leftX, leftY, this.symbolsLock ? COLOR_LOCKED : COLOR_TEXT, true);
		if (this.capsLock) {
			graphics.text(font, Component.translatable("controlify.keyboard.flower.caps_on"), leftX + font.width(pageLabel) + 6, leftY, COLOR_LOCKED, true);
		}
		int suggestionY = leftY + lineStep + 4;
		int leftLimit = cx - Math.round(outer) - 6;
		List<String> labels = this.stripLabels();
		for (int i = 0; i < labels.size() && i < this.suggestionGlyphs.length; i++) {
			Component glyph = Component.empty().append(this.suggestionGlyphs[i]).append(" ");
			String label = fitText(font, labels.get(i), leftLimit - leftX - font.width(glyph));
			if (!label.isEmpty()) {
				graphics.text(font, Component.empty().append(glyph).append(Component.literal(label)), leftX, suggestionY, COLOR_SUGGESTION, true);
			}
			suggestionY += lineStep + 2;
		}
		int pages = this.stripPages();
		if (pages > 1) {
			Component more = Component.empty().append(this.moreGlyph).append(" ")
					.append(Component.translatable("controlify.keyboard.flower.more", this.stripPage + 1, pages));
			if (leftX + font.width(more) <= leftLimit) {
				graphics.text(font, more, leftX, suggestionY, COLOR_DIM_TEXT, true);
			}
		}
	}

	/// Shortens text with an ellipsis to fit a width, or gives an empty string if nothing fits.
	private static String fitText(Font font, String text, int width) {
		if (font.width(text) <= width) return text;
		int room = width - font.width("…");
		if (room <= 0) return "";
		String cut = font.plainSubstrByWidth(text, room);
		return cut.isEmpty() ? "" : cut + "…";
	}

	private void extractLinks(GuiGraphicsExtractor graphics, Font font) {
		int left = this.getX() + 8;
		int top = this.getY() + 6;
		int rowHeight = font.lineHeight + 4;
		int width = this.getWidth() / 2 + 90;

		if (this.links.isEmpty() || this.linkIndex >= this.links.size()) {
			graphics.text(font, Component.translatable("controlify.keyboard.flower.links_none_title"), left, top, COLOR_TEXT, true);
			graphics.text(font, Component.translatable("controlify.keyboard.flower.links_none"), left, top + rowHeight + 2, COLOR_DIM_TEXT, true);
			return;
		}
		ChatLinkFinder.Link link = this.links.get(this.linkIndex);

		graphics.text(font, Component.translatable("controlify.keyboard.flower.links_title", this.linkIndex + 1, this.links.size()), left, top, COLOR_TEXT, true);
		String description = fitText(font, describeClick(link).getString(), width - 8);
		graphics.text(font, Component.literal(description), left, top + rowHeight + 2, COLOR_SUGGESTION, true);

		// Mark the link in the chat above the keyboard.
		graphics.fill(link.left() - 1, link.top() - 1, link.right() + 1, link.bottom() + 1, COLOR_LINK_FILL);
		graphics.outline(link.left() - 2, link.top() - 2, link.right() - link.left() + 4, link.bottom() - link.top() + 4, COLOR_LINK);

		// The text the server shows when a mouse hovers over the link.
		if (link.style().getHoverEvent() instanceof HoverEvent.ShowText hover) {
			graphics.setTooltipForNextFrame(font, hover.value(), link.left(), link.top() - 2);
		}
	}

	private void extractCommandList(GuiGraphicsExtractor graphics, Font font) {
		int listWidth = Math.min(200, this.getWidth() - 20);
		int left = this.getX() + (this.getWidth() - listWidth) / 2;
		int rowHeight = font.lineHeight + 3;
		int top = this.getY() + 4;

		graphics.text(font, Component.translatable("controlify.keyboard.flower.commands_title", this.commands.size()), left, top, COLOR_TEXT, true);
		top += rowHeight + 2;

		if (this.commands.isEmpty()) {
			graphics.text(font, Component.translatable("controlify.keyboard.flower.commands_empty"), left, top, COLOR_DIM_TEXT, true);
			return;
		}

		int visibleRows = Math.max(1, (this.getBottom() - 4 - top) / rowHeight);
		int first = Mth.clamp(this.commandIndex - visibleRows / 2, 0, Math.max(0, this.commands.size() - visibleRows));
		for (int row = 0; row < visibleRows && first + row < this.commands.size(); row++) {
			int index = first + row;
			int rowY = top + row * rowHeight;
			boolean selected = index == this.commandIndex;
			if (selected) {
				graphics.fill(left - 2, rowY - 2, left + listWidth, rowY + rowHeight - 2, COLOR_SELECTED);
			}
			graphics.text(font, Component.literal("/" + this.commands.get(index)), left, rowY, selected ? COLOR_TEXT : COLOR_DIM_TEXT, true);
		}
	}

	private void extractHints(GuiGraphicsExtractor graphics, Font font, List<Hint> hints, int minX) {
		int width = 0;
		for (Hint hint : hints) {
			width = Math.max(width, font.width(hint.line()));
		}
		int hintX = Math.max(minX, this.getRight() - 4 - width);
		if (hintX + 20 >= this.getRight()) return;

		int hintY = this.getY() + 4;
		int lineHeight = Math.max(font.lineHeight + 2, Math.min(font.lineHeight + 10, (this.getHeight() - 8) / Math.max(1, hints.size())));
		for (Hint hint : hints) {
			graphics.text(font, hint.line(), hintX, hintY, COLOR_TEXT, true);
			hintY += lineHeight;
		}
	}

	/// Draws one of four labels around a point: 0 top, 1 right, 2 bottom, 3 left.
	private static void drawDiamondText(GuiGraphicsExtractor graphics, Font font, String text, int cx, int cy, int slot, int spread, int color) {
		int dx = switch (slot) {
			case 1 -> spread;
			case 3 -> -spread;
			default -> 0;
		};
		int dy = switch (slot) {
			case 0 -> -spread;
			case 2 -> spread;
			default -> 0;
		};
		graphics.centeredText(font, Component.literal(text), cx + dx, cy + dy - font.lineHeight / 2 + 1, color);
	}

	private static void fillCircle(GuiGraphicsExtractor graphics, int cx, int cy, int radius, int color) {
		for (int dy = -radius; dy <= radius; dy++) {
			int half = (int) Math.round(Math.sqrt((double) radius * radius - (double) dy * dy));
			graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
		}
	}

	private record Hint(Component glyph, Component label) {
		Component line() {
			return Component.empty().append(this.glyph).append(" ").append(this.label);
		}
	}

	/// Tells a short tap of a held control apart from holding it while typing.
	private static final class TapToggle {
		private int heldTicks;
		private boolean used;

		/// Call once per update. Returns true on the release of a quick, unused tap.
		boolean update(boolean held) {
			if (held) {
				this.heldTicks++;
				return false;
			}
			boolean tapped = this.heldTicks > 0 && this.heldTicks <= TAP_TICKS && !this.used;
			this.heldTicks = 0;
			this.used = false;
			return tapped;
		}

		void markUsed() {
			if (this.heldTicks > 0) {
				this.used = true;
			}
		}
	}
}
