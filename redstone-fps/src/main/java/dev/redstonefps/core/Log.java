package dev.redstonefps.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared logger. Kept free of Minecraft references so it is safe to use during mixin application. */
public final class Log {
    public static final Logger LOGGER = LoggerFactory.getLogger("redstonefps");

    private Log() {
    }
}
