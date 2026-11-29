package dev.donutmoney.config;

/** Position, size and colour of one movable HUD widget. Coordinates are in GUI-scaled pixels. */
public class HudWidget {
    public int x;
    public int y;
    /** Size multiplier, 0.5 to 3.0. */
    public float scale = 1.0f;
    /** Background / bar colour as 0xRRGGBB. */
    public int color;
    /** 0.0 (invisible background) to 1.0 (solid). */
    public float opacity = 0.75f;

    public HudWidget() {}

    public HudWidget(int x, int y, int color) {
        this.x = x;
        this.y = y;
        this.color = color;
    }

    /** The background colour with the configured opacity, as 0xAARRGGBB. */
    public int argb() {
        int a = Math.round(Math.clamp(opacity, 0f, 1f) * 255f);
        return (a << 24) | (color & 0xFFFFFF);
    }

    void clamp() {
        scale = Math.clamp(scale, 0.5f, 3.0f);
        opacity = Math.clamp(opacity, 0f, 1f);
        color &= 0xFFFFFF;
    }
}
