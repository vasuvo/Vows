package dev.vasuvo.vows.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.vasuvo.vows.Messages;
import dev.vasuvo.vows.Vow;
import dev.vasuvo.vows.VowsPlugin;
import dev.vasuvo.vows.managers.CombatTagManager;
import dev.vasuvo.vows.managers.VowManager;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

/**
 * Brigadier command trees: /vowofconflict (alias /conflict), /vowofpeace (alias /peace),
 * and /vow status with the permission-gated /vow set admin subcommand.
 */
public class VowCommands {

    private final VowsPlugin plugin;
    private final VowManager vows;
    private final CombatTagManager combatTags;

    public VowCommands(VowsPlugin plugin, VowManager vows, CombatTagManager combatTags) {
        this.plugin = plugin;
        this.vows = vows;
        this.combatTags = combatTags;
    }

    public void register() {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands registrar = event.registrar();
            registrar.register(buildSwearCommand("vowofconflict", vows::swearConflict),
                    "Swear the Vow of Conflict", List.of("conflict"));
            registrar.register(buildSwearCommand("vowofpeace", vows::swearPeace),
                    "Swear the Vow of Peace", List.of("peace"));
            registrar.register(buildVowCommand(), "Show your vow status", List.of());
        });
    }

    private LiteralCommandNode<CommandSourceStack> buildSwearCommand(String name, Consumer<Player> action) {
        return Commands.literal(name)
                .requires(source -> source.getSender().hasPermission("vows.use"))
                .executes(ctx -> {
                    Player player = requirePlayer(ctx);
                    if (player == null) {
                        return 0;
                    }
                    action.accept(player);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    private LiteralCommandNode<CommandSourceStack> buildVowCommand() {
        return Commands.literal("vow")
                .requires(source -> source.getSender().hasPermission("vows.use"))
                .executes(this::showStatus)
                .then(Commands.literal("set")
                        .requires(source -> source.getSender().hasPermission("vows.admin"))
                        .then(Commands.argument("player", ArgumentTypes.player())
                                .then(Commands.literal("peace")
                                        .executes(ctx -> setVow(ctx, Vow.PEACE)))
                                .then(Commands.literal("conflict")
                                        .executes(ctx -> setVow(ctx, Vow.CONFLICT)))))
                .build();
    }

    private int showStatus(CommandContext<CommandSourceStack> ctx) {
        Player player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }

        Vow vow = vows.getVow(player);
        NamedTextColor vowColor = vow == Vow.CONFLICT ? NamedTextColor.RED : NamedTextColor.GREEN;
        player.sendMessage(Component.text("Your vow: ", NamedTextColor.GOLD)
                .append(Component.text(vow.displayName(), vowColor)));

        if (vows.isInGrace(player)) {
            player.sendMessage(Component.text("Your Vow of Conflict activates in "
                            + Messages.ceilSeconds(vows.graceRemainingMillis(player)) + "s.",
                    NamedTextColor.YELLOW));
        }

        if (vow == Vow.CONFLICT) {
            long cooldown = vows.peaceCooldownRemainingMillis(player);
            if (cooldown > 0) {
                player.sendMessage(Component.text("You may return to peace in "
                        + Messages.formatDuration(cooldown) + ".", NamedTextColor.YELLOW));
            } else {
                player.sendMessage(Component.text("You may return to peace.", NamedTextColor.GREEN));
            }
            long tag = combatTags.remainingMillis(player.getUniqueId());
            if (tag > 0) {
                player.sendMessage(Component.text("In combat: "
                        + Messages.ceilSeconds(tag) + "s remaining.", NamedTextColor.RED));
            }
        }
        return Command.SINGLE_SUCCESS;
    }

    private int setVow(CommandContext<CommandSourceStack> ctx, Vow vow) throws CommandSyntaxException {
        Player target = ctx.getArgument("player", PlayerSelectorArgumentResolver.class)
                .resolve(ctx.getSource()).getFirst();
        vows.forceSet(target, vow);
        ctx.getSource().getSender().sendMessage(Component.text(
                "Set " + target.getName() + "'s vow to " + vow.displayName() + ".",
                NamedTextColor.GOLD));
        return Command.SINGLE_SUCCESS;
    }

    /** Returns the executing player, or null (after messaging the sender) for non-player sources. */
    private Player requirePlayer(CommandContext<CommandSourceStack> ctx) {
        if (ctx.getSource().getExecutor() instanceof Player player) {
            return player;
        }
        ctx.getSource().getSender().sendMessage(
                Component.text("Only players can use this command.", NamedTextColor.RED));
        return null;
    }
}
