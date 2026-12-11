package io.github.ilongake.ribboneconomy.feature.party;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ビルド（パーティ）機能
 *
 * ・リーダーが招待し、相手が承諾すると加入
 * ・最大5人（リーダー含む）
 * ・リーダーが抜けると解散
 * ・データはメモリ上のみ（サーバー再起動で全パーティ解散）
 *
 * コマンドは /build
 */
public class PartyManager implements CommandExecutor, Listener {

    public static final int MAX_MEMBERS = 5;
    private static final long INVITE_TTL = 60_000;

    private final JavaPlugin plugin;

    /** リーダーUUID → メンバー集合（リーダーを含む） */
    private final Map<UUID, Set<UUID>> parties = new HashMap<>();
    /** メンバーUUID → リーダーUUID */
    private final Map<UUID, UUID> leaderOf = new HashMap<>();
    /** 招待された人UUID → リーダーUUID */
    private final Map<UUID, UUID> invites = new HashMap<>();
    private final Map<UUID, Long> inviteExpiry = new HashMap<>();

    public PartyManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        if (plugin.getCommand("build")!= null) {
            plugin.getCommand("build").setExecutor(this);
        }
    }

// =========================
// 他機能から使うAPI
// =========================

    public boolean inParty(UUID playerId) {
        return leaderOf.containsKey(playerId);
    }

    public boolean isLeader(UUID playerId) {
        return parties.containsKey(playerId);
    }

    /**
     * 所属パーティのリーダー（未所属なら null）
     */
    public UUID leaderIdOf(UUID playerId) {
        return leaderOf.get(playerId);
    }

    /**
     * 所属パーティの全メンバー（リーダー含む、未所属ならその人だけのリスト）
     */
    public List<UUID> membersOf(UUID playerId) {
        UUID leader = leaderOf.get(playerId);
        if (leader == null) {
            return List.of(playerId);
        }
        return new ArrayList<>(parties.get(leader));
    }

