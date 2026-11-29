package dev.donutmoney.gui;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** A slider over [min, max] that reports real values instead of 0..1. */
public class Slider extends AbstractSliderButton {
    private final double min;
    private final double max;
    private final DoubleConsumer onChange;
    private final DoubleFunction<String> label;

    public Slider(int x, int y, int w, int h, double min, double max, double current,
                  DoubleFunction<String> label, DoubleConsumer onChange) {
        super(x, y, w, h, Component.empty(), (Math.clamp(current, min, max) - min) / (max - min));
        this.min = min;
        this.max = max;
        this.onChange = onChange;
        this.label = label;
        updateMessage();
    }

    private double real() {
        return min + value * (max - min);
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.literal(label.apply(real())));
    }

    @Override
    protected void applyValue() {
        onChange.accept(real());
    }
}
