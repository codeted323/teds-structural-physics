package com.ted.physics.client;

import com.ted.physics.net.StressPayload;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;

/** Client-side copy of block stress (0-100) sent by the server. */
public final class ClientStress {
    public static final Long2ByteOpenHashMap STRESS = new Long2ByteOpenHashMap();

    private ClientStress() {}

    public static void apply(StressPayload p) {
        for (long c : p.clear()) {
            STRESS.remove(c);
            StressEffects.clearCrack(c);
        }
        for (int i = 0; i < p.pos().length; i++) STRESS.put(p.pos()[i], p.pct()[i]);
    }

    public static void reset() {
        STRESS.clear();
        StressEffects.clearAllCracks();
    }
}