// =========================
// コマンド
// =========================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        if (!(sender instanceof Player player)) {
            sender.sendMessage("プレイヤー専用です。");
            return true;
        }

        if (args.length == 0) {
            handleInfo(player);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "create" -> handleCreate(player);
            case "invite" -> handleInvite(player, args);
            case "accept" -> handleAccept(player);
            case "deny" -> handleDeny(player);
            case "leave" -> handleLeave(player);
            case "kick" -> handleKick(player, args);
            case "disband" -> handleDisband(player);
            case "list" -> handleInfo(player);
            default -> sendHelp(player);
        }

        return true;
    }

    private void sendHelp(Player player) {
        player.sendMessage("§6===== ビルド（パーティ） =====");
        player.sendMessage("§e/build create §7… パーティを作成");
        player.sendMessage("§e/build invite <プレイヤー> §7… 招待（リーダーのみ）");
        player.sendMessage("§e/build accept / deny §7… 招待への回答");
        player.sendMessage("§e/build leave §7… 脱退（リーダーは解散）");
        player.sendMessage("§e/build kick <プレイヤー> §7… 除名（リーダーのみ）");
        player.sendMessage("§e/build disband §7… 解散（リーダーのみ）");
        player.sendMessage("§e/build list §7… メンバー表示");
    }

    private void handleCreate(Player player) {

        if (inParty(player.getUniqueId())) {
            player.sendMessage("§cすでにパーティに所属しています。");
            return;
        }

        Set<UUID> members = new LinkedHashSet<>();
        members.add(player.getUniqueId());
        parties.put(player.getUniqueId(), members);
        leaderOf.put(player.getUniqueId(), player.getUniqueId());

        player.sendMessage("§aパーティを作成しました。/build invite <プレイヤー> で招待できます。");
    }

    private void handleInvite(Player player, String[] args) {

        if (!isLeader(player.getUniqueId())) {
            player.sendMessage("§c招待できるのはリーダーだけです（先に /build create）。");
            return;
        }

        if (args.length < 2) {
            player.sendMessage("§c使い方: /build invite <プレイヤー>");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[1]);

        if (target == null) {
            player.sendMessage("§cそのプレイヤーはオフラインです。");
            return;
        }

        if (inParty(target.getUniqueId())) {
            player.sendMessage("§cそのプレイヤーはすでにパーティに所属しています。");
            return;
        }

        Set<UUID> members = parties.get(player.getUniqueId());

        if (members.size() >= MAX_MEMBERS) {
            player.sendMessage("§cパーティは最大" + MAX_MEMBERS + "人です。");
            return;
        }

        invites.put(target.getUniqueId(), player.getUniqueId());
        inviteExpiry.put(target.getUniqueId(), System.currentTimeMillis() + INVITE_TTL);

        player.sendMessage("§a" + target.getName() + " を招待しました。");

        target.sendMessage("§6§l§r§e " + player.getName() + " のパーティに招待されました（60秒以内）");
        target.sendMessage(
                Component.text("[参加する] ", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/build accept"))
                        .append(Component.text("[断る]", NamedTextColor.RED)
                                .clickEvent(ClickEvent.runCommand("/build deny")))
        );
    }

    private void handleAccept(Player player) {

        UUID leader = invites.get(player.getUniqueId());
        Long expiry = inviteExpiry.get(player.getUniqueId());

        if (leader == null || expiry == null || System.currentTimeMillis() > expiry) {
            player.sendMessage("§c有効な招待がありません。");
            invites.remove(player.getUniqueId());
            inviteExpiry.remove(player.getUniqueId());
            return;
        }

        Set<UUID> members = parties.get(leader);

        if (members == null) {
            player.sendMessage("§cそのパーティはすでに解散しています。");
            return;
        }

        if (members.size() >= MAX_MEMBERS) {
            player.sendMessage("§cそのパーティは満員です。");
            return;
        }

        if (inParty(player.getUniqueId())) {
            player.sendMessage("§cすでにパーティに所属しています。");
            return;
        }

        members.add(player.getUniqueId());
        leaderOf.put(player.getUniqueId(), leader);
        invites.remove(player.getUniqueId());
        inviteExpiry.remove(player.getUniqueId());

        notifyParty(leader, "§a" + player.getName() + " がパーティに参加しました（" + members.size() + "/" + MAX_MEMBERS + "）。");
    }

    private void handleDeny(Player player) {
        if (invites.remove(player.getUniqueId())!= null) {
            inviteExpiry.remove(player.getUniqueId());
            player.sendMessage("§7招待を断りました。");
        } else {
            player.sendMessage("§c有効な招待がありません。");
        }
    }

    private void handleLeave(Player player) {

        UUID id = player.getUniqueId();

        if (!inParty(id)) {
            player.sendMessage("§cパーティに所属していません。");
            return;
        }

        if (isLeader(id)) {
            disband(id);
            player.sendMessage("§7リーダーが抜けたため、パーティを解散しました。");
            return;
        }

        UUID leader = leaderOf.remove(id);
        Set<UUID> members = parties.get(leader);
        if (members!= null) {
            members.remove(id);
        }

        player.sendMessage("§7パーティを脱退しました。");
        notifyParty(leader, "§7" + player.getName() + " がパーティを脱退しました。");
    }

    private void handleKick(Player player, String[] args) {

        if (!isLeader(player.getUniqueId())) {
            player.sendMessage("§c除名できるのはリーダーだけです。");
            return;
        }

        if (args.length < 2) {
            player.sendMessage("§c使い方: /build kick <プレイヤー>");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[1]);

        if (target == null
                ||!player.getUniqueId().equals(leaderOf.get(target.getUniqueId()))) {
            player.sendMessage("§cそのプレイヤーはあなたのパーティにいません。");
            return;
        }

        if (target.getUniqueId().equals(player.getUniqueId())) {
            player.sendMessage("§c自分は除名できません（解散は /build disband）。");
            return;
        }

        parties.get(player.getUniqueId()).remove(target.getUniqueId());
        leaderOf.remove(target.getUniqueId());

        target.sendMessage("§cパーティから除名されました。");
        player.sendMessage("§a" + target.getName() + " を除名しました。");
    }

    private void handleDisband(Player player) {

        if (!isLeader(player.getUniqueId())) {
            player.sendMessage("§c解散できるのはリーダーだけです。");
            return;
        }

        disband(player.getUniqueId());
        player.sendMessage("§7パーティを解散しました。");
    }

    private void handleInfo(Player player) {

        if (!inParty(player.getUniqueId())) {
            player.sendMessage("§7パーティに所属していません。/build create で作成できます。");
            return;
        }

        UUID leader = leaderOf.get(player.getUniqueId());
        Set<UUID> members = parties.get(leader);

        player.sendMessage("§6===== パーティ（" + members.size() + "/" + MAX_MEMBERS + "） =====");

        for (UUID memberId: members) {
            Player member = Bukkit.getPlayer(memberId);
            String name = member!= null? member.getName(): "(不明)";
            String role = memberId.equals(leader)? " §6[リーダー]": "";
            String status = member!= null? "§aオンライン": "§7オフライン";
            player.sendMessage("§e- " + name + role + " §7/ " + status);
        }
    }

    private void disband(UUID leader) {
        Set<UUID> members = parties.remove(leader);
        if (members == null) {
            return;
        }
        for (UUID memberId: members) {
            leaderOf.remove(memberId);
            Player member = Bukkit.getPlayer(memberId);
            if (member!= null &&!memberId.equals(leader)) {
                member.sendMessage("§7パーティが解散されました。");
            }
        }
    }

    private void notifyParty(UUID leader, String message) {
        Set<UUID> members = parties.get(leader);
        if (members == null) {
            return;
        }
        for (UUID memberId: members) {
            Player member = Bukkit.getPlayer(memberId);
            if (member!= null) {
                member.sendMessage(message);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {

        UUID id = event.getPlayer().getUniqueId();

        invites.remove(id);
        inviteExpiry.remove(id);

        if (isLeader(id)) {
            disband(id);
        } else if (inParty(id)) {
            UUID leader = leaderOf.remove(id);
            Set<UUID> members = parties.get(leader);
            if (members!= null) {
                members.remove(id);
            }
            notifyParty(leader, "§7" + event.getPlayer().getName() + " がオフラインになったため、パーティを脱退しました。");
        }
    }
}
