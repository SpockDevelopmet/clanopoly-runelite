package com.clanopoly;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public final class ClanopolyDevLauncher {
    private ClanopolyDevLauncher() {
    }

    public static void main(String[] args) throws Exception {
        ExternalPluginManager.loadBuiltin(ClanopolyPlugin.class);
        RuneLite.main(args);
    }
}
