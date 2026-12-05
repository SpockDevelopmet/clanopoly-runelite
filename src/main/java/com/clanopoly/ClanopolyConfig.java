package com.clanopoly;
import net.runelite.client.config.*;
@ConfigGroup("clanopoly")
public interface ClanopolyConfig extends Config {
 @ConfigItem(keyName="enabled",name="Enable event tracking",description="Opt in to sending your RuneScape name, XP gains, loot, raid rewards and matching pet drops to the configured Clanopoly server")
 default boolean enabled(){return false;}
 @ConfigItem(keyName="endpoint",name="API origin",description="HTTPS origin of the Clanopoly server")
 default String endpoint(){return "https://clanopoly-api.onrender.com";}
 @ConfigItem(keyName="event",name="Event ID",description="Clanopoly event identifier")
 default String event(){return "";}
 @ConfigItem(keyName="token",name="Tracking token",description="Private token from Discord",secret=true)
 default String token(){return "";}
}
