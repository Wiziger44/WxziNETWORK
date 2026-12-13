package de.wxzinetwork;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import org.bukkit.entity.Player;

/** Wird nur geladen, wenn LuckPerms installiert ist. */
final class LuckPermsHook {

    private LuckPermsHook() {}

    static String role(Player player) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            User user = lp.getPlayerAdapter(Player.class).getUser(player);
            String group = user.getPrimaryGroup();
            if (group == null || group.isEmpty()) return "Spieler";
            return Character.toUpperCase(group.charAt(0)) + group.substring(1);
        } catch (Throwable t) {
            return "Spieler";
        }
    }
}
