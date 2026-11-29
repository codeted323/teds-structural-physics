package com.ted.physics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/** Shows the one-time hint toasts. */
public final class ClientHints {
    private static final SystemToast.SystemToastId ID = new SystemToast.SystemToastId(9000L);

    private ClientHints() {}

    public static void show(String key) {
        Minecraft mc = Minecraft.getInstance();
        SystemToast.add(mc.getToasts(), ID,
                Component.translatable("tedphysics.hint." + key + ".title"),
                Component.translatable("tedphysics.hint." + key + ".text"));
    }
}
