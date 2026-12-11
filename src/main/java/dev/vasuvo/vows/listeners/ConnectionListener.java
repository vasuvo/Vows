package dev.vasuvo.vows.listeners;

import dev.vasuvo.vows.managers.VowManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Loads vow state from PDC on join (and syncs the name color), and on quit cancels any
 * pending conflict grace task — logging out during grace abandons the switch. On respawn it
 * restores the conflict health bonus, which a death wipes.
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
    public void onRespawn(PlayerRespawnEvent event) {
        vowManager.handleRespawn(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        vowManager.handleQuit(event.getPlayer());
    }
}
