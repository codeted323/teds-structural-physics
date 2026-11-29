package com.ted.physics.content;

import com.ted.physics.Config;

/** Material tier for pulleys, cranks and baskets. Pulley = how deep, crank = how fast, basket = how much it carries. */
public enum Tier {
    WOOD("wooden"), STONE("stone"), IRON("iron");

    public final String prefix;

    Tier(String prefix) { this.prefix = prefix; }

    /** Most rope a pulley of this tier can pay out (blocks). */
    public int depth() { return Config.PULLEY_DEPTH[ordinal()].get(); }

    /** Crank speed, blocks per second. */
    public double speed() { return Config.CRANK_SPEED[ordinal()].get(); }

    /** Most blocks a basket of this tier carries, itself included. */
    public int capacity() { return Config.BASKET_CAPACITY[ordinal()].get(); }

    public String title() {
        return switch (this) { case WOOD -> "wooden"; case STONE -> "stone"; case IRON -> "iron"; };
    }
}
