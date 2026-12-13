package de.wxzinetwork;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

public final class WxziNetwork extends JavaPlugin implements Listener, CommandExecutor {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String PREFIX = "<dark_gray>[<aqua>WxziNetwork<dark_gray>] <gray>";

    private static final int SLOT_LEFT = 11;
    private static final int SLOT_MID = 13;
    private static final int SLOT_RIGHT = 15;

    private final Map<UUID, Long> combat = new HashMap<>();
    private final Map<UUID, TpaRequest> requests = new HashMap<>();
    private UUID rtpqWaiting = null;
    private SidebarManager sidebar;

    private record TpaRequest(UUID from, boolean here, long expires) {}

    /** Holder, damit wir unsere GUIs erkennen. */
    private static final class Gui implements InventoryHolder {
        enum Type { RTP, SETTINGS }

        final Type type;
        Inventory inventory;

        Gui(Type type) {
            this.type = type;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);

        for (String name : new String[]{"setdiscord", "discord", "setlobby", "lobby", "rtp", "rtpq",
                "tpa", "tpahere", "tpaccept", "tpadeny", "settings"}) {
            var cmd = getCommand(name);
            if (cmd != null) cmd.setExecutor(this);
        }

        // Combat-Anzeige und Ablauf jede Sekunde
        Bukkit.getScheduler().runTaskTimer(this, this::tickCombat, 20L, 20L);
        sidebar = new SidebarManager(this, this::role);
        getLogger().info("WxziNetwork aktiviert.");
    }

    // ------------------------------------------------------------------
    // Helfer
    // ------------------------------------------------------------------

    private void send(CommandSender to, String mini, TagResolver... resolvers) {
        to.sendMessage(MM.deserialize(PREFIX + mini, resolvers));
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(MM.deserialize("<!italic>" + name));
        if (lore.length > 0) {
            meta.lore(Arrays.stream(lore).map(l -> MM.deserialize("<!italic>" + l)).toList());
        }
        stack.setItemMeta(meta);
        return stack;
    }

