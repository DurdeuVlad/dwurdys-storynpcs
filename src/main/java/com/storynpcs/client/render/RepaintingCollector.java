package com.storynpcs.client.render;

import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

import java.util.function.UnaryOperator;

/** A {@link RepaintingOrder} for all orders of a frame. */
final class RepaintingCollector extends RepaintingOrder implements SubmitNodeCollector {

    private final SubmitNodeCollector all;

    RepaintingCollector(SubmitNodeCollector all, UnaryOperator<RenderType> paint) {
        super(all, paint);
        this.all = all;
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        return new RepaintingOrder(all.order(order), paint);
    }
}
