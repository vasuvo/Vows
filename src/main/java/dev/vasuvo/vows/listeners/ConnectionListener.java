package dev.vasuvo.vows.listeners;

import dev.vasuvo.vows.managers.VowManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Loads vow state from PDC on join (and syncs the name color), and on quit cancels any
 * pending conflict grace task — logging out during grace abandons the switch.
 */
public class ConnectionListener implements Listener {

    private final VowManager vowManager;

    public ConnectionListener(VowManager vowManager) {
        this.vowManager = vowManager;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        vowManager.handleJoin(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        vowManager.handleQuit(event.getPlayer());
    }
}