    private void fillGlass(Inventory inv) {
        ItemStack glass = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, glass);
    }

    private String role(Player p) {
        if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            return LuckPermsHook.role(p);
        }
        return "Spieler";
    }

    private World overworld() {
        return Bukkit.getWorlds().stream()
                .filter(w -> w.getEnvironment() == World.Environment.NORMAL)
                .findFirst().orElse(null);
    }

    // ------------------------------------------------------------------
    // Einstellungen pro Spieler
    // ------------------------------------------------------------------

    private boolean setting(UUID id, String key) {
        return getConfig().getBoolean("players." + id + "." + key, true);
    }

    private void setSetting(UUID id, String key, boolean value) {
        getConfig().set("players." + id + "." + key, value);
        saveConfig();
    }

    // ------------------------------------------------------------------
    // Commands
    // ------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();

        if (name.equals("setdiscord")) {
            setDiscord(sender, args);
            return true;
        }
        if (name.equals("discord")) {
            showDiscord(sender);
            return true;
        }

        if (!(sender instanceof Player p)) {
            send(sender, "<red>Dieser Befehl geht nur ingame.");
            return true;
        }

        switch (name) {
            case "setlobby" -> setLobby(p);
            case "lobby" -> lobby(p);
            case "rtp" -> openRtp(p);
            case "rtpq" -> rtpq(p);
            case "tpa" -> tpa(p, args, false);
            case "tpahere" -> tpa(p, args, true);
            case "tpaccept" -> tpAccept(p);
            case "tpadeny" -> tpDeny(p);
            case "settings" -> openSettings(p);
            default -> { }
        }
        return true;
    }

    // ----- Discord ----------------------------------------------------

    private void setDiscord(CommandSender s, String[] args) {
        if (args.length < 1) {
            send(s, "<red>Benutzung: /setdiscord <link>");
            return;
        }
        String link = args[0];
        if (!link.startsWith("http://") && !link.startsWith("https://")) link = "https://" + link;
        getConfig().set("discord", link);
        saveConfig();
        send(s, "<green>Discord-Link gesetzt auf <white><l></white>.", Placeholder.unparsed("l", link));
    }

    private void showDiscord(CommandSender s) {
        String link = getConfig().getString("discord", "");
        if (link == null || link.isBlank()) {
            send(s, "<red>Es wurde noch kein Discord-Link gesetzt.");
            return;
        }
        Component msg = MM.deserialize(PREFIX + "<light_purple>Discord: ")
                .append(Component.text(link)
                        .color(net.kyori.adventure.text.format.NamedTextColor.AQUA)
                        .clickEvent(ClickEvent.openUrl(link)));
        s.sendMessage(msg);
    }

    // ----- Lobby ------------------------------------------------------

    private void setLobby(Player p) {
        if (!p.hasPermission("wxzinetwork.admin")) {
            send(p, "<red>Dafuer hast du keine Rechte.");
            return;
        }
        getConfig().set("lobby", p.getLocation());
        saveConfig();
        send(p, "<green>Lobby wurde auf deine Position gesetzt.");
    }

    private void lobby(Player p) {
        Location loc = getConfig().getLocation("lobby");
        if (loc == null || loc.getWorld() == null) {
            send(p, "<red>Es wurde noch keine Lobby gesetzt.");
            return;
        }
        p.teleportAsync(loc).thenAccept(ok -> {
            if (ok) send(p, "<green>Du wurdest zur Lobby teleportiert.");
        });
    }

    // ----- Combat-Helfer ------------------------------------------------

    private long combatLeft(Player p) {
        Long end = combat.get(p.getUniqueId());
        if (end == null) return 0;
        long left = (end - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) {
            combat.remove(p.getUniqueId());
            return 0;
        }
        return left;
    }

    private boolean combatBlocked(Player p) {
        long left = combatLeft(p);
        if (left > 0) {
            send(p, "<red>Du bist im Combat! Das geht erst in <yellow><s></yellow> Sekunden wieder.",
                    Placeholder.unparsed("s", String.valueOf(left)));
            return true;
        }
        return false;
    }

    private void tag(Player p) {
        boolean already = combatLeft(p) > 0;
        long millis = getConfig().getInt("combat.duration-seconds", 20) * 1000L;
        combat.put(p.getUniqueId(), System.currentTimeMillis() + millis);
        if (!already) {
            send(p, "<red>Du bist jetzt im Combat! <gray>RTP, TPA, TPAHERE und RTPQ sind gesperrt.");
        }
    }

    private void tickCombat() {
        for (UUID id : new ArrayList<>(combat.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) {
                combat.remove(id);
                continue;
            }
            long left = combatLeft(p);
            if (left > 0) {
                p.sendActionBar(MM.deserialize("<red>Combat: <yellow>" + left + "s"));
            } else {
                send(p, "<green>Du bist nicht mehr im Combat.");
            }
        }
    }

    // ----- Random Teleport ----------------------------------------------

    private boolean isSafe(Block ground) {
        Material m = ground.getType();
        if (m.isAir() || ground.isLiquid()) return false;
        return switch (m) {
            case LAVA, WATER, MAGMA_BLOCK, CACTUS, FIRE, SOUL_FIRE, CAMPFIRE, SOUL_CAMPFIRE,
                 SWEET_BERRY_BUSH, POWDER_SNOW, POINTED_DRIPSTONE, WITHER_ROSE -> false;
            default -> true;
        };
    }

    private void randomLocation(World w, int tries, Consumer<Location> done) {
        if (tries <= 0) {
            done.accept(null);
            return;
        }
        int max = getConfig().getInt("rtp.radius", 5000);
        int min = Math.min(getConfig().getInt("rtp.min-radius", 200), max);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        int x = rnd.nextInt(min, max + 1) * (rnd.nextBoolean() ? 1 : -1);
        int z = rnd.nextInt(min, max + 1) * (rnd.nextBoolean() ? 1 : -1);

        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk ->
                Bukkit.getScheduler().runTask(this, () -> {
                    int y = w.getHighestBlockYAt(x, z);
                    Block ground = w.getBlockAt(x, y, z);
                    Location loc = new Location(w, x + 0.5, y + 1, z + 0.5);
                    if (!isSafe(ground) || !w.getWorldBorder().isInside(loc)) {
                        randomLocation(w, tries - 1, done);
                    } else {
                        done.accept(loc);
                    }
                }));
    }

    private void rtpOverworld(Player p) {
        if (combatBlocked(p)) return;
        World w = overworld();
        if (w == null) {
            send(p, "<red>Keine Overworld gefunden.");
            return;
        }
        send(p, "<gray>Suche einen sicheren Ort...");
        randomLocation(w, 15, loc -> {
            if (!p.isOnline()) return;
            if (loc == null) {
                send(p, "<red>Kein sicherer Ort gefunden, versuch es nochmal.");
                return;
            }
            if (combatBlocked(p)) return;
            p.teleportAsync(loc).thenAccept(ok -> {
                if (ok) send(p, "<green>Du wurdest zu zufaelligen Koordinaten teleportiert: <white><x> <z></white>",
                        Placeholder.unparsed("x", String.valueOf(loc.getBlockX())),
                        Placeholder.unparsed("z", String.valueOf(loc.getBlockZ())));
            });
        });
    }

    private void openRtp(Player p) {
        if (combatBlocked(p)) return;
        Gui gui = new Gui(Gui.Type.RTP);
        Inventory inv = Bukkit.createInventory(gui, 27, MM.deserialize("<dark_gray>Random Teleport"));
        gui.inventory = inv;
        fillGlass(inv);
        inv.setItem(SLOT_LEFT, item(Material.GRASS_BLOCK, "<green><bold>Overworld",
                "<gray>Teleport zu zufaelligen Koordinaten", "<gray>in der Overworld.", "", "<yellow>Klicke zum Teleportieren"));
        inv.setItem(SLOT_MID, item(Material.OBSIDIAN, "<dark_purple><bold>Nether",
                "<red>Coming Soon"));
        inv.setItem(SLOT_RIGHT, item(Material.END_PORTAL_FRAME, "<light_purple><bold>End",
                "<red>Coming Soon"));
        p.openInventory(inv);
    }

    // ----- RTPQ ---------------------------------------------------------

    private void rtpq(Player p) {
        if (combatBlocked(p)) return;
        UUID me = p.getUniqueId();

        if (me.equals(rtpqWaiting)) {
            rtpqWaiting = null;
            send(p, "<red>Du hast die RTPQ-Warteschlange verlassen.");
            return;
        }

        Player other = rtpqWaiting == null ? null : Bukkit.getPlayer(rtpqWaiting);
        if (other != null && combatLeft(other) > 0) other = null;

        if (other == null) {
            rtpqWaiting = me;
            send(p, "<yellow>Warten auf Spieler... <gray>(/rtpq nochmal zum Abbrechen)");
            String role = role(p);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.equals(p) || !setting(online.getUniqueId(), "rtpq-alert")) continue;
                send(online, "<aqua><n> <gray>(<white><r></white>) <gray>wartet auf einen RTPQ-Partner! "
                                + "<click:run_command:/rtpq><green>[Beitreten]</green></click>",
                        Placeholder.unparsed("n", p.getName()),
                        Placeholder.unparsed("r", role));
            }
            return;
        }

        rtpqWaiting = null;
        World w = overworld();
        if (w == null) {
            send(p, "<red>Keine Overworld gefunden.");
            return;
        }
        final Player partner = other;
        send(p, "<gray>Partner gefunden, suche einen Ort...");
        send(partner, "<gray>Partner gefunden, suche einen Ort...");
        randomLocation(w, 15, loc -> {
            if (loc == null || !p.isOnline() || !partner.isOnline()) {
                send(p, "<red>RTPQ fehlgeschlagen.");
                send(partner, "<red>RTPQ fehlgeschlagen.");
                return;
            }
            if (combatLeft(p) > 0 || combatLeft(partner) > 0) {
                send(p, "<red>RTPQ abgebrochen, ein Spieler ist im Combat.");
                send(partner, "<red>RTPQ abgebrochen, ein Spieler ist im Combat.");
                return;
            }
            p.teleportAsync(loc);
            partner.teleportAsync(loc);
            send(p, "<green>Du wurdest mit <white><n></white> teleportiert!", Placeholder.unparsed("n", partner.getName()));
            send(partner, "<green>Du wurdest mit <white><n></white> teleportiert!", Placeholder.unparsed("n", p.getName()));
        });
    }

    // ----- TPA / TPAHERE ------------------------------------------------

    private void tpa(Player p, String[] args, boolean here) {
        String cmdName = here ? "tpahere" : "tpa";
        if (args.length < 1) {
            send(p, "<red>Benutzung: /<c> <Spieler>", Placeholder.unparsed("c", cmdName));
            return;
        }
        if (combatBlocked(p)) return;
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            send(p, "<red>Spieler nicht gefunden.");
            return;
        }
        if (target.equals(p)) {
            send(p, "<red>Du kannst dir selbst keine Anfrage senden.");
            return;
        }
        if (!setting(target.getUniqueId(), cmdName)) {
            send(p, "<red><n> nimmt keine <t>-Anfragen an.",
                    Placeholder.unparsed("n", target.getName()),
                    Placeholder.unparsed("t", cmdName.toUpperCase()));
            return;
        }

        requests.put(target.getUniqueId(),
                new TpaRequest(p.getUniqueId(), here, System.currentTimeMillis() + 60_000L));

        send(p, "<green>Anfrage an <white><n></white> gesendet.", Placeholder.unparsed("n", target.getName()));
        send(target, "<yellow><n> <gray>hat dir eine <white><t></white> gesendet.\n"
                        + "<gray>Akzeptieren mit <green>/tpaccept <gray>und ablehnen mit <red>/tpadeny\n"
                        + "<click:run_command:/tpaccept><green>[Akzeptieren]</green></click> "
                        + "<click:run_command:/tpadeny><red>[Ablehnen]</red></click>",
                Placeholder.unparsed("n", p.getName()),
                Placeholder.unparsed("t", here ? "TPAHere" : "Tpa"));
    }

    private void tpAccept(Player p) {
        TpaRequest r = requests.remove(p.getUniqueId());
        if (r == null || r.expires() < System.currentTimeMillis()) {
            send(p, "<red>Du hast keine offene Anfrage.");
            return;
        }
        Player from = Bukkit.getPlayer(r.from());
        if (from == null) {
            send(p, "<red>Der Spieler ist nicht mehr online.");
            return;
        }
        if (combatBlocked(p)) return;
        if (combatLeft(from) > 0) {
            send(p, "<red><n> ist im Combat.", Placeholder.unparsed("n", from.getName()));
            send(from, "<red>Du bist im Combat, die Anfrage wurde abgebrochen.");
            return;
        }

        Player mover = r.here() ? p : from;
        Player dest = r.here() ? from : p;
        mover.teleportAsync(dest.getLocation());
        send(p, "<green>Anfrage akzeptiert.");
        send(from, "<green><n> hat deine Anfrage akzeptiert.", Placeholder.unparsed("n", p.getName()));
    }

    private void tpDeny(Player p) {
        TpaRequest r = requests.remove(p.getUniqueId());
        if (r == null || r.expires() < System.currentTimeMillis()) {
            send(p, "<red>Du hast keine offene Anfrage.");
            return;
        }
        send(p, "<red>Anfrage abgelehnt.");
        Player from = Bukkit.getPlayer(r.from());
        if (from != null) {
            send(from, "<red><n> hat deine Anfrage abgelehnt.", Placeholder.unparsed("n", p.getName()));
        }
    }

    // ----- Settings -----------------------------------------------------

    private void openSettings(Player p) {
        Gui gui = new Gui(Gui.Type.SETTINGS);
        Inventory inv = Bukkit.createInventory(gui, 27, MM.deserialize("<dark_gray>Einstellungen"));
        gui.inventory = inv;
        renderSettings(p, inv);
        p.openInventory(inv);
    }

    private void renderSettings(Player p, Inventory inv) {
        fillGlass(inv);
        inv.setItem(SLOT_LEFT, toggleItem(p, "tpa", Material.ENDER_PEARL, "TPA-Anfragen"));
        inv.setItem(SLOT_MID, toggleItem(p, "tpahere", Material.ENDER_EYE, "TPAHERE-Anfragen"));
        inv.setItem(SLOT_RIGHT, toggleItem(p, "rtpq-alert", Material.BELL, "RTPQ-Alerts"));
    }

    private ItemStack toggleItem(Player p, String key, Material icon, String title) {
        boolean on = setting(p.getUniqueId(), key);
        return item(icon, (on ? "<green>" : "<red>") + "<bold>" + title,
                "<gray>Status: " + (on ? "<green>An" : "<red>Aus"),
                "",
                "<yellow>Klicke zum Umschalten");
    }

    // ------------------------------------------------------------------
    // Events
    // ------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Gui gui)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        int slot = e.getRawSlot();

        if (gui.type == Gui.Type.RTP) {
            if (slot == SLOT_LEFT) {
                p.closeInventory();
                rtpOverworld(p);
            } else if (slot == SLOT_MID) {
                p.closeInventory();
                send(p, "<red>Nether: <yellow>Coming Soon");
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            } else if (slot == SLOT_RIGHT) {
                p.closeInventory();
                send(p, "<red>End: <yellow>Coming Soon");
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            }
        } else if (gui.type == Gui.Type.SETTINGS) {
            String key = null;
            if (slot == SLOT_LEFT) key = "tpa";
            else if (slot == SLOT_MID) key = "tpahere";
            else if (slot == SLOT_RIGHT) key = "rtpq-alert";
            if (key != null) {
                setSetting(p.getUniqueId(), key, !setting(p.getUniqueId(), key));
                renderSettings(p, gui.inventory);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Entity damager = e.getDamager();
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
            damager = shooter;
        }
        if (damager instanceof Player attacker) {
            if (attacker.equals(victim)) return;
            tag(victim);
            tag(attacker);
        } else if (getConfig().getBoolean("combat.include-mobs", false)) {
            tag(victim);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        combat.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (id.equals(rtpqWaiting)) rtpqWaiting = null;
        requests.remove(id);
        if (combatLeft(p) > 0 && getConfig().getBoolean("combat.kill-on-logout", true)) {
            p.setHealth(0);
        }
        combat.remove(id);
        sidebar.remove(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        sidebar.show(e.getPlayer());
    }
}
