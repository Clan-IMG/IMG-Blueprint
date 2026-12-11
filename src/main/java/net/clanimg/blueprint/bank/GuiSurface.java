package net.clanimg.blueprint.bank;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** {@link Surface} auf {@link GuiGraphics}; die Pose ist vorher auf Bildschirmpixel gestellt (1/GUI-Skalierung). */
final class GuiSurface implements Surface {
	private static final Identifier LOGO = Identifier.fromNamespaceAndPath("img_blueprint", "textures/gui/bank_logo.png");
	private static final int LOGO_SIZE = 256;

	private final GuiGraphics g;
	private final Font font;

	GuiSurface(GuiGraphics g, Font font) {
		this.g = g;
		this.font = font;
	}

	@Override
	public void fill(int x0, int y0, int x1, int y1, int argb) {
		g.fill(x0, y0, x1, y1, argb);
	}

	@Override
	public void gradient(int x0, int y0, int x1, int y1, int top, int bottom) {
		g.fillGradient(x0, y0, x1, y1, top, bottom);
	}

	@Override
	public void text(String text, int x, int y, int pixels, int argb) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(pixels, pixels);
		g.drawString(font, text, 0, 0, argb, false);
		g.pose().popMatrix();
	}

	@Override
	public int textWidth(String text) {
		return font.width(text);
	}

	@Override
	public void logo(int x0, int y0, int x1, int y1) {
		g.blit(RenderPipelines.GUI_TEXTURED, LOGO, x0, y0, 0f, 0f, x1 - x0, y1 - y0, LOGO_SIZE, LOGO_SIZE, LOGO_SIZE,
			LOGO_SIZE);
	}

	@Override
	public void pushClip(int x0, int y0, int x1, int y1) {
		g.enableScissor(x0, y0, x1, y1);
	}

	@Override
	public void popClip() {
		g.disableScissor();
	}

	@Override
	public void nextLayer() {
		g.nextStratum();
	}
}
