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
        // multiline() wraps the text and sizes the toast to the wrapped lines; add() sized it to the whole
        // message on one line, so a long hint made a toast wider than the screen that ran off to the left.
        SystemToast.multiline(mc, ID,
                Component.translatable("tedphysics.hint." + key + ".title"),
                Component.translatable("tedphysics.hint." + key + ".text"));
    }
}
