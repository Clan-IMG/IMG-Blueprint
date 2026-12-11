package net.clanimg.blueprint.timer;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Einstempeln: Ticket per Dropdown wählen (nur Tickets, denen man zugewiesen ist, Anzeige „AXXX“).
 * Öffnet sofort bei {@code /img timer start}; bis die Tickets da sind, sind Dropdown und Knopf gesperrt.
 * Aufgeklappt zeigt die Liste so viele Tickets, wie auf den Bildschirm passen; mehr per ▲/▼ blättern.
 */
public final class StartScreen extends Screen {
	private static final int WIDTH = 200;
	private static final int ROW = 22;

	private final TimerManager timer;
	private List<String> tickets = List.of();
	private String selected;
	private boolean loading = true;
	private boolean requested;
	private boolean open;
	private int first;

	StartScreen(TimerManager timer) {
		super(Component.literal("Einstempeln"));
		this.timer = timer;
	}

	/** Tickets einmal laden; Ergebnis im Render-Thread übernehmen. */
	private void load() {
		if (requested) {
			return;
		}
		requested = true;
		timer.loadChoices().thenAccept(choices -> Minecraft.getInstance().execute(() -> {
			if (minecraft == null || minecraft.screen != this) {
				return; // inzwischen geschlossen
			}
			if (choices == null) {
				onClose(); // Grund steht im Chat
				return;
			}
			tickets = List.copyOf(choices.tickets());
			selected = choices.preselect();
			loading = false;
			rebuildWidgets();
		}));
	}

	private int top() {
		return height / 2 - 30;
	}

	@Override
	protected void init() {
		load();
		int x = (width - WIDTH) / 2;
		int y = top();
		Component label = loading ? Component.literal("Tickets werden geladen …") : Component.literal(selected + (open ? "  ▴" : "  ▾"));
		Button dropdown = addRenderableWidget(Button.builder(label, b -> toggle()).bounds(x, y, WIDTH, 20).build());
		dropdown.active = !loading;
		if (open) {
			addOptions(x, y + ROW);
			return;
		}
		Button confirm = addRenderableWidget(Button.builder(Component.literal("Einstempeln"), b -> submit())
			.bounds(x, y + 32, WIDTH / 2 - 3, 20).build());
		confirm.active = !loading;
		addRenderableWidget(Button.builder(Component.literal("Abbrechen"), b -> onClose())
			.bounds(x + WIDTH / 2 + 3, y + 32, WIDTH / 2 - 3, 20).build());
	}

	/** Liste unter dem Dropdown; passt nicht alles hin, blättern ▲/▼ seitenweise. */
	private void addOptions(int x, int y) {
		int fit = Math.max(1, (height - y - 8) / ROW);
		boolean paged = tickets.size() > fit;
		int visible = paged ? Math.max(1, fit - 2) : tickets.size();
		first = Math.max(0, Math.min(first, tickets.size() - visible));
		int row = y;
		if (paged) {
			Button up = addRenderableWidget(Button.builder(Component.literal("▲"), b -> scroll(-visible))
				.bounds(x, row, WIDTH, 20).build());
			up.active = first > 0;
			row += ROW;
		}
		for (int i = first; i < Math.min(tickets.size(), first + visible); i++) {
			String ticket = tickets.get(i);
			Component label = ticket.equals(selected) ? Component.literal("✔ " + ticket) : Component.literal(ticket);
			addRenderableWidget(Button.builder(label, b -> choose(ticket)).bounds(x, row, WIDTH, 20).build());
			row += ROW;
		}
		if (paged) {
			Button down = addRenderableWidget(Button.builder(Component.literal("▼"), b -> scroll(visible))
				.bounds(x, row, WIDTH, 20).build());
			down.active = first + visible < tickets.size();
		}
	}

	private void toggle() {
		open = !open;
		if (open) {
			first = Math.max(0, tickets.indexOf(selected));
		}
		rebuildWidgets();
	}

	private void scroll(int by) {
		first = Math.max(0, first + by);
		rebuildWidgets();
	}

	private void choose(String ticket) {
		selected = ticket;
		open = false;
		rebuildWidgets();
	}

	private void submit() {
		if (loading || selected == null) {
			return;
		}
		timer.begin(selected);
		onClose();
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		int y = top();
		graphics.drawCenteredString(font, title, width / 2, y - 26, 0xFFFFFFFF);
		graphics.drawCenteredString(font, Component.literal("Für welches Ticket baust du?"), width / 2, y - 13, 0xFFAAAAAA);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
