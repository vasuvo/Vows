package dev.vasuvo.vows;

import dev.vasuvo.vows.commands.VowCommands;
import dev.vasuvo.vows.listeners.ConnectionListener;
import dev.vasuvo.vows.listeners.DamageListener;
import dev.vasuvo.vows.listeners.DeathListener;
import dev.vasuvo.vows.managers.CombatTagManager;
import dev.vasuvo.vows.managers.HealthBonusManager;
import dev.vasuvo.vows.managers.NameColorManager;
import dev.vasuvo.vows.managers.VowManager;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class VowsPlugin extends JavaPlugin {

    private VowManager vowManager;
    private NameColorManager nameColorManager;
    private HealthBonusManager healthBonusManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        Messages messages = new Messages(this);
        CombatTagManager combatTagManager = new CombatTagManager(this);
        nameColorManager = new NameColorManager(this);
        healthBonusManager = new HealthBonusManager(this);
        vowManager = new VowManager(this, combatTagManager, nameColorManager,
                healthBonusManager, messages);

        var pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(new ConnectionListener(vowManager), this);
        pluginManager.registerEvents(new DamageListener(vowManager, combatTagManager, messages), this);
        pluginManager.registerEvents(new DeathListener(combatTagManager), this);

        new VowCommands(this, vowManager, combatTagManager).register();

        // Covers plugin (re)loads while players are already online.
        for (Player player : getServer().getOnlinePlayers()) {
            vowManager.handleJoin(player);
        }

        getLogger().info("Vows enabled.");
    }

    @Override
    public void onDisable() {
        if (vowManager != null) {
            vowManager.shutdown();
        }
        if (nameColorManager != null) {
            nameColorManager.clearAll();
        }
        // Strip the transient health bonus from anyone still online, so a plugin-only disable
        // (without a relog) doesn't leave the extra hearts hanging around.
        if (healthBonusManager != null) {
            for (Player player : getServer().getOnlinePlayers()) {
                healthBonusManager.remove(player);
            }
        }
        getLogger().info("Vows disabled.");
    }
}
