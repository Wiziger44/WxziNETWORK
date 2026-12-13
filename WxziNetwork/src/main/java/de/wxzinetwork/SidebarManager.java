package de.wxzinetwork;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** Sidebar: WxziNetwork, Ping, Tode, Kills, Rang. Aktualisiert sich jede Sekunde. */
final class SidebarManager {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    // Unsichtbare, eindeutige Eintraege pro Zeile (Inhalt kommt ueber Team-Prefix)
    private static final String[] ENTRIES = {
            "\u00a70", "\u00a71", "\u00a72", "\u00a73", "\u00a74", "\u00a75"
    };

    private final Function<Player, String> rankProvider;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();

    SidebarManager(JavaPlugin plugin, Function<Player, String> rankProvider) {
        this.rankProvider = rankProvider;
        Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 20L, 20L);
        for (Player p : Bukkit.getOnlinePlayers()) show(p);
    }

    void show(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = sb.registerNewObjective("wxzi", Criteria.DUMMY,
                MM.deserialize("<aqua><bold>WxziNetwork"));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        obj.numberFormat(NumberFormat.blank()); // rote Zahlen rechts ausblenden

        for (int i = 0; i < ENTRIES.length; i++) {
            Team team = sb.registerNewTeam("line" + i);
            team.addEntry(ENTRIES[i]);
            obj.getScore(ENTRIES[i]).setScore(ENTRIES.length - i);
        }

        boards.put(p.getUniqueId(), sb);
        p.setScoreboard(sb);
        update(p);
    }

    void remove(Player p) {
        boards.remove(p.getUniqueId());
    }

    private void updateAll() {
        for (Player p : Bukkit.getOnlinePlayers()) update(p);
    }

    private void update(Player p) {
        Scoreboard sb = boards.get(p.getUniqueId());
        if (sb == null) {
            show(p);
            return;
        }
        if (p.getScoreboard() != sb) p.setScoreboard(sb);

        int ping = p.getPing();
        String pingColor = ping < 100 ? "green" : ping < 200 ? "yellow" : "red";

        line(sb, 0, Component.empty());
        line(sb, 1, MM.deserialize("<gray>Ping: <" + pingColor + "><v>ms", Placeholder.unparsed("v", String.valueOf(ping))));
        line(sb, 2, MM.deserialize("<gray>Tode: <white><v>", Placeholder.unparsed("v", String.valueOf(p.getStatistic(Statistic.DEATHS)))));
        line(sb, 3, MM.deserialize("<gray>Kills: <white><v>", Placeholder.unparsed("v", String.valueOf(p.getStatistic(Statistic.PLAYER_KILLS)))));
        line(sb, 4, MM.deserialize("<gray>Rang: <aqua><v>", Placeholder.unparsed("v", rankProvider.apply(p))));
        line(sb, 5, Component.empty());
    }

    private void line(Scoreboard sb, int index, Component text) {
        Team team = sb.getTeam("line" + index);
        if (team != null) team.prefix(text);
    }
}
