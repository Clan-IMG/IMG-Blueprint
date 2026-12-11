package net.clanimg.blueprint.timer;

import net.clanimg.blueprint.util.Chat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Ausstempeln in der Mod: Grund (Pflicht, wie im Web). Das Ticket steht seit dem Einstempeln fest – Prompt §5. */
public final class StopScreen extends Screen {
	private static final int WIDTH = 260;
	private static final int KEY_ENTER = 257;
	private static final int KEY_KP_ENTER = 335;

	private final TimerManager timer;
	private String draftReason = "";

	private EditBox reason;
	private Button confirm;

	StopScreen(TimerManager timer, String ticket) {
		super(Component.literal(ticket == null ? "Ausstempeln" : "Ausstempeln · " + ticket));
		this.timer = timer;
	}

	@Override
	protected void init() {
		int x = (width - WIDTH) / 2;
		int y = height / 2 - 30;

		reason = new EditBox(font, x, y, WIDTH, 20, Component.literal("Grund"));
		reason.setMaxLength(2000);
		reason.setHint(Chat.text("Was hast du gemacht?"));
		reason.setValue(draftReason);
		reason.setResponder(value -> {
			draftReason = value;
			updateConfirm();
		});
		addRenderableWidget(reason);

		confirm = addRenderableWidget(Button.builder(Component.literal("Ausstempeln"), b -> submit())
			.bounds(x, y + 30, WIDTH / 2 - 3, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Abbrechen"), b -> onClose())
			.bounds(x + WIDTH / 2 + 3, y + 30, WIDTH / 2 - 3, 20).build());

		updateConfirm();
		setInitialFocus(reason);
	}

	private boolean valid() {
		return reason != null && reason.getValue().trim().length() >= 3;
	}

	private void updateConfirm() {
		if (confirm != null) {
			confirm.active = valid();
		}
	}

	private void submit() {
		if (!valid()) {
			return;
		}
		timer.stop(reason.getValue().trim());
		onClose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if ((event.key() == KEY_ENTER || event.key() == KEY_KP_ENTER) && valid()) {
			submit();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		int y = height / 2 - 30;
		graphics.drawCenteredString(font, title, width / 2, y - 26, 0xFFFFFFFF);
		graphics.drawCenteredString(font, Component.literal("Woran hast du gearbeitet?"), width / 2, y - 13, 0xFFAAAAAA);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
