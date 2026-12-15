/*
 * Copyright (C) 2026 isXander
 * This file is part of Controlify.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package dev.isxander.controlify.impl.gui.keyboard;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.tree.CommandNode;
import dev.isxander.controlify.api.action.ActionAccessor;
import dev.isxander.controlify.api.controller.Controller;
import dev.isxander.controlify.api.gui.font.ActionGlyphs;
import dev.isxander.controlify.api.gui.keyboard.InputTarget;
import dev.isxander.controlify.api.screenop.ScreenContext;
import dev.isxander.controlify.impl.action.ControlifyActions;
import dev.isxander.controlify.impl.controller.ControllerImpl;
import dev.isxander.controlify.impl.utils.HoldRepeatHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Locale;

/// A compact on-screen keyboard built for thumbs, not for a pointer.
///
/// The left stick points at one of eight petals and the face buttons type the four
/// characters on that petal, so any character is one tilt and one press away.
/// With the stick centred, the face buttons do the common jobs: A space, X delete,
/// Y Tab and B close. LT is shift, RT numbers and symbols, Start sends.
/// The right stick picks a suggested word, and in chat the View button lists the server's commands.
///
/// The stick, face buttons, triggers and d-pad belong to the
/// {@link dev.isxander.controlify.api.action.BuiltinActionLayers#KEYBOARD_WHEEL} layer while this
/// keyboard is focused, so the screen behind it never moves focus or closes by accident.
public class FlowerKeyboardWidget extends KeyboardWidget {
	/// Petals clockwise from the top; each holds its characters clockwise from the top:
	/// top (Y), right (B), bottom (A), left (X).
	private static final String[] LETTERS = {"abcd", "efgh", "ijkl", "mnop", "qrst", "uvwx", "yz.,", "?!'/"};
	private static final String[] SYMBOLS = {"1234", "5678", "90@#", "-_+=", "()[]", "*&%$", ":;\"~", "<>\\|"};
	/// Labels for the centre, in the same top, right, bottom, left order.
	private static final String[] CENTRE = {"⇥", "×", "␣", "⌫"};

	private static final int TAP_TICKS = 6;
	private static final float MIN_TILT = 0.5f;
	private static final int MAX_SUGGESTIONS = 3;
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

	private boolean commandMode;
	private List<String> commands = List.of();
	private int commandIndex;
	private final HoldRepeatHelper commandStickRepeat = new HoldRepeatHelper(6, 2);

	private final List<Hint> flowerHints;
	private final Hint commandsHint;
	private final List<Hint> commandHints;
	private final Component[] suggestionGlyphs;

	public FlowerKeyboardWidget(int x, int y, int width, int height, KeyboardLayoutWithId layout, InputTarget inputConsumer) {
		super(x, y, width, height, layout, inputConsumer);
		this.flowerHints = List.of(
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_SHIFT), Component.translatable("controlify.keyboard.flower.shift")),
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_SYMBOLS), Component.translatable("controlify.keyboard.flower.symbols")),
				new Hint(ActionGlyphs.action(ControlifyActions.GUI_KEYBOARD_ENTER), Component.translatable("controlify.keyboard.flower.send")),
				new Hint(glyphs(ControlifyActions.GUI_PREV_TAB, ControlifyActions.GUI_NEXT_TAB), Component.translatable("controlify.keyboard.flower.cursor")),
				new Hint(glyphs(ControlifyActions.KEYBOARD_HISTORY_UP, ControlifyActions.KEYBOARD_HISTORY_DOWN), Component.translatable("controlify.keyboard.flower.history"))
		);
		this.commandsHint = new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_COMMANDS), Component.translatable("controlify.keyboard.flower.commands"));
		this.commandHints = List.of(
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_KEY_SOUTH), Component.translatable("controlify.keyboard.flower.insert")),
				new Hint(ActionGlyphs.action(ControlifyActions.KEYBOARD_KEY_EAST), Component.translatable("controlify.keyboard.flower.back")),
				new Hint(glyphs(ControlifyActions.KEYBOARD_HISTORY_UP, ControlifyActions.KEYBOARD_HISTORY_DOWN), Component.translatable("controlify.keyboard.flower.move"))
		);
		this.suggestionGlyphs = new Component[SUGGESTION_ACTIONS.length];
		for (int i = 0; i < SUGGESTION_ACTIONS.length; i++) {
			this.suggestionGlyphs[i] = ActionGlyphs.action(SUGGESTION_ACTIONS[i]);
		}
	}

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
					case 0 -> target.acceptKeyCode(InputConstants.KEY_TAB, 0, 0);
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

		// Word suggestions. The chat screen takes the right stick first while its own
		// command suggestions are showing, so these only see flicks it left alone.
		this.suggestions = this.wordSuggestions.suggest(target.textBeforeCursor(), MAX_SUGGESTIONS);
		for (int i = 0; i < SUGGESTION_ACTIONS.length; i++) {
			if (SUGGESTION_ACTIONS[i].on(controller).pulse().consumeAllPulses() && i < this.suggestions.size()) {
				this.acceptSuggestion(target, this.suggestions.get(i));
				screen.playClickSound();
			}
		}

		next.run();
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
		List<Hint> hints = this.getInputTarget().acceptsCommands()
				? concat(this.flowerHints, this.commandsHint)
				: this.flowerHints;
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
		for (int i = 0; i < this.suggestions.size() && i < this.suggestionGlyphs.length; i++) {
			Component line = Component.empty().append(this.suggestionGlyphs[i]).append(" ").append(Component.literal(this.suggestions.get(i)));
			if (leftX + font.width(line) <= leftLimit) {
				graphics.text(font, line, leftX, suggestionY, COLOR_SUGGESTION, true);
			}
			suggestionY += lineStep + 2;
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

	private static List<Hint> concat(List<Hint> hints, Hint extra) {
		var list = new java.util.ArrayList<>(hints);
		list.add(extra);
		return list;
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
