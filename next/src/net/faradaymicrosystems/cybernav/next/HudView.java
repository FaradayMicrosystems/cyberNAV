package net.faradaymicrosystems.cybernav.next;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * The cyberNAV HUD drawn over the map: one phosphor colour on black, uppercase telemetry,
 * scanlines. Test-app version: title, status, telemetry and three buttons. Everything else on
 * screen is ours too; nothing comes from OsmAnd's interface.
 */
final class HudView extends View {

	interface Listener {
		void onButton(String id);
	}

	private static final class Button {
		final String id, label;
		final RectF box = new RectF();
		Button(String id, String label) { this.id = id; this.label = label; }
	}

	private final float dp;
	private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint fill = new Paint();
	private final Paint scan = new Paint();
	private final List<Button> buttons = new ArrayList<>();
	private final Listener listener;

	String status = "BOOTING";
	boolean statusAlert;
	String speed = "--";
	String routeLine = "NO ROUTE";
	String hint = "LONG-PRESS THE MAP TO ROUTE THERE";

	HudView(Context ctx, Listener listener) {
		super(ctx);
		this.listener = listener;
		dp = ctx.getResources().getDisplayMetrics().density;
		Typeface font;
		try {
			font = Typeface.createFromAsset(ctx.getAssets(), "fonts/cybernav_mono.ttf");
		} catch (Exception e) {
			font = Typeface.MONOSPACE;
		}
		text.setTypeface(font);
		text.setColor(MapEngine.ROAD);
		line.setStyle(Paint.Style.STROKE);
		line.setStrokeWidth(1.5f * dp);
		line.setColor(MapEngine.ROAD);
		fill.setColor(0xCC000000);
		scan.setColor(0x22000000);
		buttons.add(new Button("maps", "MAPS"));
		buttons.add(new Button("follow", "FOLLOW"));
		buttons.add(new Button("clear", "CLEAR"));
	}

	@Override
	protected void onDraw(Canvas c) {
		int w = getWidth(), h = getHeight();
		float pad = 14 * dp;

		// Top: title and status
		text.setTextSize(13 * dp);
		text.setColor(MapEngine.ROAD);
		c.drawText("CYBERNAV // NEXT  ENGINE TEST", pad, pad + 13 * dp, text);
		text.setColor(statusAlert ? MapEngine.ALERT : MapEngine.SIDE);
		text.setTextSize(11 * dp);
		c.drawText(status, pad, pad + 30 * dp, text);

		// Bottom panel: speed, route, hint
		float panelTop = h - 118 * dp;
		c.drawRect(0, panelTop, w, h, fill);
		c.drawLine(0, panelTop, w, panelTop, line);
		text.setColor(MapEngine.ROAD);
		text.setTextSize(34 * dp);
		c.drawText(speed, pad, panelTop + 42 * dp, text);
		float sw = text.measureText(speed);
		text.setTextSize(11 * dp);
		c.drawText("KM/H", pad + sw + 6 * dp, panelTop + 42 * dp, text);
		text.setColor(MapEngine.ROUTE);
		text.setTextSize(14 * dp);
		c.drawText(routeLine, pad, panelTop + 66 * dp, text);
		text.setColor(MapEngine.SIDE);
		text.setTextSize(10 * dp);
		c.drawText(hint, pad, panelTop + 84 * dp, text);

		// Buttons along the bottom edge
		float bw = (w - pad * (buttons.size() + 1)) / buttons.size();
		float by = h - 26 * dp;
		text.setTextSize(12 * dp);
		for (int i = 0; i < buttons.size(); i++) {
			Button b = buttons.get(i);
			float x = pad + i * (bw + pad);
			b.box.set(x, by - 6 * dp, x + bw, h - 4 * dp);
			text.setColor(MapEngine.ROAD);
			c.drawRect(b.box, line);
			float tw = text.measureText(b.label);
			c.drawText(b.label, b.box.centerX() - tw / 2, b.box.bottom - 5 * dp, text);
		}

		// CRT scanlines over everything
		float step = 3 * dp;
		for (float y = 0; y < h; y += step) c.drawRect(0, y, w, y + dp, scan);
	}

	/** Buttons get taps; every other touch goes on to the map gestures. */
	boolean handleTap(MotionEvent e) {
		if (e.getActionMasked() != MotionEvent.ACTION_UP) return false;
		for (Button b : buttons) {
			RectF hit = new RectF(b.box);
			hit.inset(0, -10 * dp);
			if (hit.contains(e.getX(), e.getY())) {
				listener.onButton(b.id);
				return true;
			}
		}
		return false;
	}

	boolean isOnButton(float x, float y) {
		for (Button b : buttons) {
			RectF hit = new RectF(b.box);
			hit.inset(0, -10 * dp);
			if (hit.contains(x, y)) return true;
		}
		return false;
	}
}
