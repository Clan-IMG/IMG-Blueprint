package net.clanimg.blueprint.bank;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;

/**
 * Minecraft-Fenster für {@code /img bank}. Reicht Zeichnen und Eingabe an {@link BankUi} weiter; selbst
 * sendet es nichts – ein eigenes Screen ohne Container erzeugt keine Pakete an den Server.
 */
public final class BankScreen extends Screen {
	private static final int KEY_BACKSPACE = 259;

	private BankUi ui;

	public BankScreen() {
		super(Component.literal("Clan IMG Bank"));
	}

	@Override
	protected void init() {
		if (ui == null) {
			ui = new BankUi(new BankUi.Host() {
				@Override
				public String player() {
					return minecraft.getUser().getName();
				}

				@Override
				public long now() {
					return Util.getMillis();
				}

				@Override
				public void sound(BankUi.Sound sound) {
					minecraft.getSoundManager().play(switch (sound) {
						case CLICK -> SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f);
						case SUCCESS -> SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, 0.9f);
						case ERROR -> SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.55f);
					});
				}

				@Override
				public String clipboard() {
					return minecraft.keyboardHandler.getClipboard();
				}

				@Override
				public void close() {
					onClose();
				}
			});
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fillGradient(0, 0, width, height, 0xB0020814, 0xD8020814); // abdunkeln, ohne teure Unschärfe
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		Window window = minecraft.getWindow();
		int scale = window.getGuiScale();
		graphics.pose().pushMatrix();
		graphics.pose().scale(1f / scale, 1f / scale); // ab hier echte Bildschirmpixel
		Canvas canvas = new Canvas(new GuiSurface(graphics, font), scale, window.getWidth(), window.getHeight());
		BankUi.Cursor cursor = ui.render(canvas, mouseX, mouseY);
		graphics.pose().popMatrix();
		if (cursor != null) {
			graphics.requestCursor(cursor == BankUi.Cursor.TEXT ? CursorTypes.IBEAM : CursorTypes.POINTING_HAND);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		ui.mouseClicked(event.x(), event.y(), event.button());
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		ui.mouseReleased();
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		ui.mouseDragged(event.y());
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		ui.mouseScrolled(mouseX, mouseY, scrollY);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			ui.escape();
			return true;
		}
		if (ui.typing()) {
			if (event.key() == KEY_BACKSPACE) {
				ui.backspace(event.hasControlDown());
			} else if (event.isPaste()) {
				ui.paste();
			} else if (event.isCycleFocus()) {
				ui.tab(event.hasShiftDown());
			} else if (event.isConfirmation()) {
				ui.enter();
			}
			return true; // beim Tippen keine Tastenbelegungen auslösen
		}
		if (event.isConfirmation()) {
			ui.enter();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (ui.typing() && event.isAllowedChatCharacter()) {
			ui.type(event.codepointAsString());
			return true;
		}
		return false;
	}
}
